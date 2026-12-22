package fr.blockwork

import fr.blockwork.blocks.DetectedColor
import fr.blockwork.blocks.MotorTarget
import fr.blockwork.python.*
import kotlin.test.*
import kotlinx.coroutines.delay

class PythonTest {
    private suspend fun run(source: String, robot: FakeRobot = FakeRobot()): PythonState =
        PythonRunner(robot).also { it.run(source) }.state.value

    private suspend fun assertPrints(source: String, expected: List<String>) {
        val state = run(source)
        assertNull(state.error, source)
        assertEquals(expected, state.output)
    }

    private suspend fun assertFails(source: String, line: Int, part: String) {
        val state = run(source)
        assertContains(state.error?.message ?: "aucune erreur", part)
        assertEquals(line, state.error?.line, source.take(200))
        assertFalse(state.isRunning)
    }

    // MARK: Langage

    @Test fun arithmeticMatchesPython() = test {
        assertPrints("""
        print(7 / 2, 7 // 2, -7 // 2, 7 % 3, -7 % 3, 7 % -3)
        print(2 ** 10, 2 ** -1, -2 ** 2, 1 + 2 * 3, (1 + 2) * 3)
        print(1.5 + 1, 10 / 5, 7.5 // 2, 0.1 + 0.2)
        print("a" * 3, "a" + "b", [1] * 2 + [3])
        print(True + 1, abs(-3), round(2.5), round(3.14159, 2), int(-3.9), float(2))
        """.trimIndent(), listOf("3.5 3 -4 1 2 -2", "1024 0.5 -4 7 9", "2.5 2.0 3.0 0.30000000000000004", "aaa ab [1, 1, 3]", "2 3 2 3.14 -3 2.0"))
    }

    @Test fun conditionsAndLogic() = test {
        assertPrints("""
        x = 5
        if x < 3:
            print("petit")
        elif x < 10:
            print("moyen")
        else:
            print("grand")
        print(1 < x < 10, not x == 5, x > 3 and x < 4, None or "oui", 0 and 1)
        print(2 in [1, 2], "a" not in "bac", 4 in range(0, 10, 2), x is None)
        print("pair" if x % 2 == 0 else "impair")
        """.trimIndent(), listOf("moyen", "True False False oui 0", "True False True False", "impair"))
    }

    @Test fun loops() = test {
        assertPrints("""
        total = 0
        for i in range(1, 10):
            if i == 3: continue
            if i == 6: break
            total += i
        print(total)
        while True:
            total -= 5
            if total < 0:
                break
        print(total)
        for i in range(5, 0, -2):
            for c in "ab":
                print(i, c)
        for a, b in [(1, 2), (3, 4)]:
            print(a + b)
        """.trimIndent(), listOf("12", "-3", "5 a", "5 b", "3 a", "3 b", "1 a", "1 b", "3", "7"))
    }

    @Test fun functionsAndScopes() = test {
        assertPrints("""
        compteur = 0

        def ajoute(n=1, fois=1):
            global compteur
            compteur += n * fois

        def fact(n):
            if n <= 1:
                return 1
            return n * fact(n - 1)

        def rien():
            compteur = 99

        ajoute()
        ajoute(2, fois=5)
        rien()
        print(compteur, fact(10), rien())
        """.trimIndent(), listOf("11 3628800 None"))
    }

    @Test fun listsAndText() = test {
        assertPrints("""
        l = [3, 1, 2]
        l.append(0)
        l[0] = 9
        a, b = l[-1], l[1:3]
        l.sort()
        print(l, a, b, len(l), l.pop(), sum(l), max(l), sorted([2, 1]))
        nom = "Zoé"
        print(f"Salut {nom.upper()} : {len(nom) + 1} et {2 / 3:.2f} {{ok}}")
        print("a\nb", 'l\'eau', str(4) + "!", "a b".split())
        a, b = b, a
        print(a, b, [
            1,
            2,  # fin
        ])
        """.trimIndent(), listOf("[0, 1, 2] 0 [1, 2] 4 9 3 2 [1, 2]", "Salut ZOÉ : 4 et 0.67 {ok}", "a\nb l'eau 4! ['a', 'b']",
              "[1, 2] 0 [1, 2]"))
    }

    // MARK: Erreurs

    @Test fun syntaxErrors() = test {
        assertFails("x = 1\nif x == 1\n    print(x)", 2, "il manque « : »")
        assertFails("for i in range(3):\nprint(i)", 2, "4 espaces")
        assertFails("if 1 = 1:\n    pass", 1, "==")
        assertFails("print(\"a)", 1, "guillemet")
        assertFails("print((1)\nprint(2)", 1, "refermée")
        assertFails("print(1))", 1, "en trop")
        assertFails("import time", 1, "import")
        assertFails("  x = 1", 1, "décalée")
        assertFails("if True:\n    x = 1\n  y = 2", 3, "décalage")
        assertFails("else:\n    pass", 1, "if")
        assertFails("break", 1, "boucle")
        assertFails("x = [i for i in range(3)]", 1, "plusieurs lignes")
        assertFails("x = ", 1, "manque une valeur")
        assertFails("3 = x", 1, "variable")
        assertFails("x = 1 \$ 2", 1, "« \$ »")
        assertFails("(".repeat(5000) + "1" + ")".repeat(5000), 1, "imbriquées")
    }

    @Test fun runtimeErrors() = test {
        assertFails("x = 1\n\nprint(y)", 3, "je ne connais pas « y »")
        assertFails("compteur = 1\nprint(conteur)", 2, "Tu voulais dire « compteur »")
        assertFails("robot.avanse(1)", 1, "« avance »")
        assertFails("robot.avance", 1, "parenthèses")
        assertFails("avance(1)", 1, "robot.avance")
        assertFails("print(1 / 0)", 1, "zéro")
        assertFails("print(\"a\" + 1)", 1, "str(")
        assertFails("l = [1]\nprint(l[3])", 2, "la case 3")
        assertFails("def f(n):\n    return f(n)\nf(1)", 2, "sans fin")
        assertFails("n = 1\ndef f():\n    n += 1\nf()", 3, "global n")
        assertFails("def f(a):\n    pass\nf()", 3, "« a »")
        assertFails("robot.lumiere(\"vrt\")", 1, "\"vert\"")
        assertFails("robot.avance(\"vite\")", 1, "un nombre")
        assertFails("robot.avance(durée=1)", 1, "durée")
        assertFails("x = 9223372036854775807 + 1", 1, "trop grand")
        assertFails("x = \"a\" * 1000000000", 1, "trop long")
        assertFails("x = 2.0 ** 5000", 1, "trop grand")
        assertFails("x = int(1e3)", 1, "chiffre")
        assertFails("for i in 3:\n    pass", 1, "range")
        assertFails("robot = 1", 1, "déjà pris")
    }

    // Des programmes extrêmes donnent un message, jamais un plantage.
    @Test fun extremeProgramsStaySafe() = test {
        assertPrints("a = [1]\na.append(a)\nprint(len(str(a)) > 0, a == a)", listOf("True True"))
        assertFails("a = []\nwhile True:\n    a = [a]", 3, "les unes dans les autres")
        assertFails("a = [1]\nwhile True:\n    a += a", 3, "trop longue")
        assertPrints("m = -9223372036854775807 - 1\nprint(m % -1)", listOf("0"))
        assertFails("m = -9223372036854775807 - 1\nprint(m // -1)", 2, "trop grand")
        assertFails("m = -9223372036854775807 - 1\nprint(abs(m))", 2, "trop grand")
        assertPrints("robot.avance(1, 10 ** 18)\nrobot.stop()\nprint([1, 2, 3][-10:10])", listOf("[1, 2, 3]"))
    }

    @Test fun numbersAreWrittenLikePython() = test {
        assertPrints("print(10.0 ** 16, 1.5 * 10.0 ** 20, 100000.0, 0.0001, 0.00001, 1 / 3, -0.5)",
            listOf("1e+16 1.5e+20 100000.0 0.0001 1e-05 0.3333333333333333 -0.5"))
        assertPrints("for c in \"a😀\":\n    print(c, len(\"a😀\"))", listOf("a 2", "😀 2"))
    }

    @Test fun deepRecursionIsSafe() = test {
        val nested = "-(".repeat(28) + "f(n + 1)" + ")".repeat(28)
        assertFails("def f(n):\n    return $nested\nf(0)", 2, "sans fin")
    }

    // MARK: Robot

    @Test fun robotCommands() = test {
        val robot = FakeRobot()
        assertNull(run("""
            robot.avance(2)
            robot.recule(secondes=1, vitesse=30)
            robot.tourne(0.5)
            robot.roule(10, -20, 3)
            robot.roule_degres(50, 50, -90)
            robot.moteur("externe", 500, 1)
            robot.demarre()
            robot.stop()
            robot.lumiere("éteinte")
            robot.lumiere("Bleu Clair")
            robot.son("reussite")
            robot.remet_a_zero("B")
        """.trimIndent(), robot).error)
        assertEquals(listOf("tank 50 50 2.0s", "tank -30 -30 1.0s", "tank 50 -50 0.5s", "tank 10 -20 3.0s", "tank 50 50 -90°",
            "motor EXT 100 1.0s", "start AB 50", "stop AB", "light off", "light lightBlue", "sound success", "reset B",
            "stopEverything"), robot.calls)
    }

    @Test fun sensors() = test {
        val robot = FakeRobot()
        robot.change {
            it.copy(color = DetectedColor.red, distance = 3.0, tiltX = 30.0, rotations = mapOf(MotorTarget.A to 12.5), buttonPressed = true)
        }
        assertEquals(listOf("rouge 3 True False", "True True False 30 12.5"), run("""
            print(robot.couleur(), robot.distance(), robot.bouton(), robot.secoue())
            print(robot.penche(), robot.penche("droite"), robot.penche("arriere"), robot.inclinaison(), robot.rotation("A"))
        """.trimIndent(), robot).output)
        assertPrints("print(robot.couleur(), robot.distance())", listOf("None 10"))
    }

    @Test fun stopInterruptsInfiniteLoopAndHardware() = test {
        for (source in listOf("while True:\n    pass", "attendre(60)", "x = 0\nwhile True:\n    x += 1\n    robot.distance()")) {
            val robot = FakeRobot()
            val runner = PythonRunner(robot)
            runner.start(source)
            delay(50)
            assertTrue(runner.state.value.isRunning)
            val start = System.nanoTime()
            runner.stop()
            assertTrue((System.nanoTime() - start) / 1e9 < 0.5)
            assertEquals(false to null, runner.state.value.let { it.isRunning to it.error })
            assertEquals("stopEverything", robot.calls.last())
        }
    }

    @Test fun currentLineIsPublishedWhileWaiting() = test {
        val runner = PythonRunner(FakeRobot())
        runner.start("x = 1\n\nattendre(10)")
        eventually { runner.state.value.line == 3 }
        runner.stop()
        assertNull(runner.state.value.line)
    }

    @Test fun lineCountAndCheck() {
        assertEquals(2, PythonRunner.lineCount("# note\n\nx = 1  # fin\n   \n    y = 2\n"))
        assertNull(PythonRunner.check("x = 1"))
        assertEquals(1, PythonRunner.check("x = (1")?.line)
    }

    // MARK: Éditeur

    @Test fun newlineAndBackspaceFollowBlocks() {
        val text = "for i in range(3):"
        val edit = CodeEditing.newline(text, 18)
        assertEquals("for i in range(3):\n    ", edit.applied(text))
        assertEquals(23, edit.cursor)
        assertEquals("a\n    ", CodeEditing.backspace("a\n      ", 8)?.applied("a\n      "))
        assertNull(CodeEditing.backspace("ab", 2))
        assertNull(CodeEditing.backspace("a\n", 2))
        assertNull(CodeEditing.backspace("", 0))
    }

    @Test fun snippets() {
        var text = "if x:"
        var cursor = 2
        fun insert(label: String): String {
            val edit = CodeEditing.insert(CodeSnippet.all.first { it.label == label }, text, cursor)
            text = edit.applied(text)
            cursor = edit.cursor
            return text
        }
        assertEquals("if x:\n    robot.avance(1)", insert("avance"))
        assertEquals(24, cursor)
        assertEquals("if x:\n    robot.avance(1)\nelse:\n    ", insert("else"))
        assertEquals("if x:\n    robot.avance(1)\nelse:\n    for i in range(3):\n        ", insert("for"))
        text = "é = "
        cursor = 4
        assertEquals("é = robot.distance()", insert("distance"))
        assertEquals(CodeSnippet.all.size, CodeSnippet.all.map { it.label }.toSet().size)
    }

    @Test fun highlights() {
        val text = "for é in 12: # oui\nrobot.son(\"bip"
        val found = CodeEditing.highlights(text)
        assertEquals(listOf("for", "in", "12", "# oui", "robot", "son", "\"bip"), found.map { text.substring(it.start, it.end) })
        assertEquals("KEYWORD KEYWORD NUMBER COMMENT BUILTIN BUILTIN STRING", found.joinToString(" ") { it.kind.name })
        assertEquals(1, CodeEditing.highlights("\"\\").size)
    }
}
