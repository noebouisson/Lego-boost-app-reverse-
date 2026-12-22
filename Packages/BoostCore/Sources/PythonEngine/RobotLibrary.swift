import BlockEngine
import Foundation

/// Commandes du robot et fonctions de base, avec leurs noms de paramètres.
enum PythonLibrary {
    static let robotName = "robot"

    /// Paramètres de chaque commande ; ils ont tous une valeur par défaut, sauf ceux de `required`.
    static let robotMethods: [String: [String]] = [
        "avance": ["secondes", "vitesse"],
        "recule": ["secondes", "vitesse"],
        "tourne": ["secondes", "vitesse"],
        "roule": ["a", "b", "secondes"],
        "roule_degres": ["a", "b", "degres"],
        "moteur": ["nom", "vitesse", "secondes"],
        "demarre": ["vitesse", "moteur"],
        "stop": ["moteur"],
        "lumiere": ["couleur"],
        "son": ["nom"],
        "distance": [],
        "couleur": [],
        "bouton": [],
        "secoue": [],
        "penche": ["sens"],
        "inclinaison": ["axe"],
        "rotation": ["moteur"],
        "remet_a_zero": ["moteur"],
    ]

    static let functions: [String] = [
        "abs", "attendre", "bool", "float", "hasard", "int", "len", "list", "max", "min", "print", "range", "round",
        "sorted", "str", "sum",
    ]

    static let listMethods = ["append", "count", "index", "insert", "pop", "remove", "reverse", "sort"]
    static let textMethods = ["lower", "replace", "split", "upper"]

    // MARK: - Choix écrits en français

    static let lights: [(name: String, value: LightColor)] = pairs(BlockCatalog.lightColorOptions)
    static let sounds: [(name: String, value: SoundID)] = pairs(BlockCatalog.soundOptions)
    static let colors: [(name: String, value: DetectedColor)] = pairs(BlockCatalog.detectedColorOptions)
    static let motors: [(name: String, value: MotorTarget)] = [("A", .a), ("B", .b), ("AB", .ab), ("externe", .external)]
    static let directions: [(name: String, value: TiltDirection)] = [
        ("gauche", .left), ("droite", .right), ("avant", .forward), ("arrière", .backward),
    ]
    static let axes: [(name: String, value: TiltAxis)] = [("gauche-droite", .x), ("avant-arrière", .y)]

    private static func pairs<T: RawRepresentable>(_ options: [BlockOption]) -> [(name: String, value: T)]
    where T.RawValue == String {
        options.compactMap { option in T(rawValue: option.id).map { (option.label, $0) } }
    }

    /// Retrouve un choix sans tenir compte des accents ni des majuscules.
    static func choose<T>(_ text: String, in options: [(name: String, value: T)], what: String) throws -> T {
        let wanted = simplify(text)
        if let found = options.first(where: { simplify($0.name) == wanted }) { return found.value }
        let names = options.map { "\"\($0.name)\"" }.joined(separator: ", ")
        throw PythonError("\(what) « \(text) » n'existe pas. Choix possibles : \(names).")
    }

    private static func simplify(_ text: String) -> String {
        let folded = Suggestion.fold(text).filter { $0.isLetter }
        return folded == "eteint" ? "eteinte" : folded
    }
}

/// Exécute les commandes `robot.…`.
final class RobotCommands {
    private let device: RobotDevice
    private var lastShakeCount: Int?
    /// Valeur de `robot.distance()` quand rien n'est en vue.
    private static let distanceWhenNothing = 10.0
    /// Pause à chaque lecture de capteur, pour qu'une boucle d'attente n'occupe pas tout le processeur.
    private static let sensorPause: UInt64 = 5_000_000

    init(device: RobotDevice) { self.device = device }

    func prepare() async {
        lastShakeCount = await device.sensors().shakeCount
    }

    func call(_ name: String, _ values: [String: PyValue]) async throws -> PyValue {
        switch name {
        case "avance", "recule":
            let speed = try speed(values, "vitesse", 50) * (name == "avance" ? 1 : -1)
            try await tank(speed, speed, try seconds(values))
        case "tourne":
            let speed = try speed(values, "vitesse", 50)
            try await tank(speed, -speed, try seconds(values))
        case "roule":
            try await tank(try speed(values, "a", 50), try speed(values, "b", 50), try seconds(values))
        case "roule_degres":
            let degrees = try integer(values, "degres", 360, limit: 1_000_000)
            let left = try speed(values, "a", 50)
            let right = try speed(values, "b", 50)
            if degrees != 0, left != 0 || right != 0 {
                try await device.runTank(left: left, right: right, degrees: degrees)
            }
        case "moteur":
            let motor = try choice(values, "nom", PythonLibrary.motors, "le moteur") ?? .a
            let seconds = try seconds(values)
            if seconds > 0 { try await device.runMotor(motor, speed: try speed(values, "vitesse", 50), seconds: seconds) }
        case "demarre":
            let motor = try choice(values, "moteur", PythonLibrary.motors, "le moteur") ?? .ab
            try await device.startMotor(motor, speed: try speed(values, "vitesse", 50))
        case "stop":
            try await device.stopMotor(try choice(values, "moteur", PythonLibrary.motors, "le moteur") ?? .ab)
        case "remet_a_zero":
            try await device.resetRotation(try choice(values, "moteur", PythonLibrary.motors, "le moteur") ?? .a)
        case "lumiere":
            guard let color = try choice(values, "couleur", PythonLibrary.lights, "la couleur") else {
                throw PythonError("il manque la couleur. Exemple : robot.lumiere(\"vert\")")
            }
            try await device.setLight(color)
        case "son":
            guard let sound = try choice(values, "nom", PythonLibrary.sounds, "le son") else {
                throw PythonError("il manque le nom du son. Exemple : robot.son(\"bip\")")
            }
            try await device.playSound(sound)
        default:
            return try await read(name, values)
        }
        return .none
    }

    private func read(_ name: String, _ values: [String: PyValue]) async throws -> PyValue {
        try await Task.sleep(nanoseconds: Self.sensorPause)
        let sensors = await device.sensors()
        switch name {
        case "distance": return Self.number(sensors.distance ?? Self.distanceWhenNothing)
        case "couleur":
            guard let seen = sensors.color else { return .none }
            return PythonLibrary.colors.first { $0.value == seen }.map { .string($0.name) } ?? .none
        case "bouton": return .bool(sensors.buttonPressed)
        case "secoue":
            defer { lastShakeCount = sensors.shakeCount }
            return .bool(sensors.shakeCount > (lastShakeCount ?? sensors.shakeCount))
        case "penche":
            return .bool(sensors.isTilted(try choice(values, "sens", PythonLibrary.directions, "le sens") ?? .any))
        case "inclinaison":
            let axis = try choice(values, "axe", PythonLibrary.axes, "l'axe") ?? .x
            return Self.number(axis == .x ? sensors.tiltX : sensors.tiltY)
        case "rotation":
            let motor = try choice(values, "moteur", PythonLibrary.motors, "le moteur") ?? .a
            return Self.number(sensors.rotations[motor] ?? 0)
        default:
            throw PythonError("le robot ne sait pas faire « \(name) ».")
        }
    }

    private func tank(_ left: Int, _ right: Int, _ seconds: Double) async throws {
        guard seconds > 0 else { return }
        try await device.runTank(left: left, right: right, seconds: seconds)
    }

    // MARK: - Valeurs reçues

    private static func number(_ value: Double) -> PyValue {
        Int(exactly: value).map(PyValue.int) ?? .float(value)
    }

    private func seconds(_ values: [String: PyValue]) throws -> Double {
        guard let value = values["secondes"] else { return 1 }
        guard let seconds = value.double else { throw PythonError("la durée doit être un nombre, pas \(value.typeName).") }
        guard seconds >= 0 else { throw PythonError("la durée ne peut pas être négative.") }
        return seconds
    }

    private func speed(_ values: [String: PyValue], _ key: String, _ defaultValue: Int) throws -> Int {
        try integer(values, key, defaultValue, limit: 100)
    }

    /// Nombre arrondi et ramené entre -limit et limit.
    private func integer(_ values: [String: PyValue], _ key: String, _ defaultValue: Int, limit: Double) throws -> Int {
        guard let value = values[key] else { return defaultValue }
        guard let number = value.double, !number.isNaN else {
            throw PythonError("« \(key) » doit être un nombre, pas \(value.typeName).")
        }
        return Int(min(max(number, -limit), limit).rounded())
    }

    private func choice<T>(_ values: [String: PyValue], _ key: String, _ options: [(name: String, value: T)],
                           _ what: String) throws -> T? {
        guard let value = values[key] else { return nil }
        guard case .string(let text) = value else {
            throw PythonError("\(what) doit être un texte entre guillemets, par exemple \"\(options[0].name)\".")
        }
        return try PythonLibrary.choose(text, in: options, what: what)
    }
}

/// Noms acceptés par les commandes, pour l'aide de l'app.
public enum PythonLibraryNames {
    public static let lights = PythonLibrary.lights.map(\.name)
    public static let sounds = PythonLibrary.sounds.map(\.name)
    public static let colors = PythonLibrary.colors.map(\.name)
}
