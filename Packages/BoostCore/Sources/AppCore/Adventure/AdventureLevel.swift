import BlockEngine
import Foundation

/// Condition sur les capteurs au moment où une action commence.
public enum MissionCondition: Equatable, Sendable {
    case button
    case color(DetectedColor)
    case notColor(DetectedColor)
    case nearerThan(Double)
    case notNearerThan(Double)
    /// Le hub a été secoué depuis le lancement.
    case shaken

    func holds(_ sensors: SensorSnapshot, shakesAtStart: Int) -> Bool {
        switch self {
        case .button: return sensors.buttonPressed
        case .color(let color): return sensors.color == color
        case .notColor(let color): return sensors.color != color
        case .nearerThan(let limit): return sensors.distance.map { $0 < limit } ?? false
        case .notNearerThan(let limit): return sensors.distance.map { $0 >= limit } ?? true
        case .shaken: return sensors.shakeCount > shakesAtStart
        }
    }
}

/// Action observable du robot, attendue par une mission.
public enum MissionAction: Equatable, Sendable {
    case forward
    case backward
    /// Les deux roues tournent à des vitesses différentes.
    case turn
    case stopped
    case light(LightColor)
    case sound(SoundID)
}

public struct MissionStep: Equatable, Sendable {
    public var action: MissionAction
    /// Durée du mouvement exigée, en secondes.
    public var seconds: ClosedRange<Double>?
    /// Pause exigée entre l'événement précédent et cette action, en secondes.
    public var pauseBefore: Double
    public var conditions: [MissionCondition]

    public init(_ action: MissionAction, seconds: ClosedRange<Double>? = nil, pauseBefore: Double = 0,
                when conditions: [MissionCondition] = []) {
        self.action = action
        self.seconds = seconds
        self.pauseBefore = pauseBefore
        self.conditions = conditions
    }
}

public enum MissionGoal: Equatable, Sendable {
    /// Étapes à accomplir dans l'ordre ; d'autres actions peuvent s'intercaler.
    case sequence([MissionStep])
    /// Avancer ce nombre de fois de suite, toujours plus vite.
    case accelerate(times: Int)

    public var stepCount: Int {
        switch self {
        case .sequence(let steps): return steps.count
        case .accelerate(let times): return times
        }
    }
}

/// Action interdite tant que toutes les conditions ne sont pas réunies.
public struct MissionRule: Equatable, Sendable {
    public var action: MissionAction
    public var onlyWhen: [MissionCondition]
}

public struct AdventureLevel: Identifiable, Equatable, Sendable {
    /// Numéro du niveau, à partir de 1. Sert de clé de sauvegarde.
    public var id: Int
    public var title: String
    public var mission: String
    public var hint: String
    /// Blocs proposés dans la palette (niveaux en blocs).
    public var blocks: [Opcode] = []
    /// Texte de départ (niveaux Python).
    public var starterCode = ""
    /// Tous les objectifs doivent être atteints dans une même exécution.
    public var goals: [MissionGoal]
    public var rules: [MissionRule] = []
    /// Taille maximale du programme, en blocs ou en lignes, pour 3 et 2 étoiles.
    public var threeStars: Int
    public var twoStars: Int

    public var stepCount: Int { goals.reduce(0) { $0 + $1.stepCount } }

    /// Vrai si la réussite dépend d'un capteur, donc d'un geste du joueur.
    public var usesSensors: Bool {
        goals.contains { goal in
            if case .sequence(let steps) = goal { return steps.contains { !$0.conditions.isEmpty } }
            return false
        }
    }

    public func stars(forSize count: Int) -> Int {
        count <= threeStars ? 3 : (count <= twoStars ? 2 : 1)
    }

    /// Blocs des scripts exécutables, sans compter les déclencheurs.
    public static func blockCount(of project: Project) -> Int {
        project.scripts.filter(\.isRunnable).reduce(0) { $0 + Project.allIDs(in: $1.blocks).count - 1 }
    }
}

public struct AdventureWorld: Identifiable, Equatable, Sendable {
    public var id: Int
    public var title: String
    public var levels: [AdventureLevel]
}
