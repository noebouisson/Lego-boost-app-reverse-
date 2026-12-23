import Foundation
import Localization

public enum BlockCategory: String, CaseIterable, Sendable {
    case triggers
    case actions
    case control
    case sensors
    case data

    public var title: String {
        switch self {
        case .triggers: return tr("Déclencheurs", "Triggers")
        case .actions: return "Actions"
        case .control: return tr("Contrôle", "Control")
        case .sensors: return tr("Capteurs", "Sensors")
        case .data: return tr("Données", "Data")
        }
    }
}

/// Forme d'un bloc, qui dit où il peut se placer.
public enum BlockShape: Sendable {
    /// En tête de séquence uniquement.
    case trigger
    /// Maillon d'une séquence.
    case statement
    /// Maillon qui contient une ou plusieurs sous-séquences.
    case container
    /// Valeur numérique, à déposer dans un paramètre.
    case number
    /// Condition, à déposer dans un paramètre booléen.
    case boolean

    /// Vrai si le bloc se place dans une séquence (et non dans un paramètre).
    public var isSequenceBlock: Bool {
        switch self {
        case .trigger, .statement, .container: return true
        case .number, .boolean: return false
        }
    }
}

public struct BlockOption: Equatable, Sendable {
    public var id: String
    public var label: String

    public init(_ id: String, _ label: String) {
        self.id = id
        self.label = label
    }
}

public enum InputKind: Equatable, Sendable {
    /// Nombre ; accepte un bloc de forme `number`.
    case number(defaultValue: Double, min: Double?, max: Double?)
    /// Condition ; accepte un bloc de forme `boolean`.
    case boolean
    /// Choix dans une liste fixe.
    case option([BlockOption], defaultID: String)
    /// Nom d'une variable du projet.
    case variable
}

public struct InputSpec: Equatable, Sendable {
    public var key: String
    public var kind: InputKind
}

/// Élément de l'étiquette d'un bloc : texte fixe ou paramètre.
public enum LayoutPiece: Equatable, Sendable {
    case text(String)
    case input(String)
}

public struct BlockSpec: Sendable {
    public var opcode: Opcode
    public var name: String
    public var category: BlockCategory
    public var shape: BlockShape
    /// Nom d'un symbole SF Symbols.
    public var symbol: String
    public var layout: [LayoutPiece]
    public var inputs: [InputSpec]
    /// Une étiquette par sous-séquence.
    public var branchLabels: [String]

    public func input(_ key: String) -> InputSpec? {
        inputs.first { $0.key == key }
    }
}

/// Description de tous les blocs : palette, rendu, valeurs par défaut.
public enum BlockCatalog {

    public static func spec(for opcode: Opcode) -> BlockSpec {
        // Le dictionnaire couvre tous les cas : vérifié par les tests.
        specs[opcode]!
    }

    /// Blocs d'une catégorie, dans l'ordre de la palette.
    public static func opcodes(in category: BlockCategory) -> [Opcode] {
        let specs = specs
        return ordered.filter { specs[$0]?.category == category }
    }

    /// Crée un bloc avec ses paramètres par défaut.
    public static func makeBlock(_ opcode: Opcode, variable: String = defaultVariableName) -> Block {
        let spec = spec(for: opcode)
        var inputs: [String: Value] = [:]
        for input in spec.inputs {
            inputs[input.key] = defaultValue(for: input.kind, variable: variable)
        }
        return Block(opcode: opcode, inputs: inputs, branches: Array(repeating: [], count: spec.branchLabels.count))
    }

    public static func defaultValue(for kind: InputKind, variable: String = defaultVariableName) -> Value {
        switch kind {
        case .number(let defaultValue, _, _): return .number(defaultValue)
        case .boolean: return .bool(false)
        case .option(_, let defaultID): return .option(defaultID)
        case .variable: return .variable(variable)
        }
    }

    /// Vrai si un bloc de cette forme peut être déposé dans un paramètre de ce type.
    public static func accepts(_ kind: InputKind, shape: BlockShape) -> Bool {
        switch (kind, shape) {
        case (.number, .number), (.boolean, .boolean): return true
        default: return false
        }
    }

    public static var defaultVariableName: String { tr("compteur", "counter") }

    // MARK: - Listes de choix

    public static var motorOptions: [BlockOption] { [
        BlockOption(MotorTarget.a.rawValue, "A"),
        BlockOption(MotorTarget.b.rawValue, "B"),
        BlockOption(MotorTarget.ab.rawValue, "A+B"),
        BlockOption(MotorTarget.external.rawValue, tr("externe", "external")),
    ] }

    public static var detectedColorOptions: [BlockOption] { [
        BlockOption(DetectedColor.red.rawValue, tr("rouge", "red")),
        BlockOption(DetectedColor.yellow.rawValue, tr("jaune", "yellow")),
        BlockOption(DetectedColor.green.rawValue, tr("vert", "green")),
        BlockOption(DetectedColor.blue.rawValue, tr("bleu", "blue")),
        BlockOption(DetectedColor.white.rawValue, tr("blanc", "white")),
        BlockOption(DetectedColor.black.rawValue, tr("noir", "black")),
    ] }

    public static var lightColorOptions: [BlockOption] { [
        BlockOption(LightColor.red.rawValue, tr("rouge", "red")),
        BlockOption(LightColor.orange.rawValue, "orange"),
        BlockOption(LightColor.yellow.rawValue, tr("jaune", "yellow")),
        BlockOption(LightColor.green.rawValue, tr("vert", "green")),
        BlockOption(LightColor.cyan.rawValue, "turquoise"),
        BlockOption(LightColor.lightBlue.rawValue, tr("bleu clair", "light blue")),
        BlockOption(LightColor.blue.rawValue, tr("bleu", "blue")),
        BlockOption(LightColor.purple.rawValue, tr("violet", "purple")),
        BlockOption(LightColor.pink.rawValue, tr("rose", "pink")),
        BlockOption(LightColor.white.rawValue, tr("blanc", "white")),
        BlockOption(LightColor.off.rawValue, tr("éteinte", "off")),
    ] }

    public static var soundOptions: [BlockOption] { [
        BlockOption(SoundID.beep.rawValue, tr("bip", "beep")),
        BlockOption(SoundID.doubleBeep.rawValue, tr("double bip", "double beep")),
        BlockOption(SoundID.rise.rawValue, tr("montée", "rise")),
        BlockOption(SoundID.fall.rawValue, tr("descente", "fall")),
        BlockOption(SoundID.success.rawValue, tr("réussite", "success")),
        BlockOption(SoundID.error.rawValue, tr("erreur", "error")),
        BlockOption(SoundID.laser.rawValue, "laser"),
        BlockOption(SoundID.robot.rawValue, "robot"),
    ] }

    public static var tiltDirectionOptions: [BlockOption] { [
        BlockOption(TiltDirection.any.rawValue, tr("n'importe où", "anywhere")),
        BlockOption(TiltDirection.forward.rawValue, tr("vers l'avant", "forward")),
        BlockOption(TiltDirection.backward.rawValue, tr("vers l'arrière", "backward")),
        BlockOption(TiltDirection.left.rawValue, tr("à gauche", "left")),
        BlockOption(TiltDirection.right.rawValue, tr("à droite", "right")),
    ] }

    public static var tiltAxisOptions: [BlockOption] { [
        BlockOption(TiltAxis.x.rawValue, tr("gauche-droite", "left-right")),
        BlockOption(TiltAxis.y.rawValue, tr("avant-arrière", "front-back")),
    ] }

    public static let mathOptions = [
        BlockOption("+", "+"), BlockOption("-", "−"), BlockOption("*", "×"),
        BlockOption("/", "÷"), BlockOption("mod", "modulo"),
    ]

    public static let compareOptions = [
        BlockOption("<", "<"), BlockOption("=", "="), BlockOption(">", ">"),
    ]

    // MARK: - Définitions

    private static func number(_ key: String, _ value: Double, min: Double? = nil, max: Double? = nil) -> InputSpec {
        InputSpec(key: key, kind: .number(defaultValue: value, min: min, max: max))
    }

    private static func option(_ key: String, _ options: [BlockOption], _ defaultID: String) -> InputSpec {
        InputSpec(key: key, kind: .option(options, defaultID: defaultID))
    }

    private static func speed(_ key: String = "speed", _ value: Double = 50) -> InputSpec {
        number(key, value, min: -100, max: 100)
    }

    private static var motor: InputSpec { option("port", motorOptions, MotorTarget.a.rawValue) }
    private static let condition = InputSpec(key: "condition", kind: .boolean)

    private static var definitions: [BlockSpec] { [
        // Déclencheurs
        BlockSpec(opcode: .whenStarted, name: tr("Au démarrage", "When started"), category: .triggers, shape: .trigger, symbol: "play.fill",
                  layout: [.text(tr("au démarrage", "when started"))], inputs: [], branchLabels: []),
        BlockSpec(opcode: .whenColor, name: tr("Couleur détectée", "Color seen"), category: .triggers, shape: .trigger, symbol: "eyedropper.halffull",
                  layout: [.text(tr("quand la couleur est", "when the color is")), .input("color")],
                  inputs: [option("color", detectedColorOptions, DetectedColor.red.rawValue)], branchLabels: []),
        BlockSpec(opcode: .whenDistanceBelow, name: tr("Distance inférieure", "Distance below"), category: .triggers, shape: .trigger,
                  symbol: "ruler", layout: [.text(tr("quand la distance <", "when distance <")), .input("distance")],
                  inputs: [number("distance", 5, min: 0, max: 10)], branchLabels: []),
        BlockSpec(opcode: .whenTilted, name: tr("Hub incliné", "Hub tilted"), category: .triggers, shape: .trigger, symbol: "rotate.3d",
                  layout: [.text(tr("quand le hub penche", "when the hub tilts")), .input("direction")],
                  inputs: [option("direction", tiltDirectionOptions, TiltDirection.any.rawValue)], branchLabels: []),
        BlockSpec(opcode: .whenShaken, name: tr("Hub secoué", "Hub shaken"), category: .triggers, shape: .trigger, symbol: "waveform.path",
                  layout: [.text(tr("quand le hub est secoué", "when the hub is shaken"))], inputs: [], branchLabels: []),
        BlockSpec(opcode: .whenButton, name: tr("Bouton du hub", "Hub button"), category: .triggers, shape: .trigger, symbol: "button.programmable",
                  layout: [.text(tr("quand le bouton est pressé", "when the button is pressed"))], inputs: [], branchLabels: []),

        // Actions
        BlockSpec(opcode: .motorRunForSeconds, name: tr("Moteur pendant", "Motor for a time"), category: .actions, shape: .statement, symbol: "timer",
                  layout: [.text(tr("moteur", "motor")), .input("port"), .text(tr("vitesse", "speed")), .input("speed"), .text(tr("pendant", "for")), .input("seconds"), .text("s")],
                  inputs: [motor, speed(), number("seconds", 1, min: 0)], branchLabels: []),
        BlockSpec(opcode: .motorRunForDegrees, name: tr("Moteur sur un angle", "Motor over an angle"), category: .actions, shape: .statement, symbol: "angle",
                  layout: [.text(tr("moteur", "motor")), .input("port"), .text(tr("vitesse", "speed")), .input("speed"), .text(tr("sur", "over")), .input("degrees"), .text("°")],
                  inputs: [motor, speed(), number("degrees", 360)], branchLabels: []),
        BlockSpec(opcode: .motorStart, name: tr("Démarrer le moteur", "Start the motor"), category: .actions, shape: .statement, symbol: "gearshape.fill",
                  layout: [.text(tr("démarrer moteur", "start motor")), .input("port"), .text(tr("vitesse", "speed")), .input("speed")],
                  inputs: [motor, speed()], branchLabels: []),
        BlockSpec(opcode: .motorStop, name: tr("Arrêter le moteur", "Stop the motor"), category: .actions, shape: .statement, symbol: "stop.fill",
                  layout: [.text(tr("arrêter moteur", "stop motor")), .input("port")], inputs: [motor], branchLabels: []),
        BlockSpec(opcode: .tankRunForSeconds, name: tr("Rouler pendant", "Drive for a time"), category: .actions, shape: .statement,
                  symbol: "arrow.triangle.branch",
                  layout: [.text(tr("rouler A", "drive A")), .input("left"), .text("B"), .input("right"), .text(tr("pendant", "for")), .input("seconds"), .text("s")],
                  inputs: [speed("left"), speed("right"), number("seconds", 1, min: 0)], branchLabels: []),
        BlockSpec(opcode: .tankRunForDegrees, name: tr("Rouler sur un angle", "Drive over an angle"), category: .actions, shape: .statement,
                  symbol: "arrow.triangle.turn.up.right.circle",
                  layout: [.text(tr("rouler A", "drive A")), .input("left"), .text("B"), .input("right"), .text(tr("sur", "over")), .input("degrees"), .text("°")],
                  inputs: [speed("left"), speed("right"), number("degrees", 360)], branchLabels: []),
        BlockSpec(opcode: .resetRotation, name: tr("Remettre la rotation à zéro", "Reset the rotation"), category: .actions, shape: .statement,
                  symbol: "gobackward", layout: [.text(tr("rotation à zéro, moteur", "reset rotation, motor")), .input("port")],
                  inputs: [motor], branchLabels: []),
        BlockSpec(opcode: .setLight, name: tr("Couleur de la lumière", "Light color"), category: .actions, shape: .statement, symbol: "lightbulb.fill",
                  layout: [.text(tr("lumière", "light")), .input("color")],
                  inputs: [option("color", lightColorOptions, LightColor.green.rawValue)], branchLabels: []),
        BlockSpec(opcode: .playSound, name: tr("Jouer un son", "Play a sound"), category: .actions, shape: .statement, symbol: "speaker.wave.2.fill",
                  layout: [.text(tr("jouer le son", "play sound")), .input("sound")],
                  inputs: [option("sound", soundOptions, SoundID.beep.rawValue)], branchLabels: []),

        // Contrôle
        BlockSpec(opcode: .wait, name: tr("Attendre", "Wait"), category: .control, shape: .statement, symbol: "hourglass",
                  layout: [.text(tr("attendre", "wait")), .input("seconds"), .text("s")],
                  inputs: [number("seconds", 1, min: 0)], branchLabels: []),
        BlockSpec(opcode: .repeatTimes, name: tr("Répéter", "Repeat"), category: .control, shape: .container, symbol: "repeat",
                  layout: [.text(tr("répéter", "repeat")), .input("times"), .text(tr("fois", "times"))],
                  inputs: [number("times", 3, min: 0)], branchLabels: [""]),
        BlockSpec(opcode: .forever, name: tr("Répéter indéfiniment", "Repeat forever"), category: .control, shape: .container, symbol: "infinity",
                  layout: [.text(tr("répéter indéfiniment", "repeat forever"))], inputs: [], branchLabels: [""]),
        BlockSpec(opcode: .ifElse, name: tr("Si / sinon", "If / else"), category: .control, shape: .container, symbol: "arrow.triangle.branch",
                  layout: [.text(tr("si", "if")), .input("condition")], inputs: [condition], branchLabels: [tr("alors", "then"), tr("sinon", "else")]),
        BlockSpec(opcode: .waitUntil, name: tr("Attendre jusqu'à", "Wait until"), category: .control, shape: .statement, symbol: "pause.circle",
                  layout: [.text(tr("attendre jusqu'à", "wait until")), .input("condition")], inputs: [condition], branchLabels: []),
        BlockSpec(opcode: .stopProgram, name: tr("Tout arrêter", "Stop everything"), category: .control, shape: .statement, symbol: "octagon.fill",
                  layout: [.text(tr("tout arrêter", "stop everything"))], inputs: [], branchLabels: []),

        // Capteurs
        BlockSpec(opcode: .colorIs, name: tr("Couleur vue", "Color in view"), category: .sensors, shape: .boolean, symbol: "eyedropper.halffull",
                  layout: [.text(tr("couleur =", "color =")), .input("color")],
                  inputs: [option("color", detectedColorOptions, DetectedColor.red.rawValue)], branchLabels: []),
        BlockSpec(opcode: .distance, name: "Distance", category: .sensors, shape: .number, symbol: "ruler",
                  layout: [.text("distance")], inputs: [], branchLabels: []),
        BlockSpec(opcode: .tiltAngle, name: tr("Inclinaison", "Tilt"), category: .sensors, shape: .number, symbol: "rotate.3d",
                  layout: [.text(tr("inclinaison", "tilt")), .input("axis")],
                  inputs: [option("axis", tiltAxisOptions, TiltAxis.x.rawValue)], branchLabels: []),
        BlockSpec(opcode: .isTilted, name: tr("Hub penché", "Hub leaning"), category: .sensors, shape: .boolean, symbol: "rotate.3d",
                  layout: [.text(tr("hub penché", "hub tilted")), .input("direction")],
                  inputs: [option("direction", tiltDirectionOptions, TiltDirection.any.rawValue)], branchLabels: []),
        BlockSpec(opcode: .isButtonPressed, name: tr("Bouton pressé", "Button pressed"), category: .sensors, shape: .boolean,
                  symbol: "button.programmable", layout: [.text(tr("bouton pressé", "button pressed"))], inputs: [], branchLabels: []),
        BlockSpec(opcode: .motorRotation, name: tr("Rotation du moteur", "Motor rotation"), category: .sensors, shape: .number, symbol: "gearshape.2",
                  layout: [.text(tr("rotation moteur", "rotation of motor")), .input("port")], inputs: [motor], branchLabels: []),

        // Données
        BlockSpec(opcode: .setVariable, name: tr("Donner une valeur", "Set a value"), category: .data, shape: .statement, symbol: "equal.square",
                  layout: [.text(tr("mettre", "set")), .input("name"), .text(tr("à", "to")), .input("value")],
                  inputs: [InputSpec(key: "name", kind: .variable), number("value", 0)], branchLabels: []),
        BlockSpec(opcode: .changeVariable, name: tr("Ajouter à une variable", "Add to a variable"), category: .data, shape: .statement,
                  symbol: "plus.square", layout: [.text(tr("ajouter", "add")), .input("value"), .text(tr("à", "to")), .input("name")],
                  inputs: [number("value", 1), InputSpec(key: "name", kind: .variable)], branchLabels: []),
        BlockSpec(opcode: .variableValue, name: "Variable", category: .data, shape: .number, symbol: "shippingbox",
                  layout: [.input("name")], inputs: [InputSpec(key: "name", kind: .variable)], branchLabels: []),
        BlockSpec(opcode: .math, name: tr("Calcul", "Calculation"), category: .data, shape: .number, symbol: "plus.forwardslash.minus",
                  layout: [.input("a"), .input("op"), .input("b")],
                  inputs: [number("a", 1), option("op", mathOptions, "+"), number("b", 1)], branchLabels: []),
        BlockSpec(opcode: .random, name: tr("Nombre au hasard", "Random number"), category: .data, shape: .number, symbol: "dice",
                  layout: [.text(tr("hasard entre", "random between")), .input("from"), .text(tr("et", "and")), .input("to")],
                  inputs: [number("from", 1), number("to", 10)], branchLabels: []),
        BlockSpec(opcode: .compare, name: tr("Comparaison", "Comparison"), category: .data, shape: .boolean, symbol: "lessthan",
                  layout: [.input("a"), .input("op"), .input("b")],
                  inputs: [number("a", 0), option("op", compareOptions, "<"), number("b", 5)], branchLabels: []),
        BlockSpec(opcode: .and, name: tr("Et", "And"), category: .data, shape: .boolean, symbol: "square.on.square",
                  layout: [.input("a"), .text(tr("et", "and")), .input("b")],
                  inputs: [InputSpec(key: "a", kind: .boolean), InputSpec(key: "b", kind: .boolean)], branchLabels: []),
        BlockSpec(opcode: .or, name: tr("Ou", "Or"), category: .data, shape: .boolean, symbol: "square.split.2x1",
                  layout: [.input("a"), .text(tr("ou", "or")), .input("b")],
                  inputs: [InputSpec(key: "a", kind: .boolean), InputSpec(key: "b", kind: .boolean)], branchLabels: []),
        BlockSpec(opcode: .not, name: tr("Non", "Not"), category: .data, shape: .boolean, symbol: "exclamationmark.square",
                  layout: [.text(tr("non", "not")), .input("a")], inputs: [InputSpec(key: "a", kind: .boolean)], branchLabels: []),
    ] }

    private static let ordered: [Opcode] = definitions.map(\.opcode)

    private static let cached = PerLanguage<[Opcode: BlockSpec]> {
        Dictionary(definitions.map { ($0.opcode, $0) }, uniquingKeysWith: { first, _ in first })
    }
    private static var specs: [Opcode: BlockSpec] { cached.value }
}
