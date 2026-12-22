package fr.blockwork.blocks

import java.util.UUID
import kotlinx.serialization.KSerializer
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Type d'un bloc. Le nom est celui écrit dans les fichiers de projet, comme sur iPad. */
@Suppress("EnumEntryName")
enum class Opcode {
    // Déclencheurs
    whenStarted, whenColor, whenDistanceBelow, whenTilted, whenShaken, whenButton,
    // Actions
    motorRunForSeconds, motorRunForDegrees, motorStart, motorStop, tankRunForSeconds, tankRunForDegrees,
    resetRotation, setLight, playSound,
    // Contrôle
    wait, repeatTimes, forever, ifElse, waitUntil, stopProgram,
    // Capteurs
    colorIs, distance, tiltAngle, isTilted, isButtonPressed, motorRotation,
    // Données
    setVariable, changeVariable, variableValue, math, random, compare, and, or, not,
}

/** Moteur ou paire de moteurs visé par un bloc. */
enum class MotorTarget { A, B, AB, EXT }

/** Couleurs reconnues par le capteur. */
@Suppress("EnumEntryName")
enum class DetectedColor { black, blue, green, yellow, red, white }

/** Couleurs de la lumière du hub. */
@Suppress("EnumEntryName")
enum class LightColor { off, pink, purple, blue, lightBlue, cyan, green, yellow, orange, red, white }

/** Sons synthétisés par l'app. */
@Suppress("EnumEntryName")
enum class SoundId { beep, doubleBeep, rise, fall, success, error, laser, robot }

/** Sens d'inclinaison du hub. */
@Suppress("EnumEntryName")
enum class TiltDirection { any, forward, backward, left, right }

@Suppress("EnumEntryName")
enum class TiltAxis { x, y }

/** Choix d'une énumération par son nom, null s'il est inconnu. */
inline fun <reified T : Enum<T>> named(id: String?): T? = enumValues<T>().firstOrNull { it.name == id }

/** Contenu d'un paramètre de bloc. */
@Serializable(with = ValueSerializer::class)
sealed interface Value {
    /** Nombre saisi par l'utilisateur. */
    data class Num(val value: Double) : Value
    /** `false` représente un emplacement de condition vide. */
    data class Bool(val value: Boolean) : Value
    /** Choix dans une liste (port, couleur, son, opérateur…), par identifiant. */
    data class Option(val id: String) : Value
    data class Variable(val name: String) : Value
    /** Bloc capteur ou opérateur emboîté dans le paramètre. */
    data class Reporter(val block: Block) : Value
}

object ValueSerializer : KSerializer<Value> {
    override val descriptor = buildClassSerialDescriptor("fr.blockwork.Value")

    override fun serialize(encoder: Encoder, value: Value) {
        encoder as JsonEncoder
        encoder.encodeJsonElement(JsonObject(mapOf(when (value) {
            is Value.Num -> "n" to JsonPrimitive(value.value)
            is Value.Bool -> "b" to JsonPrimitive(value.value)
            is Value.Option -> "o" to JsonPrimitive(value.id)
            is Value.Variable -> "v" to JsonPrimitive(value.name)
            is Value.Reporter -> "r" to encoder.json.encodeToJsonElement(Block.serializer(), value.block)
        })))
    }

    override fun deserialize(decoder: Decoder): Value {
        decoder as JsonDecoder
        val (key, element) = decoder.decodeJsonElement().jsonObject.entries.firstOrNull()
            ?: throw SerializationException("Valeur de bloc vide")
        return when (key) {
            "n" -> Value.Num(element.jsonPrimitive.double)
            "b" -> Value.Bool(element.jsonPrimitive.boolean)
            "o" -> Value.Option(element.jsonPrimitive.content)
            "v" -> Value.Variable(element.jsonPrimitive.content)
            "r" -> Value.Reporter(decoder.json.decodeFromJsonElement(Block.serializer(), element))
            else -> throw SerializationException("Valeur de bloc inconnue : $key")
        }
    }
}

fun newId(): String = UUID.randomUUID().toString().uppercase()

/** Nœud de l'arbre d'un programme. Immuable : une modification crée un nouveau bloc. */
@Serializable
data class Block(
    val id: String = newId(),
    val opcode: Opcode,
    /** Paramètres nommés ; les clés sont décrites par `BlockCatalog`. */
    val inputs: Map<String, Value> = emptyMap(),
    /** Sous-séquences : 1 pour une boucle, 2 pour si/sinon, aucune sinon. */
    val branches: List<List<Block>> = emptyList(),
) {
    val shape get() = BlockCatalog.spec(opcode).shape
    fun option(key: String) = (inputs[key] as? Value.Option)?.id
    fun variableName(key: String) = (inputs[key] as? Value.Variable)?.name
}

/** Séquence horizontale de blocs. Elle ne s'exécute que si son premier bloc est un déclencheur. */
@Serializable
data class Script(val id: String = newId(), val x: Double = 0.0, val y: Double = 0.0, val blocks: List<Block> = emptyList()) {
    val isRunnable get() = blocks.firstOrNull()?.shape == BlockShape.TRIGGER
}

/** Maintenant, en secondes depuis 1970. */
fun now(): Double = System.currentTimeMillis() / 1000.0

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Project(
    val id: String = newId(),
    val name: String,
    @EncodeDefault val modifiedAt: Double = now(),
    val scripts: List<Script> = emptyList(),
    val variables: List<String> = emptyList(),
)
