import BlockEngine
import Foundation

/// Ce que le robot vient de faire.
struct RobotEvent: Sendable {
    enum Kind: Equatable, Sendable {
        /// Mouvement terminé ; `seconds` est nil pour un mouvement en degrés.
        case drive(left: Int, right: Int, seconds: Double?)
        case stopped
        case light(LightColor)
        case sound(SoundID)
    }

    var kind: Kind
    /// Capteurs au début de l'action.
    var sensors: SensorSnapshot
    var start: TimeInterval
    var end: TimeInterval
}

public struct MissionProgress: Equatable, Sendable {
    public var completedSteps = 0
    public var totalSteps = 0
    /// Une règle du niveau a été enfreinte : la tentative est perdue.
    public var brokeRule = false

    public var isComplete: Bool { !brokeRule && totalSteps > 0 && completedSteps == totalSteps }

    public init() {}
}

/// Compare au fil de l'eau les événements aux objectifs d'un niveau.
struct MissionTracker {
    /// Écart de vitesse en dessous duquel le robot est considéré rouler droit.
    static let straightTolerance = 9

    let level: AdventureLevel
    let shakesAtStart: Int
    private var previousEnd: TimeInterval
    private var completed: [Int]
    private var lastSpeed = 0
    private(set) var brokeRule = false

    init(level: AdventureLevel, shakesAtStart: Int, startedAt: TimeInterval) {
        self.level = level
        self.shakesAtStart = shakesAtStart
        previousEnd = startedAt
        completed = Array(repeating: 0, count: level.goals.count)
    }

    var progress: MissionProgress {
        var result = MissionProgress()
        result.completedSteps = completed.reduce(0, +)
        result.totalSteps = level.stepCount
        result.brokeRule = brokeRule
        return result
    }

    mutating func consume(_ event: RobotEvent) {
        guard !progress.isComplete else { return }
        for rule in level.rules where Self.matches(event, rule.action) && !holds(rule.onlyWhen, event) {
            brokeRule = true
        }
        for index in level.goals.indices {
            switch level.goals[index] {
            case .sequence(let steps):
                if completed[index] < steps.count, satisfies(event, steps[completed[index]]) {
                    completed[index] += 1
                }
            case .accelerate(let times):
                guard completed[index] < times, Self.matches(event, .forward),
                      case .drive(let left, _, _) = event.kind else { continue }
                completed[index] = left > lastSpeed ? completed[index] + 1 : 1
                lastSpeed = left
            }
        }
        previousEnd = max(previousEnd, event.end)
    }

    private func satisfies(_ event: RobotEvent, _ step: MissionStep) -> Bool {
        guard Self.matches(event, step.action), holds(step.conditions, event) else { return false }
        if step.pauseBefore > 0, event.start - previousEnd < step.pauseBefore { return false }
        if let range = step.seconds {
            guard case .drive(_, _, let seconds?) = event.kind, range.contains(seconds) else { return false }
        }
        return true
    }

    private func holds(_ conditions: [MissionCondition], _ event: RobotEvent) -> Bool {
        conditions.allSatisfy { $0.holds(event.sensors, shakesAtStart: shakesAtStart) }
    }

    private static func matches(_ event: RobotEvent, _ action: MissionAction) -> Bool {
        switch (event.kind, action) {
        case (.drive(let left, let right, _), .forward):
            return left > 0 && right > 0 && abs(left - right) <= straightTolerance
        case (.drive(let left, let right, _), .backward):
            return left < 0 && right < 0 && abs(left - right) <= straightTolerance
        case (.drive(let left, let right, _), .turn):
            return abs(left - right) > straightTolerance
        case (.stopped, .stopped): return true
        case (.light(let color), .light(let wanted)): return color == wanted
        case (.sound(let sound), .sound(let wanted)): return sound == wanted
        default: return false
        }
    }
}
