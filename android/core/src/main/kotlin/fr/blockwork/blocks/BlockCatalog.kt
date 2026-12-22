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

enum class BlockCategory(val title: String) {
    TRIGGERS("Déclencheurs"), ACTIONS("Actions"), CONTROL("Contrôle"), SENSORS("Capteurs"), DATA("Données")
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
    const val DEFAULT_VARIABLE = "compteur"

    val motorOptions = options(MotorTarget.A to "A", MotorTarget.B to "B", MotorTarget.AB to "A+B", MotorTarget.EXT to "externe")
    val detectedColorOptions = options(
        DetectedColor.red to "rouge", DetectedColor.yellow to "jaune", DetectedColor.green to "vert",
        DetectedColor.blue to "bleu", DetectedColor.white to "blanc", DetectedColor.black to "noir")
    val lightColorOptions = options(
        LightColor.red to "rouge", LightColor.orange to "orange", LightColor.yellow to "jaune", LightColor.green to "vert",
        LightColor.cyan to "turquoise", LightColor.lightBlue to "bleu clair", LightColor.blue to "bleu",
        LightColor.purple to "violet", LightColor.pink to "rose", LightColor.white to "blanc", LightColor.off to "éteinte")
    val soundOptions = options(
        SoundId.beep to "bip", SoundId.doubleBeep to "double bip", SoundId.rise to "montée", SoundId.fall to "descente",
        SoundId.success to "réussite", SoundId.error to "erreur", SoundId.laser to "laser", SoundId.robot to "robot")
    private val directionOptions = options(
        TiltDirection.any to "n'importe où", TiltDirection.forward to "vers l'avant", TiltDirection.backward to "vers l'arrière",
        TiltDirection.left to "à gauche", TiltDirection.right to "à droite")
    private val axisOptions = options(TiltAxis.x to "gauche-droite", TiltAxis.y to "avant-arrière")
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
    private val motor = choice("port", motorOptions)
    private val variable = InputSpec("name", InputKind.VariableName)

    private fun spec(opcode: Opcode, name: String, category: BlockCategory, shape: BlockShape, layout: String,
                     vararg inputs: InputSpec, branches: List<String> = emptyList()) =
        BlockSpec(opcode, name, category, shape, layout, inputs.toList(), branches)

    private val definitions = listOf(
        spec(Opcode.whenStarted, "Au démarrage", TRIGGERS, TRIGGER, "au démarrage"),
        spec(Opcode.whenColor, "Couleur détectée", TRIGGERS, TRIGGER, "quand la couleur est {color}", choice("color", detectedColorOptions)),
        spec(Opcode.whenDistanceBelow, "Distance inférieure", TRIGGERS, TRIGGER, "quand la distance < {distance}", number("distance", 5.0, 0.0, 10.0)),
        spec(Opcode.whenTilted, "Hub incliné", TRIGGERS, TRIGGER, "quand le hub penche {direction}", choice("direction", directionOptions)),
        spec(Opcode.whenShaken, "Hub secoué", TRIGGERS, TRIGGER, "quand le hub est secoué"),
        spec(Opcode.whenButton, "Bouton du hub", TRIGGERS, TRIGGER, "quand le bouton est pressé"),

        spec(Opcode.motorRunForSeconds, "Moteur pendant", ACTIONS, STATEMENT, "moteur {port} vitesse {speed} pendant {seconds} s", motor, speed(), seconds()),
        spec(Opcode.motorRunForDegrees, "Moteur sur un angle", ACTIONS, STATEMENT, "moteur {port} vitesse {speed} sur {degrees} °", motor, speed(), number("degrees", 360.0)),
        spec(Opcode.motorStart, "Démarrer le moteur", ACTIONS, STATEMENT, "démarrer moteur {port} vitesse {speed}", motor, speed()),
        spec(Opcode.motorStop, "Arrêter le moteur", ACTIONS, STATEMENT, "arrêter moteur {port}", motor),
        spec(Opcode.tankRunForSeconds, "Rouler pendant", ACTIONS, STATEMENT, "rouler A {left} B {right} pendant {seconds} s", speed("left"), speed("right"), seconds()),
        spec(Opcode.tankRunForDegrees, "Rouler sur un angle", ACTIONS, STATEMENT, "rouler A {left} B {right} sur {degrees} °", speed("left"), speed("right"), number("degrees", 360.0)),
        spec(Opcode.resetRotation, "Remettre la rotation à zéro", ACTIONS, STATEMENT, "rotation à zéro, moteur {port}", motor),
        spec(Opcode.setLight, "Couleur de la lumière", ACTIONS, STATEMENT, "lumière {color}", choice("color", lightColorOptions, LightColor.green.name)),
        spec(Opcode.playSound, "Jouer un son", ACTIONS, STATEMENT, "jouer le son {sound}", choice("sound", soundOptions)),

        spec(Opcode.wait, "Attendre", CONTROL, STATEMENT, "attendre {seconds} s", seconds()),
        spec(Opcode.repeatTimes, "Répéter", CONTROL, CONTAINER, "répéter {times} fois", number("times", 3.0, min = 0.0), branches = listOf("")),
        spec(Opcode.forever, "Répéter indéfiniment", CONTROL, CONTAINER, "répéter indéfiniment", branches = listOf("")),
        spec(Opcode.ifElse, "Si / sinon", CONTROL, CONTAINER, "si {condition}", condition(), branches = listOf("alors", "sinon")),
        spec(Opcode.waitUntil, "Attendre jusqu'à", CONTROL, STATEMENT, "attendre jusqu'à {condition}", condition()),
        spec(Opcode.stopProgram, "Tout arrêter", CONTROL, STATEMENT, "tout arrêter"),

        spec(Opcode.colorIs, "Couleur vue", SENSORS, BOOLEAN, "couleur = {color}", choice("color", detectedColorOptions)),
        spec(Opcode.distance, "Distance", SENSORS, NUMBER, "distance"),
        spec(Opcode.tiltAngle, "Inclinaison", SENSORS, NUMBER, "inclinaison {axis}", choice("axis", axisOptions)),
        spec(Opcode.isTilted, "Hub penché", SENSORS, BOOLEAN, "hub penché {direction}", choice("direction", directionOptions)),
        spec(Opcode.isButtonPressed, "Bouton pressé", SENSORS, BOOLEAN, "bouton pressé"),
        spec(Opcode.motorRotation, "Rotation du moteur", SENSORS, NUMBER, "rotation moteur {port}", motor),

        spec(Opcode.setVariable, "Donner une valeur", DATA, STATEMENT, "mettre {name} à {value}", variable, number("value", 0.0)),
        spec(Opcode.changeVariable, "Ajouter à une variable", DATA, STATEMENT, "ajouter {value} à {name}", number("value", 1.0), variable),
        spec(Opcode.variableValue, "Variable", DATA, NUMBER, "{name}", variable),
        spec(Opcode.math, "Calcul", DATA, NUMBER, "{a} {op} {b}", number("a", 1.0), choice("op", mathOptions), number("b", 1.0)),
        spec(Opcode.random, "Nombre au hasard", DATA, NUMBER, "hasard entre {from} et {to}", number("from", 1.0), number("to", 10.0)),
        spec(Opcode.compare, "Comparaison", DATA, BOOLEAN, "{a} {op} {b}", number("a", 0.0), choice("op", compareOptions), number("b", 5.0)),
        spec(Opcode.and, "Et", DATA, BOOLEAN, "{a} et {b}", condition("a"), condition("b")),
        spec(Opcode.or, "Ou", DATA, BOOLEAN, "{a} ou {b}", condition("a"), condition("b")),
        spec(Opcode.not, "Non", DATA, BOOLEAN, "non {a}", condition("a")),
    )

    private val specs = definitions.associateBy { it.opcode }

    fun spec(opcode: Opcode): BlockSpec = specs.getValue(opcode)

    /** Blocs d'une catégorie, dans l'ordre de la palette. */
    fun opcodes(category: BlockCategory) = definitions.filter { it.category == category }.map { it.opcode }

    /** Crée un bloc avec ses paramètres par défaut. */
    fun makeBlock(opcode: Opcode, variable: String = DEFAULT_VARIABLE): Block {
        val spec = spec(opcode)
        return Block(opcode = opcode, inputs = spec.inputs.associate { it.key to defaultValue(it.kind, variable) },
            branches = spec.branchLabels.map { emptyList() })
    }

    fun defaultValue(kind: InputKind, variable: String = DEFAULT_VARIABLE): Value = when (kind) {
        is InputKind.Number -> Value.Num(kind.default)
        InputKind.Condition -> Value.Bool(false)
        is InputKind.Choice -> Value.Option(kind.default)
        InputKind.VariableName -> Value.Variable(variable)
    }

    /** Vrai si un bloc de cette forme peut être déposé dans un paramètre de ce type. */
    fun accepts(kind: InputKind, shape: BlockShape) =
        (kind is InputKind.Number && shape == NUMBER) || (kind == InputKind.Condition && shape == BOOLEAN)
}
