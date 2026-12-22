import BlockEngine
import Foundation

/// Enveloppe un robot (réel ou simulé) et observe les commandes pour juger une mission.
/// Sans mission en cours, elle transmet tout sans rien observer.
public final class MissionDevice: RobotDevice, @unchecked Sendable {

    /// Mouvement sans durée, ouvert par « démarrer moteur » et fermé par la commande suivante.
    private struct OpenDrive {
        var left: Int
        var right: Int
        var start: TimeInterval
        var sensors: SensorSnapshot
    }

    /// Un mouvement plus court est un passage entre deux commandes (A puis B), pas une action.
    static let shortestOpenDrive: TimeInterval = 0.15

    private let base: RobotDevice
    private let lock = NSLock()
    private var tracker: MissionTracker?
    private var openDrive: OpenDrive?

    public init(base: RobotDevice) {
        self.base = base
    }

    // MARK: - Mission

    /// Commence à observer. À appeler juste avant de lancer le programme.
    public func begin(_ level: AdventureLevel) async {
        let shakes = await base.sensors().shakeCount
        locked {
            tracker = MissionTracker(level: level, shakesAtStart: shakes, startedAt: Self.now())
            openDrive = nil
        }
    }

    /// Arrête d'observer : les commandes suivantes ne comptent plus.
    public func end() {
        locked {
            tracker = nil
            openDrive = nil
        }
    }

    public var progress: MissionProgress {
        locked { tracker?.progress ?? MissionProgress() }
    }

    // MARK: - RobotDevice

    public func runMotor(_ target: MotorTarget, speed: Int, seconds: Double) async throws {
        try await timed(target, left: speed, right: speed, seconds: seconds) {
            try await base.runMotor(target, speed: speed, seconds: seconds)
        }
    }

    public func runMotor(_ target: MotorTarget, speed: Int, degrees: Int) async throws {
        let signed = degrees < 0 ? -speed : speed
        try await timed(target, left: signed, right: signed, seconds: nil) {
            try await base.runMotor(target, speed: speed, degrees: degrees)
        }
    }

    public func runTank(left: Int, right: Int, seconds: Double) async throws {
        try await timed(.ab, left: left, right: right, seconds: seconds) {
            try await base.runTank(left: left, right: right, seconds: seconds)
        }
    }

    public func runTank(left: Int, right: Int, degrees: Int) async throws {
        let sign = degrees < 0 ? -1 : 1
        try await timed(.ab, left: left * sign, right: right * sign, seconds: nil) {
            try await base.runTank(left: left, right: right, degrees: degrees)
        }
    }

    public func startMotor(_ target: MotorTarget, speed: Int) async throws {
        let sensors = await observedSensors()
        try await base.startMotor(target, speed: speed)
        guard let sensors else { return }
        setOpenDrive(target, speed: speed, sensors: sensors, reportsStop: speed == 0)
    }

    public func stopMotor(_ target: MotorTarget) async throws {
        let sensors = await observedSensors()
        try await base.stopMotor(target)
        guard let sensors else { return }
        setOpenDrive(target, speed: 0, sensors: sensors, reportsStop: true)
    }

    public func resetRotation(_ target: MotorTarget) async throws {
        try await base.resetRotation(target)
    }

    public func setLight(_ color: LightColor) async throws {
        try await instant(.light(color)) { try await base.setLight(color) }
    }

    public func playSound(_ sound: SoundID) async throws {
        try await instant(.sound(sound)) { try await base.playSound(sound) }
    }

    public func stopEverything() async {
        let sensors = await observedSensors()
        await base.stopEverything()
        guard let sensors else { return }
        locked {
            guard openDrive != nil else { return }
            let now = Self.now()
            closeOpenDrive(at: now)
            tracker?.consume(RobotEvent(kind: .stopped, sensors: sensors, start: now, end: now))
        }
    }

    public func sensors() async -> SensorSnapshot {
        await base.sensors()
    }

    // MARK: - Observation

    /// Capteurs si une mission est en cours, nil sinon.
    private func observedSensors() async -> SensorSnapshot? {
        guard locked({ tracker != nil }) else { return nil }
        return await base.sensors()
    }

    private func instant(_ kind: RobotEvent.Kind, _ action: () async throws -> Void) async throws {
        let sensors = await observedSensors()
        let start = Self.now()
        try await action()
        guard let sensors else { return }
        locked { tracker?.consume(RobotEvent(kind: kind, sensors: sensors, start: start, end: Self.now())) }
    }

    /// Mouvement qui rend la main à sa fin. Il ne compte que s'il va au bout.
    private func timed(_ target: MotorTarget, left: Int, right: Int, seconds: Double?,
                       _ action: () async throws -> Void) async throws {
        guard target != .external, let sensors = await observedSensors() else { return try await action() }
        let start = Self.now()
        // L'autre moteur garde la vitesse donnée par « démarrer moteur ».
        let others = locked { () -> (left: Int, right: Int) in
            let running = (left: openDrive?.left ?? 0, right: openDrive?.right ?? 0)
            closeOpenDrive(at: start)
            return running
        }
        try await action()
        locked {
            let end = Self.now()
            let kind = RobotEvent.Kind.drive(left: target == .b ? others.left : left,
                                             right: target == .a ? others.right : right, seconds: seconds)
            tracker?.consume(RobotEvent(kind: kind, sensors: sensors, start: start, end: end))
            let restLeft = target == .b ? others.left : 0
            let restRight = target == .a ? others.right : 0
            if restLeft != 0 || restRight != 0 {
                openDrive = OpenDrive(left: restLeft, right: restRight, start: end, sensors: sensors)
            }
        }
    }

    private func setOpenDrive(_ target: MotorTarget, speed: Int, sensors: SensorSnapshot, reportsStop: Bool) {
        guard target != .external else { return }
        locked {
            let now = Self.now()
            let left = target == .b ? (openDrive?.left ?? 0) : speed
            let right = target == .a ? (openDrive?.right ?? 0) : speed
            // Redonner la même vitesse ne coupe pas le mouvement en deux.
            if let current = openDrive, current.left == left, current.right == right { return }
            closeOpenDrive(at: now)
            if left != 0 || right != 0 {
                openDrive = OpenDrive(left: left, right: right, start: now, sensors: sensors)
            } else if reportsStop {
                tracker?.consume(RobotEvent(kind: .stopped, sensors: sensors, start: now, end: now))
            }
        }
    }

    /// À appeler verrou pris.
    private func closeOpenDrive(at now: TimeInterval) {
        guard let drive = openDrive else { return }
        openDrive = nil
        guard now - drive.start >= Self.shortestOpenDrive else { return }
        tracker?.consume(RobotEvent(kind: .drive(left: drive.left, right: drive.right, seconds: now - drive.start),
                                    sensors: drive.sensors, start: drive.start, end: now))
    }

    private func locked<T>(_ body: () -> T) -> T {
        lock.lock(); defer { lock.unlock() }
        return body()
    }

    private static func now() -> TimeInterval {
        ProcessInfo.processInfo.systemUptime
    }
}
