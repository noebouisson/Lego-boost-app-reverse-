package fr.blockwork.blocks

import fr.blockwork.i18n.tr
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/** État d'exécution, pour la surbrillance et l'affichage. */
data class ExecutionState(
    val isRunning: Boolean = false,
    /** Blocs en cours (un conteneur reste actif pendant son contenu). */
    val activeBlocks: Set<String> = emptySet(),
    val variables: Map<String, Double> = emptyMap(),
    /** Message de l'erreur qui a arrêté le programme. */
    val errorMessage: String? = null,
    val failedBlock: String? = null,
)

class EngineException(message: String) : Exception(message)

private fun misplaced(opcode: Opcode) = EngineException(tr("Le bloc « ${BlockCatalog.spec(opcode).name} » n'est pas à sa place.", "The “${BlockCatalog.spec(opcode).name}” block is in the wrong place."))
private fun missing(opcode: Opcode, key: String) =
    EngineException(tr("Le bloc « ${BlockCatalog.spec(opcode).name} » n'a pas de valeur pour « $key ».", "The “${BlockCatalog.spec(opcode).name}” block has no value for “$key”."))

/**
 * Exécute un projet : un script par coroutine, tous en parallèle.
 *
 * Toute l'exécution est confinée : les scripts s'entrelacent aux points d'attente (moteur, pause,
 * capteur) et partagent les variables sans verrou.
 */
@OptIn(ExperimentalCoroutinesApi::class, DelicateCoroutinesApi::class)
class Interpreter(private val device: RobotDevice) {
    /** Erreur rattachée au bloc qui l'a provoquée. */
    private class BlockFailure(val blockId: String, message: String) : Exception(message)
    /** Levée par le bloc « tout arrêter ». */
    private class StopSignal : Exception()

    private val confined = Dispatchers.Default.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + confined)
    private val control = Mutex()
    private val mutableState = MutableStateFlow(ExecutionState())
    private var job: Job? = null
    private var variables = mutableMapOf<String, Double>()
    private val activeCounts = mutableMapOf<String, Int>()

    val state: StateFlow<ExecutionState> = mutableState.asStateFlow()

    // MARK: Pilotage

    /** Lance le projet, après avoir arrêté une exécution en cours. */
    suspend fun start(project: Project) = control.withLock {
        job?.cancelAndJoin()
        withContext(confined) {
            variables = project.variables.associateWithTo(mutableMapOf()) { 0.0 }
            activeCounts.clear()
            mutableState.value = ExecutionState(isRunning = true, variables = variables.toMap())
            // ATOMIC : même annulé aussitôt, le programme passe par son nettoyage final.
            job = scope.launch(start = CoroutineStart.ATOMIC) { execute(project) }
        }
    }

    /** Annule tous les scripts, arrête le matériel et attend la fin effective. */
    suspend fun stop() = control.withLock { job?.cancelAndJoin() ?: Unit }

    /** Attend la fin naturelle du programme (ou son arrêt). */
    suspend fun waitUntilFinished() { job?.join() }

    // MARK: Exécution

    private suspend fun execute(project: Project) {
        var failure: Pair<String?, String>? = null
        try {
            coroutineScope {
                for (script in project.scripts.filter { it.isRunnable }) launch {
                    try {
                        runScript(script)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: StopSignal) {
                        this@coroutineScope.cancel()
                    } catch (error: Exception) {
                        if (failure == null) failure = (error as? BlockFailure)?.blockId to (error.message ?: error.toString())
                        this@coroutineScope.cancel()
                    }
                }
            }
        } catch (_: CancellationException) {
            // Arrêt demandé, par l'utilisateur ou par un script.
        } finally {
            withContext(NonCancellable) { device.stopEverything() }
            activeCounts.clear()
            mutableState.value = ExecutionState(variables = variables.toMap(), errorMessage = failure?.second, failedBlock = failure?.first)
        }
    }

    private suspend fun runScript(script: Script) {
        val trigger = script.blocks.first()
        val body = script.blocks.drop(1)
        if (trigger.opcode == Opcode.whenStarted) active(trigger.id) { runSequence(body) } else watch(trigger, body)
    }

    private suspend fun runSequence(blocks: List<Block>) {
        for (block in blocks) {
            coroutineContext.ensureActive()
            active(block.id) {
                try {
                    perform(block)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: StopSignal) {
                    throw error
                } catch (error: BlockFailure) {
                    throw error
                } catch (error: Exception) {
                    throw BlockFailure(block.id, error.message ?: error.toString())
                }
            }
        }
    }

    private suspend fun perform(block: Block) {
        when (block.opcode) {
            Opcode.motorRunForSeconds -> {
                val seconds = number(block, "seconds")
                val speed = integer(block, "speed")
                if (seconds > 0) device.runMotor(motor(block), speed, seconds)
            }
            Opcode.motorRunForDegrees -> {
                val degrees = integer(block, "degrees")
                val speed = integer(block, "speed")
                if (degrees != 0 && speed != 0) device.runMotorDegrees(motor(block), speed, degrees)
            }
            Opcode.motorStart -> device.startMotor(motor(block), integer(block, "speed"))
            Opcode.motorStop -> device.stopMotor(motor(block))
            Opcode.tankRunForSeconds -> {
                val seconds = number(block, "seconds")
                val left = integer(block, "left")
                val right = integer(block, "right")
                if (seconds > 0) device.runTank(left, right, seconds)
            }
            Opcode.tankRunForDegrees -> {
                val degrees = integer(block, "degrees")
                val left = integer(block, "left")
                val right = integer(block, "right")
                if (degrees != 0 && (left != 0 || right != 0)) device.runTankDegrees(left, right, degrees)
            }
            Opcode.resetRotation -> device.resetRotation(motor(block))
            Opcode.setLight -> device.setLight(named<LightColor>(block.option("color")) ?: throw missing(block.opcode, "color"))
            Opcode.playSound -> device.playSound(named<SoundId>(block.option("sound")) ?: throw missing(block.opcode, "sound"))

            Opcode.wait -> pause(number(block, "seconds"))
            Opcode.repeatTimes -> repeat(integer(block, "times").coerceAtLeast(0)) {
                runSequence(block.branches.firstOrNull().orEmpty())
                yield()
            }
            Opcode.forever -> while (true) {
                runSequence(block.branches.firstOrNull().orEmpty())
                delay(FOREVER_PAUSE)
            }
            Opcode.ifElse -> runSequence(block.branches.getOrNull(if (truth(block, "condition")) 0 else 1).orEmpty())
            Opcode.waitUntil -> while (!truth(block, "condition")) delay(POLL_INTERVAL)
            Opcode.stopProgram -> throw StopSignal()

            Opcode.setVariable -> setVariable(block, number(block, "value"))
            Opcode.changeVariable -> setVariable(block, number(block, "value") + (variables[block.variableName("name")] ?: 0.0))
            else -> throw misplaced(block.opcode)
        }
    }

    private fun setVariable(block: Block, value: Double) {
        val name = block.variableName("name") ?: throw missing(block.opcode, "name")
        variables[name] = if (value.isFinite()) value else 0.0
        mutableState.value = mutableState.value.copy(variables = variables.toMap())
    }

    private suspend fun pause(seconds: Double) {
        if (seconds > 0 && seconds.isFinite()) delay((seconds.coerceAtMost(86_400.0) * 1000).toLong()) else yield()
    }

    /** Marque un bloc actif pendant `body`. Un même bloc peut l'être plusieurs fois. */
    private suspend fun active(id: String, body: suspend () -> Unit) {
        activeCounts[id] = (activeCounts[id] ?: 0) + 1
        publishActive()
        try {
            body()
        } finally {
            val remaining = (activeCounts[id] ?: 1) - 1
            if (remaining > 0) activeCounts[id] = remaining else activeCounts.remove(id)
            publishActive()
        }
    }

    private fun publishActive() {
        mutableState.value = mutableState.value.copy(activeBlocks = activeCounts.keys.toSet())
    }

    // MARK: Déclencheurs

    /**
     * Surveille un déclencheur jusqu'à l'arrêt du programme : la séquence démarre à chaque front
     * montant. Pendant qu'elle s'exécute, le déclencheur est ignoré ; la condition doit ensuite
     * retomber avant de pouvoir repartir.
     */
    private suspend fun watch(trigger: Block, body: List<Block>) {
        var shakes = device.sensors().shakeCount
        var wasTrue = false
        while (true) {
            val sensors = device.sensors()
            val isTrue = when (trigger.opcode) {
                Opcode.whenColor ->
                    sensors.color == (named<DetectedColor>(trigger.option("color")) ?: throw missing(trigger.opcode, "color"))
                Opcode.whenDistanceBelow -> number(trigger, "distance").let { limit -> sensors.distance?.let { it < limit } ?: false }
                Opcode.whenTilted -> sensors.isTilted(direction(trigger))
                Opcode.whenShaken -> (sensors.shakeCount != shakes).also { shakes = sensors.shakeCount }
                Opcode.whenButton -> sensors.buttonPressed
                else -> throw misplaced(trigger.opcode)
            }
            if (isTrue && !wasTrue) {
                active(trigger.id) { runSequence(body) }
                // Les secousses survenues pendant la séquence ne comptent pas.
                shakes = device.sensors().shakeCount
            }
            wasTrue = isTrue
            delay(POLL_INTERVAL)
        }
    }

    // MARK: Évaluation

    private fun motor(block: Block) = named<MotorTarget>(block.option("port")) ?: throw missing(block.opcode, "port")
    private fun direction(block: Block) = named<TiltDirection>(block.option("direction")) ?: TiltDirection.any

    private fun number(block: Block, key: String) = number(block.inputs[key] ?: throw missing(block.opcode, key))

    /** Valeur entière, bornée pour rester convertible. */
    private fun integer(block: Block, key: String): Int {
        val value = number(block, key)
        return if (value.isFinite()) value.coerceIn(-1e9, 1e9).let { if (it < 0) -(-it).roundToInt() else it.roundToInt() } else 0
    }

    private fun number(value: Value): Double = when (value) {
        is Value.Num -> if (value.value.isFinite()) value.value else 0.0
        is Value.Bool -> if (value.value) 1.0 else 0.0
        is Value.Variable -> variables[value.name] ?: 0.0
        is Value.Option -> 0.0
        is Value.Reporter -> evaluate(value.block)
    }

    /** Un emplacement vide vaut faux. */
    private fun truth(block: Block, key: String) = block.inputs[key]?.let { number(it) != 0.0 } ?: false

    /** Évalue un bloc capteur ou opérateur. Les conditions valent 1 (vrai) ou 0 (faux). */
    private fun evaluate(block: Block): Double {
        fun of(condition: Boolean) = if (condition) 1.0 else 0.0
        val sensors = device.sensors()
        return when (block.opcode) {
            Opcode.colorIs -> of(sensors.color != null && sensors.color.name == block.option("color"))
            Opcode.distance -> sensors.distance ?: DISTANCE_WHEN_NOTHING
            Opcode.tiltAngle -> if (block.option("axis") == TiltAxis.y.name) sensors.tiltY else sensors.tiltX
            Opcode.isTilted -> of(sensors.isTilted(direction(block)))
            Opcode.isButtonPressed -> of(sensors.buttonPressed)
            Opcode.motorRotation -> sensors.rotations[motor(block)] ?: 0.0
            Opcode.variableValue -> variables[block.variableName("name") ?: throw missing(block.opcode, "name")] ?: 0.0
            Opcode.math -> {
                val a = number(block, "a")
                val b = number(block, "b")
                val result = when (block.option("op")) {
                    "+" -> a + b
                    "-" -> a - b
                    "*" -> a * b
                    "/" -> if (b == 0.0) 0.0 else a / b
                    "mod" -> if (b == 0.0) 0.0 else a - b * floor(a / b)
                    else -> throw missing(block.opcode, "op")
                }
                if (result.isFinite()) result else 0.0
            }
            Opcode.random -> {
                val from = number(block, "from")
                val to = number(block, "to")
                val low = minOf(from, to)
                val high = maxOf(from, to)
                when {
                    low == floor(low) && high == floor(high) && abs(low) < 1e9 && abs(high) < 1e9 ->
                        Random.nextLong(low.toLong(), high.toLong() + 1).toDouble()
                    else -> low + Random.nextDouble() * (high - low)
                }
            }
            Opcode.compare -> {
                val a = number(block, "a")
                val b = number(block, "b")
                when (block.option("op")) {
                    "<" -> of(a < b)
                    ">" -> of(a > b)
                    "=" -> of(abs(a - b) < 1e-9)
                    else -> throw missing(block.opcode, "op")
                }
            }
            Opcode.and -> of(truth(block, "a") && truth(block, "b"))
            Opcode.or -> of(truth(block, "a") || truth(block, "b"))
            Opcode.not -> of(!truth(block, "a"))
            else -> throw misplaced(block.opcode)
        }
    }

    private companion object {
        /** Période de lecture des capteurs, en millisecondes. */
        const val POLL_INTERVAL = 20L
        /** Pause entre deux tours d'une boucle infinie, pour ne pas monopoliser le processeur. */
        const val FOREVER_PAUSE = 5L
        /** Valeur du bloc « distance » quand rien n'est en vue. */
        const val DISTANCE_WHEN_NOTHING = 10.0
    }
}
