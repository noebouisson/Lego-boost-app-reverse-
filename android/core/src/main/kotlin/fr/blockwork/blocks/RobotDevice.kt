package fr.blockwork.blocks

import kotlin.math.abs

/** Valeurs des capteurs à un instant donné. */
data class SensorSnapshot(
    val color: DetectedColor? = null,
    /** Échelle brute du capteur (0 = contact, 10 = loin), null si rien en vue. */
    val distance: Double? = null,
    /** Angles d'inclinaison en degrés. */
    val tiltX: Double = 0.0,
    val tiltY: Double = 0.0,
    /** Compteur qui augmente à chaque secousse. */
    val shakeCount: Int = 0,
    val buttonPressed: Boolean = false,
    /** Rotation de chaque moteur en degrés. */
    val rotations: Map<MotorTarget, Double> = emptyMap(),
) {
    /**
     * Correspondance axes → directions.
     * NON VÉRIFIÉ sur le matériel : le sens des axes X et Y du hub reste à confirmer.
     */
    fun isTilted(direction: TiltDirection, threshold: Double = 20.0) = when (direction) {
        TiltDirection.any -> abs(tiltX) >= threshold || abs(tiltY) >= threshold
        TiltDirection.right -> tiltX >= threshold
        TiltDirection.left -> tiltX <= -threshold
        TiltDirection.forward -> tiltY >= threshold
        TiltDirection.backward -> tiltY <= -threshold
    }
}

/** Matériel piloté par les moteurs d'exécution. Les fonctions `run…` rendent la main à la fin réelle du mouvement. */
interface RobotDevice {
    suspend fun runMotor(target: MotorTarget, speed: Int, seconds: Double)
    suspend fun runMotorDegrees(target: MotorTarget, speed: Int, degrees: Int)
    suspend fun runTank(left: Int, right: Int, seconds: Double)
    suspend fun runTankDegrees(left: Int, right: Int, degrees: Int)
    /** Démarre sans limite de durée et rend la main aussitôt. */
    suspend fun startMotor(target: MotorTarget, speed: Int)
    suspend fun stopMotor(target: MotorTarget)
    suspend fun resetRotation(target: MotorTarget)
    suspend fun setLight(color: LightColor)
    /** Rend la main à la fin du son. */
    suspend fun playSound(sound: SoundId)
    /** Arrête moteurs et sons. Appelé à la fin ou à l'arrêt d'un programme. */
    suspend fun stopEverything()
    fun sensors(): SensorSnapshot
}
