import BlockEngine
import Foundation
import Localization

/// Commandes du robot et fonctions de base, avec leurs noms de paramètres.
/// Tout s'écrit en français ou en anglais, quelle que soit la langue de l'app ; le moteur travaille avec les noms français.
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
        "abs", "attendre", "bool", "float", "hasard", "int", "len", "list", "max", "min", "print", "random", "range",
        "round", "sorted", "str", "sum", "wait",
    ]

    static let listMethods = ["append", "count", "index", "insert", "pop", "remove", "reverse", "sort"]
    static let textMethods = ["lower", "replace", "split", "upper"]

    // MARK: - Noms anglais

    private static let englishCommands = [
        "forward": "avance", "backward": "recule", "turn": "tourne", "drive": "roule",
        "drive_degrees": "roule_degres", "motor": "moteur", "start": "demarre", "light": "lumiere", "sound": "son",
        "color": "couleur", "button": "bouton", "shaken": "secoue", "tilted": "penche", "tilt": "inclinaison",
        "reset_rotation": "remet_a_zero",
    ]
    private static let englishParameters = [
        "seconds": "secondes", "speed": "vitesse", "degrees": "degres", "name": "nom", "motor": "moteur",
        "color": "couleur", "direction": "sens", "axis": "axe",
    ]

    /// Nom français d'une commande écrite dans l'une des deux langues, nil si elle n'existe pas.
    static func command(_ name: String) -> String? {
        let french = englishCommands[name] ?? name
        return robotMethods[french] == nil ? nil : french
    }

    static func frenchParameter(_ name: String) -> String { englishParameters[name] ?? name }

    /// Nom d'un paramètre à montrer, dans la langue de l'app.
    static func shownParameter(_ french: String) -> String {
        tr(french, englishParameters.first { $0.value == french }?.key ?? french)
    }

    /// « Tu voulais dire … ? », en cherchant d'abord dans la langue de l'app.
    static func commandHint(for name: String) -> String {
        let english = robotMethods.keys.map { french in englishCommands.first { $0.value == french }?.key ?? french }
        let french = Array(robotMethods.keys)
        let first = Suggestion.hint(for: name, among: AppLanguage.current == .french ? french : english)
        return first.isEmpty ? Suggestion.hint(for: name, among: french + english) : first
    }

    // MARK: - Choix

    static let lights: [PythonChoice<LightColor>] = [
        .init("rouge", "red", .red), .init("orange", "orange", .orange), .init("jaune", "yellow", .yellow),
        .init("vert", "green", .green), .init("turquoise", "turquoise", .cyan),
        .init("bleu clair", "light blue", .lightBlue), .init("bleu", "blue", .blue),
        .init("violet", "purple", .purple), .init("rose", "pink", .pink), .init("blanc", "white", .white),
        .init("éteinte", "off", .off),
    ]
    static let sounds: [PythonChoice<SoundID>] = [
        .init("bip", "beep", .beep), .init("double bip", "double beep", .doubleBeep), .init("montée", "rise", .rise),
        .init("descente", "fall", .fall), .init("réussite", "success", .success), .init("erreur", "error", .error),
        .init("laser", "laser", .laser), .init("robot", "robot", .robot),
    ]
    static let colors: [PythonChoice<DetectedColor>] = [
        .init("rouge", "red", .red), .init("jaune", "yellow", .yellow), .init("vert", "green", .green),
        .init("bleu", "blue", .blue), .init("blanc", "white", .white), .init("noir", "black", .black),
    ]
    static let motors: [PythonChoice<MotorTarget>] = [
        .init("A", "A", .a), .init("B", "B", .b), .init("AB", "AB", .ab), .init("externe", "external", .external),
    ]
    static let directions: [PythonChoice<TiltDirection>] = [
        .init("gauche", "left", .left), .init("droite", "right", .right), .init("avant", "forward", .forward),
        .init("arrière", "backward", .backward),
    ]
    static let axes: [PythonChoice<TiltAxis>] = [
        .init("gauche-droite", "left-right", .x), .init("avant-arrière", "front-back", .y),
    ]

    /// Retrouve un choix dans les deux langues, sans tenir compte des accents ni des majuscules.
    static func choose<T>(_ text: String, in options: [PythonChoice<T>], what: String) throws -> T {
        let wanted = simplify(text)
        if let found = options.first(where: { simplify($0.french) == wanted || simplify($0.english) == wanted }) { return found.value }
        let names = options.map { "\"\($0.name)\"" }.joined(separator: ", ")
        throw PythonError(tr("\(what) « \(text) » n'existe pas. Choix possibles : \(names).", "\(what) “\(text)” does not exist. Possible choices: \(names)."))
    }

    private static func simplify(_ text: String) -> String {
        let folded = Suggestion.fold(text).filter { $0.isLetter }
        return folded == "eteint" ? "eteinte" : folded
    }
}

/// Valeur que l'on désigne par un texte : couleur, son, sens…
struct PythonChoice<Value> {
    let french: String
    let english: String
    let value: Value

    init(_ french: String, _ english: String, _ value: Value) {
        self.french = french
        self.english = english
        self.value = value
    }

    /// Nom dans la langue de l'app.
    var name: String { tr(french, english) }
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

    /// `command` est le nom français de la commande, `name` celui écrit dans le programme.
    func call(_ command: String, writtenAs name: String, _ values: [String: PyValue]) async throws -> PyValue {
        switch command {
        case "avance", "recule":
            let speed = try speed(values, "vitesse", 50) * (command == "avance" ? 1 : -1)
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
            let motor = try choice(values, "nom", PythonLibrary.motors, tr("le moteur", "the motor")) ?? .a
            let seconds = try seconds(values)
            if seconds > 0 { try await device.runMotor(motor, speed: try speed(values, "vitesse", 50), seconds: seconds) }
        case "demarre":
            let motor = try choice(values, "moteur", PythonLibrary.motors, tr("le moteur", "the motor")) ?? .ab
            try await device.startMotor(motor, speed: try speed(values, "vitesse", 50))
        case "stop":
            try await device.stopMotor(try choice(values, "moteur", PythonLibrary.motors, tr("le moteur", "the motor")) ?? .ab)
        case "remet_a_zero":
            try await device.resetRotation(try choice(values, "moteur", PythonLibrary.motors, tr("le moteur", "the motor")) ?? .a)
        case "lumiere":
            guard let color = try choice(values, "couleur", PythonLibrary.lights, tr("la couleur", "the color")) else {
                throw PythonError(tr("il manque la couleur. Exemple : robot.lumiere(\"vert\")", "the color is missing. Example: robot.light(\"green\")"))
            }
            try await device.setLight(color)
        case "son":
            guard let sound = try choice(values, "nom", PythonLibrary.sounds, tr("le son", "the sound")) else {
                throw PythonError(tr("il manque le nom du son. Exemple : robot.son(\"bip\")", "the name of the sound is missing. Example: robot.sound(\"beep\")"))
            }
            try await device.playSound(sound)
        default:
            return try await read(command, writtenAs: name, values)
        }
        return .none
    }

    private func read(_ command: String, writtenAs name: String, _ values: [String: PyValue]) async throws -> PyValue {
        try await Task.sleep(nanoseconds: Self.sensorPause)
        let sensors = await device.sensors()
        switch command {
        case "distance": return Self.number(sensors.distance ?? Self.distanceWhenNothing)
        case "couleur":
            guard let seen = sensors.color else { return .none }
            // Un programme en français compare à des noms français, un programme en anglais à des noms anglais.
            return PythonLibrary.colors.first { $0.value == seen }.map { .string(name == command ? $0.french : $0.english) } ?? .none
        case "bouton": return .bool(sensors.buttonPressed)
        case "secoue":
            defer { lastShakeCount = sensors.shakeCount }
            return .bool(sensors.shakeCount > (lastShakeCount ?? sensors.shakeCount))
        case "penche":
            return .bool(sensors.isTilted(try choice(values, "sens", PythonLibrary.directions, tr("le sens", "the direction")) ?? .any))
        case "inclinaison":
            let axis = try choice(values, "axe", PythonLibrary.axes, "l'axe") ?? .x
            return Self.number(axis == .x ? sensors.tiltX : sensors.tiltY)
        case "rotation":
            let motor = try choice(values, "moteur", PythonLibrary.motors, tr("le moteur", "the motor")) ?? .a
            return Self.number(sensors.rotations[motor] ?? 0)
        default:
            throw PythonError(tr("le robot ne sait pas faire « \(name) ».", "the robot can't do “\(name)”."))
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
        guard let seconds = value.double else { throw PythonError(tr("la durée doit être un nombre, pas \(value.typeName).", "the duration must be a number, not \(value.typeName).")) }
        guard seconds >= 0 else { throw PythonError(tr("la durée ne peut pas être négative.", "the duration can't be negative.")) }
        return seconds
    }

    private func speed(_ values: [String: PyValue], _ key: String, _ defaultValue: Int) throws -> Int {
        try integer(values, key, defaultValue, limit: 100)
    }

    /// Nombre arrondi et ramené entre -limit et limit.
    private func integer(_ values: [String: PyValue], _ key: String, _ defaultValue: Int, limit: Double) throws -> Int {
        guard let value = values[key] else { return defaultValue }
        guard let number = value.double, !number.isNaN else {
            let key = PythonLibrary.shownParameter(key)
            throw PythonError(tr("« \(key) » doit être un nombre, pas \(value.typeName).", "“\(key)” must be a number, not \(value.typeName)."))
        }
        return Int(min(max(number, -limit), limit).rounded())
    }

    private func choice<T>(_ values: [String: PyValue], _ key: String, _ options: [PythonChoice<T>],
                           _ what: String) throws -> T? {
        guard let value = values[key] else { return nil }
        guard case .string(let text) = value else {
            throw PythonError(tr("\(what) doit être un texte entre guillemets, par exemple \"\(options[0].name)\".", "\(what) must be a text between quotes, for example \"\(options[0].name)\"."))
        }
        return try PythonLibrary.choose(text, in: options, what: what)
    }
}

/// Noms acceptés par les commandes, pour l'aide de l'app.
public enum PythonLibraryNames {
    public static var lights: [String] { PythonLibrary.lights.map(\.name) }
    public static var sounds: [String] { PythonLibrary.sounds.map(\.name) }
    public static var colors: [String] { PythonLibrary.colors.map(\.name) }
}
