import AppCore
import BlockEngine
import HubLink
import Observation
import PythonEngine
import SwiftUI

/// État partagé de l'app : connexion au hub (réel ou simulé) et exécution des programmes.
@MainActor
@Observable
final class AppModel {

    enum HubMode: String, CaseIterable, Identifiable {
        case real
        case simulated

        var id: String { rawValue }
        var title: String { self == .real ? tr("Hub réel", "Real hub") : "Simulation" }
    }

    /// Tentative en cours dans un niveau du mode Aventures.
    enum MissionStatus: Equatable {
        case running(MissionProgress)
        case failed(MissionProgress)
        case succeeded(stars: Int)
    }

    private(set) var mode: HubMode
    private(set) var hub = HubState()
    private(set) var execution = ExecutionState()
    private(set) var python = PythonState()
    private(set) var mission: MissionStatus?
    private(set) var log: [HubLogEntry] = []
    private(set) var simulatorLog: [String] = []

    @ObservationIgnored private var session: HubSession!
    @ObservationIgnored private var interpreter: Interpreter!
    @ObservationIgnored private var pythonRunner: PythonRunner!
    @ObservationIgnored private var missionDevice: MissionDevice!
    @ObservationIgnored private var missionTask: Task<Void, Never>?
    @ObservationIgnored private var simulated: SimulatedTransport?
    @ObservationIgnored private var listeners: [Task<Void, Never>] = []
    @ObservationIgnored private let sounds = SoundPlayer()

    init() {
        #if targetEnvironment(simulator)
        mode = .simulated
        #else
        mode = .real
        #endif
        rebuild()
    }

    // MARK: - Connexion

    func setMode(_ newMode: HubMode) {
        guard newMode != mode else { return }
        clearMission()
        let oldSession = session
        let oldInterpreter = interpreter
        let oldPython = pythonRunner
        mode = newMode
        rebuild()
        Task {
            await oldInterpreter?.stop()
            await oldPython?.stop()
            await oldSession?.disconnect()
        }
    }

    func connect() {
        let session = session
        Task { await session?.connect() }
    }

    func disconnect() {
        let session = session
        Task { await session?.disconnect() }
    }

    /// Vrai pendant la recherche ou la connexion.
    var isConnecting: Bool {
        switch hub.connection {
        case .scanning, .connecting, .reconnecting: return true
        case .idle, .unavailable, .connected: return false
        }
    }

    var connectionText: String {
        switch hub.connection {
        case .idle: return tr("Non connecté", "Not connected")
        case .unavailable(let reason): return reason
        case .scanning: return tr("Recherche du hub…", "Looking for the hub…")
        case .connecting: return tr("Connexion…", "Connecting…")
        case .connected(let name): return mode == .simulated ? tr("Hub simulé", "Simulated hub") : name
        case .reconnecting: return tr("Reconnexion…", "Reconnecting…")
        }
    }

    // MARK: - Exécution

    func run(_ project: Project) {
        let interpreter = interpreter
        Task { await interpreter?.start(project) }
    }

    func run(python code: String) {
        let runner = pythonRunner
        Task { await runner?.start(code) }
    }

    func stop() {
        clearMission()
        let interpreter = interpreter
        let runner = pythonRunner
        Task {
            await interpreter?.stop()
            await runner?.stop()
        }
    }

    /// Oublie la sortie et l'erreur du dernier programme Python.
    func clearPythonOutput() {
        guard !python.isRunning else { return }
        python = PythonState()
    }

    // MARK: - Aventures

    /// Façon de piloter un programme, en blocs ou en Python.
    private struct ProgramControl: Sendable {
        var start: @Sendable () async -> Void
        var stop: @Sendable () async -> Void
        var isRunning: @Sendable () async -> Bool
    }

    /// Lance le programme d'un niveau en blocs et juge la mission pendant qu'il tourne.
    func run(_ project: Project, for level: AdventureLevel) {
        guard let interpreter else { return }
        attempt(level, size: AdventureLevel.blockCount(of: project),
                ProgramControl(start: { await interpreter.start(project) }, stop: { await interpreter.stop() },
                               isRunning: { await interpreter.state.isRunning }))
    }

    /// Même chose pour un niveau Python.
    func run(python code: String, for level: AdventureLevel) {
        guard let runner = pythonRunner else { return }
        attempt(level, size: PythonRunner.lineCount(of: code),
                ProgramControl(start: { await runner.start(code) }, stop: { await runner.stop() },
                               isRunning: { runner.state.isRunning }))
    }

    private func attempt(_ level: AdventureLevel, size: Int, _ program: ProgramControl) {
        clearMission()
        guard let device = missionDevice else { return }
        let stars = level.stars(forSize: size)
        mission = .running(MissionProgress())
        missionTask = Task { [weak self, sounds] in
            await program.stop()
            guard !Task.isCancelled else { return }
            await device.begin(level)
            guard !Task.isCancelled else { return }
            await program.start()
            while !Task.isCancelled {
                // L'état est lu avant la progression : un programme fini a déjà tout signalé.
                let isRunning = await program.isRunning()
                guard !Task.isCancelled else { break }
                let progress = device.progress
                if progress.isComplete {
                    device.end()
                    self?.mission = .succeeded(stars: stars)
                    // Laisse voir la dernière action avant de tout arrêter.
                    try? await Task.sleep(nanoseconds: 800_000_000)
                    guard !Task.isCancelled else { return }
                    await program.stop()
                    await sounds.play(.success)
                    return
                }
                if progress.brokeRule || !isRunning {
                    device.end()
                    self?.mission = .failed(progress)
                    await program.stop()
                    return
                }
                if self?.mission != .running(progress) { self?.mission = .running(progress) }
                try? await Task.sleep(nanoseconds: 80_000_000)
            }
            // Arrêté pendant le démarrage : le programme ne doit pas continuer seul.
            await program.stop()
        }
    }

    /// Abandonne la tentative : rien de ce qui suit ne compte.
    private func clearMission() {
        missionTask?.cancel()
        missionTask = nil
        missionDevice?.end()
        mission = nil
    }

    // MARK: - Simulation

    func inject(_ injection: SimulatedTransport.Injection) {
        simulated?.inject(injection)
    }

    /// Simule une secousse : un aller-retour brusque de l'inclinaison.
    func simulateShake(restingX: Int, restingY: Int) {
        guard let simulated else { return }
        simulated.inject(.tilt(x: restingX + 45, y: restingY))
        Task {
            try? await Task.sleep(nanoseconds: 120_000_000)
            simulated.inject(.tilt(x: restingX, y: restingY))
        }
    }

    /// Simule un appui bref sur le bouton du hub.
    func simulateButtonPress() {
        guard let simulated else { return }
        simulated.inject(.button(true))
        Task {
            try? await Task.sleep(nanoseconds: 300_000_000)
            simulated.inject(.button(false))
        }
    }

    func clearLogs() {
        log.removeAll()
        simulatorLog.removeAll()
    }

    // MARK: - Construction

    /// Crée transport, session et interpréteur pour le mode courant.
    private func rebuild() {
        listeners.forEach { $0.cancel() }
        listeners.removeAll()
        hub = HubState()
        execution = ExecutionState()

        let transport: HubTransport
        switch mode {
        case .simulated:
            let fake = SimulatedTransport()
            simulated = fake
            transport = fake
        case .real:
            simulated = nil
            transport = BLETransport()
        }

        let session = HubSession(transport: transport)
        self.session = session

        // Les états d'exécution passent par un flux pour arriver dans l'ordre.
        let (executionStates, continuation) = AsyncStream<ExecutionState>.makeStream()
        let device = MissionDevice(base: HubDeviceAdapter(session: session, sounds: sounds))
        missionDevice = device
        interpreter = Interpreter(device: device) { state in
            continuation.yield(state)
        }

        // Seul l'état le plus récent compte : la sortie complète est dedans.
        let (pythonStates, pythonContinuation) = AsyncStream<PythonState>.makeStream(bufferingPolicy: .bufferingNewest(1))
        python = PythonState()
        pythonRunner = PythonRunner(device: device) { state in
            pythonContinuation.yield(state)
        }

        let hubStates = session.states()
        let entries = session.log.stream()
        listeners.append(Task { [weak self] in
            for await state in hubStates { self?.hub = state }
        })
        listeners.append(Task { [weak self] in
            for await state in executionStates { self?.execution = state }
        })
        listeners.append(Task { [weak self] in
            for await state in pythonStates { self?.python = state }
        })
        listeners.append(Task { [weak self] in
            for await entry in entries { self?.append(entry) }
        })
        if let simulated {
            let lines = simulated.commandLog.stream()
            listeners.append(Task { [weak self] in
                for await line in lines { self?.appendSimulator(line) }
            })
        }
    }

    private func append(_ entry: HubLogEntry) {
        log.append(entry)
        if log.count > 200 { log.removeFirst(log.count - 200) }
    }

    private func appendSimulator(_ line: String) {
        simulatorLog.append(line)
        if simulatorLog.count > 200 { simulatorLog.removeFirst(simulatorLog.count - 200) }
    }
}
