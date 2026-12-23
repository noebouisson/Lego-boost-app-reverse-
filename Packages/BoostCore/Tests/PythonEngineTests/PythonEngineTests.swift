import BlockEngine
import Localization
import XCTest
@testable import PythonEngine

final class PythonEngineTests: XCTestCase {

    private func run(_ source: String, on robot: FakeRobot = FakeRobot()) async -> PythonState {
        let runner = PythonRunner(device: robot)
        await runner.run(source)
        return runner.state
    }

    private func assertPrints(_ source: String, _ expected: [String], file: StaticString = #filePath, line: UInt = #line) async {
        let state = await run(source)
        XCTAssertNil(state.error, "\(state.error?.errorDescription ?? "")", file: file, line: line)
        XCTAssertEqual(state.output, expected, file: file, line: line)
    }

    private func assertFails(_ source: String, line: Int, _ part: String, file: StaticString = #filePath, at: UInt = #line) async {
        let state = await run(source)
        XCTAssertEqual(state.error?.line, line, source, file: file, line: at)
        XCTAssertTrue(state.error?.message.contains(part) == true, "\(state.error?.message ?? "aucune erreur")", file: file, line: at)
        XCTAssertFalse(state.isRunning, file: file, line: at)
    }

    // MARK: - Langage

    func testArithmeticMatchesPython() async {
        await assertPrints("""
        print(7 / 2, 7 // 2, -7 // 2, 7 % 3, -7 % 3, 7 % -3)
        print(2 ** 10, 2 ** -1, -2 ** 2, 1 + 2 * 3, (1 + 2) * 3)
        print(1.5 + 1, 10 / 5, 7.5 // 2, 0.1 + 0.2)
        print("a" * 3, "a" + "b", [1] * 2 + [3])
        print(True + 1, abs(-3), round(2.5), round(3.14159, 2), int(-3.9), float(2))
        """, ["3.5 3 -4 1 2 -2", "1024 0.5 -4 7 9", "2.5 2.0 3.0 0.30000000000000004", "aaa ab [1, 1, 3]", "2 3 2 3.14 -3 2.0"])
    }

    func testConditionsAndLogic() async {
        await assertPrints("""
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
        """, ["moyen", "True False False oui 0", "True False True False", "impair"])
    }

    func testLoops() async {
        await assertPrints("""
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
        """, ["12", "-3", "5 a", "5 b", "3 a", "3 b", "1 a", "1 b", "3", "7"])
    }

    func testFunctionsAndScopes() async {
        await assertPrints("""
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
        """, ["11 3628800 None"])
    }

    func testListsAndText() async {
        await assertPrints("""
        l = [3, 1, 2]
        l.append(0)
        l[0] = 9
        a, b = l[-1], l[1:3]
        l.sort()
        print(l, a, b, len(l), l.pop(), sum(l), max(l), sorted([2, 1]))
        nom = "Zoé"
        print(f"Salut {nom.upper()} : {len(nom) + 1} et {2 / 3:.2f} {{ok}}")
        print("a\\nb", 'l\\'eau', str(4) + "!", "a b".split())
        a, b = b, a
        print(a, b, [
            1,
            2,  # fin
        ])
        """, ["[0, 1, 2] 0 [1, 2] 4 9 3 2 [1, 2]", "Salut ZOÉ : 4 et 0.67 {ok}", "a\nb l'eau 4! ['a', 'b']",
              "[1, 2] 0 [1, 2]"])
    }

    // MARK: - Erreurs

    func testSyntaxErrors() async {
        await assertFails("x = 1\nif x == 1\n    print(x)", line: 2, "il manque « : »")
        await assertFails("for i in range(3):\nprint(i)", line: 2, "4 espaces")
        await assertFails("if 1 = 1:\n    pass", line: 1, "==")
        await assertFails("print(\"a)", line: 1, "guillemet")
        await assertFails("print((1)\nprint(2)", line: 1, "refermée")
        await assertFails("print(1))", line: 1, "en trop")
        await assertFails("import time", line: 1, "import")
        await assertFails("  x = 1", line: 1, "décalée")
        await assertFails("if True:\n    x = 1\n  y = 2", line: 3, "décalage")
        await assertFails("else:\n    pass", line: 1, "if")
        await assertFails("break", line: 1, "boucle")
        await assertFails("x = [i for i in range(3)]", line: 1, "plusieurs lignes")
        await assertFails("x = ", line: 1, "manque une valeur")
        await assertFails("3 = x", line: 1, "variable")
        await assertFails("x = 1 $ 2", line: 1, "« $ »")
        await assertFails(String(repeating: "(", count: 5000) + "1" + String(repeating: ")", count: 5000), line: 1, "imbriquées")
    }

    func testRuntimeErrors() async {
        await assertFails("x = 1\n\nprint(y)", line: 3, "je ne connais pas « y »")
        await assertFails("compteur = 1\nprint(conteur)", line: 2, "Tu voulais dire « compteur »")
        await assertFails("robot.avanse(1)", line: 1, "« avance »")
        await assertFails("robot.avance", line: 1, "parenthèses")
        await assertFails("avance(1)", line: 1, "robot.avance")
        await assertFails("print(1 / 0)", line: 1, "zéro")
        await assertFails("print(\"a\" + 1)", line: 1, "str(")
        await assertFails("l = [1]\nprint(l[3])", line: 2, "la case 3")
        await assertFails("def f(n):\n    return f(n)\nf(1)", line: 2, "sans fin")
        await assertFails("n = 1\ndef f():\n    n += 1\nf()", line: 3, "global n")
        await assertFails("def f(a):\n    pass\nf()", line: 3, "« a »")
        await assertFails("robot.lumiere(\"vrt\")", line: 1, "\"vert\"")
        await assertFails("robot.avance(\"vite\")", line: 1, "un nombre")
        await assertFails("robot.avance(durée=1)", line: 1, "durée")
        await assertFails("x = 9223372036854775807 + 1", line: 1, "trop grand")
        await assertFails("x = \"a\" * 1000000000", line: 1, "trop long")
        await assertFails("x = 2.0 ** 5000", line: 1, "trop grand")
        await assertFails("x = int(1e3)", line: 1, "chiffre")
        await assertFails("for i in 3:\n    pass", line: 1, "range")
        await assertFails("robot = 1", line: 1, "déjà pris")
    }

    /// Des programmes extrêmes donnent un message, jamais un plantage.
    func testExtremeProgramsStaySafe() async {
        await assertPrints("a = [1]\na.append(a)\nprint(len(str(a)) > 0, a == a)", ["True True"])
        await assertFails("a = []\nwhile True:\n    a = [a]", line: 3, "les unes dans les autres")
        await assertFails("a = [1]\nwhile True:\n    a += a", line: 3, "trop longue")
        await assertPrints("m = -9223372036854775807 - 1\nprint(m % -1)", ["0"])
        await assertFails("m = -9223372036854775807 - 1\nprint(m // -1)", line: 2, "trop grand")
        await assertFails("m = -9223372036854775807 - 1\nprint(abs(m))", line: 2, "trop grand")
        await assertPrints("robot.avance(1, 10 ** 18)\nrobot.stop()\nprint([1, 2, 3][-10:10])", ["[1, 2, 3]"])
    }

    // MARK: - Robot

    func testRobotCommands() async {
        let robot = FakeRobot()
        let state = await run("""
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
        """, on: robot)
        XCTAssertNil(state.error)
        let calls = await robot.calls
        XCTAssertEqual(calls, ["tank 50 50 2.0s", "tank -30 -30 1.0s", "tank 50 -50 0.5s", "tank 10 -20 3.0s",
                               "tank 50 50 -90°", "motor EXT 100 1.0s", "start AB 50", "stop AB", "light off",
                               "light lightBlue", "sound success", "reset B", "stopEverything"])
    }

    func testSensors() async {
        let robot = FakeRobot()
        await robot.change { $0.color = .red; $0.distance = 3; $0.tiltX = 30; $0.rotations[.a] = 12.5; $0.buttonPressed = true }
        let state = await run("""
        print(robot.couleur(), robot.distance(), robot.bouton(), robot.secoue())
        print(robot.penche(), robot.penche("droite"), robot.penche("arriere"), robot.inclinaison(), robot.rotation("A"))
        """, on: robot)
        XCTAssertEqual(state.output, ["rouge 3 True False", "True True False 30 12.5"])
        await assertPrints("print(robot.couleur(), robot.distance())", ["None 10"])
    }

    func testStopInterruptsInfiniteLoopAndHardware() async throws {
        for source in ["while True:\n    pass", "attendre(60)", "x = 0\nwhile True:\n    x += 1\n    robot.distance()"] {
            let robot = FakeRobot()
            let runner = PythonRunner(device: robot)
            await runner.start(source)
            try await Task.sleep(nanoseconds: 50_000_000)
            XCTAssertTrue(runner.state.isRunning)
            let start = Date()
            await runner.stop()
            XCTAssertLessThan(Date().timeIntervalSince(start), 0.5)
            XCTAssertFalse(runner.state.isRunning)
            XCTAssertNil(runner.state.error)
            let last = await robot.calls.last
            XCTAssertEqual(last, "stopEverything")
        }
    }

    func testCurrentLineIsPublishedWhileWaiting() async throws {
        let runner = PythonRunner(device: FakeRobot())
        await runner.start("x = 1\n\nattendre(10)")
        try await Task.sleep(nanoseconds: 100_000_000)
        XCTAssertEqual(runner.state.line, 3)
        await runner.stop()
        XCTAssertNil(runner.state.line)
    }

    func testLineCount() {
        XCTAssertEqual(PythonRunner.lineCount(of: "# note\n\nx = 1  # fin\n   \n    y = 2\n"), 2)
        XCTAssertNil(PythonRunner.check("x = 1"))
        XCTAssertEqual(PythonRunner.check("x = (1")?.line, 1)
    }

    // MARK: - Éditeur

    func testNewlineAndBackspaceFollowBlocks() {
        let text = "for i in range(3):"
        let edit = CodeEditing.newline(in: text, selection: NSRange(location: 18, length: 0))
        XCTAssertEqual(edit.applied(to: text), "for i in range(3):\n    ")
        XCTAssertEqual(edit.cursor, 23)
        let back = CodeEditing.backspace(in: "a\n      ", selection: NSRange(location: 8, length: 0))
        XCTAssertEqual(back?.applied(to: "a\n      "), "a\n    ")
        XCTAssertNil(CodeEditing.backspace(in: "ab", selection: NSRange(location: 2, length: 0)))
        XCTAssertNil(CodeEditing.backspace(in: "a\n", selection: NSRange(location: 2, length: 0)))
    }

    func testSnippets() throws {
        func snippet(_ label: String) throws -> CodeSnippet { try XCTUnwrap(CodeSnippet.all.first { $0.label == label }) }
        var text = "if x:"
        var edit = CodeEditing.insert(try snippet("avance"), in: text, selection: NSRange(location: 2, length: 0))
        text = edit.applied(to: text)
        XCTAssertEqual(text, "if x:\n    robot.avance(1)")
        XCTAssertEqual(edit.cursor, 24)
        edit = CodeEditing.insert(try snippet("else"), in: text, selection: NSRange(location: edit.cursor, length: 0))
        text = edit.applied(to: text)
        XCTAssertEqual(text, "if x:\n    robot.avance(1)\nelse:\n    ")
        edit = CodeEditing.insert(try snippet("for"), in: text, selection: NSRange(location: edit.cursor, length: 0))
        text = edit.applied(to: text)
        XCTAssertEqual(text, "if x:\n    robot.avance(1)\nelse:\n    for i in range(3):\n        ")
        edit = CodeEditing.insert(try snippet("distance"), in: "é = ", selection: NSRange(location: 4, length: 0))
        XCTAssertEqual(edit.applied(to: "é = "), "é = robot.distance()")
        XCTAssertEqual(Set(CodeSnippet.all.map(\.id)).count, CodeSnippet.all.count)
    }

    func testHighlights() {
        let text = "for é in 12: # oui\nrobot.son(\"bip"
        let found = CodeEditing.highlights(in: text).map { ((text as NSString).substring(with: $0.range), $0.kind) }
        XCTAssertEqual(found.map(\.0), ["for", "in", "12", "# oui", "robot", "son", "\"bip"])
        XCTAssertEqual(found.map(\.1), [.keyword, .keyword, .number, .comment, .builtin, .builtin, .string])
        XCTAssertEqual(CodeEditing.highlights(in: "\"\\").count, 1)
    }

    // MARK: - Anglais

    private static let englishProgram = """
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
        """

    func testEnglishCommandsWorkInBothLanguages() async {
        defer { AppLanguage.current = .french }
        for language in AppLanguage.allCases {
            AppLanguage.current = language
            let robot = FakeRobot()
            let state = await run(Self.englishProgram, on: robot)
            XCTAssertNil(state.error, state.error?.message ?? "")
            XCTAssertEqual(state.output, ["3"])
            let calls = await robot.calls
            XCTAssertEqual(calls, ["tank 50 50 2.0s", "tank -30 -30 1.0s", "tank 50 -50 0.5s", "tank 10 -20 3.0s", "tank 50 50 -90°",
                                   "motor EXT 100 1.0s", "start A 50", "stop AB", "light off", "light lightBlue",
                                   "sound doubleBeep", "reset B", "stopEverything"])
        }
    }

    /// Un programme écrit avant le mode anglais marche encore quand l'app passe en anglais.
    func testFrenchProgramsKeepWorkingInEnglish() async {
        AppLanguage.current = .english
        defer { AppLanguage.current = .french }
        let robot = FakeRobot()
        await robot.change {
            $0.color = .red
            $0.tiltX = 30
        }
        let state = await run("""
        robot.avance(secondes=1, vitesse=20)
        robot.lumiere("éteinte")
        robot.moteur("externe", 10, 1)
        attendre(0)
        print(robot.couleur(), robot.color(), robot.penche("droite"), robot.tilted("right"), robot.tilt("left-right"), hasard(1, 1))
        """, on: robot)
        XCTAssertNil(state.error, state.error?.message ?? "")
        XCTAssertEqual(state.output, ["rouge red True True 30 1"])
        let calls = await robot.calls
        XCTAssertEqual(calls, ["tank 20 20 1.0s", "light off", "motor EXT 10 1.0s", "stopEverything"])
    }

    func testVariablesMayUseEnglishNames() async {
        await assertPrints("wait = 5\nrandom = 7\nprint(wait, random)", ["5 7"])
    }

    func testErrorsAreInEnglish() async {
        AppLanguage.current = .english
        defer { AppLanguage.current = .french }
        func check(_ source: String, _ expected: String, line: UInt = #line) async {
            let state = await run(source)
            XCTAssertEqual(state.error?.errorDescription, expected, line: line)
        }
        await check("robot.forwad(1)", "Line 1: “forwad” does not exist for the robot. Did you mean “forward”?")
        await check("counter = 1\nprint(conter)", "Line 2: I don't know “conter”. Did you mean “counter”?")
        await check("forward(1)", "Line 1: write “robot.forward” to talk to the robot.")
        await check("robot.forward(1, 2, 3)", "Line 1: “forward” accepts at most 2 values, and you give 3.")
        await check("robot.forward(sped=2)", "Line 1: “forward” has no value called “sped”. Did you mean “speed”?")
        await check("robot.forward(1, seconds=2)", "Line 1: “seconds” is given twice.")
        await check("robot.forward(1, \"a\")", "Line 1: “speed” must be a number, not a text.")
        await check("a = [1, 2]\nprint(a[4])", "Line 2: position 4 does not exist: there are 2 items, and we count from 0.")
        await assertFails("robot.light(\"gren\")", line: 1, "the color “gren” does not exist. Possible choices: \"red\", \"orange\"")
        await assertFails("for i in range(3)\n    print(i)", line: 1, "“:” is missing at the end of the “for” line.")
    }

    /// Les noms Python sont écrits à part des étiquettes des blocs : ils doivent rester d'accord.
    func testPythonNamesMatchTheBlocks() {
        defer { AppLanguage.current = .french }
        for language in AppLanguage.allCases {
            AppLanguage.current = language
            XCTAssertEqual(PythonLibrary.lights.map { BlockOption($0.value.rawValue, $0.name) }, BlockCatalog.lightColorOptions)
            XCTAssertEqual(PythonLibrary.sounds.map { BlockOption($0.value.rawValue, $0.name) }, BlockCatalog.soundOptions)
            XCTAssertEqual(PythonLibrary.colors.map { BlockOption($0.value.rawValue, $0.name) }, BlockCatalog.detectedColorOptions)
        }
    }

    func testEnglishHighlights() {
        let text = "robot.forward(wait)\nforward"
        let found = CodeEditing.highlights(in: text).map { (text as NSString).substring(with: $0.range) }
        XCTAssertEqual(found, ["robot", "forward", "wait"])
    }
}

private actor FakeRobot: RobotDevice {
    private(set) var calls: [String] = []
    private var snapshot = SensorSnapshot()

    func change(_ body: @Sendable (inout SensorSnapshot) -> Void) { body(&snapshot) }
    func runMotor(_ target: MotorTarget, speed: Int, seconds: Double) async throws { calls.append("motor \(target.rawValue) \(speed) \(seconds)s") }
    func runMotor(_ target: MotorTarget, speed: Int, degrees: Int) async throws { calls.append("motor \(target.rawValue) \(speed) \(degrees)°") }
    func runTank(left: Int, right: Int, seconds: Double) async throws { calls.append("tank \(left) \(right) \(seconds)s") }
    func runTank(left: Int, right: Int, degrees: Int) async throws { calls.append("tank \(left) \(right) \(degrees)°") }
    func startMotor(_ target: MotorTarget, speed: Int) async throws { calls.append("start \(target.rawValue) \(speed)") }
    func stopMotor(_ target: MotorTarget) async throws { calls.append("stop \(target.rawValue)") }
    func resetRotation(_ target: MotorTarget) async throws { calls.append("reset \(target.rawValue)") }
    func setLight(_ color: LightColor) async throws { calls.append("light \(color.rawValue)") }
    func playSound(_ sound: SoundID) async throws { calls.append("sound \(sound.rawValue)") }
    func stopEverything() async { calls.append("stopEverything") }
    func sensors() async -> SensorSnapshot { snapshot }
}
