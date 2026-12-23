package fr.blockwork.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.blockwork.blocks.Block
import fr.blockwork.blocks.BlockCatalog
import fr.blockwork.blocks.BlockOption
import fr.blockwork.blocks.BlockShape
import fr.blockwork.blocks.InputKind
import fr.blockwork.blocks.LayoutPiece
import fr.blockwork.blocks.SequenceRef
import fr.blockwork.blocks.SlotRef
import fr.blockwork.blocks.Value
import fr.blockwork.i18n.tr

/** Éditeur auquel appartiennent des blocs. Sans lui (palette, aperçu), les blocs sont inertes. */
class BlockContext(val app: AppModel, val editor: BlockEditor)

/** Suite horizontale de blocs emboîtés. */
@Composable
fun SequenceView(blocks: List<Block>, context: BlockContext?, modifier: Modifier = Modifier) {
    Row(modifier, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
        for (block in blocks) key(block.id) { BlockView(block, context) }
    }
}

/** Un bloc, avec ses paramètres et ses sous-séquences. */
@Composable
fun BlockView(block: Block, context: BlockContext?, modifier: Modifier = Modifier) {
    val spec = BlockCatalog.spec(block.opcode)
    val outline = Theme.outline(spec.shape)
    val inSequence = spec.shape.isSequenceBlock
    Row(modifier
        .then(if (context != null) Modifier.live(block.id, context, outline) else Modifier)
        .clip(outline)
        .background(Theme.color(spec.category))
        .border(1.dp, Color.Black.copy(alpha = 0.25f), outline)
        .heightIn(min = if (inSequence) Theme.blockHeight else 34.dp)
        .padding(start = if (spec.shape == BlockShape.TRIGGER) 16.dp else if (spec.shape == BlockShape.BOOLEAN) 16.dp else 10.dp,
            end = if (spec.shape == BlockShape.BOOLEAN) 16.dp else 10.dp, top = if (inSequence) 6.dp else 4.dp, bottom = if (inSequence) 6.dp else 4.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Theme.symbol(block.opcode)?.let { Icon(it, null, Modifier.size(20.dp), tint = Color.White) }
        for (piece in spec.layout) when (piece) {
            is LayoutPiece.Text -> BlockLabel(piece.text)
            is LayoutPiece.Input -> InputView(block, piece.key, context)
        }
        spec.branchLabels.forEachIndexed { index, title ->
            if (title.isNotEmpty()) BlockLabel(title)
            // Toute la case accepte un dépôt, même vide.
            Box(Modifier
                .then(if (context != null) Modifier.track(context.editor.geometry.sequences, SequenceRef.OfBranch(block.id, index)) else Modifier)
                .clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.28f))
                .defaultMinSize(64.dp, Theme.blockHeight + 10.dp).padding(5.dp), Alignment.CenterStart) {
                SequenceView(block.branches.getOrElse(index) { emptyList() }, context)
            }
        }
    }
}

/** Bloc du canvas : mesuré, déplaçable, et surligné pendant l'exécution. */
@Composable
private fun Modifier.live(id: String, context: BlockContext, outline: androidx.compose.ui.graphics.Shape): Modifier {
    val (app, editor) = context.app to context.editor
    val highlight by remember(id) {
        derivedStateOf { if (app.execution.failedBlock == id) Theme.danger else if (id in app.execution.activeBlocks) Color.White else null }
    }
    val isDragged by remember(id) {
        derivedStateOf { editor.drag?.let { drag -> drag.source != null && drag.blocks.any { it.id == id } } ?: false }
    }
    var position by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return this
        .alpha(if (isDragged) 0.3f else 1f)
        .track(editor.geometry.blocks, id)
        .onGloballyPositioned { position = it }
        .pointerInput(id) {
            fun global(offset: Offset) = position?.takeIf { it.isAttached }?.localToRoot(offset)
            detectDragGestures({ start -> global(start)?.let { editor.startDrag(id, it) } }, editor::endDrag, editor::cancelDrag) { change, _ ->
                if (editor.drag?.source != id) return@detectDragGestures
                change.consume()
                global(change.position)?.let(editor::moveDrag)
            }
        }
        .then(highlight?.let { Modifier.border(4.dp, it, outline).padding(1.dp) } ?: Modifier)
}

@Composable
private fun BlockLabel(text: String) = Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)

// MARK: Paramètres

/** Paramètre d'un bloc : pastille à toucher, ou bloc emboîté. */
@Composable
private fun InputView(block: Block, key: String, context: BlockContext?) {
    val editor = context?.editor
    val value = block.inputs[key]
    val slot = if (editor != null) Modifier.track(editor.geometry.slots, SlotRef(block.id, key)) else Modifier
    when (val kind = BlockCatalog.spec(block.opcode).input(key)?.kind) {
        is InputKind.Number -> if (value is Value.Reporter) BlockView(value.block, context, slot) else {
            val number = (value as? Value.Num)?.value ?: kind.default
            Chip(Theme.format(number), modifier = slot, onClick = editor?.let {
                { it.prompt = EditorPrompt.Number(block.id, key, number, kind.min, kind.max) }
            })
        }
        InputKind.Condition -> if (value is Value.Reporter) BlockView(value.block, context, slot)
            else Box(slot.size(46.dp, 28.dp).background(Color.Black.copy(alpha = 0.3f), Theme.pointed))
        is InputKind.Choice -> {
            val selected = block.option(key) ?: kind.default
            MenuChip(kind.options.firstOrNull { it.id == selected }?.label ?: selected, Theme.swatch(selected), editor != null) { close ->
                for (option in kind.options) MenuItem(option, option.id == selected) {
                    close()
                    editor?.setInput(block.id, key, Value.Option(option.id))
                }
            }
        }
        InputKind.VariableName -> {
            val selected = block.variableName(key)
            MenuChip(selected ?: "?", null, editor != null) { close ->
                for (name in editor?.project?.variables.orEmpty()) MenuItem(BlockOption("", name), name == selected) {
                    close()
                    editor?.setInput(block.id, key, Value.Variable(name))
                }
                HorizontalDivider()
                DropdownMenuItem({ Text(tr("Nouvelle variable…", "New variable…"), fontSize = 16.sp) }, {
                    close()
                    editor?.prompt = EditorPrompt.NewVariable(block.id, key)
                }, leadingIcon = { Icon(Icons.Rounded.Add, null) })
            }
        }
        null -> {}
    }
}

/** Pastille blanche d'un paramètre. */
@Composable
private fun Chip(text: String, swatch: Color? = null, hasMenu: Boolean = false, modifier: Modifier = Modifier, onClick: (() -> Unit)?) {
    Row(modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.95f))
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .defaultMinSize(36.dp, 32.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (swatch != null) Swatch(swatch)
        Text(text, color = Color.Black.copy(alpha = 0.85f), fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        if (hasMenu) Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(16.dp), tint = Color.Black)
    }
}

@Composable
private fun Swatch(color: Color) = Box(Modifier.size(17.dp).background(color, CircleShape).border(1.dp, Color.Gray, CircleShape))

/** Pastille qui ouvre une liste de choix. */
@Composable
private fun MenuChip(text: String, swatch: Color?, isEnabled: Boolean, items: @Composable (close: () -> Unit) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        Chip(text, swatch, hasMenu = true, onClick = if (isEnabled) ({ isOpen = true }) else null)
        if (isEnabled) DropdownMenu(isOpen, { isOpen = false }) { items { isOpen = false } }
    }
}

@Composable
private fun MenuItem(option: BlockOption, isSelected: Boolean, onClick: () -> Unit) {
    val swatch = Theme.swatch(option.id)
    DropdownMenuItem({ Text(option.label, fontSize = 16.sp) }, onClick,
        leadingIcon = swatch?.let { { Swatch(it) } },
        trailingIcon = if (isSelected) ({ Icon(Icons.Rounded.Check, tr("choisi", "selected"), tint = Theme.accent) }) else null)
}
