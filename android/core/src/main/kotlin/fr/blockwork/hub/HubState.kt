package fr.blockwork.hub

import fr.blockwork.i18n.tr
import kotlinx.coroutines.flow.Flow

/** État du lien avec le hub. */
sealed interface TransportState {
    data object Idle : TransportState
    data class Unavailable(val reason: String) : TransportState
    data object Scanning : TransportState
    data object Connecting : TransportState
    data class Connected(val name: String) : TransportState
    data object Reconnecting : TransportState
}

/** Événements d'un transport, dans l'ordre où ils se produisent. */
sealed interface TransportEvent {
    data class State(val state: TransportState) : TransportEvent
    class Data(val bytes: ByteArray) : TransportEvent
}

/** Canal d'octets vers un hub : Bluetooth réel ou simulation. */
interface HubTransport {
    /** Flux unique, à consommer par un seul lecteur (HubSession). */
    val events: Flow<TransportEvent>
    /** Recherche un hub et s'y connecte. Se reconnecte seul après une coupure. */
    fun start()
    /** Coupe la connexion et arrête toute recherche. */
    fun stop()
    /** Envoie un message complet. Ignoré si le hub n'est pas connecté. */
    fun send(data: ByteArray)
    /** Libère les ressources ; le transport n'est plus utilisable ensuite. */
    fun close()
}

/** Rôle d'un port. Les numéros sont lus dans les messages Hub Attached I/O, jamais codés en dur. */
enum class LogicalPort {
    MOTOR_A, MOTOR_B, MOTOR_AB, MOTOR_EXTERNAL, LED, VISION, TILT;

    val label get() = when (this) {
        MOTOR_A -> tr("moteur A", "motor A")
        MOTOR_B -> tr("moteur B", "motor B")
        MOTOR_AB -> tr("moteurs A+B", "motors A+B")
        MOTOR_EXTERNAL -> tr("moteur externe", "external motor")
        LED -> tr("lumière", "light")
        VISION -> tr("capteur couleur/distance", "color/distance sensor")
        TILT -> tr("inclinaison", "tilt")
    }
}

/** Appareil annoncé par le hub. `members` : ports réels d'un port virtuel. */
data class AttachedDevice(val port: Int, val ioType: Int, val members: Set<Int>? = null)

/** Photographie de l'état du hub, publiée à chaque changement. */
data class HubState(
    val connection: TransportState = TransportState.Idle,
    val batteryPercent: Int? = null,
    val buttonPressed: Boolean = false,
    val devices: Map<Int, AttachedDevice> = emptyMap(),
    val color: SensorColor? = null,
    /** Distance brute, 0 (contact) à 10 (loin), null si rien en vue. NON DOCUMENTÉ : unité non précisée. */
    val distance: Int? = null,
    /** Angles d'inclinaison en degrés. */
    val tiltX: Int = 0,
    val tiltY: Int = 0,
    /** Augmente de 1 à chaque secousse détectée. */
    val shakeCount: Int = 0,
    /** Position de chaque moteur en degrés, par numéro de port. */
    val motorPositions: Map<Int, Int> = emptyMap(),
) {
    val isConnected get() = connection is TransportState.Connected

    /** Numéro de port réel d'un rôle, null si l'appareil est absent. */
    fun portId(port: LogicalPort): Int? {
        val internal = devices.values.filter { it.ioType == IoType.INTERNAL_MOTOR && it.members == null }.map { it.port }.sorted()
        return when (port) {
            LogicalPort.MOTOR_A -> internal.firstOrNull()
            LogicalPort.MOTOR_B -> internal.getOrNull(1)
            LogicalPort.MOTOR_AB ->
                if (internal.size < 2) null
                else devices.values.firstOrNull { it.members == internal.take(2).toSet() }?.port
            LogicalPort.MOTOR_EXTERNAL -> first(IoType.EXTERNAL_MOTOR)
            LogicalPort.LED -> first(IoType.RGB_LIGHT)
            LogicalPort.VISION -> first(IoType.VISION_SENSOR)
            LogicalPort.TILT -> first(IoType.INTERNAL_TILT)
        }
    }

    /** Position d'un moteur en degrés. Pour A+B, moyenne des deux moteurs. */
    fun motorPosition(port: LogicalPort): Int? {
        if (port == LogicalPort.MOTOR_AB) {
            val a = motorPosition(LogicalPort.MOTOR_A) ?: return null
            val b = motorPosition(LogicalPort.MOTOR_B) ?: return null
            return (a + b) / 2
        }
        return portId(port)?.let { motorPositions[it] }
    }

    private fun first(type: Int) = devices.values.filter { it.ioType == type && it.members == null }.minOfOrNull { it.port }
}

/** Issue d'une commande moteur attendue jusqu'à son terme. */
enum class CommandOutcome {
    /** Le hub a signalé la fin de la commande. */
    COMPLETED,
    /** La commande a été remplacée ou interrompue avant sa fin. */
    DISCARDED,
    /** Aucun retour du hub dans le délai prévu. */
    TIMED_OUT,
}

sealed class HubException(message: String) : Exception(message) {
    class NotConnected : HubException(tr("Le hub n'est pas connecté.", "The hub is not connected."))
    class DeviceMissing(val port: LogicalPort) : HubException(tr("Aucun appareil pour « ${port.label} » sur le hub.", "No device for “${port.label}” on the hub."))
}

/** Ligne du journal de la couche Bluetooth. */
data class HubLogEntry(val kind: Kind, val text: String) {
    enum class Kind { SENT, RECEIVED, INFO, WARNING }
}
