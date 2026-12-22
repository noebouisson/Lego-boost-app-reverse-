package fr.blockwork.app

import fr.blockwork.blocks.LightColor
import fr.blockwork.blocks.MotorTarget
import fr.blockwork.blocks.RobotDevice
import fr.blockwork.blocks.SensorSnapshot
import fr.blockwork.blocks.SoundId
import kotlin.math.abs

/** Ce que le robot vient de faire. `sensors` : capteurs au début de l'action. */
internal class RobotEvent(val kind: Kind, val sensors: SensorSnapshot, val start: Double, val end: Double) {
    sealed interface Kind {
        /** Mouvement terminé ; `seconds` est null pour un mouvement en degrés. */
        data class Drive(val left: Int, val right: Int, val seconds: Double?) : Kind
        data object Stopped : Kind
        data class Light(val color: LightColor) : Kind
        data class Sound(val sound: SoundId) : Kind
    }
}

data class MissionProgress(
    val completedSteps: Int = 0,
    val totalSteps: Int = 0,
    /** Une règle du niveau a été enfreinte : la tentative est perdue. */
    val brokeRule: Boolean = false,
) {
    val isComplete get() = !brokeRule && totalSteps > 0 && completedSteps == totalSteps
}

/** Compare au fil de l'eau les événements aux objectifs d'un niveau. */
internal class MissionTracker(private val level: AdventureLevel, private val shakesAtStart: Int, startedAt: Double) {
    private var previousEnd = startedAt
    private val completed = IntArray(level.goals.size)
    private var lastSpeed = 0
    private var brokeRule = false

    val progress get() = MissionProgress(completed.sum(), level.stepCount, brokeRule)

    fun consume(event: RobotEvent) {
        if (progress.isComplete) return
        if (level.rules.any { matches(event, it.action) && !holds(it.onlyWhen, event) }) brokeRule = true
        level.goals.forEachIndexed { index, goal ->
            when (goal) {
                is MissionGoal.Sequence ->
                    if (completed[index] < goal.steps.size && satisfies(event, goal.steps[completed[index]])) completed[index]++
                is MissionGoal.Accelerate -> {
                    val drive = event.kind as? RobotEvent.Kind.Drive
                    if (completed[index] < goal.times && drive != null && matches(event, MissionAction.Forward)) {
                        completed[index] = if (drive.left > lastSpeed) completed[index] + 1 else 1
                        lastSpeed = drive.left
                    }
                }
            }
        }
        previousEnd = maxOf(previousEnd, event.end)
    }

    private fun satisfies(event: RobotEvent, step: MissionStep): Boolean {
        if (!matches(event, step.action) || !holds(step.on, event)) return false
        if (step.pauseBefore > 0 && event.start - previousEnd < step.pauseBefore) return false
        val range = step.seconds ?: return true
        return (event.kind as? RobotEvent.Kind.Drive)?.seconds?.let { it in range } ?: false
    }

    private fun holds(conditions: List<MissionCondition>, event: RobotEvent) =
        conditions.all { it.holds(event.sensors, shakesAtStart) }

    private fun matches(event: RobotEvent, action: MissionAction): Boolean = when (val kind = event.kind) {
        is RobotEvent.Kind.Drive -> {
            val isStraight = abs(kind.left - kind.right) <= STRAIGHT_TOLERANCE
            when (action) {
                MissionAction.Forward -> kind.left > 0 && kind.right > 0 && isStraight
                MissionAction.Backward -> kind.left < 0 && kind.right < 0 && isStraight
                MissionAction.Turn -> !isStraight
                else -> false
            }
        }
        RobotEvent.Kind.Stopped -> action == MissionAction.Stopped
        is RobotEvent.Kind.Light -> action == MissionAction.Light(kind.color)
        is RobotEvent.Kind.Sound -> action == MissionAction.Sound(kind.sound)
    }

    private companion object {
        /** Écart de vitesse en dessous duquel le robot est considéré rouler droit. */
        const val STRAIGHT_TOLERANCE = 9
    }
}

/**
 * Enveloppe un robot (réel ou simulé) et observe les commandes pour juger une mission.
 * Sans mission en cours, elle transmet tout sans rien observer.
 */
class MissionDevice(private val base: RobotDevice) : RobotDevice {
    /** Mouvement sans durée, ouvert par « démarrer moteur » et fermé par la commande suivante. */
    private class OpenDrive(val left: Int, val right: Int, val start: Double, val sensors: SensorSnapshot)

    private var tracker: MissionTracker? = null
    private var openDrive: OpenDrive? = null

    // MARK: Mission

    /** Commence à observer. À appeler juste avant de lancer le programme. */
    @Synchronized
    fun begin(level: AdventureLevel) {
        tracker = MissionTracker(level, base.sensors().shakeCount, now())
        openDrive = null
    }

    /** Arrête d'observer : les commandes suivantes ne comptent plus. */
    @Synchronized
    fun end() {
        tracker = null
        openDrive = null
    }

    val progress: MissionProgress @Synchronized get() = tracker?.progress ?: MissionProgress()

    // MARK: RobotDevice

    override suspend fun runMotor(target: MotorTarget, speed: Int, seconds: Double) =
        timed(target, speed, speed, seconds) { base.runMotor(target, speed, seconds) }

    override suspend fun runMotorDegrees(target: MotorTarget, speed: Int, degrees: Int) {
        val signed = if (degrees < 0) -speed else speed
        timed(target, signed, signed, null) { base.runMotorDegrees(target, speed, degrees) }
    }

    override suspend fun runTank(left: Int, right: Int, seconds: Double) =
        timed(MotorTarget.AB, left, right, seconds) { base.runTank(left, right, seconds) }

    override suspend fun runTankDegrees(left: Int, right: Int, degrees: Int) {
        val sign = if (degrees < 0) -1 else 1
        timed(MotorTarget.AB, left * sign, right * sign, null) { base.runTankDegrees(left, right, degrees) }
    }

    override suspend fun startMotor(target: MotorTarget, speed: Int) {
        val sensors = observedSensors()
        base.startMotor(target, speed)
        if (sensors != null) changeSpeed(target, speed, sensors)
    }

    override suspend fun stopMotor(target: MotorTarget) {
        val sensors = observedSensors()
        base.stopMotor(target)
        if (sensors != null) changeSpeed(target, 0, sensors)
    }

    override suspend fun resetRotation(target: MotorTarget) = base.resetRotation(target)
    override suspend fun setLight(color: LightColor) = instant(RobotEvent.Kind.Light(color)) { base.setLight(color) }
    override suspend fun playSound(sound: SoundId) = instant(RobotEvent.Kind.Sound(sound)) { base.playSound(sound) }

    override suspend fun stopEverything() {
        val sensors = observedSensors()
        base.stopEverything()
        if (sensors == null) return
        synchronized(this) {
            if (openDrive == null) return
            val now = now()
            closeOpenDrive(now)
            tracker?.consume(RobotEvent(RobotEvent.Kind.Stopped, sensors, now, now))
        }
    }

    override fun sensors() = base.sensors()

    // MARK: Observation

    /** Capteurs si une mission est en cours, null sinon. */
    private fun observedSensors() = if (synchronized(this) { tracker != null }) base.sensors() else null

    private suspend fun instant(kind: RobotEvent.Kind, action: suspend () -> Unit) {
        val sensors = observedSensors()
        val start = now()
        action()
        if (sensors != null) synchronized(this) { tracker?.consume(RobotEvent(kind, sensors, start, now())) }
    }

    /** Mouvement qui rend la main à sa fin. Il ne compte que s'il va au bout. */
    private suspend fun timed(target: MotorTarget, left: Int, right: Int, seconds: Double?, action: suspend () -> Unit) {
        val sensors = if (target == MotorTarget.EXT) null else observedSensors()
        if (sensors == null) return action()
        val start = now()
        // L'autre moteur garde la vitesse donnée par « démarrer moteur ».
        val others = synchronized(this) { openDrive.also { closeOpenDrive(start) } }
        val restLeft = if (target == MotorTarget.B) others?.left ?: 0 else 0
        val restRight = if (target == MotorTarget.A) others?.right ?: 0 else 0
        action()
        synchronized(this) {
            val end = now()
            val kind = RobotEvent.Kind.Drive(if (target == MotorTarget.B) restLeft else left,
                if (target == MotorTarget.A) restRight else right, seconds)
            tracker?.consume(RobotEvent(kind, sensors, start, end))
            if (restLeft != 0 || restRight != 0) openDrive = OpenDrive(restLeft, restRight, end, sensors)
        }
    }

    @Synchronized
    private fun changeSpeed(target: MotorTarget, speed: Int, sensors: SensorSnapshot) {
        if (target == MotorTarget.EXT) return
        val now = now()
        val current = openDrive
        val left = if (target == MotorTarget.B) current?.left ?: 0 else speed
        val right = if (target == MotorTarget.A) current?.right ?: 0 else speed
        // Redonner la même vitesse ne coupe pas le mouvement en deux.
        if (current != null && current.left == left && current.right == right) return
        closeOpenDrive(now)
        if (left != 0 || right != 0) openDrive = OpenDrive(left, right, now, sensors)
        else tracker?.consume(RobotEvent(RobotEvent.Kind.Stopped, sensors, now, now))
    }

    /** À appeler verrou pris. */
    private fun closeOpenDrive(now: Double) {
        val drive = openDrive ?: return
        openDrive = null
        if (now - drive.start < SHORTEST_OPEN_DRIVE) return
        tracker?.consume(RobotEvent(RobotEvent.Kind.Drive(drive.left, drive.right, now - drive.start), drive.sensors, drive.start, now))
    }

    private fun now() = System.nanoTime() / 1e9

    private companion object {
        /** Un mouvement plus court est un passage entre deux commandes (A puis B), pas une action. */
        const val SHORTEST_OPEN_DRIVE = 0.15
    }
}
