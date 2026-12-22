package fr.blockwork.app

import fr.blockwork.blocks.DetectedColor
import fr.blockwork.blocks.LightColor
import fr.blockwork.blocks.MotorTarget
import fr.blockwork.blocks.RobotDevice
import fr.blockwork.blocks.SensorSnapshot
import fr.blockwork.blocks.SoundId
import fr.blockwork.hub.HubSession
import fr.blockwork.hub.HubState
import fr.blockwork.hub.LedColor
import fr.blockwork.hub.LogicalPort
import fr.blockwork.hub.SensorColor

/** Lecteur de sons fourni par l'app. */
interface SoundPlaying {
    /** Joue un son et rend la main à la fin, ou dès l'annulation. */
    suspend fun play(sound: SoundId)
    fun stopAll()
}

/** Pont entre les moteurs d'exécution et la couche Bluetooth. */
class HubDeviceAdapter(private val session: HubSession, private val sounds: SoundPlaying) : RobotDevice {
    override suspend fun runMotor(target: MotorTarget, speed: Int, seconds: Double) {
        session.runForTime(port(target), speed, milliseconds(seconds))
    }
    override suspend fun runMotorDegrees(target: MotorTarget, speed: Int, degrees: Int) {
        session.runForDegrees(port(target), speed, degrees)
    }
    override suspend fun runTank(left: Int, right: Int, seconds: Double) {
        session.tankForTime(left, right, milliseconds(seconds))
    }
    override suspend fun runTankDegrees(left: Int, right: Int, degrees: Int) {
        session.tankForDegrees(left, right, degrees)
    }
    override suspend fun startMotor(target: MotorTarget, speed: Int) = session.start(port(target), speed)
    override suspend fun stopMotor(target: MotorTarget) = session.stop(port(target))
    override suspend fun resetRotation(target: MotorTarget) = session.resetRotation(port(target))
    override suspend fun setLight(color: LightColor) = session.setLed(led(color))
    override suspend fun playSound(sound: SoundId) = sounds.play(sound)

    override suspend fun stopEverything() {
        sounds.stopAll()
        session.stopAllMotors()
    }

    override fun sensors() = snapshot(session.state.value)

    companion object {
        fun snapshot(state: HubState) = SensorSnapshot(
            color = state.color?.let(::detected),
            distance = state.distance?.toDouble(),
            tiltX = state.tiltX.toDouble(),
            tiltY = state.tiltY.toDouble(),
            shakeCount = state.shakeCount,
            buttonPressed = state.buttonPressed,
            rotations = MotorTarget.entries.mapNotNull { target ->
                state.motorPosition(port(target))?.let { target to it.toDouble() }
            }.toMap())

        private fun port(target: MotorTarget) = when (target) {
            MotorTarget.A -> LogicalPort.MOTOR_A
            MotorTarget.B -> LogicalPort.MOTOR_B
            MotorTarget.AB -> LogicalPort.MOTOR_AB
            MotorTarget.EXT -> LogicalPort.MOTOR_EXTERNAL
        }

        private fun led(color: LightColor) = when (color) {
            LightColor.off -> LedColor.OFF
            LightColor.pink -> LedColor.PINK
            LightColor.purple -> LedColor.PURPLE
            LightColor.blue -> LedColor.BLUE
            LightColor.lightBlue -> LedColor.LIGHT_BLUE
            LightColor.cyan -> LedColor.CYAN
            LightColor.green -> LedColor.GREEN
            LightColor.yellow -> LedColor.YELLOW
            LightColor.orange -> LedColor.ORANGE
            LightColor.red -> LedColor.RED
            LightColor.white -> LedColor.WHITE
        }

        private fun detected(color: SensorColor) = when (color) {
            SensorColor.BLACK -> DetectedColor.black
            SensorColor.BLUE -> DetectedColor.blue
            SensorColor.GREEN -> DetectedColor.green
            SensorColor.YELLOW -> DetectedColor.yellow
            SensorColor.RED -> DetectedColor.red
            SensorColor.WHITE -> DetectedColor.white
        }

        private fun milliseconds(seconds: Double) =
            if (seconds.isFinite()) (seconds.coerceIn(0.0, 86_400.0) * 1000).toInt() else 0
    }
}
