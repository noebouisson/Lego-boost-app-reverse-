package fr.blockwork.python

import fr.blockwork.blocks.DetectedColor
import fr.blockwork.blocks.LightColor
import fr.blockwork.blocks.MotorTarget
import fr.blockwork.blocks.RobotDevice
import fr.blockwork.blocks.SoundId
import fr.blockwork.blocks.TiltAxis
import fr.blockwork.blocks.TiltDirection
import fr.blockwork.i18n.AppLanguage
import fr.blockwork.i18n.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Valeur que l'on désigne par un texte : couleur, son, sens… */
class PythonChoice<T>(val french: String, val english: String, val value: T) {
    /** Nom dans la langue de l'app. */
    val name get() = tr(french, english)
}

/**
 * Commandes du robot et fonctions de base, avec leurs noms de paramètres.
 * Tout s'écrit en français ou en anglais, quelle que soit la langue de l'app ; le moteur travaille avec les noms français.
 */
object PythonLibrary {
    internal const val ROBOT = "robot"

    /** Paramètres de chaque commande. */
    internal val robotMethods = mapOf(
        "avance" to listOf("secondes", "vitesse"),
        "recule" to listOf("secondes", "vitesse"),
        "tourne" to listOf("secondes", "vitesse"),
        "roule" to listOf("a", "b", "secondes"),
        "roule_degres" to listOf("a", "b", "degres"),
        "moteur" to listOf("nom", "vitesse", "secondes"),
        "demarre" to listOf("vitesse", "moteur"),
        "stop" to listOf("moteur"),
        "lumiere" to listOf("couleur"),
        "son" to listOf("nom"),
        "distance" to emptyList(),
        "couleur" to emptyList(),
        "bouton" to emptyList(),
        "secoue" to emptyList(),
        "penche" to listOf("sens"),
        "inclinaison" to listOf("axe"),
        "rotation" to listOf("moteur"),
        "remet_a_zero" to listOf("moteur"),
    )

    internal val functions = setOf("abs", "attendre", "bool", "float", "hasard", "int", "len", "list", "max", "min", "print",
        "random", "range", "round", "sorted", "str", "sum", "wait")
    internal val listMethods = listOf("append", "count", "index", "insert", "pop", "remove", "reverse", "sort")
    internal val textMethods = listOf("lower", "replace", "split", "upper")

    // MARK: Noms anglais

    private val englishCommands = mapOf(
        "forward" to "avance", "backward" to "recule", "turn" to "tourne", "drive" to "roule",
        "drive_degrees" to "roule_degres", "motor" to "moteur", "start" to "demarre", "light" to "lumiere",
        "sound" to "son", "color" to "couleur", "button" to "bouton", "shaken" to "secoue", "tilted" to "penche",
        "tilt" to "inclinaison", "reset_rotation" to "remet_a_zero")
    private val englishParameters = mapOf(
        "seconds" to "secondes", "speed" to "vitesse", "degrees" to "degres", "name" to "nom", "motor" to "moteur",
        "color" to "couleur", "direction" to "sens", "axis" to "axe")

    /** Nom français d'une commande écrite dans l'une des deux langues, null si elle n'existe pas. */
    internal fun command(name: String): String? = (englishCommands[name] ?: name).takeIf { it in robotMethods }

    internal fun frenchParameter(name: String) = englishParameters[name] ?: name

    /** Nom d'un paramètre à montrer, dans la langue de l'app. */
    internal fun shownParameter(french: String) = tr(french, english(englishParameters, french))

    private fun english(names: Map<String, String>, french: String) =
        names.entries.firstOrNull { it.value == french }?.key ?: french

    /** « Tu voulais dire … ? », en cherchant d'abord dans la langue de l'app. */
    internal fun commandHint(name: String): String {
        val french = robotMethods.keys
        val english = french.map { english(englishCommands, it) }
        return Suggestion.hint(name, if (AppLanguage.current == AppLanguage.FRENCH) french else english)
            .ifEmpty { Suggestion.hint(name, french + english) }
    }

    // MARK: Choix

    val lights = listOf(
        PythonChoice("rouge", "red", LightColor.red), PythonChoice("orange", "orange", LightColor.orange),
        PythonChoice("jaune", "yellow", LightColor.yellow), PythonChoice("vert", "green", LightColor.green),
        PythonChoice("turquoise", "turquoise", LightColor.cyan),
        PythonChoice("bleu clair", "light blue", LightColor.lightBlue),
        PythonChoice("bleu", "blue", LightColor.blue), PythonChoice("violet", "purple", LightColor.purple),
        PythonChoice("rose", "pink", LightColor.pink), PythonChoice("blanc", "white", LightColor.white),
        PythonChoice("éteinte", "off", LightColor.off))
    val sounds = listOf(
        PythonChoice("bip", "beep", SoundId.beep), PythonChoice("double bip", "double beep", SoundId.doubleBeep),
        PythonChoice("montée", "rise", SoundId.rise), PythonChoice("descente", "fall", SoundId.fall),
        PythonChoice("réussite", "success", SoundId.success), PythonChoice("erreur", "error", SoundId.error),
        PythonChoice("laser", "laser", SoundId.laser), PythonChoice("robot", "robot", SoundId.robot))
    val colors = listOf(
        PythonChoice("rouge", "red", DetectedColor.red), PythonChoice("jaune", "yellow", DetectedColor.yellow),
        PythonChoice("vert", "green", DetectedColor.green), PythonChoice("bleu", "blue", DetectedColor.blue),
        PythonChoice("blanc", "white", DetectedColor.white), PythonChoice("noir", "black", DetectedColor.black))
    internal val motors = listOf(
        PythonChoice("A", "A", MotorTarget.A), PythonChoice("B", "B", MotorTarget.B), PythonChoice("AB", "AB", MotorTarget.AB),
        PythonChoice("externe", "external", MotorTarget.EXT))
    internal val directions = listOf(
        PythonChoice("gauche", "left", TiltDirection.left), PythonChoice("droite", "right", TiltDirection.right),
        PythonChoice("avant", "forward", TiltDirection.forward),
        PythonChoice("arrière", "backward", TiltDirection.backward))
    internal val axes = listOf(
        PythonChoice("gauche-droite", "left-right", TiltAxis.x),
        PythonChoice("avant-arrière", "front-back", TiltAxis.y))

    /** Retrouve un choix dans les deux langues, sans tenir compte des accents ni des majuscules. */
    internal fun <T> choose(text: String, options: List<PythonChoice<T>>, what: String): T {
        val wanted = simplify(text)
        options.firstOrNull { simplify(it.french) == wanted || simplify(it.english) == wanted }?.let { return it.value }
        val names = options.joinToString(", ") { "\"${it.name}\"" }
        fail(tr("$what « $text » n'existe pas. Choix possibles : $names.", "$what “$text” does not exist. Possible choices: $names."))
    }

    private fun simplify(text: String): String {
        val folded = Suggestion.fold(text).filter { it.isLetter() }
        return if (folded == "eteint") "eteinte" else folded
    }
}

/** Exécute les commandes `robot.…`. */
internal class RobotCommands(private val device: RobotDevice) {
    private var lastShakes = device.sensors().shakeCount

    /** `command` est le nom français de la commande, `name` celui écrit dans le programme. */
    suspend fun call(command: String, name: String, values: Map<String, PyValue>): PyValue {
        when (command) {
            "avance", "recule" -> {
                val speed = speed(values, "vitesse") * if (command == "avance") 1 else -1
                tank(speed, speed, seconds(values))
            }
            "tourne" -> speed(values, "vitesse").let { tank(it, -it, seconds(values)) }
            "roule" -> tank(speed(values, "a"), speed(values, "b"), seconds(values))
            "roule_degres" -> {
                val degrees = integer(values, "degres", 360, limit = 1_000_000.0)
                val left = speed(values, "a")
                val right = speed(values, "b")
                if (degrees != 0 && (left != 0 || right != 0)) device.runTankDegrees(left, right, degrees)
            }
            "moteur" -> {
                val motor = motor(values, "nom", MotorTarget.A)
                val seconds = seconds(values)
                val speed = speed(values, "vitesse")
                if (seconds > 0) device.runMotor(motor, speed, seconds)
            }
            "demarre" -> device.startMotor(motor(values, "moteur", MotorTarget.AB), speed(values, "vitesse"))
            "stop" -> device.stopMotor(motor(values, "moteur", MotorTarget.AB))
            "remet_a_zero" -> device.resetRotation(motor(values, "moteur", MotorTarget.A))
            "lumiere" -> device.setLight(choice(values, "couleur", PythonLibrary.lights, tr("la couleur", "the color"))
                ?: fail(tr("il manque la couleur. Exemple : robot.lumiere(\"vert\")", "the color is missing. Example: robot.light(\"green\")")))
            "son" -> device.playSound(choice(values, "nom", PythonLibrary.sounds, tr("le son", "the sound"))
                ?: fail(tr("il manque le nom du son. Exemple : robot.son(\"bip\")", "the name of the sound is missing. Example: robot.sound(\"beep\")")))
            else -> return read(command, name, values)
        }
        return PyValue.None
    }

    private suspend fun read(command: String, name: String, values: Map<String, PyValue>): PyValue {
        // Pause à chaque lecture, pour qu'une boucle d'attente n'occupe pas tout le processeur.
        delay(5)
        val sensors = device.sensors()
        return when (command) {
            "distance" -> number(sensors.distance ?: DISTANCE_WHEN_NOTHING)
            // Un programme en français compare à des noms français, un programme en anglais à des noms anglais.
            "couleur" -> PythonLibrary.colors.firstOrNull { it.value == sensors.color }
                ?.let { PyValue.Text(if (name == command) it.french else it.english) } ?: PyValue.None
            "bouton" -> PyValue.Bool(sensors.buttonPressed)
            "secoue" -> PyValue.Bool(sensors.shakeCount > lastShakes).also { lastShakes = sensors.shakeCount }
            "penche" -> PyValue.Bool(sensors.isTilted(choice(values, "sens", PythonLibrary.directions, tr("le sens", "the direction")) ?: TiltDirection.any))
            "inclinaison" -> number(
                if (choice(values, "axe", PythonLibrary.axes, "l'axe") == TiltAxis.y) sensors.tiltY else sensors.tiltX)
            "rotation" -> number(sensors.rotations[motor(values, "moteur", MotorTarget.A)] ?: 0.0)
            else -> fail(tr("le robot ne sait pas faire « $name ».", "the robot can't do “$name”."))
        }
    }

    private suspend fun tank(left: Int, right: Int, seconds: Double) {
        if (seconds > 0) device.runTank(left, right, seconds)
    }

    // MARK: Valeurs reçues

    private fun number(value: Double) =
        if (value == Math.rint(value)) PyValue.Integer(value.toLong()) else PyValue.Decimal(value)

    private fun seconds(values: Map<String, PyValue>): Double {
        val value = values["secondes"] ?: return 1.0
        val seconds = value.number ?: fail(tr("la durée doit être un nombre, pas ${value.typeName}.", "the duration must be a number, not ${value.typeName}."))
        if (seconds < 0) fail(tr("la durée ne peut pas être négative.", "the duration can't be negative."))
        return seconds
    }

    private fun speed(values: Map<String, PyValue>, key: String) = integer(values, key, 50, limit = 100.0)

    /** Nombre arrondi et ramené entre -limit et limit. */
    private fun integer(values: Map<String, PyValue>, key: String, default: Int, limit: Double): Int {
        val value = values[key] ?: return default
        val number = value.number ?: fail(tr("« $key » doit être un nombre, pas ${value.typeName}.", "“${PythonLibrary.shownParameter(key)}” must be a number, not ${value.typeName}."))
        val magnitude = kotlin.math.abs(number).coerceAtMost(limit).roundToInt()
        return if (number < 0) -magnitude else magnitude
    }

    private fun motor(values: Map<String, PyValue>, key: String, default: MotorTarget) =
        choice(values, key, PythonLibrary.motors, tr("le moteur", "the motor")) ?: default

    private fun <T> choice(values: Map<String, PyValue>, key: String, options: List<PythonChoice<T>>, what: String): T? {
        val value = values[key] ?: return null
        if (value !is PyValue.Text) fail(tr("$what doit être un texte entre guillemets, par exemple \"${options[0].name}\".", "$what must be a text between quotes, for example \"${options[0].name}\"."))
        return PythonLibrary.choose(value.value, options, what)
    }

    private companion object {
        /** Valeur de `robot.distance()` quand rien n'est en vue. */
        const val DISTANCE_WHEN_NOTHING = 10.0
    }
}
