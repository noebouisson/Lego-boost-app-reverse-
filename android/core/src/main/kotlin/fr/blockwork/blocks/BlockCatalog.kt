package fr.blockwork.blocks

import fr.blockwork.blocks.BlockCategory.ACTIONS
import fr.blockwork.blocks.BlockCategory.CONTROL
import fr.blockwork.blocks.BlockCategory.DATA
import fr.blockwork.blocks.BlockCategory.SENSORS
import fr.blockwork.blocks.BlockCategory.TRIGGERS
import fr.blockwork.blocks.BlockShape.BOOLEAN
import fr.blockwork.blocks.BlockShape.CONTAINER
import fr.blockwork.blocks.BlockShape.NUMBER
import fr.blockwork.blocks.BlockShape.STATEMENT
import fr.blockwork.blocks.BlockShape.TRIGGER
import fr.blockwork.i18n.perLanguage
import fr.blockwork.i18n.tr

enum class BlockCategory {
    TRIGGERS, ACTIONS, CONTROL, SENSORS, DATA;

    val title get() = when (this) {
        TRIGGERS -> tr("Déclencheurs", "Triggers")
        ACTIONS -> "Actions"
        CONTROL -> tr("Contrôle", "Control")
        SENSORS -> tr("Capteurs", "Sensors")
        DATA -> tr("Données", "Data")
    }
}

/** Forme d'un bloc, qui dit où il peut se placer. */
enum class BlockShape {
    /** En tête de séquence uniquement. */
    TRIGGER,
    /** Maillon d'une séquence. */
    STATEMENT,
    /** Maillon qui contient une ou plusieurs sous-séquences. */
    CONTAINER,
    /** Valeur numérique, à déposer dans un paramètre. */
    NUMBER,
    /** Condition, à déposer dans un paramètre booléen. */
    BOOLEAN;

    /** Vrai si le bloc se place dans une séquence (et non dans un paramètre). */
    val isSequenceBlock get() = this != NUMBER && this != BOOLEAN
}

data class BlockOption(val id: String, val label: String)

sealed interface InputKind {
    data class Number(val default: Double, val min: Double?, val max: Double?) : InputKind
    data object Condition : InputKind
    data class Choice(val options: List<BlockOption>, val default: String) : InputKind
    data object VariableName : InputKind
}

data class InputSpec(val key: String, val kind: InputKind)

/** Élément de l'étiquette d'un bloc : texte fixe ou paramètre. */
sealed interface LayoutPiece {
    data class Text(val text: String) : LayoutPiece
    data class Input(val key: String) : LayoutPiece
}

class BlockSpec(
    val opcode: Opcode, val name: String, val category: BlockCategory, val shape: BlockShape,
    layout: String, val inputs: List<InputSpec>,
    /** Une étiquette par sous-séquence. */
    val branchLabels: List<String>,
) {
    /** « moteur {port} » donne un texte puis un paramètre. */
    val layout: List<LayoutPiece> = Regex("""\{(\w+)\}|[^{}]+""").findAll(layout).mapNotNull { match ->
        val key = match.groupValues[1]
        if (key.isNotEmpty()) LayoutPiece.Input(key)
        else match.value.trim().takeIf { it.isNotEmpty() }?.let { LayoutPiece.Text(it) }
    }.toList()

    fun input(key: String) = inputs.firstOrNull { it.key == key }
}

/** Description de tous les blocs : palette, rendu, valeurs par défaut. */
object BlockCatalog {
    val defaultVariable get() = tr("compteur", "counter")

    val motorOptions by perLanguage { options(MotorTarget.A to "A", MotorTarget.B to "B", MotorTarget.AB to "A+B", MotorTarget.EXT to tr("externe", "external")) }
    val detectedColorOptions by perLanguage { options(
        DetectedColor.red to tr("rouge", "red"), DetectedColor.yellow to tr("jaune", "yellow"), DetectedColor.green to tr("vert", "green"),
        DetectedColor.blue to tr("bleu", "blue"), DetectedColor.white to tr("blanc", "white"), DetectedColor.black to tr("noir", "black")) }
    val lightColorOptions by perLanguage { options(
        LightColor.red to tr("rouge", "red"), LightColor.orange to "orange", LightColor.yellow to tr("jaune", "yellow"), LightColor.green to tr("vert", "green"),
        LightColor.cyan to "turquoise", LightColor.lightBlue to tr("bleu clair", "light blue"), LightColor.blue to tr("bleu", "blue"),
        LightColor.purple to tr("violet", "purple"), LightColor.pink to tr("rose", "pink"), LightColor.white to tr("blanc", "white"), LightColor.off to tr("éteinte", "off")) }
    val soundOptions by perLanguage { options(
        SoundId.beep to tr("bip", "beep"), SoundId.doubleBeep to tr("double bip", "double beep"), SoundId.rise to tr("montée", "rise"), SoundId.fall to tr("descente", "fall"),
        SoundId.success to tr("réussite", "success"), SoundId.error to tr("erreur", "error"), SoundId.laser to "laser", SoundId.robot to "robot") }
    private val directionOptions by perLanguage { options(
        TiltDirection.any to tr("n'importe où", "anywhere"), TiltDirection.forward to tr("vers l'avant", "forward"), TiltDirection.backward to tr("vers l'arrière", "backward"),
        TiltDirection.left to tr("à gauche", "left"), TiltDirection.right to tr("à droite", "right")) }
    private val axisOptions by perLanguage { options(TiltAxis.x to tr("gauche-droite", "left-right"), TiltAxis.y to tr("avant-arrière", "front-back")) }
    private val mathOptions = listOf("+" to "+", "-" to "−", "*" to "×", "/" to "÷", "mod" to "modulo").map { BlockOption(it.first, it.second) }
    private val compareOptions = listOf("<", "=", ">").map { BlockOption(it, it) }

    private fun <T : Enum<T>> options(vararg pairs: Pair<T, String>) = pairs.map { BlockOption(it.first.name, it.second) }
    private fun number(key: String, value: Double, min: Double? = null, max: Double? = null) =
        InputSpec(key, InputKind.Number(value, min, max))
    private fun choice(key: String, options: List<BlockOption>, default: String = options[0].id) =
        InputSpec(key, InputKind.Choice(options, default))
    private fun speed(key: String = "speed") = number(key, 50.0, -100.0, 100.0)
    private fun seconds() = number("seconds", 1.0, min = 0.0)
    private fun condition(key: String = "condition") = InputSpec(key, InputKind.Condition)
    private val motor get() = choice("port", motorOptions)
    private val variable = InputSpec("name", InputKind.VariableName)

    private fun spec(opcode: Opcode, name: String, category: BlockCategory, shape: BlockShape, layout: String,
                     vararg inputs: InputSpec, branches: List<String> = emptyList()) =
        BlockSpec(opcode, name, category, shape, layout, inputs.toList(), branches)

    private val definitions by perLanguage { listOf(
        spec(Opcode.whenStarted, tr("Au démarrage", "When started"), TRIGGERS, TRIGGER, tr("au démarrage", "when started")),
        spec(Opcode.whenColor, tr("Couleur détectée", "Color seen"), TRIGGERS, TRIGGER, tr("quand la couleur est {color}", "when the color is {color}"), choice("color", detectedColorOptions)),
        spec(Opcode.whenDistanceBelow, tr("Distance inférieure", "Distance below"), TRIGGERS, TRIGGER, tr("quand la distance < {distance}", "when distance < {distance}"), number("distance", 5.0, 0.0, 10.0)),
        spec(Opcode.whenTilted, tr("Hub incliné", "Hub tilted"), TRIGGERS, TRIGGER, tr("quand le hub penche {direction}", "when the hub tilts {direction}"), choice("direction", directionOptions)),
        spec(Opcode.whenShaken, tr("Hub secoué", "Hub shaken"), TRIGGERS, TRIGGER, tr("quand le hub est secoué", "when the hub is shaken")),
        spec(Opcode.whenButton, tr("Bouton du hub", "Hub button"), TRIGGERS, TRIGGER, tr("quand le bouton est pressé", "when the button is pressed")),

        spec(Opcode.motorRunForSeconds, tr("Moteur pendant", "Motor for a time"), ACTIONS, STATEMENT, tr("moteur {port} vitesse {speed} pendant {seconds} s", "motor {port} speed {speed} for {seconds} s"), motor, speed(), seconds()),
        spec(Opcode.motorRunForDegrees, tr("Moteur sur un angle", "Motor over an angle"), ACTIONS, STATEMENT, tr("moteur {port} vitesse {speed} sur {degrees} °", "motor {port} speed {speed} over {degrees} °"), motor, speed(), number("degrees", 360.0)),
        spec(Opcode.motorStart, tr("Démarrer le moteur", "Start the motor"), ACTIONS, STATEMENT, tr("démarrer moteur {port} vitesse {speed}", "start motor {port} speed {speed}"), motor, speed()),
        spec(Opcode.motorStop, tr("Arrêter le moteur", "Stop the motor"), ACTIONS, STATEMENT, tr("arrêter moteur {port}", "stop motor {port}"), motor),
        spec(Opcode.tankRunForSeconds, tr("Rouler pendant", "Drive for a time"), ACTIONS, STATEMENT, tr("rouler A {left} B {right} pendant {seconds} s", "drive A {left} B {right} for {seconds} s"), speed("left"), speed("right"), seconds()),
        spec(Opcode.tankRunForDegrees, tr("Rouler sur un angle", "Drive over an angle"), ACTIONS, STATEMENT, tr("rouler A {left} B {right} sur {degrees} °", "drive A {left} B {right} over {degrees} °"), speed("left"), speed("right"), number("degrees", 360.0)),
        spec(Opcode.resetRotation, tr("Remettre la rotation à zéro", "Reset the rotation"), ACTIONS, STATEMENT, tr("rotation à zéro, moteur {port}", "reset rotation, motor {port}"), motor),
        spec(Opcode.setLight, tr("Couleur de la lumière", "Light color"), ACTIONS, STATEMENT, tr("lumière {color}", "light {color}"), choice("color", lightColorOptions, LightColor.green.name)),
        spec(Opcode.playSound, tr("Jouer un son", "Play a sound"), ACTIONS, STATEMENT, tr("jouer le son {sound}", "play sound {sound}"), choice("sound", soundOptions)),

        spec(Opcode.wait, tr("Attendre", "Wait"), CONTROL, STATEMENT, tr("attendre {seconds} s", "wait {seconds} s"), seconds()),
        spec(Opcode.repeatTimes, tr("Répéter", "Repeat"), CONTROL, CONTAINER, tr("répéter {times} fois", "repeat {times} times"), number("times", 3.0, min = 0.0), branches = listOf("")),
        spec(Opcode.forever, tr("Répéter indéfiniment", "Repeat forever"), CONTROL, CONTAINER, tr("répéter indéfiniment", "repeat forever"), branches = listOf("")),
        spec(Opcode.ifElse, tr("Si / sinon", "If / else"), CONTROL, CONTAINER, tr("si {condition}", "if {condition}"), condition(), branches = listOf(tr("alors", "then"), tr("sinon", "else"))),
        spec(Opcode.waitUntil, tr("Attendre jusqu'à", "Wait until"), CONTROL, STATEMENT, tr("attendre jusqu'à {condition}", "wait until {condition}"), condition()),
        spec(Opcode.stopProgram, tr("Tout arrêter", "Stop everything"), CONTROL, STATEMENT, tr("tout arrêter", "stop everything")),

        spec(Opcode.colorIs, tr("Couleur vue", "Color in view"), SENSORS, BOOLEAN, tr("couleur = {color}", "color = {color}"), choice("color", detectedColorOptions)),
        spec(Opcode.distance, "Distance", SENSORS, NUMBER, "distance"),
        spec(Opcode.tiltAngle, tr("Inclinaison", "Tilt"), SENSORS, NUMBER, tr("inclinaison {axis}", "tilt {axis}"), choice("axis", axisOptions)),
        spec(Opcode.isTilted, tr("Hub penché", "Hub leaning"), SENSORS, BOOLEAN, tr("hub penché {direction}", "hub tilted {direction}"), choice("direction", directionOptions)),
        spec(Opcode.isButtonPressed, tr("Bouton pressé", "Button pressed"), SENSORS, BOOLEAN, tr("bouton pressé", "button pressed")),
        spec(Opcode.motorRotation, tr("Rotation du moteur", "Motor rotation"), SENSORS, NUMBER, tr("rotation moteur {port}", "rotation of motor {port}"), motor),

        spec(Opcode.setVariable, tr("Donner une valeur", "Set a value"), DATA, STATEMENT, tr("mettre {name} à {value}", "set {name} to {value}"), variable, number("value", 0.0)),
        spec(Opcode.changeVariable, tr("Ajouter à une variable", "Add to a variable"), DATA, STATEMENT, tr("ajouter {value} à {name}", "add {value} to {name}"), number("value", 1.0), variable),
        spec(Opcode.variableValue, "Variable", DATA, NUMBER, "{name}", variable),
        spec(Opcode.math, tr("Calcul", "Calculation"), DATA, NUMBER, "{a} {op} {b}", number("a", 1.0), choice("op", mathOptions), number("b", 1.0)),
        spec(Opcode.random, tr("Nombre au hasard", "Random number"), DATA, NUMBER, tr("hasard entre {from} et {to}", "random between {from} and {to}"), number("from", 1.0), number("to", 10.0)),
        spec(Opcode.compare, tr("Comparaison", "Comparison"), DATA, BOOLEAN, "{a} {op} {b}", number("a", 0.0), choice("op", compareOptions), number("b", 5.0)),
        spec(Opcode.and, tr("Et", "And"), DATA, BOOLEAN, tr("{a} et {b}", "{a} and {b}"), condition("a"), condition("b")),
        spec(Opcode.or, tr("Ou", "Or"), DATA, BOOLEAN, tr("{a} ou {b}", "{a} or {b}"), condition("a"), condition("b")),
        spec(Opcode.not, tr("Non", "Not"), DATA, BOOLEAN, tr("non {a}", "not {a}"), condition("a")),
    ) }

    private val specs by perLanguage { definitions.associateBy { it.opcode } }

    fun spec(opcode: Opcode): BlockSpec = specs.getValue(opcode)

    /** Blocs d'une catégorie, dans l'ordre de la palette. */
    fun opcodes(category: BlockCategory) = definitions.filter { it.category == category }.map { it.opcode }

    /** Crée un bloc avec ses paramètres par défaut. */
    fun makeBlock(opcode: Opcode, variable: String = defaultVariable): Block {
        val spec = spec(opcode)
        return Block(opcode = opcode, inputs = spec.inputs.associate { it.key to defaultValue(it.kind, variable) },
            branches = spec.branchLabels.map { emptyList() })
    }

    fun defaultValue(kind: InputKind, variable: String = defaultVariable): Value = when (kind) {
        is InputKind.Number -> Value.Num(kind.default)
        InputKind.Condition -> Value.Bool(false)
        is InputKind.Choice -> Value.Option(kind.default)
        InputKind.VariableName -> Value.Variable(variable)
    }

    /** Vrai si un bloc de cette forme peut être déposé dans un paramètre de ce type. */
    fun accepts(kind: InputKind, shape: BlockShape) =
        (kind is InputKind.Number && shape == NUMBER) || (kind == InputKind.Condition && shape == BOOLEAN)
}
