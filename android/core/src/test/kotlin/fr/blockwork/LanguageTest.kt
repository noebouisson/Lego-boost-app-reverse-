package fr.blockwork

import fr.blockwork.app.AdventureLevel
import fr.blockwork.app.AdventureTrack
import fr.blockwork.app.DocumentKind
import fr.blockwork.blocks.BlockCatalog
import fr.blockwork.blocks.BlockCategory
import fr.blockwork.blocks.DetectedColor
import fr.blockwork.blocks.InputKind
import fr.blockwork.blocks.LayoutPiece
import fr.blockwork.blocks.Opcode
import fr.blockwork.i18n.AppLanguage
import fr.blockwork.i18n.plural
import fr.blockwork.python.*
import java.util.Locale
import kotlin.test.*

class LanguageTest {
    private suspend fun run(source: String, robot: FakeRobot = FakeRobot()): PythonState =
        PythonRunner(robot).also { it.run(source) }.state.value

    /** Tous les textes des blocs et des niveaux, dans la langue en cours. */
    private fun texts(): List<String> = BlockCategory.entries.map { it.title } +
        Opcode.entries.flatMap { opcode ->
            val spec = BlockCatalog.spec(opcode)
            listOf(spec.name) + spec.branchLabels + spec.layout.filterIsInstance<LayoutPiece.Text>().map { it.text } +
                spec.inputs.mapNotNull { it.kind as? InputKind.Choice }.flatMap { choice -> choice.options.map { it.label } }
        } +
        AdventureTrack.entries.flatMap { track ->
            track.worlds.map { it.title } + track.levels.flatMap { listOf(it.title, it.mission, it.hint, it.starterCode) }
        } +
        CodeSnippet.all.flatMap { listOf(it.label, it.code) }

    @Test fun deviceLanguageDecidesAtFirstLaunch() {
        assertEquals(AppLanguage.FRENCH, AppLanguage.matching(Locale.CANADA_FRENCH))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.matching(Locale.US))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.matching(Locale.GERMANY))
    }

    @Test fun nothingStaysInFrench() = test {
        val french = texts()
        val english = inEnglish { texts() }
        assertEquals(french.size, english.size)
        val leftover = Regex("[àâçéèêëîïôûùœÀÉÈÊ«»]|\\b(le|la|les|une|des|avec|pour|dans|puis|est|robot\\.(avance|recule|tourne|son|lumiere))\\b")
        for ((index, text) in english.withIndex()) {
            assertFalse(leftover.containsMatchIn(text), text)
            if (leftover.containsMatchIn(french[index])) assertNotEquals(french[index], text)
        }
        assertEquals(french, texts())
    }

    /** Seuls les textes changent : même nombre d'étapes, mêmes blocs, mêmes étoiles. */
    @Test fun levelsAreTheSameInBothLanguages() = test {
        fun rules(level: AdventureLevel) = listOf(level.id, level.goals.map { it.stepCount }, level.rules.size, level.blocks, level.threeStars, level.twoStars)
        for (track in AdventureTrack.entries) assertEquals(track.levels.map(::rules), inEnglish { track.levels.map(::rules) })
    }

    @Test fun plurals() = test {
        assertEquals(listOf("0 bloc", "1 bloc", "2 blocs"), (0..2).map { plural(it, "bloc") })
        assertEquals(listOf("0 blocks", "1 block", "2 blocks"), inEnglish { (0..2).map { plural(it, "block") } })
    }

    // MARK: Python

    private val englishProgram = """
        robot.forward(2)
        robot.backward(seconds=1, speed=30)
        robot.turn(0.5)
        robot.drive(10, -20, 3)
        robot.drive_degrees(50, 50, degrees=-90)
        robot.motor(name="external", speed=500, seconds=1)
        robot.start(motor="A")
        robot.stop()
        robot.light("off")
        robot.light("Light Blue")
        robot.sound("double beep")
        robot.reset_rotation("B")
        wait(0)
        print(random(3, 3))
    """.trimIndent()

    @Test fun englishCommandsWorkInBothLanguages() = test {
        suspend fun check() {
            val robot = FakeRobot()
            val state = run(englishProgram, robot)
            assertNull(state.error, state.error?.message)
            assertEquals(listOf("3"), state.output)
            assertEquals(listOf("tank 50 50 2.0s", "tank -30 -30 1.0s", "tank 50 -50 0.5s", "tank 10 -20 3.0s", "tank 50 50 -90°",
                "motor EXT 100 1.0s", "start A 50", "stop AB", "light off", "light lightBlue", "sound doubleBeep", "reset B",
                "stopEverything"), robot.calls)
        }
        check()
        inEnglish { check() }
    }

    /** Un programme écrit avant le mode anglais marche encore quand l'app passe en anglais. */
    @Test fun frenchProgramsKeepWorkingInEnglish() = test {
        inEnglish {
            val robot = FakeRobot()
            robot.change { it.copy(color = DetectedColor.red, tiltX = 30.0) }
            val state = run("""
                robot.avance(secondes=1, vitesse=20)
                robot.lumiere("éteinte")
                robot.moteur("externe", 10, 1)
                attendre(0)
                print(robot.couleur(), robot.color(), robot.penche("droite"), robot.tilted("right"), robot.tilt("left-right"), hasard(1, 1))
            """.trimIndent(), robot)
            assertNull(state.error, state.error?.message)
            assertEquals(listOf("rouge red True True 30 1"), state.output)
            assertEquals(listOf("tank 20 20 1.0s", "light off", "motor EXT 10 1.0s", "stopEverything"), robot.calls)
        }
    }

    @Test fun variablesMayUseEnglishNames() = test {
        assertEquals(listOf("5 7"), run("wait = 5\nrandom = 7\nprint(wait, random)").output)
    }

    @Test fun errorsAreInEnglish() = test {
        inEnglish {
            suspend fun message(source: String) = run(source).error?.message ?: "none"
            assertEquals("Line 1: “forwad” does not exist for the robot. Did you mean “forward”?", message("robot.forwad(1)"))
            assertEquals("Line 2: I don't know “conter”. Did you mean “counter”?", message("counter = 1\nprint(conter)"))
            assertEquals("Line 1: write “robot.forward” to talk to the robot.", message("forward(1)"))
            assertEquals("Line 1: “forward” accepts at most 2 values, and you give 3.", message("robot.forward(1, 2, 3)"))
            assertEquals("Line 1: “forward” has no value called “sped”. Did you mean “speed”?", message("robot.forward(sped=2)"))
            assertEquals("Line 1: “seconds” is given twice.", message("robot.forward(1, seconds=2)"))
            assertEquals("Line 1: “speed” must be a number, not a text.", message("robot.forward(1, \"a\")"))
            assertEquals("Line 2: position 4 does not exist: there are 2 items, and we count from 0.", message("a = [1, 2]\nprint(a[4])"))
            assertContains(message("robot.light(\"gren\")"), "the color “gren” does not exist. Possible choices: \"red\", \"orange\"")
            assertContains(message("for i in range(3)\n    print(i)"), "“:” is missing at the end of the “for” line.")
        }
    }

    /** Les noms Python sont écrits à part des étiquettes des blocs : ils doivent rester d'accord. */
    @Test fun pythonNamesMatchTheBlocks() = test {
        fun check() {
            assertEquals(BlockCatalog.lightColorOptions.map { it.id to it.label }, PythonLibrary.lights.map { it.value.name to it.name })
            assertEquals(BlockCatalog.soundOptions.map { it.id to it.label }, PythonLibrary.sounds.map { it.value.name to it.name })
            assertEquals(BlockCatalog.detectedColorOptions.map { it.id to it.label }, PythonLibrary.colors.map { it.value.name to it.name })
        }
        check()
        inEnglish { check() }
    }

    @Test fun englishHighlightsAndNewProject() = test {
        val text = "robot.forward(wait)\nforward"
        assertEquals(listOf("robot", "forward", "wait"),
            CodeEditing.highlights(text).map { text.substring(it.start, it.end) })
        inEnglish { assertNull(run(DocumentKind.python.create("Test").code).error) }
    }
}
