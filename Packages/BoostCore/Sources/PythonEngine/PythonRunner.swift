import BlockEngine
import Foundation

/// État d'un programme Python, pour l'affichage.
public struct PythonState: Equatable, Sendable {
    public var isRunning = false
    /// Ligne en cours, à partir de 1.
    public var line: Int?
    /// Dernières lignes affichées par `print`.
    public var output: [String] = []
    public var error: PythonError?

    public init() {}
}

/// Lance et arrête un programme Python sur un robot.
public actor PythonRunner {
    /// État partagé entre le programme et l'affichage, protégé par un verrou.
    private final class StateBox: @unchecked Sendable {
        private let lock = NSLock()
        private var value = PythonState()
        private let onChange: (@Sendable (PythonState) -> Void)?

        init(_ onChange: (@Sendable (PythonState) -> Void)?) { self.onChange = onChange }

        var state: PythonState {
            lock.lock(); defer { lock.unlock() }
            return value
        }

        func update(_ change: (inout PythonState) -> Void) {
            lock.lock()
            change(&value)
            let copy = value
            lock.unlock()
            onChange?(copy)
        }
    }

    private static let maximumOutput = 200

    private let device: RobotDevice
    private let box: StateBox
    private var runTask: Task<Void, Never>?

    /// - Parameter onStateChange: appelé avant chaque action longue, à chaque `print` et à la fin.
    public init(device: RobotDevice, onStateChange: (@Sendable (PythonState) -> Void)? = nil) {
        self.device = device
        box = StateBox(onStateChange)
    }

    public nonisolated var state: PythonState { box.state }

    /// Vérifie l'écriture d'un programme sans le lancer.
    public static func check(_ source: String) -> PythonError? {
        do {
            _ = try Parser.parse(source)
            return nil
        } catch {
            return error as? PythonError
        }
    }

    /// Lignes de code, sans les lignes vides ni les commentaires.
    public static func lineCount(of source: String) -> Int {
        source.split(whereSeparator: \.isNewline)
            .filter { line in
                let text = line.drop(while: \.isWhitespace)
                return !text.isEmpty && !text.hasPrefix("#")
            }
            .count
    }

    /// Lance le programme, après avoir arrêté une exécution en cours.
    public func start(_ source: String) async {
        await stop()
        box.update {
            $0 = PythonState()
            $0.isRunning = true
        }
        runTask = Task { [device, box] in await Self.execute(source, device, box) }
    }

    /// Arrête le programme et le matériel, et attend la fin effective.
    public func stop() async {
        guard let task = runTask else { return }
        task.cancel()
        await task.value
    }

    /// Lance le programme et attend sa fin.
    public func run(_ source: String) async {
        await start(source)
        await runTask?.value
    }

    private static func execute(_ source: String, _ device: RobotDevice, _ box: StateBox) async {
        var failure: PythonError?
        do {
            let program = try Parser.parse(source)
            // Le programme affiche sa ligne en cours seulement quand il attend : inutile de redessiner à chaque calcul.
            var currentLine: () -> Int = { 0 }
            let machine = PythonMachine(
                device: device,
                onPrint: { text in
                    box.update { state in
                        state.output.append(text)
                        if state.output.count > maximumOutput { state.output.removeFirst(state.output.count - maximumOutput) }
                    }
                },
                onWait: {
                    let line = currentLine()
                    if box.state.line != line { box.update { $0.line = line } }
                })
            currentLine = { [unowned machine] in machine.line }
            do {
                try await machine.run(program)
            } catch let error as PythonError {
                throw error
            } catch let error as CancellationError {
                throw error
            } catch {
                throw PythonError((error as? LocalizedError)?.errorDescription ?? String(describing: error), line: machine.line)
            }
        } catch let error as PythonError {
            failure = error
        } catch {
            // Arrêt demandé : rien à signaler.
        }
        await device.stopEverything()
        box.update {
            $0.isRunning = false
            $0.line = nil
            $0.error = failure
        }
    }
}
