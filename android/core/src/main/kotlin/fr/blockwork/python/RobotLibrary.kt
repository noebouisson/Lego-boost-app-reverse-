package fr.blockwork.python

import fr.blockwork.blocks.BlockCatalog
import fr.blockwork.blocks.BlockOption
import fr.blockwork.blocks.DetectedColor
import fr.blockwork.blocks.LightColor
import fr.blockwork.blocks.MotorTarget
import fr.blockwork.blocks.RobotDevice
import fr.blockwork.blocks.SoundId
import fr.blockwork.blocks.TiltAxis
import fr.blockwork.blocks.TiltDirection
import fr.blockwork.blocks.named
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Commandes du robot et fonctions de base, avec leurs noms de paramètres. */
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
        "range", "round", "sorted", "str", "sum")
    internal val listMethods = listOf("append", "count", "index", "insert", "pop", "remove", "reverse", "sort")
    internal val textMethods = listOf("lower", "replace", "split", "upper")

    // Choix écrits en français.
    val lights: List<Pair<String, LightColor>> = pairs(BlockCatalog.lightColorOptions)
    val sounds: List<Pair<String, SoundId>> = pairs(BlockCatalog.soundOptions)
    val colors: List<Pair<String, DetectedColor>> = pairs(BlockCatalog.detectedColorOptions)
    internal val motors = listOf("A" to MotorTarget.A, "B" to MotorTarget.B, "AB" to MotorTarget.AB, "externe" to MotorTarget.EXT)
    internal val directions = listOf("gauche" to TiltDirection.left, "droite" to TiltDirection.right,
        "avant" to TiltDirection.forward, "arrière" to TiltDirection.backward)
    internal val axes = listOf("gauche-droite" to TiltAxis.x, "avant-arrière" to TiltAxis.y)

    private inline fun <reified T : Enum<T>> pairs(options: List<BlockOption>) =
        options.mapNotNull { option -> named<T>(option.id)?.let { option.label to it } }

    /** Retrouve un choix sans tenir compte des accents ni des majuscules. */
    internal fun <T> choose(text: String, options: List<Pair<String, T>>, what: String): T {
        val wanted = simplify(text)
        options.firstOrNull { simplify(it.first) == wanted }?.let { return it.second }
        val names = options.joinToString(", ") { "\"${it.first}\"" }
        fail("$what « $text » n'existe pas. Choix possibles : $names.")
    }

    private fun simplify(text: String): String {
        val folded = Suggestion.fold(text).filter { it.isLetter() }
        return if (folded == "eteint") "eteinte" else folded
    }
}

/** Exécute les commandes `robot.…`. */
internal class RobotCommands(private val device: RobotDevice) {
    private var lastShakes = device.sensors().shakeCount

    suspend fun call(name: String, values: Map<String, PyValue>): PyValue {
        when (name) {
            "avance", "recule" -> {
                val speed = speed(values, "vitesse") * if (name == "avance") 1 else -1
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
            "lumiere" -> device.setLight(choice(values, "couleur", PythonLibrary.lights, "la couleur")
                ?: fail("il manque la couleur. Exemple : robot.lumiere(\"vert\")"))
            "son" -> device.playSound(choice(values, "nom", PythonLibrary.sounds, "le son")
                ?: fail("il manque le nom du son. Exemple : robot.son(\"bip\")"))
            else -> return read(name, values)
        }
        return PyValue.None
    }

    private suspend fun read(name: String, values: Map<String, PyValue>): PyValue {
        // Pause à chaque lecture, pour qu'une boucle d'attente n'occupe pas tout le processeur.
        delay(5)
        val sensors = device.sensors()
        return when (name) {
            "distance" -> number(sensors.distance ?: DISTANCE_WHEN_NOTHING)
            "couleur" -> PythonLibrary.colors.firstOrNull { it.second == sensors.color }?.let { PyValue.Text(it.first) } ?: PyValue.None
            "bouton" -> PyValue.Bool(sensors.buttonPressed)
            "secoue" -> PyValue.Bool(sensors.shakeCount > lastShakes).also { lastShakes = sensors.shakeCount }
            "penche" -> PyValue.Bool(sensors.isTilted(choice(values, "sens", PythonLibrary.directions, "le sens") ?: TiltDirection.any))
            "inclinaison" -> number(
                if (choice(values, "axe", PythonLibrary.axes, "l'axe") == TiltAxis.y) sensors.tiltY else sensors.tiltX)
            "rotation" -> number(sensors.rotations[motor(values, "moteur", MotorTarget.A)] ?: 0.0)
            else -> fail("le robot ne sait pas faire « $name ».")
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
        val seconds = value.number ?: fail("la durée doit être un nombre, pas ${value.typeName}.")
        if (seconds < 0) fail("la durée ne peut pas être négative.")
        return seconds
    }

    private fun speed(values: Map<String, PyValue>, key: String) = integer(values, key, 50, limit = 100.0)

    /** Nombre arrondi et ramené entre -limit et limit. */
    private fun integer(values: Map<String, PyValue>, key: String, default: Int, limit: Double): Int {
        val value = values[key] ?: return default
        val number = value.number ?: fail("« $key » doit être un nombre, pas ${value.typeName}.")
        val magnitude = kotlin.math.abs(number).coerceAtMost(limit).roundToInt()
        return if (number < 0) -magnitude else magnitude
    }

    private fun motor(values: Map<String, PyValue>, key: String, default: MotorTarget) =
        choice(values, key, PythonLibrary.motors, "le moteur") ?: default

    private fun <T> choice(values: Map<String, PyValue>, key: String, options: List<Pair<String, T>>, what: String): T? {
        val value = values[key] ?: return null
        if (value !is PyValue.Text) fail("$what doit être un texte entre guillemets, par exemple \"${options[0].first}\".")
        return PythonLibrary.choose(value.value, options, what)
    }

    private companion object {
        /** Valeur de `robot.distance()` quand rien n'est en vue. */
        const val DISTANCE_WHEN_NOTHING = 10.0
    }
}
