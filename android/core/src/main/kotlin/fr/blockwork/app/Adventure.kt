package fr.blockwork.app

import fr.blockwork.blocks.BlockCatalog
import fr.blockwork.blocks.BlockShape
import fr.blockwork.blocks.DetectedColor
import fr.blockwork.blocks.LightColor
import fr.blockwork.blocks.Opcode
import fr.blockwork.blocks.Project
import fr.blockwork.blocks.Script
import fr.blockwork.blocks.SensorSnapshot
import fr.blockwork.blocks.SoundId
import fr.blockwork.blocks.allIds
import fr.blockwork.i18n.tr
import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable

/** Condition sur les capteurs au moment où une action commence. */
sealed interface MissionCondition {
    data object Button : MissionCondition
    data class Sees(val color: DetectedColor) : MissionCondition
    data class SeesNot(val color: DetectedColor) : MissionCondition
    data class NearerThan(val limit: Double) : MissionCondition
    data class NotNearerThan(val limit: Double) : MissionCondition
    /** Le hub a été secoué depuis le lancement. */
    data object Shaken : MissionCondition

    fun holds(sensors: SensorSnapshot, shakesAtStart: Int) = when (this) {
        Button -> sensors.buttonPressed
        is Sees -> sensors.color == color
        is SeesNot -> sensors.color != color
        is NearerThan -> sensors.distance?.let { it < limit } ?: false
        is NotNearerThan -> sensors.distance?.let { it >= limit } ?: true
        Shaken -> sensors.shakeCount > shakesAtStart
    }
}

/** Action observable du robot, attendue par une mission. */
sealed interface MissionAction {
    data object Forward : MissionAction
    data object Backward : MissionAction
    /** Les deux roues tournent à des vitesses différentes. */
    data object Turn : MissionAction
    data object Stopped : MissionAction
    data class Light(val color: LightColor) : MissionAction
    data class Sound(val sound: SoundId) : MissionAction
}

class MissionStep(
    val action: MissionAction,
    /** Durée du mouvement exigée, en secondes. */
    val seconds: ClosedRange<Double>? = null,
    /** Pause exigée entre l'événement précédent et cette action, en secondes. */
    val pauseBefore: Double = 0.0,
    val on: List<MissionCondition> = emptyList(),
)

sealed interface MissionGoal {
    val stepCount: Int
    /** Étapes à accomplir dans l'ordre ; d'autres actions peuvent s'intercaler. */
    class Sequence(val steps: List<MissionStep>) : MissionGoal { override val stepCount get() = steps.size }
    /** Avancer ce nombre de fois de suite, toujours plus vite. */
    class Accelerate(val times: Int) : MissionGoal { override val stepCount get() = times }
}

/** Action interdite tant que toutes les conditions ne sont pas réunies. */
class MissionRule(val action: MissionAction, val onlyWhen: List<MissionCondition>)

class AdventureLevel(
    /** Numéro du niveau, à partir de 1. Sert de clé de sauvegarde. */
    val id: Int,
    val title: String,
    val mission: String,
    val hint: String,
    /** Blocs proposés dans la palette (niveaux en blocs). */
    val blocks: List<Opcode> = emptyList(),
    /** Texte de départ (niveaux Python). */
    val starterCode: String = "",
    /** Tous les objectifs doivent être atteints dans une même exécution. */
    val goals: List<MissionGoal>,
    val rules: List<MissionRule> = emptyList(),
    /** Taille maximale du programme, en blocs ou en lignes, pour 3 et 2 étoiles. */
    val threeStars: Int,
    val twoStars: Int,
) {
    val stepCount get() = goals.sumOf { it.stepCount }
    /** Vrai si la réussite dépend d'un capteur, donc d'un geste du joueur. */
    val usesSensors get() = goals.any { goal -> goal is MissionGoal.Sequence && goal.steps.any { it.on.isNotEmpty() } }
    fun stars(size: Int) = if (size <= threeStars) 3 else if (size <= twoStars) 2 else 1

    /** Identifiant fixe, pour retrouver le programme d'un niveau. */
    internal val programId get() = "AD7E0000-0000-4000-8000-%012X".format(id)

    companion object {
        /** Blocs des scripts exécutables, sans compter les déclencheurs. */
        fun blockCount(project: Project) = project.scripts.filter { it.isRunnable }.sumOf { it.blocks.allIds().size - 1 }
    }
}

class AdventureWorld(val id: Int, val title: String, val levels: List<AdventureLevel>)

/** Aventure en blocs ou en Python : chacune a sa carte et ses étoiles. */
enum class AdventureTrack(val folderName: String) {
    BLOCKS("Aventures"), PYTHON("Aventures Python");

    /** Unité de taille d'un programme. */
    val sizeUnit get() = if (this == BLOCKS) tr("bloc", "block") else tr("ligne", "line")

    val worlds get() = if (this == BLOCKS) AdventureCatalog.worlds else PythonCatalog.worlds
    val levels get() = if (this == BLOCKS) AdventureCatalog.levels else PythonCatalog.levels
    fun levelAfter(level: AdventureLevel) = levels.firstOrNull { it.id == level.id + 1 }
    /** Premier niveau ouvert et pas encore réussi, ou le dernier si tout est fini. */
    fun currentLevel(progress: AdventureProgress) = levels.firstOrNull { progress.stars(it) == 0 } ?: levels.last()
}

/** Étoiles gagnées, par numéro de niveau. */
@Serializable
data class AdventureProgress(val stars: Map<Int, Int> = emptyMap()) {
    val totalStars get() = stars.values.sum()
    fun stars(level: AdventureLevel) = stars[level.id] ?: 0
    /** Le premier niveau est ouvert ; les autres le sont dès que le précédent est réussi. */
    fun isUnlocked(level: AdventureLevel) = level.id == 1 || (stars[level.id - 1] ?: 0) > 0
    /** Garde la meilleure note. */
    fun record(count: Int, level: AdventureLevel) = copy(stars = stars + (level.id to maxOf(stars(level), minOf(3, count))))
}

/** Sauvegarde d'une aventure : progression et programme de chaque niveau. */
class AdventureStore(val track: AdventureTrack, private val directory: File) {
    /** Programmes en blocs, ou Python, selon l'aventure. */
    val programs = DocumentStore(File(directory, "Programmes"), DocumentKind.blocks)
    val codes = DocumentStore(File(directory, "Programmes"), DocumentKind.python)
    private val progressFile = File(directory, "progression.json")

    fun loadProgress(): AdventureProgress =
        runCatching { json.decodeFromString(AdventureProgress.serializer(), progressFile.readText()) }.getOrElse { AdventureProgress() }

    @Throws(IOException::class)
    fun save(progress: AdventureProgress) =
        progressFile.writeAtomically(json.encodeToString(AdventureProgress.serializer(), progress))

    /** Programme en cours pour ce niveau en blocs, ou un programme de départ. */
    fun program(level: AdventureLevel): Project = programs.load(level.programId) ?: run {
        val trigger = level.blocks.firstOrNull { BlockCatalog.spec(it).shape == BlockShape.TRIGGER } ?: Opcode.whenStarted
        Project(level.programId, level.title, scripts = listOf(Script(x = 80.0, y = 160.0, blocks = listOf(BlockCatalog.makeBlock(trigger)))))
    }

    /** Code en cours pour ce niveau Python, ou le texte de départ. */
    fun code(level: AdventureLevel): PythonProject =
        codes.load(level.programId) ?: PythonProject(level.programId, level.title, code = level.starterCode)
}
