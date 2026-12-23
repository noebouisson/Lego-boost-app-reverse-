package fr.blockwork.app

import fr.blockwork.blocks.BlockCatalog
import fr.blockwork.blocks.Opcode
import fr.blockwork.blocks.Project
import fr.blockwork.blocks.Script
import fr.blockwork.blocks.newId
import fr.blockwork.blocks.now
import fr.blockwork.i18n.tr
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Programme Python enregistré. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class PythonProject(val id: String = newId(), val name: String, @EncodeDefault val modifiedAt: Double = now(), val code: String = "")

/** Écrit un fichier sans jamais laisser de version à moitié écrite. */
internal fun File.writeAtomically(text: String) {
    val temporary = File(parentFile, "$name.tmp")
    temporary.writeText(text)
    Files.move(temporary.toPath(), toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

internal val json = Json { ignoreUnknownKeys = true }

/** Façon de lire et de copier un type de document. */
class DocumentKind<D>(
    val serializer: KSerializer<D>,
    val id: (D) -> String,
    val name: (D) -> String,
    val modifiedAt: (D) -> Double,
    val copy: (document: D, id: String, name: String, modifiedAt: Double) -> D,
    val create: (name: String) -> D,
) {
    companion object {
        val blocks = DocumentKind(Project.serializer(), { it.id }, { it.name }, { it.modifiedAt },
            { d, id, name, date -> d.copy(id = id, name = name, modifiedAt = date) },
            { Project(name = it, scripts = listOf(Script(x = 80.0, y = 120.0, blocks = listOf(BlockCatalog.makeBlock(Opcode.whenStarted))))) })
        val python = DocumentKind(PythonProject.serializer(), { it.id }, { it.name }, { it.modifiedAt },
            { d, id, name, date -> d.copy(id = id, name = name, modifiedAt = date) },
            { PythonProject(name = it, code = tr("# Mon programme\nrobot.avance(1)\n", "# My program\nrobot.forward(1)\n")) })
    }
}

/** Sauvegarde des documents : un fichier JSON chacun, dans un dossier. */
class DocumentStore<D>(private val directory: File, val kind: DocumentKind<D>) {
    init { directory.mkdirs() }

    /** Tous les documents lisibles, du plus récent au plus ancien. */
    @Synchronized
    fun loadAll(): List<D> = directory.listFiles { file -> file.extension == "json" }.orEmpty()
        .mapNotNull(::read).sortedByDescending(kind.modifiedAt)

    /** Document enregistré sous cet identifiant, null s'il est absent ou illisible. */
    @Synchronized
    fun load(id: String): D? = read(file(id))

    @Synchronized
    @Throws(IOException::class)
    fun save(document: D) = file(kind.id(document)).writeAtomically(json.encodeToString(kind.serializer, document))

    @Synchronized
    fun delete(document: D) { file(kind.id(document)).delete() }

    fun create(name: String): D = kind.create(name).also(::save)

    fun rename(document: D, name: String) = save(kind.copy(document, kind.id(document), name, now()))

    fun duplicate(document: D): D =
        kind.copy(document, newId(), kind.name(document) + tr(" (copie)", " (copy)"), now()).also(::save)

    private fun file(id: String) = File(directory, "$id.json")
    private fun read(file: File): D? = runCatching { json.decodeFromString(kind.serializer, file.readText()) }.getOrNull()
}
