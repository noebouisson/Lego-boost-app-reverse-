package fr.blockwork

import fr.blockwork.i18n.AppLanguage
import fr.blockwork.app.SoundPlaying
import fr.blockwork.blocks.*
import fr.blockwork.hub.HubSession
import fr.blockwork.hub.HubState
import java.util.Collections
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

fun test(body: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Default) { withTimeout(60_000, body) }

suspend fun eventually(condition: () -> Boolean) {
    withTimeoutOrNull(5000) { while (!condition()) delay(5) } ?: fail("condition non atteinte")
}

suspend fun HubSession.waitFor(condition: (HubState) -> Boolean): HubState =
    withTimeoutOrNull(5000) { state.first(condition) } ?: fail("condition non atteinte : ${state.value}")

/** Accumule un journal. */
class Collector<T>(flow: SharedFlow<T>) {
    val lines: MutableList<T> = Collections.synchronizedList(mutableListOf())
    init { CoroutineScope(Dispatchers.Default).launch { flow.collect { lines += it } } }
    suspend fun expect(line: T) = eventually { line in lines }
}

object SilentSounds : SoundPlaying {
    override suspend fun play(sound: SoundId) {}
    override fun stopAll() {}
}

/** Faux matériel : note chaque appel et simule la durée des mouvements. */
class FakeRobot(
    /** Durée réelle d'un mouvement, en secondes par seconde demandée. */
    private val timeScale: Double = 0.0,
    /** Durée réelle, en millisecondes, d'un mouvement en degrés ou d'un son. */
    private val fixed: Long = 10,
    private val reportsEnd: Boolean = false,
) : RobotDevice {
    val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())
    @Volatile private var snapshot = SensorSnapshot()
    @Volatile var failing: MotorTarget? = null
    val stops get() = calls.count { it == "stopEverything" }
    /** Appels, sans l'arrêt final. */
    val actions get() = synchronized(calls) { calls.filter { it != "stopEverything" } }

    fun change(body: (SensorSnapshot) -> SensorSnapshot) = synchronized(this) { snapshot = body(snapshot) }
    private suspend fun move(call: String, duration: Long) {
        calls += call
        delay(duration)
    }
    private fun time(seconds: Double) = (seconds * timeScale * 1000).toLong().coerceIn(fixed, 60_000)

    override suspend fun runMotor(target: MotorTarget, speed: Int, seconds: Double) {
        if (target == failing) error("panne simulée")
        move("motor $target $speed ${seconds}s", time(seconds))
        if (reportsEnd) calls += "done $target"
    }
    override suspend fun runMotorDegrees(target: MotorTarget, speed: Int, degrees: Int) {
        move("motor $target $speed $degrees°", fixed)
        if (reportsEnd) calls += "done $target"
    }
    override suspend fun runTank(left: Int, right: Int, seconds: Double) = move("tank $left $right ${seconds}s", time(seconds))
    override suspend fun runTankDegrees(left: Int, right: Int, degrees: Int) = move("tank $left $right $degrees°", fixed)
    override suspend fun startMotor(target: MotorTarget, speed: Int) { calls += "start $target $speed" }
    override suspend fun stopMotor(target: MotorTarget) { calls += "stop $target" }
    override suspend fun resetRotation(target: MotorTarget) { calls += "reset $target" }
    override suspend fun setLight(color: LightColor) { calls += "light $color" }
    override suspend fun playSound(sound: SoundId) = move("sound $sound", fixed)
    override suspend fun stopEverything() { calls += "stopEverything" }
    override fun sensors() = snapshot
}

// MARK: Construction de blocs

val Int.v: Value get() = Value.Num(toDouble())
val Double.v: Value get() = Value.Num(this)
val String.o: Value get() = Value.Option(this)
val Block.r: Value get() = Value.Reporter(this)

fun block(opcode: Opcode, vararg inputs: Pair<String, Value>, branches: List<List<Block>>? = null): Block {
    val base = BlockCatalog.makeBlock(opcode)
    return base.copy(inputs = base.inputs + inputs, branches = branches ?: base.branches)
}
fun script(vararg blocks: Block) = Script(blocks = blocks.toList())
fun project(vararg scripts: Script, variables: List<String> = emptyList()) =
    Project(name = "test", scripts = scripts.toList(), variables = variables)
fun light(color: LightColor) = block(Opcode.setLight, "color" to color.name.o)
fun pause(seconds: Double) = block(Opcode.wait, "seconds" to seconds.v)
fun runBlock(port: String, seconds: Double) = block(Opcode.motorRunForSeconds, "port" to port.o, "seconds" to seconds.v)
fun variable(name: String) = block(Opcode.variableValue, "name" to Value.Variable(name)).r
fun compare(a: Value, op: String, b: Value) = block(Opcode.compare, "a" to a, "op" to op.o, "b" to b).r
fun math(a: Value, op: String, b: Value) = block(Opcode.math, "a" to a, "op" to op.o, "b" to b).r
fun assertContains(text: String, part: String) = assertTrue(part in text, "« $part » absent de « $text »")

/** Exécute un test avec l'app en anglais. */
suspend fun <T> inEnglish(body: suspend () -> T): T {
    AppLanguage.current = AppLanguage.ENGLISH
    try { return body() } finally { AppLanguage.current = AppLanguage.FRENCH }
}
