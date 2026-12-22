package fr.blockwork.app

import fr.blockwork.blocks.Block
import fr.blockwork.blocks.BlockLocation
import fr.blockwork.blocks.Project
import fr.blockwork.blocks.SequenceRef
import fr.blockwork.blocks.SlotRef
import fr.blockwork.blocks.allIds
import fr.blockwork.blocks.blocksIn
import fr.blockwork.blocks.canInsert
import fr.blockwork.blocks.detach

data class Point(val x: Float, val y: Float)

data class Frame(val x: Float, val y: Float, val width: Float, val height: Float) {
    val maxX get() = x + width
    val midX get() = x + width / 2
    val area get() = width * height
    fun grown(by: Float) = Frame(x - by, y - by, width + 2 * by, height + 2 * by)
    operator fun contains(point: Point) = point.x >= x && point.x < maxX && point.y >= y && point.y < y + height
}

/** Cadres des éléments affichés sur le canvas, en coordonnées du canvas. */
class EditorLayout(
    val blocks: Map<String, Frame> = emptyMap(),
    val sequences: Map<SequenceRef, Frame> = emptyMap(),
    val slots: Map<SlotRef, Frame> = emptyMap(),
)

/** Endroit où un glisser-déposer aboutirait, et repère à dessiner. */
data class DropTarget(val location: BlockLocation, val indicator: Frame)

/** Trouve où déposer des blocs à partir de la position du doigt. */
object DropResolver {
    /** Tolérance autour d'un script pour s'y accrocher. */
    private const val SCRIPT_MARGIN = 28f

    /** `dragged` : blocs déplacés ; s'ils viennent du projet, ils y sont encore. */
    fun target(dragged: List<Block>, point: Point, project: Project, layout: EditorLayout): DropTarget? {
        val first = dragged.firstOrNull() ?: return null
        val moving = dragged.allIds()
        // Le projet tel qu'il sera une fois les blocs retirés de leur place d'origine.
        val remaining = project.detach(first.id).rest
        return if (first.shape.isSequenceBlock) sequenceTarget(dragged, point, remaining, layout, moving)
        else slotTarget(dragged, point, remaining, layout, moving)
    }

    private fun slotTarget(dragged: List<Block>, point: Point, project: Project, layout: EditorLayout, moving: Set<String>) =
        layout.slots.entries
            .filter { (slot, frame) ->
                slot.parent !in moving && point in frame.grown(10f) && project.canInsert(dragged, BlockLocation.InSlot(slot))
            }
            .minByOrNull { it.value.area }
            ?.let { (slot, frame) -> DropTarget(BlockLocation.InSlot(slot), frame.grown(3f)) }

    private fun sequenceTarget(dragged: List<Block>, point: Point, project: Project, layout: EditorLayout,
                               moving: Set<String>): DropTarget? {
        for ((ref, frame) in layout.sequences.entries.sortedBy { it.value.area }) {
            if (ref is SequenceRef.OfBranch && ref.parent in moving) continue
            // Une séquence absente du projet « après retrait » est celle qu'on déplace.
            val blocks = project.blocksIn(ref) ?: continue
            if (point !in frame.grown(if (ref is SequenceRef.OfScript) SCRIPT_MARGIN else 4f)) continue

            var index = blocks.count { block -> layout.blocks[block.id]?.let { it.midX < point.x } ?: false }
            if (!project.canInsert(dragged, BlockLocation.InSequence(ref, index))) {
                // Devant un déclencheur : on se place juste après.
                if (index != 0 || !project.canInsert(dragged, BlockLocation.InSequence(ref, 1))) continue
                index = 1
            }
            val next = blocks.getOrNull(index)?.let { layout.blocks[it.id] }
            val previous = blocks.getOrNull(index - 1)?.let { layout.blocks[it.id] }
            val x = next?.let { it.x - 2 } ?: previous?.let { it.maxX + 2 } ?: (frame.x + 4)
            return DropTarget(BlockLocation.InSequence(ref, index), Frame(x - 3, frame.y, 6f, frame.height))
        }
        return null
    }
}
