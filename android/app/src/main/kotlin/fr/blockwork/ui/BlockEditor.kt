package fr.blockwork.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import fr.blockwork.app.DocumentStore
import fr.blockwork.app.DropResolver
import fr.blockwork.app.DropTarget
import fr.blockwork.app.EditorLayout
import fr.blockwork.app.Frame
import fr.blockwork.app.Point
import fr.blockwork.blocks.Block
import fr.blockwork.blocks.BlockCatalog
import fr.blockwork.blocks.BlockCategory
import fr.blockwork.blocks.Opcode
import fr.blockwork.blocks.Project
import fr.blockwork.blocks.Script
import fr.blockwork.blocks.SequenceRef
import fr.blockwork.blocks.SlotRef
import fr.blockwork.blocks.Value
import fr.blockwork.blocks.addVariable
import fr.blockwork.blocks.detach
import fr.blockwork.blocks.insert
import fr.blockwork.blocks.now
import fr.blockwork.blocks.registerVariables
import fr.blockwork.blocks.updateBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Enregistre un document une demi-seconde après sa dernière modification. */
class AutoSave(private val scope: CoroutineScope, private val save: () -> Unit) {
    private var job: Job? = null
    private var isPending = false

    fun schedule() {
        isPending = true
        job?.cancel()
        job = scope.launch {
            delay(500)
            flush()
        }
    }

    /** Enregistre tout de suite s'il reste une modification en attente. */
    fun flush() {
        if (!isPending) return
        isPending = false
        runCatching(save)
    }
}

/** Éléments mesurés à l'écran, lus pendant un glisser-déposer. */
class EditorGeometry {
    val blocks = HashMap<String, LayoutCoordinates>()
    val sequences = HashMap<SequenceRef, LayoutCoordinates>()
    val slots = HashMap<SlotRef, LayoutCoordinates>()
    /** Contenu du canvas : ses coordonnées internes ne dépendent ni du zoom ni du déplacement. */
    var content: LayoutCoordinates? = null
    var canvas = Rect.Zero
    var trash = Rect.Zero
    var palette = Rect.Zero

    fun layout(density: Float): EditorLayout {
        val content = content?.takeIf { it.isAttached } ?: return EditorLayout()
        fun <K> frames(items: HashMap<K, LayoutCoordinates>): Map<K, Frame> {
            items.values.removeAll { !it.isAttached }
            return items.mapValues { (_, item) ->
                val box = content.localBoundingBoxOf(item, clipBounds = false)
                Frame(box.left / density, box.top / density, box.width / density, box.height / density)
            }
        }
        return EditorLayout(frames(blocks), frames(sequences), frames(slots))
    }
}

/** Garde la position de cet élément à jour. */
fun <K> Modifier.track(items: HashMap<K, LayoutCoordinates>, key: K) = onGloballyPositioned { items[key] = it }

/** Bloc dont on choisit une valeur dans une fenêtre. */
sealed interface EditorPrompt {
    class Number(val block: String, val key: String, val value: Double, val min: Double?, val max: Double?) : EditorPrompt
    class NewVariable(val block: String, val key: String) : EditorPrompt
}

/**
 * État de l'éditeur de blocs : projet ouvert, zoom, glisser-déposer, sauvegarde automatique.
 * Les positions sont en pixels de l'écran ; celles des scripts, en dp du canvas.
 */
class BlockEditor(project: Project, private val store: DocumentStore<Project>, private val allowed: Set<Opcode>?,
                  scope: CoroutineScope, private val density: Float) {
    /** Blocs déplacés. `source` : premier bloc dans le projet, null s'ils viennent de la palette. */
    class Drag(val blocks: List<Block>, val source: String?, val grab: Offset, val layout: EditorLayout)

    var project by mutableStateOf(project)
        private set
    var scale by mutableFloatStateOf(1f)
        private set
    var pan by mutableStateOf(Offset(40 * density, 90 * density))
    var prompt by mutableStateOf<EditorPrompt?>(null)

    var drag by mutableStateOf<Drag?>(null)
        private set
    /** Position du doigt. Séparée de `drag` : elle change sans redessiner les blocs. */
    var finger by mutableStateOf(Offset.Zero)
        private set
    var isOverTrash by mutableStateOf(false)
        private set
    var target by mutableStateOf<DropTarget?>(null)
        private set

    val geometry = EditorGeometry()
    private val autoSave = AutoSave(scope) { store.save(this.project) }

    // MARK: Modifications du projet

    private fun commit(newProject: Project) {
        if (newProject == project) return
        project = newProject.copy(modifiedAt = now())
        autoSave.schedule()
    }

    fun saveNow() = autoSave.flush()
    fun rename(name: String) = commit(project.copy(name = name))

    fun setInput(block: String, key: String, value: Value) =
        commit(project.updateBlock(block) { it.copy(inputs = it.inputs + (key to value)) })

    /** Crée la variable si besoin et l'affecte au paramètre demandé. */
    fun chooseVariable(name: String, block: String, key: String) {
        if (name.isBlank()) return
        commit(project.addVariable(name).updateBlock(block) { it.copy(inputs = it.inputs + (key to Value.Variable(name.trim()))) })
    }

    /** Ajoute un bloc de la palette au milieu de la partie visible du canvas. */
    fun addFromPalette(opcode: Opcode) {
        val center = canvasPoint(geometry.canvas.center)
        val shift = project.scripts.size % 6 * 24f
        addScript(project, listOf(makeBlock(opcode)), Point(center.x - 120 + shift, center.y - 30 + shift))
    }

    private fun addScript(project: Project, blocks: List<Block>, at: Point) =
        commit(project.copy(scripts = project.scripts + scriptAt(blocks, at)).registerVariables(blocks))

    private fun scriptAt(blocks: List<Block>, at: Point) =
        Script(x = at.x.coerceAtLeast(0f).toDouble(), y = at.y.coerceAtLeast(0f).toDouble(), blocks = blocks)

    /** Blocs de la palette pour une catégorie. */
    fun palette(category: BlockCategory) = BlockCatalog.opcodes(category).filter { allowed == null || it in allowed }

    private fun makeBlock(opcode: Opcode) =
        BlockCatalog.makeBlock(opcode, project.variables.firstOrNull() ?: BlockCatalog.DEFAULT_VARIABLE)

    // MARK: Coordonnées et zoom

    private fun canvasPoint(position: Offset): Point {
        val point = (position - geometry.canvas.topLeft - pan) / (scale * density)
        return Point(point.x, point.y)
    }

    /** Change le zoom en gardant fixe un point du canvas (son centre par défaut). */
    fun zoom(newScale: Float, around: Offset = geometry.canvas.size.run { Offset(width / 2, height / 2) }) {
        val clamped = newScale.coerceIn(0.4f, 2f)
        pan = around - (around - pan) * (clamped / scale)
        scale = clamped
    }

    fun resetView() {
        scale = 1f
        pan = Offset(40 * density, 90 * density)
    }

    // MARK: Glisser-déposer

    fun startDrag(block: String, position: Offset) {
        val blocks = project.detach(block).removed
        val origin = geometry.blocks[block]?.takeIf { it.isAttached }?.positionInRoot() ?: position
        if (blocks.isNotEmpty()) start(Drag(blocks, block, position - origin, geometry.layout(density)), position)
    }

    fun startDrag(opcode: Opcode, position: Offset) =
        start(Drag(listOf(makeBlock(opcode)), null, Offset(40f, 26f) * (density * scale), geometry.layout(density)), position)

    private fun start(newDrag: Drag, position: Offset) {
        // Un second doigt ne remplace pas un déplacement en cours.
        if (drag != null) return
        drag = newDrag
        moveDrag(position)
    }

    fun moveDrag(position: Offset) {
        val drag = drag ?: return
        finger = position
        isOverTrash = position in geometry.trash || position in geometry.palette
        val origin = canvasPoint(position - drag.grab)
        target = if (isOverTrash) null
        else DropResolver.target(drag.blocks, Point(origin.x + 8, origin.y + 26), project, drag.layout)
    }

    /** Fin du geste : dépose, crée un nouveau script, ou supprime. */
    fun endDrag() {
        val drag = drag ?: return
        val rest = drag.source?.let { project.detach(it).rest } ?: project
        val origin = canvasPoint(finger - drag.grab)
        val insertion = target?.let { rest.insert(drag.blocks, it.location) }
        when {
            isOverTrash -> commit(rest)
            insertion == null -> addScript(rest, drag.blocks, origin)
            else -> {
                // Le bloc chassé d'un paramètre est reposé juste en dessous.
                val displaced = insertion.displaced?.let { listOf(scriptAt(listOf(it), Point(origin.x, origin.y + 90))) }.orEmpty()
                commit(insertion.project.copy(scripts = insertion.project.scripts + displaced).registerVariables(drag.blocks))
            }
        }
        cancelDrag()
    }

    fun cancelDrag() {
        drag = null
        target = null
        isOverTrash = false
    }
}
