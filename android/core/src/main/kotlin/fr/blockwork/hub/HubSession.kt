package fr.blockwork.hub

import fr.blockwork.i18n.tr
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Journal qui garde ses dernières lignes pour les nouveaux abonnés, sans jamais bloquer l'émetteur. */
fun <T> logFlow() = MutableSharedFlow<T>(replay = 200, onBufferOverflow = BufferOverflow.DROP_OLDEST)

/**
 * Point d'entrée de la couche Bluetooth : suit l'état du hub, configure les capteurs et envoie les
 * commandes en attendant leur fin réelle (Port Output Command Feedback).
 *
 * Tout l'état est manipulé sur `confined`, qui n'exécute qu'une chose à la fois.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HubSession(private val transport: HubTransport) {
    /** Attente de la fin d'une commande sur un port. */
    private class Waiter(
        /**
         * Vrai si la commande en a remplacé une autre : on attend alors de voir « en cours »
         * avant d'accepter une fin, pour ignorer le Feedback tardif de l'ancienne.
         */
        val needsInProgress: Boolean,
    ) {
        val result = CompletableDeferred<CommandOutcome>()
        var sawInProgress = false
    }

    private class Tilt(val x: Int, val y: Int, val time: Long)

    private val confined = Dispatchers.Default.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + confined)
    private val mutableState = MutableStateFlow(HubState())
    private val mutableLog = logFlow<HubLogEntry>()
    private val waiters = mutableMapOf<Int, Waiter>()
    private val inputModes = mutableMapOf<Int, Int>()
    private var lastTilt: Tilt? = null
    private var pump: Job? = null

    val state: StateFlow<HubState> = mutableState.asStateFlow()
    /** Journal des messages émis et reçus. */
    val log: SharedFlow<HubLogEntry> = mutableLog.asSharedFlow()

    private var current: HubState
        get() = mutableState.value
        set(value) { mutableState.value = value }

    // MARK: Connexion

    @Synchronized
    fun connect() {
        if (pump == null) pump = scope.launch { transport.events.collect(::handle) }
        transport.start()
    }

    fun disconnect() = transport.stop()

    /** Déconnecte et libère tout ; la session n'est plus utilisable ensuite. */
    fun close() {
        transport.stop()
        transport.close()
        scope.cancel()
    }

    // MARK: Moteurs, commandes attendues

    /** Fait tourner un moteur pendant une durée, puis rend la main quand le hub signale la fin. */
    suspend fun runForTime(port: LogicalPort, speed: Int, milliseconds: Int): CommandOutcome = withContext(confined) {
        if (port == LogicalPort.MOTOR_AB) return@withContext tankForTime(speed, speed, milliseconds)
        val id = require(port)
        val clamped = clamp(speed)
        when {
            milliseconds <= 0 -> CommandOutcome.COMPLETED
            milliseconds > LONGEST_TIMED_RUN -> longRun(port, milliseconds) { transmit(Encoder.startSpeed(id, clamped), id) }
            else -> sendAndAwait(id, Encoder.startSpeedForTime(id, milliseconds, clamped), milliseconds + FEEDBACK_MARGIN)
        }
    }

    /** Fait tourner un moteur d'un angle donné. Un angle négatif inverse le sens. */
    suspend fun runForDegrees(port: LogicalPort, speed: Int, degrees: Int): CommandOutcome = withContext(confined) {
        if (port == LogicalPort.MOTOR_AB) return@withContext tankForDegrees(speed, speed, degrees)
        val id = require(port)
        // La doc impose un angle positif : le sens vient du signe de la vitesse.
        val clamped = clamp(if (degrees < 0) -speed else speed)
        val angle = abs(degrees)
        if (angle == 0 || clamped == 0) return@withContext CommandOutcome.COMPLETED
        sendAndAwait(id, Encoder.startSpeedForDegrees(id, angle, clamped), degreesTimeout(angle, clamped))
    }

    /** Fait tourner A et B ensemble pendant une durée, avec une vitesse par moteur. */
    suspend fun tankForTime(left: Int, right: Int, milliseconds: Int): CommandOutcome = withContext(confined) {
        requireConnection()
        if (milliseconds <= 0) return@withContext CommandOutcome.COMPLETED
        val l = clamp(left)
        val r = clamp(right)
        val virtual = virtualPort() ?: return@withContext both(
            { runForTime(LogicalPort.MOTOR_A, l, milliseconds) }, { runForTime(LogicalPort.MOTOR_B, r, milliseconds) })
        if (milliseconds > LONGEST_TIMED_RUN) {
            longRun(LogicalPort.MOTOR_AB, milliseconds) { transmit(Encoder.startSpeedDual(virtual, l, r), virtual) }
        } else {
            sendAndAwait(virtual, Encoder.startSpeedForTimeDual(virtual, milliseconds, l, r), milliseconds + FEEDBACK_MARGIN)
        }
    }

    /** Fait tourner A et B ensemble d'un angle donné (moyenne des deux moteurs, doc §3.31). */
    suspend fun tankForDegrees(left: Int, right: Int, degrees: Int): CommandOutcome = withContext(confined) {
        requireConnection()
        val sign = if (degrees < 0) -1 else 1
        val l = clamp(left * sign)
        val r = clamp(right * sign)
        val angle = abs(degrees)
        if (angle == 0 || (l == 0 && r == 0)) return@withContext CommandOutcome.COMPLETED
        val virtual = virtualPort() ?: return@withContext both(
            { runForDegrees(LogicalPort.MOTOR_A, l, angle) }, { runForDegrees(LogicalPort.MOTOR_B, r, angle) })
        sendAndAwait(virtual, Encoder.startSpeedForDegreesDual(virtual, angle, l, r),
            degreesTimeout(angle, maxOf(1, (abs(l) + abs(r)) / 2)))
    }

    private fun virtualPort(): Int? = current.portId(LogicalPort.MOTOR_AB).also {
        if (it == null) warn(tr("Port virtuel A+B absent : commandes envoyées séparément à A et B.", "Virtual port A+B is missing: commands are sent separately to A and B."))
    }

    // MARK: Moteurs, commandes immédiates

    /** Démarre un moteur sans limite de durée et rend la main aussitôt. */
    suspend fun start(port: LogicalPort, speed: Int) = withContext(confined) {
        requireConnection()
        val virtual = if (port == LogicalPort.MOTOR_AB) current.portId(port) else null
        if (virtual != null) {
            transmit(Encoder.startSpeedDual(virtual, clamp(speed), clamp(speed)), virtual)
        } else {
            for (id in motors(port).map(::require)) transmit(Encoder.startSpeed(id, clamp(speed)), id)
        }
    }

    /**
     * Arrête un moteur. Pour A+B, chaque moteur est arrêté séparément, ce qui interrompt aussi une
     * commande en cours sur le port virtuel (doc §4).
     */
    suspend fun stop(port: LogicalPort) = withContext(confined) { brake(port) }

    private fun brake(port: LogicalPort) {
        for (id in motors(port).map(::require)) transmit(Encoder.startPower(id, MotorPower.BRAKE), id)
    }

    /** Freine tous les moteurs présents. Sans effet si le hub n'est pas connecté. */
    suspend fun stopAllMotors() = withContext(confined) {
        if (!current.isConnected) return@withContext
        for (device in current.devices.values.sortedBy { it.port }) {
            if (IoType.isMotor(device.ioType) && device.members == null) {
                transmit(Encoder.startPower(device.port, MotorPower.BRAKE), device.port)
            }
        }
        // Les commandes sur port virtuel sont interrompues par l'arrêt de leurs moteurs.
        waiters.keys.toList().forEach { resolve(it, CommandOutcome.DISCARDED) }
    }

    /** Remet à zéro le compteur de rotation d'un moteur (arrête aussi ce moteur). */
    suspend fun resetRotation(port: LogicalPort) = withContext(confined) {
        for (id in motors(port).map(::require)) {
            transmit(Encoder.presetEncoder(id, 0), id)
            current = current.copy(motorPositions = current.motorPositions + (id to 0))
        }
    }

    suspend fun setLed(color: LedColor) = withContext(confined) {
        transmit(Encoder.setLedColor(require(LogicalPort.LED), color.code))
    }

    private fun motors(port: LogicalPort) =
        if (port == LogicalPort.MOTOR_AB) listOf(LogicalPort.MOTOR_A, LogicalPort.MOTOR_B) else listOf(port)

    // MARK: Attente des Feedback

    private suspend fun sendAndAwait(port: Int, data: ByteArray, timeout: Long): CommandOutcome {
        val waiter = Waiter(needsInProgress = waiters.containsKey(port))
        resolve(port, CommandOutcome.DISCARDED)
        waiters[port] = waiter
        try {
            transmit(data)
            return withTimeoutOrNull(timeout) { waiter.result.await() } ?: run {
                warn(tr("Aucun Feedback du port $port dans le délai prévu : la commande est considérée terminée.", "No feedback from port $port in time: the command is considered finished."))
                CommandOutcome.TIMED_OUT
            }
        } finally {
            if (waiters[port] === waiter) waiters.remove(port)
        }
    }

    private fun resolve(port: Int, outcome: CommandOutcome) {
        waiters.remove(port)?.result?.complete(outcome)
    }

    private fun handleFeedback(port: Int, flags: Int) {
        val waiter = waiters[port] ?: return
        if (flags and Feedback.IN_PROGRESS != 0) waiter.sawInProgress = true
        if (flags and (Feedback.COMPLETED or Feedback.IDLE) == 0) return
        // Fin tardive de la commande précédente : la nôtre n'a pas encore démarré.
        if (waiter.needsInProgress && !waiter.sawInProgress) return
        val interrupted = flags and Feedback.DISCARDED != 0 && flags and Feedback.COMPLETED == 0
        resolve(port, if (interrupted) CommandOutcome.DISCARDED else CommandOutcome.COMPLETED)
    }

    /** Commande plus longue que la limite du protocole : démarrage, attente locale, arrêt. */
    private suspend fun longRun(port: LogicalPort, milliseconds: Int, start: () -> Unit): CommandOutcome {
        start()
        try {
            delay(milliseconds.toLong())
        } catch (error: CancellationException) {
            runCatching { brake(port) }
            throw error
        }
        brake(port)
        return CommandOutcome.COMPLETED
    }

    private suspend fun both(first: suspend () -> CommandOutcome, second: suspend () -> CommandOutcome) = coroutineScope {
        awaitAll(async { first() }, async { second() }).firstOrNull { it != CommandOutcome.COMPLETED } ?: CommandOutcome.COMPLETED
    }

    private fun degreesTimeout(degrees: Int, speed: Int): Long =
        (degrees * 1000L) / maxOf(1, abs(speed) * SLOWEST_DEGREES_PER_SECOND_PER_PERCENT) + FEEDBACK_MARGIN

    // MARK: Événements du transport

    private fun handle(event: TransportEvent) {
        when (event) {
            is TransportEvent.State -> handleConnection(event.state)
            is TransportEvent.Data -> {
                mutableLog.tryEmit(HubLogEntry(HubLogEntry.Kind.RECEIVED, event.bytes.hex()))
                try {
                    handleMessage(Decoder.decode(event.bytes))
                } catch (error: DecodingException) {
                    warn(tr("Message illisible (${error.message}) : ${event.bytes.hex()}", "Unreadable message (${error.message}): ${event.bytes.hex()}"))
                }
            }
        }
    }

    private fun handleConnection(connection: TransportState) {
        val wasConnected = current.isConnected
        if (connection is TransportState.Connected) {
            current = current.copy(connection = connection)
            info(tr("Connecté au hub.", "Connected to the hub."))
            // Abonnements aux propriétés du hub (doc §3.5).
            transmit(Encoder.hubProperty(HubProperty.BATTERY, PropertyOperation.ENABLE_UPDATES))
            transmit(Encoder.hubProperty(HubProperty.BUTTON, PropertyOperation.ENABLE_UPDATES))
        } else {
            if (wasConnected) info(tr("Hub déconnecté.", "Hub disconnected."))
            // Seul le compteur de secousses survit, pour ne jamais reculer.
            current = HubState(connection = connection, shakeCount = current.shakeCount)
            inputModes.clear()
            lastTilt = null
            waiters.keys.toList().forEach { waiters.remove(it)?.result?.completeExceptionally(HubException.NotConnected()) }
        }
    }

    private fun handleMessage(message: Message) {
        when (message) {
            is Message.Property -> if (message.operation == PropertyOperation.UPDATE) {
                message.batteryPercent?.let { current = current.copy(batteryPercent = it) }
                message.buttonPressed?.let { current = current.copy(buttonPressed = it) }
            }
            is Message.Action -> {
                if (message.action == HubAction.WILL_SWITCH_OFF) info(tr("Le hub s'éteint.", "The hub is turning off."))
                if (message.action == HubAction.WILL_DISCONNECT) info(tr("Le hub se déconnecte.", "The hub is disconnecting."))
            }
            is Message.Alert -> if (message.payload == 0xFF) warn(tr("Alerte du hub, type ${message.type}.", "Hub alert, type ${message.type}."))
            is Message.Detached -> detach(message.port)
            is Message.Attached -> attach(message)
            is Message.AttachedVirtual -> {
                info(tr("Port virtuel ${message.port} : ports ${message.portA} et ${message.portB}.", "Virtual port ${message.port}: ports ${message.portA} and ${message.portB}."))
                current = current.copy(devices = current.devices + (message.port to
                    AttachedDevice(message.port, message.ioType, setOf(message.portA, message.portB))))
            }
            // 0x01 et 0x02 sont des accusés de réception (doc §3.9.2).
            is Message.HubErrorMessage -> if (message.code > 0x02) {
                warn(tr("Erreur du hub : commande 0x%02X, code 0x%02X.", "Hub error: command 0x%02X, code 0x%02X.").format(message.commandType, message.code))
            }
            is Message.PortInformation -> for (mode in 0 until message.modeCount) {
                transmit(Encoder.portModeNameRequest(message.port, mode))
            }
            is Message.ModeInformation -> message.name?.let { checkModeName(message.port, message.mode, it) }
            is Message.PortValue -> handleValue(message.port, message.payload)
            is Message.InputFormat -> inputModes[message.port] = message.mode
            is Message.OutputFeedback -> message.ports.forEach { (port, flags) -> handleFeedback(port, flags) }
            is Message.Unknown -> info(tr("Message ignoré, type 0x%02X.", "Message ignored, type 0x%02X.").format(message.type))
        }
    }

    private fun attach(message: Message.Attached) {
        val port = message.port
        current = current.copy(devices = current.devices + (port to AttachedDevice(port, message.ioType)))
        info(tr("Port $port : ${IoType.describe(message.ioType)}.", "Port $port: ${IoType.describe(message.ioType)}."))
        val mode = DefaultMode.forType(message.ioType) ?: return
        inputModes[port] = mode
        transmit(Encoder.portInputFormatSetup(port, mode, if (IoType.isMotor(message.ioType)) MOTOR_POSITION_DELTA else 1, true))
        // Sert à vérifier les numéros de mode non documentés.
        transmit(Encoder.portInformationRequest(port, PortInformationType.MODE_INFO))
    }

    private fun detach(port: Int) {
        val removed = current.devices[port]
        inputModes.remove(port)
        current = current.copy(devices = current.devices - port, motorPositions = current.motorPositions - port)
        if (removed?.ioType == IoType.VISION_SENSOR) current = current.copy(color = null, distance = null)
        resolve(port, CommandOutcome.DISCARDED)
        info(tr("Port $port : appareil débranché.", "Port $port: device unplugged."))
    }

    private fun checkModeName(port: Int, mode: Int, name: String) {
        info(tr("Port $port, mode $mode : « $name »", "Port $port, mode $mode: “$name”"))
        val type = current.devices[port]?.ioType ?: return
        val expected = DefaultMode.expectedName(type) ?: return
        if (mode == DefaultMode.forType(type) && name.trim() != expected) {
            warn(tr("Port $port : le mode $mode s'appelle « $name » au lieu de « $expected ». ", "Port $port: mode $mode is called “$name” instead of “$expected”. ") +
                tr("Les valeurs de ce capteur risquent d'être mal interprétées.", "The values of this sensor may be misread."))
        }
    }

    private fun handleValue(port: Int, payload: List<Int>) {
        val type = current.devices[port]?.ioType ?: return
        if (inputModes[port] != DefaultMode.forType(type)) return
        when {
            IoType.isMotor(type) && payload.size >= 4 ->
                current = current.copy(motorPositions = current.motorPositions + (port to payload.i32(0)))
            type == IoType.VISION_SENSOR && payload.size >= 2 ->
                current = current.copy(color = SensorColor.of(payload[0]), distance = payload[1].takeIf { it <= 10 })
            type == IoType.INTERNAL_TILT && payload.size >= 2 -> {
                val tilt = Tilt(payload.s8(0), payload.s8(1), System.nanoTime())
                val isShake = lastTilt?.let {
                    tilt.time - it.time <= SHAKE_WINDOW && abs(tilt.x - it.x) + abs(tilt.y - it.y) >= SHAKE_THRESHOLD
                } ?: false
                lastTilt = tilt
                current = current.copy(tiltX = tilt.x, tiltY = tilt.y, shakeCount = current.shakeCount + if (isShake) 1 else 0)
            }
        }
    }

    // MARK: Utilitaires

    private fun requireConnection() {
        if (!current.isConnected) throw HubException.NotConnected()
    }

    private fun require(port: LogicalPort): Int {
        requireConnection()
        return current.portId(port) ?: throw HubException.DeviceMissing(port)
    }

    /** Envoie un message. `preempting` : port dont l'attente en cours est abandonnée. */
    private fun transmit(data: ByteArray, preempting: Int? = null) {
        preempting?.let { resolve(it, CommandOutcome.DISCARDED) }
        mutableLog.tryEmit(HubLogEntry(HubLogEntry.Kind.SENT, data.hex()))
        transport.send(data)
    }

    private fun info(text: String) { mutableLog.tryEmit(HubLogEntry(HubLogEntry.Kind.INFO, text)) }
    private fun warn(text: String) { mutableLog.tryEmit(HubLogEntry(HubLogEntry.Kind.WARNING, text)) }
    private fun clamp(speed: Int) = speed.coerceIn(-100, 100)

    private companion object {
        /** Durée maximale de StartSpeedForTime (Int16, doc §3.27.7). */
        const val LONGEST_TIMED_RUN = 30_000
        /** Marge ajoutée à la durée prévue avant de renoncer à attendre un Feedback. */
        const val FEEDBACK_MARGIN = 3000L
        /** Vitesse minimale supposée, pour borner l'attente d'une commande en degrés. */
        const val SLOWEST_DEGREES_PER_SECOND_PER_PERCENT = 2
        /** Écart en degrés entre deux notifications de position d'un moteur. */
        const val MOTOR_POSITION_DELTA = 2
        /** Variation d'inclinaison, entre deux mesures rapprochées, comptée comme une secousse. */
        const val SHAKE_THRESHOLD = 25
        const val SHAKE_WINDOW = 350_000_000L
    }
}
