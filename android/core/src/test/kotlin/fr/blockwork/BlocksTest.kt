package fr.blockwork

import fr.blockwork.app.*
import fr.blockwork.blocks.*
import fr.blockwork.blocks.Opcode.*
import kotlin.test.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ModelTest {
    @Test fun catalogCoversEveryOpcode() {
        for (opcode in Opcode.entries) {
            val spec = BlockCatalog.spec(opcode)
            val shown = spec.layout.filterIsInstance<LayoutPiece.Input>().map { it.key }.toSet()
            assertEquals(shown, spec.inputs.map { it.key }.toSet(), "$opcode")
            assertEquals(spec.shape == BlockShape.CONTAINER, spec.branchLabels.isNotEmpty(), "$opcode")
            val block = BlockCatalog.makeBlock(opcode)
            assertEquals(shown, block.inputs.keys, "$opcode")
            assertEquals(spec.branchLabels.size, block.branches.size, "$opcode")
            for (input in spec.inputs) (input.kind as? InputKind.Choice)?.let { kind -> assertTrue(kind.options.any { it.id == kind.default }) }
        }
        val listed = BlockCategory.entries.flatMap(BlockCatalog::opcodes)
        assertEquals(Opcode.entries.size, listed.size)
        assertEquals(Opcode.entries.toSet(), listed.toSet())
    }

    @Test fun optionListsMatchEnums() {
        assertEquals(MotorTarget.entries.map { it.name }.toSet(), BlockCatalog.motorOptions.map { it.id }.toSet())
        assertEquals(DetectedColor.entries.map { it.name }.toSet(), BlockCatalog.detectedColorOptions.map { it.id }.toSet())
        assertEquals(LightColor.entries.map { it.name }.toSet(), BlockCatalog.lightColorOptions.map { it.id }.toSet())
        assertEquals(SoundId.entries.map { it.name }.toSet(), BlockCatalog.soundOptions.map { it.id }.toSet())
    }

    @Test fun projectRoundTripsThroughJson() {
        val condition = compare(variable("n"), ">", math(2.v, "*", block(distance).r))
        val original = Project(name = "Mon robot", variables = listOf("n"), scripts = listOf(
            script(block(whenColor, "color" to "green".o), block(repeatTimes, "times" to 4.v, branches = listOf(listOf(
                block(ifElse, "condition" to condition, branches = listOf(listOf(runBlock("AB", 1.5)), listOf(light(LightColor.off)))))))),
            Script(x = 40.0, y = 300.0, blocks = listOf(pause(2.0)))))
        val decoded = Json.decodeFromString<Project>(Json.encodeToString(original))
        assertEquals(original, decoded)
        assertEquals(listOf(true, false), decoded.scripts.map { it.isRunnable })
    }

    @Test fun jsonIsCompactAndTolerant() {
        val decoded = Json.decodeFromString<Block>("""{"id":"6F9619FF-8B86-D011-B42D-00C04FC964FF","opcode":"whenStarted"}""")
        assertEquals(whenStarted, decoded.opcode)
        assertTrue(decoded.inputs.isEmpty() && decoded.branches.isEmpty())
        assertEquals(listOf("""{"n":3.0}""", """{"o":"AB"}""", """{"v":"n"}""", """{"b":true}"""),
            listOf(3.v, "AB".o, Value.Variable("n"), Value.Bool(true)).map { Json.encodeToString(it) })
    }
}

class ProjectEditingTest {
    private val trigger = block(whenStarted)
    private val first = light(LightColor.red)
    private val inner = light(LightColor.blue)
    private val sensor = block(distance)
    private val comparison = block(compare, "a" to sensor.r, "op" to "<".o, "b" to 5.v)
    private val condition = block(ifElse, "condition" to comparison.r, branches = listOf(listOf(inner), emptyList()))
    private val last = pause(1.0)
    private val main = script(trigger, first, condition, last)
    private val green = light(LightColor.green)
    private val loose = script(green)
    private val project = project(main, loose)
    private fun inScript(script: Script, index: Int) = BlockLocation.InSequence(SequenceRef.OfScript(script.id), index)
    private fun inBranch(index: Int) = BlockLocation.InSequence(SequenceRef.OfBranch(condition.id, index), 0)
    private fun slot(block: Block, key: String) = BlockLocation.InSlot(SlotRef(block.id, key))

    @Test fun findsAndUpdatesNestedBlocks() {
        assertEquals(distance, project.findBlock(sensor.id)?.opcode)
        assertNull(project.findBlock("absent"))
        val pink = project.updateBlock(inner.id) { it.copy(inputs = it.inputs + ("color" to "pink".o)) }
        assertEquals("pink", pink.findBlock(inner.id)?.option("color"))
        val eight = project.updateBlock(comparison.id) { it.copy(inputs = it.inputs + ("b" to 8.v)) }
        assertEquals(8.v, eight.findBlock(comparison.id)?.inputs?.get("b"))
        assertEquals(project, project.updateBlock("absent") { green })
    }

    @Test fun detachTakesFollowingBlocks() {
        val (removed, rest) = project.detach(condition.id)
        assertEquals(listOf(condition, last), removed)
        assertEquals(listOf(trigger, first), rest.scripts[0].blocks)
        assertNull(rest.findBlock(inner.id))
        assertEquals(listOf(inner), project.detach(inner.id).removed)
        assertEquals(emptyList(), project.detach(inner.id).rest.blocksIn(SequenceRef.OfBranch(condition.id, 0)))
    }

    @Test fun detachReporterRestoresDefault() {
        val (removed, rest) = project.detach(sensor.id)
        assertEquals(listOf(sensor), removed)
        assertEquals(0.v, rest.findBlock(comparison.id)?.inputs?.get("a"))
        assertEquals(Value.Bool(false), rest.detach(comparison.id).rest.findBlock(condition.id)?.inputs?.get("condition"))
        assertEquals(listOf(main.id), project.detach(green.id).rest.scripts.map { it.id })
        assertEquals(emptyList(), project.detach("absent").removed)
    }

    @Test fun insertsIntoSequencesAndBranches() {
        val (moved, rest) = project.detach(green.id)
        val inserted = rest.insert(moved, inBranch(1))!!.project
        assertEquals(moved, inserted.blocksIn(SequenceRef.OfBranch(condition.id, 1)))
        val added = listOf(pause(2.0), pause(3.0))
        assertEquals(listOf(trigger) + added + first, inserted.insert(added, inScript(main, 1))!!.project.scripts[0].blocks.take(4))
        assertNull(project.insert(listOf(pause(1.0)), inScript(main, 99)))
        assertNull(project.insert(listOf(pause(1.0)), inScript(script(), 0)))
    }

    @Test fun triggerPlacementRules() {
        val button = block(whenButton)
        val wait = pause(1.0)
        // Pas avant un déclencheur existant, ni dans une branche, ni au milieu.
        assertFalse(project.canInsert(listOf(wait), inScript(main, 0)))
        assertFalse(project.canInsert(listOf(button), inScript(main, 0)))
        assertFalse(project.canInsert(listOf(button), inScript(loose, 1)))
        assertFalse(project.canInsert(listOf(button), inBranch(0)))
        assertFalse(project.canInsert(listOf(wait, button), inScript(loose, 0)))
        // En tête d'un script sans déclencheur : oui.
        assertTrue(project.canInsert(listOf(button, wait), inScript(loose, 0)))
        assertTrue(project.canInsert(listOf(wait), inScript(loose, 0)))
    }

    @Test fun slotRulesAndDisplacement() {
        val number = block(random)
        val boolean = block(isButtonPressed)
        assertFalse(project.canInsert(listOf(number), slot(condition, "condition")))
        assertFalse(project.canInsert(listOf(boolean), slot(comparison, "b")))
        assertFalse(project.canInsert(listOf(pause(1.0)), slot(comparison, "b")))
        assertFalse(project.canInsert(listOf(number), slot(comparison, "op")))
        assertFalse(project.canInsert(listOf(number), inScript(loose, 0)))
        assertEquals(random, project.insert(listOf(number), slot(comparison, "b"))!!.project.findBlock(number.id)?.opcode)
        val result = project.insert(listOf(boolean), slot(condition, "condition"))!!
        assertEquals(comparison, result.displaced)
        assertNull(result.project.findBlock(sensor.id))
    }

    @Test fun idsAndVariables() {
        assertEquals(7, main.blocks.allIds().size)
        assertEquals(listOf("score"), project.addVariable("  score ").addVariable("score").addVariable("   ").variables)
        val nested = block(setVariable, "name" to Value.Variable("a"), "value" to variable("b"))
        assertEquals(listOf("a", "b"), project.registerVariables(listOf(nested)).variables)
    }
}

class InterpreterTest {
    private suspend fun run(project: Project, device: FakeRobot = FakeRobot()): Pair<FakeRobot, ExecutionState> {
        val interpreter = Interpreter(device)
        interpreter.start(project)
        interpreter.waitUntilFinished()
        return device to interpreter.state.value
    }

    @Test fun sequenceWaitsForEachCommand() = test {
        val (device, state) = run(project(script(block(whenStarted), runBlock("A", 1.0),
            block(motorRunForDegrees, "port" to "B".o, "speed" to (-30).v, "degrees" to 90.v), light(LightColor.red),
            block(playSound, "sound" to "laser".o))), FakeRobot(reportsEnd = true))
        assertEquals(listOf("motor A 50 1.0s", "done A", "motor B -30 90°", "done B", "light red", "sound laser", "stopEverything"), device.calls)
        assertEquals(ExecutionState(), state)
    }

    @Test fun scriptsRunInParallel() = test {
        val start = System.nanoTime()
        val (device, _) = run(project(*listOf("A", "B", "EXT").map { script(block(whenStarted), runBlock(it, 2.0)) }.toTypedArray()), FakeRobot(0.1))
        // Trois mouvements de 0,2 s réelles : en parallèle, bien moins de 0,6 s.
        assertTrue((System.nanoTime() - start) / 1e9 in 0.19..0.5)
        assertEquals(setOf("motor A 50 2.0s", "motor B 50 2.0s", "motor EXT 50 2.0s"), device.actions.toSet())
    }

    @Test fun scriptWithoutTriggerDoesNotRun() = test {
        assertEquals(listOf("light green"),
            run(project(script(light(LightColor.blue)), script(block(whenStarted), light(LightColor.green)))).first.actions)
    }

    @Test fun repeatAndVariables() = test {
        val name = "name" to Value.Variable("n")
        val (device, state) = run(project(script(block(whenStarted), block(setVariable, name, "value" to 10.v),
            block(repeatTimes, "times" to 3.v, branches = listOf(listOf(block(changeVariable, name, "value" to 5.v),
                block(motorStart, "speed" to variable("n")))))), variables = listOf("n")))
        assertEquals(listOf("start A 15", "start A 20", "start A 25"), device.actions)
        assertEquals(25.0, state.variables["n"])
    }

    @Test fun ifElseWithMathAndLogic() = test {
        val seven = math(math(2.v, "*", 3.v), "+", 1.v)
        val condition = block(and, "a" to compare(seven, "=", 7.v), "b" to block(not, "a" to compare(seven, "<", 5.v)).r).r
        fun choice(value: Value, vararg colors: LightColor) = block(ifElse, "condition" to value, branches = colors.map { listOf(light(it)) })
        val (device, _) = run(project(script(block(whenStarted), choice(condition, LightColor.green, LightColor.red),
            choice(compare(math(7.v, "mod", 4.v), ">", 3.v), LightColor.yellow, LightColor.blue),
            block(ifElse, branches = listOf(listOf(light(LightColor.white)), emptyList())),
            block(motorStart, "speed" to math(10.v, "/", 0.v)))))
        assertEquals(listOf("light green", "light blue", "start A 0"), device.actions)
    }

    @Test fun randomStaysInRange() = test {
        val (device, _) = run(project(script(block(whenStarted), block(repeatTimes, "times" to 40.v, branches = listOf(listOf(
            block(motorStart, "speed" to block(random, "from" to 3.v, "to" to 6.v).r)))))))
        assertEquals(40, device.actions.size)
        assertTrue((3..6).map { "start A $it" }.containsAll(device.actions))
    }

    @Test fun sensorReporters() = test {
        val device = FakeRobot()
        device.change { it.copy(color = DetectedColor.blue, distance = 3.0, tiltX = 30.0, rotations = mapOf(MotorTarget.EXT to 123.0)) }
        val both = block(and, "a" to block(isTilted, "direction" to "right".o).r, "b" to block(colorIs, "color" to "blue".o).r).r
        run(project(script(block(whenStarted), block(motorStart, "speed" to block(motorRotation, "port" to "EXT".o).r),
            block(motorStart, "port" to "B".o, "speed" to block(distance).r),
            block(ifElse, "condition" to both, branches = listOf(listOf(light(LightColor.green)), listOf(light(LightColor.red)))))), device)
        assertEquals(listOf("start A 123", "start B 3", "light green"), device.actions)
    }

    @Test fun waitUntilSensor() = test {
        val device = FakeRobot()
        val interpreter = Interpreter(device)
        interpreter.start(project(script(block(whenStarted), block(waitUntil, "condition" to block(isButtonPressed).r), light(LightColor.green))))
        delay(80)
        assertEquals(emptyList(), device.calls.toList())
        device.change { it.copy(buttonPressed = true) }
        interpreter.waitUntilFinished()
        assertEquals(listOf("light green"), device.actions)
    }

    @Test fun stopCancelsEverything() = test {
        val device = FakeRobot(1.0, reportsEnd = true)
        val interpreter = Interpreter(device)
        interpreter.start(project(
            script(block(whenStarted), block(forever, branches = listOf(listOf(light(LightColor.red), pause(0.01))))),
            script(block(whenStarted), runBlock("A", 30.0), light(LightColor.white))))
        eventually { "light red" in device.actions && interpreter.state.value.activeBlocks.isNotEmpty() }
        assertTrue(interpreter.state.value.isRunning)
        val start = System.nanoTime()
        interpreter.stop()
        assertTrue((System.nanoTime() - start) / 1e9 < 1)
        assertEquals(ExecutionState(), interpreter.state.value)
        assertEquals(1, device.stops)
        assertFalse("done A" in device.calls || "light white" in device.calls)
        // Plus rien ne s'exécute après l'arrêt.
        val count = device.calls.size
        delay(60)
        assertEquals(count, device.calls.size)
    }

    @Test fun stopProgramBlock() = test {
        val (device, state) = run(project(script(block(whenStarted), pause(0.05), block(stopProgram), light(LightColor.red)),
            script(block(whenStarted), block(forever, branches = listOf(listOf(pause(0.01))))),
            script(block(whenButton), light(LightColor.blue))))
        assertEquals(listOf("stopEverything"), device.calls)
        assertEquals(ExecutionState(), state)
    }

    @Test fun restartReplacesRunningProgram() = test {
        val device = FakeRobot(1.0)
        val interpreter = Interpreter(device)
        interpreter.start(project(script(block(whenStarted), runBlock("A", 30.0))))
        eventually { device.calls.size == 1 }
        interpreter.start(project(script(block(whenStarted), light(LightColor.pink))))
        interpreter.waitUntilFinished()
        assertEquals(listOf("motor A 50 30.0s", "stopEverything", "light pink", "stopEverything"), device.calls)
    }

    /** Même arrêté dans la foulée du démarrage, le matériel est mis à l'arrêt et l'état revient au repos. */
    @Test fun immediateStopStillCleansUp() = test {
        repeat(50) {
            val device = FakeRobot()
            val interpreter = Interpreter(device)
            interpreter.start(project(script(block(whenStarted), runBlock("A", 1.0))))
            interpreter.stop()
            assertFalse(interpreter.state.value.isRunning)
            assertEquals("stopEverything", device.calls.last())
        }
    }

    @Test fun deviceErrorNamesBlock() = test {
        val device = FakeRobot(1.0).also { it.failing = MotorTarget.EXT }
        val failing = runBlock("EXT", 1.0)
        val (_, state) = run(project(
            script(block(whenStarted), pause(0.05), block(repeatTimes, "times" to 1.v, branches = listOf(listOf(failing))), light(LightColor.red)),
            script(block(whenStarted), runBlock("A", 30.0))), device)
        assertEquals(ExecutionState(errorMessage = "panne simulée", failedBlock = failing.id), state)
        assertEquals(listOf("motor A 50 30.0s"), device.actions)
    }

    @Test fun misplacedBlockIsReported() = test {
        val misplaced = block(distance)
        val state = run(project(script(block(whenStarted), misplaced))).second
        assertEquals(misplaced.id, state.failedBlock)
        assertContains(state.errorMessage!!, "pas à sa place")
    }

    @Test fun colorTriggerFiresOncePerRisingEdge() = test {
        val device = FakeRobot()
        val interpreter = Interpreter(device)
        interpreter.start(project(script(block(whenColor, "color" to "red".o), light(LightColor.red))))
        delay(60)
        assertEquals(0, device.calls.size)
        device.change { it.copy(color = DetectedColor.red) }
        eventually { device.calls.size == 1 }
        // La couleur reste rouge : pas de nouveau départ.
        delay(100)
        assertEquals(1, device.calls.size)
        device.change { it.copy(color = DetectedColor.blue) }
        delay(80)
        device.change { it.copy(color = DetectedColor.red) }
        eventually { device.calls.size == 2 }
        interpreter.stop()
    }

    @Test fun otherTriggers() = test {
        val device = FakeRobot()
        val interpreter = Interpreter(device)
        interpreter.start(project(script(block(whenDistanceBelow, "distance" to 4.v), light(LightColor.yellow)),
            script(block(whenTilted, "direction" to "left".o), light(LightColor.purple)),
            script(block(whenButton), light(LightColor.white)), script(block(whenShaken), light(LightColor.orange))))
        delay(60)
        device.change { it.copy(distance = 6.0, tiltX = 40.0) }
        delay(80)
        assertEquals(0, device.calls.size)
        device.change { it.copy(distance = 2.0) }
        eventually { device.actions == listOf("light yellow") }
        device.change { it.copy(tiltX = -40.0) }
        eventually { device.actions.last() == "light purple" }
        device.change { it.copy(buttonPressed = true) }
        eventually { device.actions.last() == "light white" }
        device.change { it.copy(shakeCount = 1) }
        eventually { device.actions.last() == "light orange" }
        assertEquals(4, device.calls.size)
        interpreter.stop()
    }

    @Test fun activeBlocksFollowExecution() = test {
        val interpreter = Interpreter(FakeRobot(0.1))
        val states = mutableListOf<Set<String>>()
        val job = CoroutineScope(Dispatchers.Default).launch { interpreter.state.collect { states += it.activeBlocks } }
        val trigger = block(whenStarted)
        val first = runBlock("A", 1.0)
        val inner = runBlock("B", 1.0)
        val loop = block(repeatTimes, "times" to 1.v, branches = listOf(listOf(inner)))
        interpreter.start(project(script(trigger, first, loop)))
        interpreter.waitUntilFinished()
        delay(20)
        job.cancel()
        assertTrue(setOf(trigger.id, first.id) in states)
        assertTrue(setOf(trigger.id, loop.id, inner.id) in states)
        assertEquals(emptySet(), states.last())
    }
}

class DropResolverTest {
    // Script : [déclencheur][lumière][si (cond) {attendre} {}] posé en (0, 0), blocs de 100 × 50.
    private val trigger = block(whenStarted)
    private val lamp = block(setLight)
    private val wait = pause(1.0)
    private val condition = block(ifElse, branches = listOf(listOf(wait), emptyList()))
    private val sound = block(playSound)
    private val main = script(trigger, lamp, condition)
    private val loose = script(sound)
    private val project = project(main, loose)
    private val layout = EditorLayout(
        blocks = mapOf(trigger.id to Frame(0f, 10f, 100f, 50f), lamp.id to Frame(100f, 10f, 100f, 50f),
            condition.id to Frame(200f, 0f, 400f, 70f), wait.id to Frame(305f, 10f, 120f, 50f), sound.id to Frame(0f, 300f, 100f, 50f)),
        sequences = mapOf(SequenceRef.OfScript(main.id) to Frame(0f, 0f, 600f, 70f),
            SequenceRef.OfBranch(condition.id, 0) to Frame(300f, 5f, 130f, 60f),
            SequenceRef.OfBranch(condition.id, 1) to Frame(450f, 5f, 60f, 60f),
            SequenceRef.OfScript(loose.id) to Frame(0f, 300f, 100f, 50f)),
        slots = mapOf(SlotRef(condition.id, "condition") to Frame(240f, 20f, 50f, 30f), SlotRef(wait.id, "seconds") to Frame(380f, 20f, 30f, 30f)))

    private fun drop(blocks: List<Block>, x: Int, y: Int) = DropResolver.target(blocks, Point(x.toFloat(), y.toFloat()), project, layout)
    private fun drop(block: Block, x: Int, y: Int) = drop(listOf(block), x, y)?.location
    private fun main(index: Int) = BlockLocation.InSequence(SequenceRef.OfScript(main.id), index)
    private fun branch(index: Int) = BlockLocation.InSequence(SequenceRef.OfBranch(condition.id, index), 0)

    @Test fun newBlockSnapsBetweenBlocks() {
        val new = block(motorStop)
        assertEquals(main(2), drop(new, 160, 30))
        assertEquals(195f, drop(listOf(new), 160, 30)?.indicator?.x)
        // Devant le déclencheur : repoussé juste après lui.
        assertEquals(main(1), drop(new, -10, 30))
        // Loin de tout : pas de cible, donc nouveau script.
        assertNull(drop(new, 900, 600))
    }

    @Test fun deepestSequenceWins() {
        val new = block(motorStop)
        assertEquals(branch(0), drop(new, 310, 30))
        assertEquals(branch(1), drop(new, 470, 30))
        assertEquals(main(3), drop(new, 620, 30))
    }

    @Test fun movingExistingBlocks() {
        // « lumière » emporte le bloc « si » : seule reste la place après le déclencheur.
        assertEquals(main(1), drop(listOf(lamp, condition), 480, 30)?.location)
        // Un bloc ne se dépose pas dans lui-même.
        assertEquals(main(2), drop(condition, 470, 30))
        // Le script entier ne s'accroche pas à lui-même mais peut rejoindre l'autre, par la tête seulement.
        assertNull(drop(main.blocks, 50, 30))
        assertEquals(BlockLocation.InSequence(SequenceRef.OfScript(loose.id), 0), drop(main.blocks, -5, 320)?.location)
        assertNull(drop(main.blocks, 90, 320))
        assertEquals(main(2), drop(sound, 160, 80))
    }

    @Test fun reportersOnlyGoIntoMatchingSlots() {
        val number = block(distance)
        val boolean = block(isButtonPressed)
        assertEquals(BlockLocation.InSlot(SlotRef(wait.id, "seconds")), drop(number, 390, 30))
        assertNull(drop(boolean, 390, 30))
        assertEquals(BlockLocation.InSlot(SlotRef(condition.id, "condition")), drop(boolean, 250, 30))
        assertNull(drop(number, 250, 30))
        assertNull(drop(number, 150, 30))
    }
}
