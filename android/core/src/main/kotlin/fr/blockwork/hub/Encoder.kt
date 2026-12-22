package fr.blockwork.hub

/** Encodage des messages descendants (app → hub). */
object Encoder {
    /** Démarrage immédiat (0001) et retour d'état demandé (0001) (doc §3.26.2). */
    private const val IMMEDIATE_WITH_FEEDBACK = 0x11
    private const val MAX_POWER = 100

    /** Ajoute l'en-tête commun : longueur, identifiant de hub (toujours 0), type (doc §3.1). */
    fun frame(type: Int, body: List<Int>): ByteArray {
        val short = body.size + 3
        // Au-delà de 127, la longueur tient sur 2 octets (doc §3.2).
        val length = if (short > 127) listOf(((short + 1) and 0x7F) or 0x80, (short + 1) shr 7) else listOf(short)
        return bytes(*(length + 0 + type + body).toIntArray())
    }

    fun hubProperty(property: Int, operation: Int) = frame(MessageType.HUB_PROPERTIES, listOf(property, operation))
    fun hubAction(action: Int) = frame(MessageType.HUB_ACTIONS, listOf(action))

    fun portInformationRequest(port: Int, type: Int) = frame(MessageType.PORT_INFORMATION_REQUEST, listOf(port, type))
    fun portModeNameRequest(port: Int, mode: Int) =
        frame(MessageType.PORT_MODE_INFORMATION_REQUEST, listOf(port, mode, MODE_NAME))

    /** Port Input Format Setup (Single) (doc §3.17). */
    fun portInputFormatSetup(port: Int, mode: Int, delta: Int, notify: Boolean) =
        frame(MessageType.PORT_INPUT_FORMAT_SETUP_SINGLE, listOf(port, mode) + le32(delta) + (if (notify) 1 else 0))

    private fun output(port: Int, subCommand: Int, payload: List<Int>) =
        frame(MessageType.PORT_OUTPUT_COMMAND, listOf(port, IMMEDIATE_WITH_FEEDBACK, subCommand) + payload)

    /** StartPower : 0 = roue libre, 127 = frein (doc §3.27.1 et §6.1). */
    fun startPower(port: Int, power: Int) = output(port, OutputSubCommand.WRITE_DIRECT_MODE_DATA, listOf(0, power))

    /** StartSpeed, sans limite de durée (doc §3.27.5). */
    fun startSpeed(port: Int, speed: Int) = output(port, OutputSubCommand.START_SPEED, listOf(speed, MAX_POWER, 0))

    /** StartSpeed sur port virtuel (doc §3.27.6). */
    fun startSpeedDual(port: Int, left: Int, right: Int) =
        output(port, OutputSubCommand.START_SPEED_DUAL, listOf(left, right, MAX_POWER, 0))

    /** StartSpeedForTime (doc §3.27.7). La durée est un Int16 : 32 767 ms au maximum. */
    fun startSpeedForTime(port: Int, milliseconds: Int, speed: Int, end: MotorEndState = MotorEndState.BRAKE) =
        output(port, OutputSubCommand.START_SPEED_FOR_TIME, le16(milliseconds) + listOf(speed, MAX_POWER, end.code, 0))

    /** StartSpeedForTime sur port virtuel (doc §3.27.8). */
    fun startSpeedForTimeDual(port: Int, milliseconds: Int, left: Int, right: Int, end: MotorEndState = MotorEndState.BRAKE) =
        output(port, OutputSubCommand.START_SPEED_FOR_TIME_DUAL, le16(milliseconds) + listOf(left, right, MAX_POWER, end.code, 0))

    /** StartSpeedForDegrees (doc §3.27.9). Le sens est donné par le signe de la vitesse. */
    fun startSpeedForDegrees(port: Int, degrees: Int, speed: Int, end: MotorEndState = MotorEndState.BRAKE) =
        output(port, OutputSubCommand.START_SPEED_FOR_DEGREES, le32(degrees) + listOf(speed, MAX_POWER, end.code, 0))

    /** StartSpeedForDegrees sur port virtuel (doc §3.27.10). */
    fun startSpeedForDegreesDual(port: Int, degrees: Int, left: Int, right: Int, end: MotorEndState = MotorEndState.BRAKE) =
        output(port, OutputSubCommand.START_SPEED_FOR_DEGREES_DUAL, le32(degrees) + listOf(left, right, MAX_POWER, end.code, 0))

    /** PresetEncoder : écrit la position du moteur, 0 = remise à zéro (doc §6.1). */
    fun presetEncoder(port: Int, position: Int) =
        output(port, OutputSubCommand.WRITE_DIRECT_MODE_DATA, listOf(DefaultMode.MOTOR_POSITION) + le32(position))

    /** SetRgbColorNo : couleur prédéfinie 0 à 10 (doc §6.1). */
    fun setLedColor(port: Int, color: Int) =
        output(port, OutputSubCommand.WRITE_DIRECT_MODE_DATA, listOf(DefaultMode.LED_COLOR_INDEX, color))

    internal fun le16(value: Int) = listOf(value and 0xFF, (value shr 8) and 0xFF)
    internal fun le32(value: Int) = List(4) { (value shr (8 * it)) and 0xFF }
}
