import BlockEngine
import HubLink
import PythonEngine
import XCTest
@testable import AppCore

final class AdventureTests: XCTestCase {

    // MARK: - Construction de programmes

    private static func make(_ opcode: Opcode, _ inputs: [String: Value] = [:], _ branches: [[Block]] = []) -> Block {
        var block = BlockCatalog.makeBlock(opcode)
        for (key, value) in inputs { block.inputs[key] = value }
        if !branches.isEmpty { block.branches = branches }
        return block
    }

    private static func roll(_ left: Double, _ right: Double, _ seconds: Double = 1) -> Block {
        make(.tankRunForSeconds, ["left": .number(left), "right": .number(right), "seconds": .number(seconds)])
    }
    private static func light(_ color: LightColor) -> Block { make(.setLight, ["color": .option(color.rawValue)]) }
    private static func sound(_ sound: SoundID) -> Block { make(.playSound, ["sound": .option(sound.rawValue)]) }
    private static func wait(_ seconds: Double) -> Block { make(.wait, ["seconds": .number(seconds)]) }
    private static func times(_ count: Double, _ body: [Block]) -> Block {
        make(.repeatTimes, ["times": .number(count)], [body])
    }
    private static func start(_ port: String = "AB") -> Block { make(.motorStart, ["port": .option(port)]) }
    private static func stop(_ port: String = "AB") -> Block { make(.motorStop, ["port": .option(port)]) }
    private static func near(_ limit: Double) -> Value {
        .reporter(make(.compare, ["a": .reporter(make(.distance)), "op": .option("<"), "b": .number(limit)]))
    }
    private static func sees(_ color: DetectedColor) -> Value {
        .reporter(make(.colorIs, ["color": .option(color.rawValue)]))
    }
    private static func project(_ scripts: [Block]..., variables: [String] = []) -> Project {
        Project(name: "test", scripts: scripts.map { Script(blocks: $0) }, variables: variables)
    }

    /// Un geste du joueur : attendre, puis changer les capteurs.
    private typealias Gesture = @Sendable (inout SensorSnapshot) -> Void
    private struct Solution {
        var project: Project
        var gestures: [Gesture] = []
        init(_ project: Project, _ gestures: Gesture...) {
            self.project = project
            self.gestures = gestures
        }
    }

    private static let begin = make(.whenStarted)
    private static let button = make(.whenButton)

    /// Une solution à 3 étoiles par niveau.
    private static func solution(for id: Int) -> Solution? {
        switch id {
        case 1: return Solution(project([begin, roll(50, 50)]))
        case 2: return Solution(project([begin, roll(50, 50, 2), light(.green)]))
        case 3: return Solution(project([begin, roll(50, 50), sound(.beep), roll(-50, -50)]))
        case 4: return Solution(project([begin, roll(50, 50), roll(50, -50), roll(50, 50)]))
        case 5: return Solution(project([begin, light(.blue), wait(1), light(.red), sound(.success)]))
        case 6: return Solution(project([begin, times(4, [light(.red), wait(0.5), light(.off), wait(0.5)])]))
        case 7: return Solution(project([begin, times(3, [roll(50, 50), roll(-50, -50)])]))
        case 8: return Solution(project([begin, times(4, [roll(50, 50), roll(50, 0)])]))
        case 9: return Solution(project([begin, times(4, [light(.red), sound(.beep), light(.blue), sound(.beep)])]))
        case 10: return Solution(project([begin, times(2, [times(3, [roll(50, 50)]), sound(.doubleBeep)])]))
        case 11: return Solution(project([button, sound(.robot)]), { $0.buttonPressed = true })
        case 12: return Solution(project([make(.whenColor), light(.red)]), { $0.color = .red })
        case 13: return Solution(project([make(.whenShaken), light(.orange), sound(.error)]), { $0.shakeCount += 1 })
        case 14: return Solution(project([begin, start(), make(.waitUntil, ["condition": near(5)]), stop()]),
                                 { $0.distance = 3 })
        case 15: return Solution(project([make(.whenColor, ["color": .option("green")]), start()],
                                         [make(.whenColor, ["color": .option("red")]), stop()]),
                                 { $0.color = .green }, { $0.color = .red })
        case 16: return Solution(project([begin, make(.forever, [:], [[
            make(.ifElse, ["condition": sees(.red)], [[light(.red)], [light(.green)]]),
        ]])]), { $0.color = .red }, { $0.color = nil })
        case 17:
            let speed = Value.reporter(make(.variableValue, ["name": .variable("v")]))
            return Solution(project([begin, times(5, [
                make(.changeVariable, ["name": .variable("v"), "value": .number(20)]),
                make(.motorRunForSeconds, ["port": .option("AB"), "speed": speed]),
            ])], variables: ["v"]))
        case 18:
            let both = Value.reporter(make(.and, ["a": .reporter(make(.isButtonPressed)), "b": sees(.blue)]))
            return Solution(project([begin, make(.waitUntil, ["condition": both]), sound(.success)]),
                            { $0.color = .blue }, { $0.buttonPressed = true })
        case 19: return Solution(project([begin, make(.forever, [:], [[
            make(.ifElse, ["condition": near(4)], [[roll(-50, -50)], [roll(50, 50)]]),
        ]])]), { $0.distance = 2 })
        case 20: return Solution(project([button, start(), make(.waitUntil, ["condition": near(5)]), stop(),
                                          light(.red), roll(-50, -50), sound(.success)]),
                                 { $0.buttonPressed = true }, { $0.distance = 1 })
        default: return nil
        }
    }

    /// Joue un programme avec des gestes toutes les 0,3 s et rend la progression finale.
    private static func play(_ solution: Solution, on level: AdventureLevel) async -> MissionProgress {
        let robot = FakeRobot()
        let device = MissionDevice(base: robot)
        let interpreter = Interpreter(device: device)
        await device.begin(level)
        await interpreter.start(solution.project)
        for gesture in solution.gestures {
            try? await Task.sleep(nanoseconds: 300_000_000)
            await robot.change(gesture)
        }
        for _ in 0..<100 {
            let running = await interpreter.state.isRunning
            let progress = device.progress
            if progress.isComplete || progress.brokeRule || !running { break }
            try? await Task.sleep(nanoseconds: 50_000_000)
        }
        let progress = device.progress
        device.end()
        await interpreter.stop()
        return progress
    }

    private static func level(_ id: Int) -> AdventureLevel { AdventureCatalog.levels[id - 1] }

    private static func opcodes(in blocks: [Block]) -> Set<Opcode> {
        var result: Set<Opcode> = []
        for block in blocks {
            result.insert(block.opcode)
            for case .reporter(let child) in block.inputs.values { result.formUnion(opcodes(in: [child])) }
            for branch in block.branches { result.formUnion(opcodes(in: branch)) }
        }
        return result
    }

    // MARK: - Niveaux

    func testCatalogIsConsistent() {
        XCTAssertEqual(AdventureCatalog.levels.map(\.id), Array(1...20))
        XCTAssertEqual(AdventureCatalog.worlds.map(\.levels.count), [5, 5, 5, 5])
        for level in AdventureCatalog.levels {
            XCTAssertLessThan(level.threeStars, level.twoStars, level.title)
            XCTAssertEqual(Set(level.blocks).count, level.blocks.count, level.title)
            XCTAssertTrue(level.blocks.contains { BlockCatalog.spec(for: $0).shape == .trigger }, level.title)
        }
    }

    /// Chaque niveau est faisable à 3 étoiles avec les blocs de sa palette.
    func testEveryLevelHasAThreeStarSolution() async {
        await withTaskGroup(of: (AdventureLevel, MissionProgress).self) { group in
            for level in AdventureCatalog.levels {
                guard let solution = Self.solution(for: level.id) else {
                    XCTFail("pas de solution pour \(level.title)")
                    continue
                }
                let used = Self.opcodes(in: solution.project.scripts.flatMap(\.blocks))
                XCTAssertTrue(used.isSubset(of: level.blocks), "blocs hors palette : \(level.title)")
                let count = AdventureLevel.blockCount(of: solution.project)
                XCTAssertEqual(level.stars(forSize: count), 3, "\(level.title) : \(count) blocs")
                group.addTask { (level, await Self.play(solution, on: level)) }
            }
            for await (level, progress) in group {
                XCTAssertTrue(progress.isComplete, "\(level.id) \(level.title) : \(progress)")
            }
        }
    }

    /// Les capteurs restent au repos : un niveau à capteur ne doit pas se gagner tout seul.
    func testSensorLevelsNeedTheGesture() async {
        await withTaskGroup(of: (AdventureLevel, MissionProgress).self) { group in
            for level in AdventureCatalog.levels where level.usesSensors {
                guard var solution = Self.solution(for: level.id) else { continue }
                solution.gestures = [{ _ in }]
                let still = solution
                group.addTask {
                    let robot = FakeRobot()
                    let device = MissionDevice(base: robot)
                    let interpreter = Interpreter(device: device)
                    await device.begin(level)
                    await interpreter.start(still.project)
                    try? await Task.sleep(nanoseconds: 500_000_000)
                    let progress = device.progress
                    device.end()
                    await interpreter.stop()
                    return (level, progress)
                }
            }
            for await (level, progress) in group {
                XCTAssertFalse(progress.isComplete, level.title)
            }
        }
    }

    func testWrongProgramsFail() async {
        let backwards = await Self.play(Solution(Self.project([Self.begin, Self.roll(-50, -50)])), on: Self.level(1))
        XCTAssertFalse(backwards.isComplete)
        let tooShort = await Self.play(Solution(Self.project([Self.begin, Self.roll(50, 50, 1), Self.light(.green)])),
                                       on: Self.level(2))
        XCTAssertEqual(tooShort.completedSteps, 0)
        let wrongOrder = await Self.play(Solution(Self.project([Self.begin, Self.light(.green), Self.roll(50, 50, 2)])),
                                         on: Self.level(2))
        XCTAssertEqual(wrongOrder.completedSteps, 1)
        let noPause = await Self.play(Solution(Self.project([Self.begin, Self.light(.blue), Self.light(.red),
                                                             Self.sound(.success)])), on: Self.level(5))
        XCTAssertEqual(noPause.completedSteps, 1)
        let sameSpeed = await Self.play(Solution(Self.project([Self.begin, Self.times(5, [Self.roll(50, 50)])])),
                                        on: Self.level(17))
        XCTAssertFalse(sameSpeed.isComplete)
    }

    func testBreakingARuleLosesTheAttempt() async {
        let progress = await Self.play(Solution(Self.project([Self.begin, Self.sound(.success)])), on: Self.level(18))
        XCTAssertTrue(progress.brokeRule)
        XCTAssertFalse(progress.isComplete)
    }

    /// « Démarrer A », « démarrer B », attendre, arrêter : compte comme avancer.
    func testStartedMotorsCountAsDriving() async {
        let program = Self.project([Self.begin, Self.start("A"), Self.start("B"), Self.wait(2),
                                    Self.stop("A"), Self.stop("B"), Self.light(.green)])
        let progress = await Self.play(Solution(program), on: Self.level(2))
        XCTAssertTrue(progress.isComplete, "\(progress)")
        // Sans bloc d'arrêt, la fin du programme ferme le mouvement.
        let open = await Self.play(Solution(Self.project([Self.begin, Self.start(), Self.wait(0.3)])), on: Self.level(1))
        XCTAssertTrue(open.isComplete, "\(open)")
    }

    func testNothingCountsAfterEnd() async throws {
        let device = MissionDevice(base: FakeRobot())
        await device.begin(Self.level(1))
        try await device.startMotor(.ab, speed: 50)
        try await Task.sleep(nanoseconds: 250_000_000)
        device.end()
        await device.stopEverything()
        XCTAssertEqual(device.progress, MissionProgress())
    }

    /// Avec le faux hub complet, à travers les vrais messages du protocole.
    func testMissionThroughSimulatedHub() async throws {
        var configuration = SimulatedTransport.Configuration()
        configuration.timeScale = 0.02
        let transport = SimulatedTransport(configuration: configuration)
        let session = HubSession(transport: transport)
        await session.connect()
        for _ in 0..<500 {
            if await session.state.portID(for: .motorAB) != nil { break }
            try await Task.sleep(nanoseconds: 10_000_000)
        }
        let device = MissionDevice(base: HubDeviceAdapter(session: session, sounds: SilentSoundPlayer()))
        let interpreter = Interpreter(device: device)
        let level = Self.level(20)
        let program = try XCTUnwrap(Self.solution(for: 20)).project
        await device.begin(level)
        await interpreter.start(program)
        transport.inject(.button(true))
        try await Task.sleep(nanoseconds: 400_000_000)
        transport.inject(.distance(2))
        for _ in 0..<300 where !device.progress.isComplete {
            try await Task.sleep(nanoseconds: 10_000_000)
        }
        XCTAssertTrue(device.progress.isComplete, "\(device.progress)")
        await interpreter.stop()
    }

    // MARK: - Python

    /// Une solution à 3 étoiles par niveau Python.
    private static let codes: [Int: (code: String, gestures: [Gesture])] = [
        1: ("robot.avance(1)", []),
        2: ("robot.avance(2)\nrobot.lumiere(\"vert\")", []),
        3: ("robot.avance(1)\nrobot.son(\"bip\")\nrobot.recule(1)", []),
        4: ("robot.avance(1)\nrobot.tourne(1, -50)\nrobot.avance(1)", []),
        5: ("robot.lumiere(\"bleu\")\nattendre(1)\nrobot.lumiere(\"rouge\")\nrobot.son(\"réussite\")", []),
        6: ("for i in range(4):\n    robot.lumiere(\"rouge\")\n    attendre(0.5)\n    robot.lumiere(\"éteinte\")\n    attendre(0.5)", []),
        7: ("for i in range(3):\n    robot.avance(1)\n    robot.recule(1)", []),
        8: ("for i in range(4):\n    robot.avance(1)\n    robot.tourne(0.5)", []),
        9: ("for v in range(20, 101, 20):\n    robot.avance(1, v)", []),
        10: ("for i in range(2):\n    for j in range(3):\n        robot.avance(1)\n    robot.son(\"double bip\")", []),
        11: ("while not robot.bouton():\n    pass\nrobot.son(\"robot\")", [{ $0.buttonPressed = true }]),
        12: ("while robot.couleur() != \"rouge\":\n    pass\nrobot.lumiere(\"rouge\")", [{ $0.color = .red }]),
        13: ("while not robot.secoue():\n    pass\nrobot.lumiere(\"orange\")\nrobot.son(\"erreur\")", [{ $0.shakeCount += 1 }]),
        14: ("robot.demarre()\nwhile robot.distance() >= 5:\n    pass\nrobot.stop()", [{ $0.distance = 3 }]),
        15: ("while True:\n    if robot.couleur() == \"rouge\":\n        robot.lumiere(\"rouge\")\n    else:\n        robot.lumiere(\"vert\")",
             [{ $0.color = .red }, { $0.color = nil }]),
        16: ("def danse():\n    robot.avance(1)\n    robot.tourne(1)\n    robot.son(\"bip\")\ndanse()\nrobot.lumiere(\"rouge\")\ndanse()\nrobot.lumiere(\"bleu\")\ndanse()", []),
        17: ("couleurs = [\"rouge\", \"jaune\", \"vert\", \"bleu\", \"violet\"]\nfor c in couleurs:\n    robot.lumiere(c)\n    attendre(0.5)", []),
        18: ("while not (robot.bouton() and robot.couleur() == \"bleu\"):\n    pass\nrobot.son(\"réussite\")",
             [{ $0.color = .blue }, { $0.buttonPressed = true }]),
        19: ("while True:\n    if robot.distance() < 4:\n        robot.recule(1)\n    else:\n        robot.avance(1)", [{ $0.distance = 2 }]),
        20: ("while not robot.bouton():\n    pass\nrobot.demarre()\nwhile robot.distance() >= 5:\n    pass\nrobot.stop()\nrobot.lumiere(\"rouge\")\nrobot.recule(1)\nrobot.son(\"réussite\")",
             [{ $0.buttonPressed = true }, { $0.distance = 1 }]),
    ]

    private static func play(_ code: String, _ gestures: [Gesture], on level: AdventureLevel) async -> (MissionProgress, PythonError?) {
        let robot = FakeRobot()
        let device = MissionDevice(base: robot)
        let runner = PythonRunner(device: device)
        await device.begin(level)
        await runner.start(code)
        for gesture in gestures {
            try? await Task.sleep(nanoseconds: 300_000_000)
            await robot.change(gesture)
        }
        for _ in 0..<100 {
            let running = runner.state.isRunning
            let progress = device.progress
            if progress.isComplete || progress.brokeRule || !running { break }
            try? await Task.sleep(nanoseconds: 50_000_000)
        }
        let progress = device.progress
        device.end()
        await runner.stop()
        return (progress, runner.state.error)
    }

    func testEveryPythonLevelHasAThreeStarSolution() async throws {
        XCTAssertEqual(PythonCatalog.levels.map(\.id), Array(1...20))
        XCTAssertEqual(PythonCatalog.worlds.map(\.levels.count), [5, 5, 5, 5])
        for level in PythonCatalog.levels {
            let solution = try XCTUnwrap(Self.codes[level.id], level.title)
            let count = PythonRunner.lineCount(of: solution.code)
            XCTAssertEqual(level.stars(forSize: count), 3, "\(level.title) : \(count) lignes")
            XCTAssertLessThan(level.threeStars, level.twoStars, level.title)
        }
        await withTaskGroup(of: (AdventureLevel, MissionProgress, PythonError?).self) { group in
            for level in PythonCatalog.levels {
                guard let solution = Self.codes[level.id] else { continue }
                group.addTask {
                    let (progress, error) = await Self.play(solution.code, solution.gestures, on: level)
                    return (level, progress, error)
                }
            }
            for await (level, progress, error) in group {
                XCTAssertTrue(progress.isComplete, "\(level.id) \(level.title) : \(progress)")
                XCTAssertNil(error, level.title)
            }
        }
    }

    private static let englishWords = [
        ("avance", "forward"), ("recule", "backward"), ("tourne", "turn"), ("lumiere", "light"), (".son(", ".sound("),
        ("attendre", "wait"), ("demarre", "start"), ("bouton", "button"), ("secoue", "shaken"), ("couleurs", "colors"),
        ("couleur", "color"), ("danse", "dance"), ("double bip", "double beep"), ("\"bip", "\"beep"),
        ("réussite", "success"), ("erreur", "error"), ("éteinte", "off"), ("rouge", "red"), ("jaune", "yellow"),
        ("vert", "green"), ("bleu", "blue"),
        ("violet", "purple"),
    ]

    /// Les mêmes programmes écrits en anglais, app en anglais.
    func testEveryPythonLevelCanBeSolvedInEnglish() async {
        AppLanguage.current = .english
        defer { AppLanguage.current = .french }
        await withTaskGroup(of: (AdventureLevel, MissionProgress, PythonError?).self) { group in
            for level in PythonCatalog.levels {
                guard let solution = Self.codes[level.id] else { continue }
                let code = Self.englishWords.reduce(solution.code) { $0.replacingOccurrences(of: $1.0, with: $1.1) }
                group.addTask {
                    let (progress, error) = await Self.play(code, solution.gestures, on: level)
                    return (level, progress, error)
                }
            }
            for await (level, progress, error) in group {
                XCTAssertTrue(progress.isComplete, "\(level.id) \(level.title) : \(progress)")
                XCTAssertNil(error, level.title)
            }
        }
    }

    /// Le texte de départ ne gagne jamais, et s'exécute sans erreur sauf s'il reste une ligne à compléter.
    func testPythonStarterCodeDoesNotWin() async {
        await withTaskGroup(of: (AdventureLevel, MissionProgress).self) { group in
            for level in PythonCatalog.levels where level.id != 11 {
                group.addTask { (level, await Self.play(level.starterCode, [], on: level).0) }
            }
            for await (level, progress) in group { XCTAssertFalse(progress.isComplete, level.title) }
        }
    }

    // MARK: - Progression

    func testUnlockingAndBestScore() {
        var progress = AdventureProgress()
        XCTAssertTrue(progress.isUnlocked(Self.level(1)))
        XCTAssertFalse(progress.isUnlocked(Self.level(2)))
        progress.record(3, for: Self.level(1))
        progress.record(1, for: Self.level(1))
        XCTAssertEqual(progress.stars(for: Self.level(1)), 3)
        XCTAssertTrue(progress.isUnlocked(Self.level(2)))
        XCTAssertEqual(AdventureTrack.blocks.currentLevel(progress).id, 2)
        for level in AdventureCatalog.levels { progress.record(2, for: level) }
        XCTAssertEqual(AdventureTrack.blocks.currentLevel(progress).id, 20)
        XCTAssertEqual(progress.totalStars, 41)
        XCTAssertNil(AdventureTrack.blocks.level(after: Self.level(20)))
    }

    func testStoreKeepsProgressAndPrograms() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent("adv-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: directory) }
        let store = AdventureStore(track: .blocks, directory: directory)
        XCTAssertEqual(store.loadProgress(), AdventureProgress())
        var progress = AdventureProgress()
        progress.record(2, for: Self.level(1))
        try store.save(progress)

        var program = store.program(for: Self.level(3))
        XCTAssertEqual(program.scripts.first?.blocks.first?.opcode, .whenStarted)
        program.scripts[0].blocks.append(Self.light(.red))
        try store.programs.save(program)

        let reopened = AdventureStore(track: .blocks, directory: directory)
        XCTAssertEqual(reopened.loadProgress(), progress)
        XCTAssertEqual(reopened.program(for: Self.level(3)).scripts, program.scripts)
        XCTAssertNotEqual(reopened.program(for: Self.level(4)).id, program.id)

        let python = AdventureStore(track: .python, directory: directory.appendingPathComponent("py"))
        let level = PythonCatalog.levels[5]
        var code = python.code(for: level)
        XCTAssertEqual(code.code, level.starterCode)
        code.code = "robot.avance(1)"
        try python.codes.save(code)
        XCTAssertEqual(python.code(for: level).code, "robot.avance(1)")
    }
}

/// Robot muet et rapide, dont les capteurs se règlent à la main.
private actor FakeRobot: RobotDevice {
    private var snapshot = SensorSnapshot()

    func change(_ body: @Sendable (inout SensorSnapshot) -> Void) { body(&snapshot) }
    private func pause() async throws { try await Task.sleep(nanoseconds: 10_000_000) }

    func runMotor(_ target: MotorTarget, speed: Int, seconds: Double) async throws { try await pause() }
    func runMotor(_ target: MotorTarget, speed: Int, degrees: Int) async throws { try await pause() }
    func runTank(left: Int, right: Int, seconds: Double) async throws { try await pause() }
    func runTank(left: Int, right: Int, degrees: Int) async throws { try await pause() }
    func startMotor(_ target: MotorTarget, speed: Int) async throws {}
    func stopMotor(_ target: MotorTarget) async throws {}
    func resetRotation(_ target: MotorTarget) async throws {}
    func setLight(_ color: LightColor) async throws {}
    func playSound(_ sound: SoundID) async throws { try await pause() }
    func stopEverything() async {}
    func sensors() async -> SensorSnapshot { snapshot }
}
