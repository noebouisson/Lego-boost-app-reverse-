package fr.blockwork.hub

import fr.blockwork.i18n.tr

// Constantes du protocole public « LEGO Wireless Protocol 3.0 ».
// Source : https://lego.github.io/lego-ble-wireless-protocol-docs/
// Tout ce qui ne vient PAS de cette documentation est marqué « NON DOCUMENTÉ ».

/** Identifiants GATT et publicité (doc §2 et §3). */
object Lwp {
    const val SERVICE_UUID = "00001623-1212-efde-1623-785feabcd123"
    const val CHARACTERISTIC_UUID = "00001624-1212-efde-1623-785feabcd123"
    /** Identifiant fabricant présent dans les données de publicité (doc §2). */
    const val MANUFACTURER_ID = 0x0397
    /** Octet « System Type and Device Number » du hub visé : 010 00000 (doc §2.1). */
    const val MOVE_HUB_SYSTEM_TYPE = 0x40
}

/** Types de message (doc §3.3). */
object MessageType {
    const val HUB_PROPERTIES = 0x01
    const val HUB_ACTIONS = 0x02
    const val HUB_ALERTS = 0x03
    const val HUB_ATTACHED_IO = 0x04
    const val GENERIC_ERROR = 0x05
    const val PORT_INFORMATION_REQUEST = 0x21
    const val PORT_MODE_INFORMATION_REQUEST = 0x22
    const val PORT_INPUT_FORMAT_SETUP_SINGLE = 0x41
    const val PORT_INFORMATION = 0x43
    const val PORT_MODE_INFORMATION = 0x44
    const val PORT_VALUE_SINGLE = 0x45
    const val PORT_INPUT_FORMAT_SINGLE = 0x47
    const val PORT_OUTPUT_COMMAND = 0x81
    const val PORT_OUTPUT_COMMAND_FEEDBACK = 0x82
}

/** Propriétés du hub (doc §3.5.3). Seules celles utilisées par l'app sont nommées. */
object HubProperty {
    const val ADVERTISING_NAME = 0x01
    const val BUTTON = 0x02
    const val FIRMWARE_VERSION = 0x03
    const val BATTERY = 0x06
}

/** Opérations sur une propriété (doc §3.5.4). */
object PropertyOperation {
    const val ENABLE_UPDATES = 0x02
    const val DISABLE_UPDATES = 0x03
    const val REQUEST_UPDATE = 0x05
    const val UPDATE = 0x06
}

/** Actions du hub (doc §3.6.2). */
object HubAction {
    const val SWITCH_OFF = 0x01
    const val DISCONNECT = 0x02
    const val WILL_SWITCH_OFF = 0x30
    const val WILL_DISCONNECT = 0x31
}

/** Type d'appareil branché sur un port (doc §3.8.4, liste « non garantie à jour »). */
object IoType {
    const val VOLTAGE = 0x0014
    const val CURRENT = 0x0015
    const val RGB_LIGHT = 0x0017
    const val VISION_SENSOR = 0x0025
    const val EXTERNAL_MOTOR = 0x0026
    const val INTERNAL_MOTOR = 0x0027
    const val INTERNAL_TILT = 0x0028

    fun isMotor(type: Int) = type == EXTERNAL_MOTOR || type == INTERNAL_MOTOR

    fun describe(type: Int) = when (type) {
        VOLTAGE -> tr("tension", "voltage")
        CURRENT -> tr("courant", "current")
        RGB_LIGHT -> tr("LED RVB", "RGB LED")
        VISION_SENSOR -> tr("capteur couleur/distance", "color/distance sensor")
        EXTERNAL_MOTOR -> tr("moteur externe", "external motor")
        INTERNAL_MOTOR -> tr("moteur interne", "internal motor")
        INTERNAL_TILT -> tr("capteur d'inclinaison", "tilt sensor")
        else -> "type 0x%04X".format(type)
    }
}

/** Sous-commandes de Port Output Command (doc §3.27 à §3.29). */
object OutputSubCommand {
    const val START_SPEED = 0x07
    const val START_SPEED_DUAL = 0x08
    const val START_SPEED_FOR_TIME = 0x09
    const val START_SPEED_FOR_TIME_DUAL = 0x0A
    const val START_SPEED_FOR_DEGREES = 0x0B
    const val START_SPEED_FOR_DEGREES_DUAL = 0x0C
    const val WRITE_DIRECT_MODE_DATA = 0x51
}

/** État du moteur en fin de commande (doc §3.27.7). */
enum class MotorEndState(val code: Int) { FLOAT(0), HOLD(126), BRAKE(127) }

/** Valeurs spéciales de StartPower (doc §3.27.1). */
object MotorPower {
    const val FLOAT = 0
    const val BRAKE = 127
}

/** Champ de bits de Port Output Command Feedback (doc §3.32.1). */
object Feedback {
    const val IN_PROGRESS = 0x01
    const val COMPLETED = 0x02
    const val DISCARDED = 0x04
    const val IDLE = 0x08
}

/** Types d'information de Port Information Request (doc §3.15.2). */
object PortInformationType {
    const val PORT_VALUE = 0x00
    const val MODE_INFO = 0x01
}

/** Port Mode Information : nom du mode (doc §3.16.2). */
const val MODE_NAME = 0x00

/**
 * Modes d'entrée utilisés par l'app.
 *
 * La documentation ne liste pas les modes de chaque capteur : elle demande de les interroger
 * (Port Mode Information). Les numéros ci-dessous sont donc des valeurs par défaut, vérifiées à
 * la connexion grâce au nom du mode.
 */
object DefaultMode {
    /** Position en degrés, Int32. Documenté indirectement : PresetEncoder écrit en mode 2 (doc §6.1). */
    const val MOTOR_POSITION = 2
    /** NON DOCUMENTÉ (communauté) : 4 octets = couleur, distance, état LED, lumière réfléchie. */
    const val VISION_COMBINED = 8
    /** NON DOCUMENTÉ (communauté) : 2 octets signés = angles X et Y en degrés. */
    const val TILT_ANGLE = 0
    /** Mode 0 de la LED : couleur par numéro (doc §6.1, SetRgbColorNo). */
    const val LED_COLOR_INDEX = 0

    fun forType(type: Int): Int? = when {
        IoType.isMotor(type) -> MOTOR_POSITION
        type == IoType.VISION_SENSOR -> VISION_COMBINED
        type == IoType.INTERNAL_TILT -> TILT_ANGLE
        else -> null
    }

    fun expectedName(type: Int): String? = when {
        IoType.isMotor(type) -> "POS"
        type == IoType.VISION_SENSOR -> "SPEC 1"
        type == IoType.INTERNAL_TILT -> "ANGLE"
        else -> null
    }
}

/**
 * Couleurs de la LED du hub, numéros 0 à 10 (doc §3.27.20).
 * NON DOCUMENTÉ : la correspondance numéro → teinte vient de la communauté.
 */
enum class LedColor(val code: Int) {
    OFF(0), PINK(1), PURPLE(2), BLUE(3), LIGHT_BLUE(4), CYAN(5), GREEN(6), YELLOW(7), ORANGE(8), RED(9), WHITE(10)
}

/** Couleur vue par le capteur. NON DOCUMENTÉ : numéros issus de la communauté (0xFF = aucune). */
enum class SensorColor(val code: Int) {
    BLACK(0), BLUE(3), GREEN(5), YELLOW(7), RED(9), WHITE(10);

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code }
    }
}

// MARK: Octets

/** Message à partir de valeurs 0 à 255 (ou négatives, prises en complément à deux). */
fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

/** Octets en valeurs 0 à 255. */
fun ByteArray.unsigned(): List<Int> = map { it.toInt() and 0xFF }

fun ByteArray.hex(): String = joinToString(" ") { "%02X".format(it) }

internal fun List<Int>.u16(at: Int) = this[at] or (this[at + 1] shl 8)
internal fun List<Int>.i32(at: Int) = this[at] or (this[at + 1] shl 8) or (this[at + 2] shl 16) or (this[at + 3] shl 24)
internal fun List<Int>.s8(at: Int) = this[at].toByte().toInt()
