package fr.blockwork.hub

import fr.blockwork.i18n.tr
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Valeurs de capteur injectées à la main depuis l'interface ou les tests. */
sealed interface Injection {
    /** null = aucune couleur. */
    data class Color(val color: SensorColor?) : Injection
    /** Distance brute 0 à 10, null = rien en vue. */
    data class Distance(val value: Int?) : Injection
    data class Tilt(val x: Int, val y: Int) : Injection
    data class Button(val pressed: Boolean) : Injection
    data class Battery(val percent: Int) : Injection
}

/**
 * Faux hub : répond avec de vrais octets du protocole et journalise les commandes.
 *
 * @param timeScale facteur appliqué aux durées réelles (0.01 = cent fois plus vite, pour les tests).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SimulatedTransport(
    private val timeScale: Double = 1.0,
    private val hasVisionSensor: Boolean = true,
    private val hasExternalMotor: Boolean = true,
) : HubTransport {
    private sealed interface Mail {
        data object Start : Mail
        data object Stop : Mail
        class Data(val bytes: List<Int>) : Mail
        class Inject(val injection: Injection) : Mail
    }

    private class Format(val mode: Int, val delta: Int, val notify: Boolean)

    private val output = Channel<TransportEvent>(Channel.UNLIMITED)
    private val mailbox = Channel<Mail>(Channel.UNLIMITED)
    private val mutableLog = logFlow<String>()
    // Une seule chose à la fois : les messages sont traités dans l'ordre d'envoi.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))

    private var connected = false
    private val formats = mutableMapOf<Int, Format>()
    private val positions = mutableMapOf<Int, Double>()
    private val lastReported = mutableMapOf<Int, Int>()
    private val running = mutableMapOf<Int, Job>()
    private var color: SensorColor? = null
    private var distance: Int? = null
    private var tiltX = 0
    private var tiltY = 0
    private var button = false
    private var battery = 100
    private val subscribed = mutableSetOf<Int>()

    override val events = output.receiveAsFlow()
    /** Journal lisible des commandes reçues par le faux hub. */
    val commandLog: SharedFlow<String> = mutableLog.asSharedFlow()

    init {
        scope.launch {
            for (mail in mailbox) when (mail) {
                Mail.Start -> connect()
                Mail.Stop -> disconnect()
                is Mail.Data -> if (connected) receive(mail.bytes)
                is Mail.Inject -> apply(mail.injection)
            }
        }
    }

    override fun start() { mailbox.trySend(Mail.Start) }
    override fun stop() { mailbox.trySend(Mail.Stop) }
    override fun send(data: ByteArray) { mailbox.trySend(Mail.Data(data.unsigned())) }
    override fun close() = scope.cancel()

    /** Modifie une valeur de capteur du faux hub. */
    fun inject(injection: Injection) { mailbox.trySend(Mail.Inject(injection)) }

    private fun log(text: String) { mutableLog.tryEmit(text) }

    // MARK: Connexion

    private suspend fun connect() {
        if (connected) return
        emit(TransportState.Scanning)
        emit(TransportState.Connecting)
        delay(milliseconds(0.2))
        connected = true
        emit(TransportState.Connected(tr("Hub simulé", "Simulated hub")))
        log(tr("Connexion au faux hub", "Connected to the pretend hub"))
        attach(PORT_A, IoType.INTERNAL_MOTOR)
        attach(PORT_B, IoType.INTERNAL_MOTOR)
        emit(MessageType.HUB_ATTACHED_IO, PORT_AB, 2, IoType.INTERNAL_MOTOR, 0, PORT_A, PORT_B)
        attach(PORT_LED, IoType.RGB_LIGHT)
        attach(PORT_TILT, IoType.INTERNAL_TILT)
        if (hasVisionSensor) attach(PORT_VISION, IoType.VISION_SENSOR)
        if (hasExternalMotor) attach(PORT_EXTERNAL, IoType.EXTERNAL_MOTOR)
    }

    private fun disconnect() {
        running.values.forEach { it.cancel() }
        running.clear()
        formats.clear()
        lastReported.clear()
        subscribed.clear()
        if (connected) log(tr("Déconnexion du faux hub", "Disconnected from the pretend hub"))
        connected = false
        emit(TransportState.Idle)
    }

    private fun apply(injection: Injection) {
        when (injection) {
            is Injection.Color -> { color = injection.color; report(PORT_VISION) }
            is Injection.Distance -> { distance = injection.value; report(PORT_VISION) }
            is Injection.Tilt -> {
                tiltX = injection.x.coerceIn(-128, 127)
                tiltY = injection.y.coerceIn(-128, 127)
                report(PORT_TILT)
            }
            is Injection.Button -> { button = injection.pressed; if (HubProperty.BUTTON in subscribed) sendProperty(HubProperty.BUTTON) }
            is Injection.Battery -> {
                battery = injection.percent.coerceIn(0, 100)
                if (HubProperty.BATTERY in subscribed) sendProperty(HubProperty.BATTERY)
            }
        }
    }

    // MARK: Messages descendants

    private fun receive(message: List<Int>) {
        if (message.size < 3 || message[0] != message.size) return
        val type = message[2]
        val body = message.drop(3)
        when (type) {
            MessageType.HUB_PROPERTIES -> {
                if (body.size < 2) return sendError(type, 0x06)
                when (body[1]) {
                    PropertyOperation.ENABLE_UPDATES -> { subscribed += body[0]; sendProperty(body[0]) }
                    PropertyOperation.DISABLE_UPDATES -> subscribed -= body[0]
                    PropertyOperation.REQUEST_UPDATE -> sendProperty(body[0])
                    else -> sendError(type, 0x06)
                }
            }
            MessageType.HUB_ACTIONS -> when (body.firstOrNull()) {
                HubAction.SWITCH_OFF -> { emit(MessageType.HUB_ACTIONS, HubAction.WILL_SWITCH_OFF); disconnect() }
                HubAction.DISCONNECT -> { emit(MessageType.HUB_ACTIONS, HubAction.WILL_DISCONNECT); disconnect() }
                else -> sendError(type, 0x06)
            }
            MessageType.PORT_INFORMATION_REQUEST -> when (body.getOrNull(1)) {
                PortInformationType.PORT_VALUE -> report(body[0], force = true)
                PortInformationType.MODE_INFO -> {
                    val count = modeNames(body[0]).size
                    val mask = Encoder.le16((1 shl count) - 1).toIntArray()
                    emit(MessageType.PORT_INFORMATION, body[0], 1, 3, count, *mask, *mask)
                }
                else -> sendError(type, 0x06)
            }
            MessageType.PORT_MODE_INFORMATION_REQUEST -> {
                val name = body.getOrNull(1)?.let { modeNames(body[0]).getOrNull(it) }
                if (name == null || body.getOrNull(2) != MODE_NAME) return sendError(type, 0x06)
                emit(MessageType.PORT_MODE_INFORMATION, body[0], body[1], MODE_NAME, *text(name))
            }
            MessageType.PORT_INPUT_FORMAT_SETUP_SINGLE -> {
                if (body.size < 7) return sendError(type, 0x06)
                formats[body[0]] = Format(body[1], body.i32(2), body[6] != 0)
                emit(MessageType.PORT_INPUT_FORMAT_SINGLE, *body.take(7).toIntArray())
                report(body[0], force = true)
            }
            MessageType.PORT_OUTPUT_COMMAND ->
                if (body.size < 3) sendError(type, 0x06) else output(body[0], body[2], body.drop(3))
            else -> sendError(type, 0x05)
        }
    }

    // MARK: Commandes de sortie

    private fun output(port: Int, subCommand: Int, data: List<Int>) {
        val invalid = { sendError(MessageType.PORT_OUTPUT_COMMAND, 0x06) }
        if (port == PORT_LED) {
            if (subCommand != OutputSubCommand.WRITE_DIRECT_MODE_DATA || data.size < 2) return invalid()
            log(tr("LED : couleur n° ${data[1]}", "LED: color no. ${data[1]}"))
            return feedback(port, Feedback.COMPLETED or Feedback.IDLE)
        }
        val members = members(port)
        if (members.isEmpty()) return invalid()
        val name = portName(port)
        val dual = port == PORT_AB
        val size = data.size
        when {
            subCommand == OutputSubCommand.WRITE_DIRECT_MODE_DATA && size >= 5 && data[0] == DefaultMode.MOTOR_POSITION -> {
                val value = data.i32(1)
                log(tr("$name : position remise à $value°", "$name: position reset to $value°"))
                move(port, 0, 0, null)
                for (member in members) {
                    positions[member] = value.toDouble()
                    report(member, force = true)
                }
            }
            subCommand == OutputSubCommand.WRITE_DIRECT_MODE_DATA && size >= 2 && data[0] == 0 -> {
                val power = data.s8(1)
                if (power == MotorPower.BRAKE || power == MotorPower.FLOAT) {
                    log(tr("$name : arrêt (${if (power == MotorPower.BRAKE) tr("frein", "brake") else tr("roue libre", "coast")})", "$name: stop (${if (power == MotorPower.BRAKE) tr("frein", "brake") else tr("roue libre", "coast")})"))
                    move(port, 0, 0, null)
                } else {
                    log(tr("$name : puissance $power %", "$name: power $power%"))
                    move(port, power, power, null)
                }
            }
            subCommand == OutputSubCommand.START_SPEED && size >= 3 && !dual -> {
                log(tr("$name : vitesse ${data.s8(0)} %", "$name: speed ${data.s8(0)}%"))
                move(port, data.s8(0), data.s8(0), null)
            }
            subCommand == OutputSubCommand.START_SPEED_DUAL && size >= 4 && dual -> {
                log(tr("$name : vitesses ${data.s8(0)} % et ${data.s8(1)} %", "$name: speeds ${data.s8(0)}% and ${data.s8(1)}%"))
                move(port, data.s8(0), data.s8(1), null)
            }
            subCommand == OutputSubCommand.START_SPEED_FOR_TIME && size >= 6 && !dual -> {
                log(tr("$name : vitesse ${data.s8(2)} % pendant ${data.u16(0)} ms", "$name: speed ${data.s8(2)}% for ${data.u16(0)} ms"))
                move(port, data.s8(2), data.s8(2), data.u16(0) / 1000.0)
            }
            subCommand == OutputSubCommand.START_SPEED_FOR_TIME_DUAL && size >= 7 && dual -> {
                log(tr("$name : vitesses ${data.s8(2)} % et ${data.s8(3)} % pendant ${data.u16(0)} ms", "$name: speeds ${data.s8(2)}% and ${data.s8(3)}% for ${data.u16(0)} ms"))
                move(port, data.s8(2), data.s8(3), data.u16(0) / 1000.0)
            }
            subCommand == OutputSubCommand.START_SPEED_FOR_DEGREES && size >= 8 && !dual -> {
                log(tr("$name : vitesse ${data.s8(4)} % sur ${data.i32(0)}°", "$name: speed ${data.s8(4)}% over ${data.i32(0)}°"))
                move(port, data.s8(4), data.s8(4), duration(data.i32(0), data.s8(4), data.s8(4)))
            }
            subCommand == OutputSubCommand.START_SPEED_FOR_DEGREES_DUAL && size >= 9 && dual -> {
                log(tr("$name : vitesses ${data.s8(4)} % et ${data.s8(5)} % sur ${data.i32(0)}°", "$name: speeds ${data.s8(4)}% and ${data.s8(5)}% over ${data.i32(0)}°"))
                move(port, data.s8(4), data.s8(5), duration(data.i32(0), data.s8(4), data.s8(5)))
            }
            else -> invalid()
        }
    }

    private fun duration(degrees: Int, left: Int, right: Int): Double {
        val fastest = maxOf(abs(left), abs(right))
        return if (fastest == 0) 0.0 else degrees / (fastest / 100.0 * FULL_SPEED)
    }

    /** Applique la machine à états de la doc §4. `seconds` null : sans limite de durée. */
    private fun move(port: Int, left: Int, right: Int, seconds: Double?) {
        // Une commande sur un moteur interrompt le port virtuel qui le contient, et inversement.
        val members = members(port)
        for (other in running.keys.filter { it != port && members(it).any(members::contains) }) {
            running.remove(other)?.cancel()
            feedback(other, Feedback.IDLE or Feedback.DISCARDED)
        }
        val replaced = running.remove(port)?.also { it.cancel() } != null
        val discarded = if (replaced) Feedback.DISCARDED else 0
        if (seconds == 0.0 || (seconds == null && left == 0 && right == 0)) {
            return feedback(port, Feedback.IDLE or Feedback.COMPLETED or discarded)
        }
        feedback(port, Feedback.IN_PROGRESS or discarded)
        running[port] = scope.launch {
            var elapsed = 0.0
            while (seconds == null || elapsed < seconds) {
                val step = if (seconds == null) TICK else minOf(TICK, seconds - elapsed)
                delay(milliseconds(step))
                members.forEachIndexed { index, member ->
                    val speed = if (index == 1) right else left
                    positions[member] = (positions[member] ?: 0.0) + speed / 100.0 * FULL_SPEED * step
                    report(member)
                }
                elapsed += step
            }
            running.remove(port)
            feedback(port, Feedback.IDLE or Feedback.COMPLETED)
        }
    }

    // MARK: Émission

    /** Envoie la valeur d'un port s'il est abonné (ou si `force`), en respectant son delta. */
    private fun report(port: Int, force: Boolean = false) {
        val format = formats[port] ?: return
        if (!connected || (!format.notify && !force)) return
        when (port) {
            PORT_VISION -> if (format.mode == DefaultMode.VISION_COMBINED) {
                emit(MessageType.PORT_VALUE_SINGLE, port, color?.code ?: 0xFF, distance ?: 0xFF, 0, 0)
            }
            PORT_TILT -> if (format.mode == DefaultMode.TILT_ANGLE) emit(MessageType.PORT_VALUE_SINGLE, port, tiltX, tiltY)
            else -> if (format.mode == DefaultMode.MOTOR_POSITION) {
                val value = (positions[port] ?: 0.0).roundToInt()
                val last = lastReported[port]
                if (!force && last != null && abs(value.toLong() - last) < maxOf(1, format.delta)) return
                lastReported[port] = value
                emit(MessageType.PORT_VALUE_SINGLE, port, *Encoder.le32(value).toIntArray())
            }
        }
    }

    private fun attach(port: Int, type: Int) =
        emit(MessageType.HUB_ATTACHED_IO, port, 1, *Encoder.le16(type).toIntArray(), 0, 0, 0, 0x10, 0, 0, 0, 0x10)

    private fun sendProperty(property: Int) {
        val value = when (property) {
            HubProperty.BATTERY -> intArrayOf(battery)
            HubProperty.BUTTON -> intArrayOf(if (button) 1 else 0)
            HubProperty.ADVERTISING_NAME -> text("Sim Hub")
            HubProperty.FIRMWARE_VERSION -> intArrayOf(0, 0, 0, 0x10)
            else -> return sendError(MessageType.HUB_PROPERTIES, 0x06)
        }
        emit(MessageType.HUB_PROPERTIES, property, PropertyOperation.UPDATE, *value)
    }

    private fun feedback(port: Int, flags: Int) = emit(MessageType.PORT_OUTPUT_COMMAND_FEEDBACK, port, flags)
    private fun sendError(command: Int, code: Int) = emit(MessageType.GENERIC_ERROR, command, code)
    private fun emit(type: Int, vararg body: Int) { output.trySend(TransportEvent.Data(Encoder.frame(type, body.toList()))) }
    private fun emit(state: TransportState) { output.trySend(TransportEvent.State(state)) }
    private fun text(value: String) = value.map { it.code }.toIntArray()
    private fun milliseconds(seconds: Double) = (seconds * timeScale * 1000).toLong().coerceAtLeast(1)

    // MARK: Description des ports

    private fun members(port: Int): List<Int> = when (port) {
        PORT_A, PORT_B -> listOf(port)
        PORT_EXTERNAL -> if (hasExternalMotor) listOf(port) else emptyList()
        PORT_AB -> listOf(PORT_A, PORT_B)
        else -> emptyList()
    }

    private fun portName(port: Int) = when (port) {
        PORT_A -> tr("Moteur A", "Motor A")
        PORT_B -> tr("Moteur B", "Motor B")
        PORT_AB -> tr("Moteurs A+B", "Motors A+B")
        else -> tr("Moteur externe", "External motor")
    }

    /** Noms de mode renvoyés par le faux hub (NON DOCUMENTÉ : noms communautaires). */
    private fun modeNames(port: Int): List<String> = when (port) {
        PORT_A, PORT_B, PORT_EXTERNAL -> listOf("POWER", "SPEED", "POS")
        PORT_VISION -> listOf("COLOR", "PROX", "COUNT", "REFLT", "AMBI", "COL O", "RGB I", "IR Tx", "SPEC 1")
        PORT_TILT -> listOf("ANGLE", "TILT", "ORINT", "IMPCT")
        PORT_LED -> listOf("COL O", "RGB O")
        else -> emptyList()
    }

    private companion object {
        // Numéros du faux hub. La session, elle, lit les ports dans les messages Hub Attached I/O.
        const val PORT_A = 0x00
        const val PORT_B = 0x01
        const val PORT_VISION = 0x02
        const val PORT_EXTERNAL = 0x03
        const val PORT_AB = 0x10
        const val PORT_LED = 0x32
        const val PORT_TILT = 0x3A
        /** Vitesse simulée d'un moteur à 100 %, en degrés par seconde. */
        const val FULL_SPEED = 900.0
        const val TICK = 0.05
    }
}
