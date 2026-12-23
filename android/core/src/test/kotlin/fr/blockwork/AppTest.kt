package fr.blockwork

import fr.blockwork.app.*
import fr.blockwork.blocks.*
import fr.blockwork.blocks.Opcode.*
import fr.blockwork.hub.*
import fr.blockwork.python.PythonRunner
import java.nio.file.Files
import kotlin.test.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

private typealias Gesture = (SensorSnapshot) -> SensorSnapshot

class StoreTest {
    private val directory = Files.createTempDirectory("store").toFile()
    @AfterTest fun clean() { directory.deleteRecursively() }

    @Test fun savesLoadsDuplicatesAndDeletes() {
        val store = DocumentStore(directory, DocumentKind.blocks)
        assertEquals(emptyList(), store.loadAll())
        val created = store.create("Premier")
        assertEquals(whenStarted, created.scripts[0].blocks[0].opcode)
        val first = created.copy(modifiedAt = 1000.0, variables = listOf("score")).also(store::save)
        val second = store.duplicate(first).copy(modifiedAt = 2000.0).also(store::save)
        assertNotEquals(first.id, second.id)
        assertEquals("Premier (copie)", second.name)
        // Un fichier illisible est ignoré, pas fatal.
        directory.resolve("abime.json").writeText("pas du json")
        assertEquals(listOf(second, first), DocumentStore(directory, DocumentKind.blocks).loadAll())
        store.rename(first, "Renommé")
        assertEquals("Renommé", store.load(first.id)?.name)
        store.delete(first)
        store.delete(first)
        assertEquals(listOf(second), store.loadAll())
    }

    @Test fun adventureKeepsProgressAndPrograms() {
        fun open() = AdventureStore(AdventureTrack.BLOCKS, directory)
        val levels = AdventureCatalog.levels
        val store = open()
        assertEquals(AdventureProgress(), store.loadProgress())
        val progress = AdventureProgress().record(2, levels[0]).also(store::save)
        val program = store.program(levels[2])
        assertEquals(whenStarted, program.scripts[0].blocks[0].opcode)
        val changed = program.copy(scripts = program.scripts.map { it.copy(blocks = it.blocks + light(LightColor.red)) }).also(store.programs::save)
        assertEquals(progress, open().loadProgress())
        assertEquals(changed, open().program(levels[2]))
        assertNotEquals(program.id, open().program(levels[3]).id)

        val python = AdventureStore(AdventureTrack.PYTHON, directory.resolve("py"))
        val level = PythonCatalog.levels[5]
        assertEquals(level.starterCode, python.code(level).code)
        python.codes.save(python.code(level).copy(code = "robot.avance(1)"))
        assertEquals("robot.avance(1)", python.code(level).code)
    }

    @Test fun unlockingAndBestScore() {
        val levels = AdventureCatalog.levels
        assertEquals(listOf(true, false), levels.take(2).map(AdventureProgress()::isUnlocked))
        var progress = AdventureProgress().record(3, levels[0]).record(1, levels[0])
        assertEquals(3, progress.stars(levels[0]))
        assertTrue(progress.isUnlocked(levels[1]))
        assertEquals(2, AdventureTrack.BLOCKS.currentLevel(progress).id)
        for (level in levels) progress = progress.record(2, level)
        assertEquals(20, AdventureTrack.BLOCKS.currentLevel(progress).id)
        assertEquals(41, progress.totalStars)
        assertNull(AdventureTrack.BLOCKS.levelAfter(levels[19]))
    }
}

/** Programme complet : interpréteur → adaptateur → session → faux hub. */
class EndToEndTest {
    private val transport = SimulatedTransport(0.02)
    private val session = HubSession(transport)
    private val adapter = HubDeviceAdapter(session, SilentSounds)

    private suspend fun connect() {
        session.connect()
        session.waitFor { it.motorPosition(LogicalPort.MOTOR_EXTERNAL) != null && it.portId(LogicalPort.MOTOR_AB) != null }
    }

    @Test fun programDrivesSimulatedHub() = test {
        val log = Collector(transport.commandLog)
        connect()
        val turned = compare(block(motorRotation, "port" to "EXT".o).r, ">", 170.v)
        val interpreter = Interpreter(adapter)
        interpreter.start(project(
            script(block(whenStarted), light(LightColor.red),
                block(motorRunForDegrees, "port" to "EXT".o, "speed" to 100.v, "degrees" to 180.v),
                block(ifElse, "condition" to turned, branches = listOf(
                    listOf(block(tankRunForSeconds, "left" to 40.v, "right" to (-40).v)), listOf(light(LightColor.off)))),
                block(motorStart, "speed" to 30.v)),
            script(block(whenColor, "color" to "green".o), light(LightColor.green), block(stopProgram))))
        log.expect("Moteur A : vitesse 30 %")
        assertTrue(interpreter.state.value.isRunning)
        transport.inject(Injection.Color(SensorColor.GREEN))
        interpreter.waitUntilFinished()
        assertNull(interpreter.state.value.errorMessage)
        log.expect("Moteur A : arrêt (frein)")
        val expected = listOf("LED : couleur n° 9", "Moteur externe : vitesse 100 % sur 180°",
            "Moteurs A+B : vitesses 40 % et -40 % pendant 1000 ms", "Moteur A : vitesse 30 %", "LED : couleur n° 6", "Moteur A : arrêt (frein)")
        assertEquals(expected, log.lines.filter { it in expected }.distinct())
    }

    @Test fun missingHubIsAProgramError() = test {
        val lamp = light(LightColor.blue)
        val interpreter = Interpreter(adapter)
        interpreter.start(project(script(block(whenStarted), lamp)))
        interpreter.waitUntilFinished()
        assertEquals("Le hub n'est pas connecté.", interpreter.state.value.errorMessage)
        assertEquals(lamp.id, interpreter.state.value.failedBlock)
    }

    @Test fun missionThroughSimulatedHub() = test {
        connect()
        val device = MissionDevice(adapter)
        val interpreter = Interpreter(device)
        device.begin(AdventureCatalog.levels[19])
        interpreter.start(blockSolutions.getValue(20).first)
        transport.inject(Injection.Button(true))
        delay(400)
        transport.inject(Injection.Distance(2))
        eventually { device.progress.isComplete }
        interpreter.stop()
    }

    @Test fun snapshotMapping() {
        val state = HubState(
            devices = mapOf(0 to AttachedDevice(0, IoType.INTERNAL_MOTOR), 1 to AttachedDevice(1, IoType.INTERNAL_MOTOR),
                0x10 to AttachedDevice(0x10, IoType.INTERNAL_MOTOR, setOf(0, 1))),
            motorPositions = mapOf(0 to 100, 1 to 50), color = SensorColor.YELLOW, distance = 7, tiltX = -12, tiltY = 4,
            shakeCount = 3, buttonPressed = true)
        assertEquals(SensorSnapshot(DetectedColor.yellow, 7.0, -12.0, 4.0, 3, true,
            mapOf(MotorTarget.A to 100.0, MotorTarget.B to 50.0, MotorTarget.AB to 75.0)), HubDeviceAdapter.snapshot(state))
    }
}

// MARK: Une solution à 3 étoiles par niveau

private fun roll(left: Int, right: Int, seconds: Double = 1.0) =
    block(tankRunForSeconds, "left" to left.v, "right" to right.v, "seconds" to seconds.v)
private fun sound(id: SoundId) = block(playSound, "sound" to id.name.o)
private fun times(count: Int, vararg body: Block) = block(repeatTimes, "times" to count.v, branches = listOf(body.toList()))
private fun start(port: String = "AB") = block(motorStart, "port" to port.o)
private fun stop(port: String = "AB") = block(motorStop, "port" to port.o)
private fun near(limit: Int) = compare(block(distance).r, "<", limit.v)
private fun sees(color: DetectedColor) = block(colorIs, "color" to color.name.o).r
private fun until(condition: Value) = block(waitUntil, "condition" to condition)
private fun choose(condition: Value, then: Block, otherwise: Block) =
    block(forever, branches = listOf(listOf(block(ifElse, "condition" to condition, branches = listOf(listOf(then), listOf(otherwise))))))
private fun begin(vararg blocks: Block) = project(script(block(whenStarted), *blocks))
private val press: Gesture = { it.copy(buttonPressed = true) }
private val shake: Gesture = { it.copy(shakeCount = it.shakeCount + 1) }
private fun show(color: DetectedColor?): Gesture = { it.copy(color = color) }
private fun near(value: Double): Gesture = { it.copy(distance = value) }

private val blockSolutions: Map<Int, Pair<Project, List<Gesture>>> = mapOf(
    1 to (begin(roll(50, 50)) to listOf()),
    2 to (begin(roll(50, 50, 2.0), light(LightColor.green)) to listOf()),
    3 to (begin(roll(50, 50), sound(SoundId.beep), roll(-50, -50)) to listOf()),
    4 to (begin(roll(50, 50), roll(50, -50), roll(50, 50)) to listOf()),
    5 to (begin(light(LightColor.blue), pause(1.0), light(LightColor.red), sound(SoundId.success)) to listOf()),
    6 to (begin(times(4, light(LightColor.red), pause(0.5), light(LightColor.off), pause(0.5))) to listOf()),
    7 to (begin(times(3, roll(50, 50), roll(-50, -50))) to listOf()),
    8 to (begin(times(4, roll(50, 50), roll(50, 0))) to listOf()),
    9 to (begin(times(4, light(LightColor.red), sound(SoundId.beep), light(LightColor.blue), sound(SoundId.beep))) to listOf()),
    10 to (begin(times(2, times(3, roll(50, 50)), sound(SoundId.doubleBeep))) to listOf()),
    11 to (project(script(block(whenButton), sound(SoundId.robot))) to listOf(press)),
    12 to (project(script(block(whenColor), light(LightColor.red))) to listOf(show(DetectedColor.red))),
    13 to (project(script(block(whenShaken), light(LightColor.orange), sound(SoundId.error))) to listOf(shake)),
    14 to (begin(start(), until(near(5)), stop()) to listOf(near(3.0))),
    15 to (project(script(block(whenColor, "color" to "green".o), start()), script(block(whenColor, "color" to "red".o), stop()))
        to listOf(show(DetectedColor.green), show(DetectedColor.red))),
    16 to (begin(choose(sees(DetectedColor.red), light(LightColor.red), light(LightColor.green))) to listOf(show(DetectedColor.red), show(null))),
    17 to (begin(times(5, block(changeVariable, "name" to Value.Variable("v"), "value" to 20.v),
        block(motorRunForSeconds, "port" to "AB".o, "speed" to variable("v")))).copy(variables = listOf("v")) to listOf()),
    18 to (begin(until(block(and, "a" to block(isButtonPressed).r, "b" to sees(DetectedColor.blue)).r), sound(SoundId.success))
        to listOf(show(DetectedColor.blue), press)),
    19 to (begin(choose(near(4), roll(-50, -50), roll(50, 50))) to listOf(near(2.0))),
    20 to (project(script(block(whenButton), start(), until(near(5)), stop(), light(LightColor.red), roll(-50, -50), sound(SoundId.success)))
        to listOf(press, near(1.0))),
)

private val pythonSolutions: Map<Int, Pair<String, List<Gesture>>> = mapOf(
    1 to ("robot.avance(1)" to listOf()),
    2 to ("robot.avance(2)\nrobot.lumiere(\"vert\")" to listOf()),
    3 to ("robot.avance(1)\nrobot.son(\"bip\")\nrobot.recule(1)" to listOf()),
    4 to ("robot.avance(1)\nrobot.tourne(1, -50)\nrobot.avance(1)" to listOf()),
    5 to ("robot.lumiere(\"bleu\")\nattendre(1)\nrobot.lumiere(\"rouge\")\nrobot.son(\"réussite\")" to listOf()),
    6 to ("for i in range(4):\n    robot.lumiere(\"rouge\")\n    attendre(0.5)\n    robot.lumiere(\"éteinte\")\n    attendre(0.5)" to listOf()),
    7 to ("for i in range(3):\n    robot.avance(1)\n    robot.recule(1)" to listOf()),
    8 to ("for i in range(4):\n    robot.avance(1)\n    robot.tourne(0.5)" to listOf()),
    9 to ("for v in range(20, 101, 20):\n    robot.avance(1, v)" to listOf()),
    10 to ("for i in range(2):\n    for j in range(3):\n        robot.avance(1)\n    robot.son(\"double bip\")" to listOf()),
    11 to ("while not robot.bouton():\n    pass\nrobot.son(\"robot\")" to listOf(press)),
    12 to ("while robot.couleur() != \"rouge\":\n    pass\nrobot.lumiere(\"rouge\")" to listOf(show(DetectedColor.red))),
    13 to ("while not robot.secoue():\n    pass\nrobot.lumiere(\"orange\")\nrobot.son(\"erreur\")" to listOf(shake)),
    14 to ("robot.demarre()\nwhile robot.distance() >= 5:\n    pass\nrobot.stop()" to listOf(near(3.0))),
    15 to ("while True:\n    if robot.couleur() == \"rouge\":\n        robot.lumiere(\"rouge\")\n    else:\n        robot.lumiere(\"vert\")" to listOf(show(DetectedColor.red), show(null))),
    16 to ("def danse():\n    robot.avance(1)\n    robot.tourne(1)\n    robot.son(\"bip\")\ndanse()\nrobot.lumiere(\"rouge\")\ndanse()\nrobot.lumiere(\"bleu\")\ndanse()" to listOf()),
    17 to ("couleurs = [\"rouge\", \"jaune\", \"vert\", \"bleu\", \"violet\"]\nfor c in couleurs:\n    robot.lumiere(c)\n    attendre(0.5)" to listOf()),
    18 to ("while not (robot.bouton() and robot.couleur() == \"bleu\"):\n    pass\nrobot.son(\"réussite\")" to listOf(show(DetectedColor.blue), press)),
    19 to ("while True:\n    if robot.distance() < 4:\n        robot.recule(1)\n    else:\n        robot.avance(1)" to listOf(near(2.0))),
    20 to ("while not robot.bouton():\n    pass\nrobot.demarre()\nwhile robot.distance() >= 5:\n    pass\nrobot.stop()\nrobot.lumiere(\"rouge\")\nrobot.recule(1)\nrobot.son(\"réussite\")" to listOf(press, near(1.0))),
)

private val englishWords = listOf(
    "avance" to "forward", "recule" to "backward", "tourne" to "turn", "lumiere" to "light", ".son(" to ".sound(",
    "attendre" to "wait", "demarre" to "start", "bouton" to "button", "secoue" to "shaken", "couleurs" to "colors",
    "couleur" to "color", "danse" to "dance", "double bip" to "double beep", "\"bip" to "\"beep",
    "réussite" to "success", "erreur" to "error", "éteinte" to "off", "rouge" to "red", "jaune" to "yellow",
    "vert" to "green", "bleu" to "blue",
    "violet" to "purple")

class AdventureTest {
    /** Joue un programme avec des gestes toutes les 0,3 s et rend la progression finale. */
    private suspend fun play(level: AdventureLevel, gestures: List<Gesture>, limit: Int = 5000, launch: (RobotDevice) -> Program): MissionProgress {
        val robot = FakeRobot()
        val device = MissionDevice(robot)
        val program = launch(device)
        device.begin(level)
        program.start()
        for (gesture in gestures) {
            delay(300)
            robot.change(gesture)
        }
        var waited = 0
        while (waited < limit && program.isRunning() && !device.progress.isComplete && !device.progress.brokeRule) {
            delay(50)
            waited += 50
        }
        val progress = device.progress
        device.end()
        program.stop()
        return progress
    }

    private class Program(val start: suspend () -> Unit, val stop: suspend () -> Unit, val isRunning: () -> Boolean)
    private suspend fun play(level: Int, project: Project, gestures: List<Gesture> = emptyList(), limit: Int = 5000) =
        play(AdventureCatalog.levels[level - 1], gestures, limit) { device ->
            Interpreter(device).let { Program({ it.start(project) }, it::stop) { it.state.value.isRunning } }
        }
    private suspend fun play(level: AdventureLevel, code: String, gestures: List<Gesture> = emptyList(), limit: Int = 5000) =
        play(level, gestures, limit) { device ->
            PythonRunner(device).let { Program({ it.start(code) }, it::stop) { it.state.value.isRunning } }
        }

    private suspend fun <T> List<T>.together(body: suspend (T) -> Unit) = coroutineScope { map { async(Dispatchers.Default) { body(it) } }.awaitAll() }

    @Test fun catalogsAreConsistent() {
        for (track in AdventureTrack.entries) {
            assertEquals((1..20).toList(), track.levels.map { it.id })
            assertEquals(listOf(5, 5, 5, 5), track.worlds.map { it.levels.size })
            for (level in track.levels) assertTrue(level.threeStars < level.twoStars, level.title)
        }
        for (level in AdventureCatalog.levels) {
            assertEquals(level.blocks.size, level.blocks.toSet().size, level.title)
            assertTrue(level.blocks.any { BlockCatalog.spec(it).shape == BlockShape.TRIGGER }, level.title)
        }
    }

    private fun opcodes(blocks: List<Block>): Set<Opcode> = blocks.flatMap { block ->
        opcodes(block.branches.flatten() + block.inputs.values.mapNotNull { (it as? Value.Reporter)?.block }) + block.opcode
    }.toSet()

    /** Chaque niveau est faisable à 3 étoiles avec les blocs de sa palette. */
    @Test fun everyBlockLevelHasAThreeStarSolution() = test {
        AdventureCatalog.levels.together { level ->
            val (project, gestures) = blockSolutions.getValue(level.id)
            assertTrue(level.blocks.containsAll(opcodes(project.scripts.flatMap { it.blocks })), "hors palette : ${level.title}")
            assertEquals(3, level.stars(AdventureLevel.blockCount(project)), level.title)
            val progress = play(level.id, project, gestures)
            assertTrue(progress.isComplete, "${level.id} ${level.title} : $progress")
        }
    }

    @Test fun everyPythonLevelHasAThreeStarSolution() = test {
        PythonCatalog.levels.together { level ->
            val (code, gestures) = pythonSolutions.getValue(level.id)
            assertEquals(3, level.stars(PythonRunner.lineCount(code)), level.title)
            val progress = play(level, code, gestures)
            assertTrue(progress.isComplete, "${level.id} ${level.title} : $progress")
        }
    }

    /** Les mêmes programmes écrits en anglais, app en anglais. */
    @Test fun everyPythonLevelCanBeSolvedInEnglish() = test {
        inEnglish {
            PythonCatalog.levels.together { level ->
                val (french, gestures) = pythonSolutions.getValue(level.id)
                val code = englishWords.fold(french) { text, (from, to) -> text.replace(from, to) }
                val progress = play(level, code, gestures)
                assertTrue(progress.isComplete, "${level.id} ${level.title} : $progress\n$code")
            }
        }
    }

    /** Le texte de départ anglais ne gagne pas non plus, et ne contient aucune commande inconnue. */
    @Test fun englishStarterCodeIsValid() = test {
        inEnglish {
            for (level in PythonCatalog.levels) {
                val runner = PythonRunner(FakeRobot())
                runner.start(level.starterCode)
                delay(100)
                runner.stop()
                assertFalse(runner.state.value.error?.message.orEmpty().contains("know"), "${level.title} : ${runner.state.value.error}")
            }
        }
    }

    /** Les capteurs restent au repos : un niveau à capteur ne doit pas se gagner tout seul. */
    @Test fun sensorLevelsNeedTheGesture() = test {
        AdventureCatalog.levels.filter { it.usesSensors }.together { level ->
            assertFalse(play(level.id, blockSolutions.getValue(level.id).first, limit = 500).isComplete, level.title)
        }
    }

    /** Le texte de départ ne gagne jamais. */
    @Test fun starterCodeDoesNotWin() = test {
        PythonCatalog.levels.together { level -> assertFalse(play(level, level.starterCode, limit = 1000).isComplete, level.title) }
    }

    @Test fun wrongProgramsFail() = test {
        assertFalse(play(1, begin(roll(-50, -50))).isComplete)
        assertEquals(0, play(2, begin(roll(50, 50, 1.0), light(LightColor.green))).completedSteps)
        assertEquals(1, play(2, begin(light(LightColor.green), roll(50, 50, 2.0))).completedSteps)
        assertEquals(1, play(5, begin(light(LightColor.blue), light(LightColor.red), sound(SoundId.success))).completedSteps)
        assertFalse(play(17, begin(times(5, roll(50, 50)))).isComplete)
        val broken = play(18, begin(sound(SoundId.success)))
        assertTrue(broken.brokeRule && !broken.isComplete)
    }

    /** « Démarrer A », « démarrer B », attendre, arrêter : compte comme avancer. */
    @Test fun startedMotorsCountAsDriving() = test {
        val progress = play(2, begin(start("A"), start("B"), pause(2.0), stop("A"), stop("B"), light(LightColor.green)))
        assertTrue(progress.isComplete, "$progress")
        // Sans bloc d'arrêt, la fin du programme ferme le mouvement.
        assertTrue(play(1, begin(start(), pause(0.3))).isComplete)
    }

    @Test fun nothingCountsAfterEnd() = test {
        val device = MissionDevice(FakeRobot())
        device.begin(AdventureCatalog.levels[0])
        device.startMotor(MotorTarget.AB, 50)
        delay(250)
        device.end()
        device.stopEverything()
        assertEquals(MissionProgress(), device.progress)
    }
}
