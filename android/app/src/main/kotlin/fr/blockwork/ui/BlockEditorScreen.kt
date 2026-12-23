package fr.blockwork.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import fr.blockwork.app.AdventureLevel
import fr.blockwork.app.AdventureTrack
import fr.blockwork.app.DocumentStore
import fr.blockwork.blocks.BlockCatalog
import fr.blockwork.blocks.BlockCategory
import fr.blockwork.blocks.Opcode
import fr.blockwork.blocks.Project
import fr.blockwork.blocks.Script
import fr.blockwork.blocks.SequenceRef
import fr.blockwork.blocks.Value
import fr.blockwork.i18n.tr
import kotlin.math.abs
import kotlin.math.roundToInt

/** Éditeur plein écran d'un projet en blocs, ou d'un niveau. */
@Composable
fun BlockEditorScreen(app: AppModel, project: Project, store: DocumentStore<Project>, level: AdventureLevel? = null, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val editor = remember { BlockEditor(project, store, level?.blocks?.toSet(), scope, density) }
    val context = remember { BlockContext(app, editor) }
    var showsHub by remember { mutableStateOf(false) }
    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val close = {
        app.stop()
        editor.saveNow()
        onClose()
    }
    BackHandler(onBack = close)
    DisposableEffect(Unit) { onDispose(editor::saveNow) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { editor.saveNow() }
    // La victoire s'affiche sous la feuille du simulateur : on la referme.
    LaunchedEffect(app.mission) { if (app.mission is MissionStatus.Succeeded) showsHub = false }

    Box(Modifier.fillMaxSize().onGloballyPositioned { root = it }) {
        Column {
            Box(Modifier.weight(1f)) {
                CanvasView(context)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TopBar(app, level, editor.project.name, editor::rename, app.execution.isRunning, close, { showsHub = true }) {
                        if (level != null) app.run(editor.project, level) else app.run(editor.project)
                    }
                    if (level != null) MissionPanel(app, level, AdventureTrack.BLOCKS, AdventureLevel.blockCount(editor.project))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceBetween) {
                        Variables(app)
                        app.execution.errorMessage?.let { message ->
                            Row(Modifier.widthIn(max = 420.dp).clip(RoundedCornerShape(16.dp)).background(Theme.danger).padding(14.dp, 10.dp),
                                Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Warning, null)
                                Text(message, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                ZoomControls(editor, Modifier.align(Alignment.BottomStart).padding(14.dp))
                TrashZone(editor, Modifier.align(Alignment.BottomEnd).padding(14.dp))
            }
            PaletteView(editor)
        }
        // Blocs qui suivent le doigt.
        editor.drag?.let { drag ->
            SequenceView(drag.blocks, null, Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).graphicsLayer {
                val origin = editor.finger - drag.grab - (root?.positionInRoot() ?: Offset.Zero)
                translationX = origin.x
                translationY = origin.y
                scaleX = editor.scale
                scaleY = editor.scale
                transformOrigin = TransformOrigin(0f, 0f)
                alpha = if (editor.isOverTrash) 0.45f else 0.92f
            })
        }
        when (val prompt = editor.prompt) {
            is EditorPrompt.Number -> NumberPad(prompt, { editor.prompt = null }) { editor.setInput(prompt.block, prompt.key, Value.Num(it)) }
            is EditorPrompt.NewVariable -> Question(tr("Nouvelle variable", "New variable"), initialText = "", confirm = tr("Créer", "Create"), onDismiss = { editor.prompt = null }) {
                editor.chooseVariable(it, prompt.block, prompt.key)
            }
            null -> {}
        }
        if (showsHub) HubSheet(app) { showsHub = false }
    }
}

/** Barre du haut des éditeurs : retour, nom, robot, lancer. `onRun` n'est appelé que si un hub est connecté. */
@Composable
fun TopBar(app: AppModel, level: AdventureLevel?, name: String, onRename: (String) -> Unit, isRunning: Boolean, onClose: () -> Unit,
           onHub: () -> Unit, extra: @Composable () -> Unit = {}, onRun: () -> Unit) {
    val rest = LocalRest.current
    Row(Modifier.fillMaxWidth().padding(16.dp, if (LocalCompact.current) 8.dp else 12.dp, 16.dp, 0.dp), Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically) {
        CircleButton(Icons.Rounded.GridView, tr("Retour", "Back"), onClose)
        if (level != null) {
            Box(Modifier.height(48.dp).clip(CircleShape).background(Theme.panel).padding(horizontal = 18.dp), Alignment.Center) {
                Text("${level.id}. ${level.title}", fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        } else {
            var field by remember { mutableStateOf(TextFieldValue(name)) }
            NameField(field, tr("Nom du projet", "Project name"), {
                field = it
                onRename(it.text)
            }, Modifier.width(230.dp)) { rest.requestFocus() }
        }
        Spacer(Modifier.weight(1f))
        extra()
        HubStatusButton(app, onClick = onHub)
        Pill(if (isRunning) tr("Arrêter", "Stop") else tr("Lancer", "Run"), if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            if (isRunning) Theme.danger else Theme.run, fontSize = 18) {
            // Le clavier cacherait le résultat.
            rest.requestFocus()
            if (isRunning) app.stop() else if (app.hub.isConnected) onRun() else onHub()
        }
    }
}

// MARK: Canvas

/** Grand plan de travail : déplacement à un doigt, zoom à deux doigts. */
@Composable
private fun CanvasView(context: BlockContext) {
    val editor = context.editor
    Box(Modifier.fillMaxSize().clipToBounds()
        .onGloballyPositioned { editor.geometry.canvas = it.boundsInRoot() }
        .pointerInput(Unit) {
            detectTransformGestures { center, pan, zoom, _ ->
                editor.pan += pan
                if (zoom != 1f) editor.zoom(editor.scale * zoom, center)
            }
        }
        // Fond à points qui suit le déplacement et le zoom.
        .drawBehind {
            val spacing = 40.dp.toPx() * editor.scale
            val points = ArrayList<Offset>()
            var y = editor.pan.y.mod(spacing)
            while (y < size.height) {
                var x = editor.pan.x.mod(spacing)
                while (x < size.width) {
                    points += Offset(x, y)
                    x += spacing
                }
                y += spacing
            }
            drawPoints(points, PointMode.Points, Color.White.copy(alpha = 0.10f), 3.dp.toPx(), StrokeCap.Round)
        }) {
        val scripts = editor.project.scripts
        Layout({
            for (script in scripts) key(script.id) {
                SequenceView(script.blocks, context, Modifier.track(editor.geometry.sequences, SequenceRef.OfScript(script.id))
                    .graphicsLayer { alpha = if (script.isRunnable || !startsSequence(script)) 1f else 0.75f })
            }
        }, Modifier.graphicsLayer {
            translationX = editor.pan.x
            translationY = editor.pan.y
            scaleX = editor.scale
            scaleY = editor.scale
            transformOrigin = TransformOrigin(0f, 0f)
        }.onGloballyPositioned { editor.geometry.content = it }.drawBehind {
            editor.target?.indicator?.let { frame ->
                val corner = Offset(frame.x.dp.toPx(), frame.y.dp.toPx())
                val size = Size(frame.width.dp.toPx(), frame.height.dp.toPx())
                drawRect(Color.White.copy(alpha = 0.35f), corner, size)
                drawRect(Color.White, corner, size, style = Stroke(3.dp.toPx()))
            }
        }) { measurables, constraints ->
            val placeables = measurables.map { it.measure(Constraints()) }
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeables.forEachIndexed { index, item ->
                    item.place(scripts[index].x.dp.roundToPx(), scripts[index].y.dp.roundToPx())
                }
            }
        }
    }
}

/** Vrai si le script commence par un bloc de séquence (et non par une valeur isolée). */
private fun startsSequence(script: Script) = script.blocks.firstOrNull()?.shape?.isSequenceBlock ?: false

@Composable
private fun ZoomControls(editor: BlockEditor, modifier: Modifier) {
    Row(modifier.clip(CircleShape).background(Theme.panel), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ editor.zoom(editor.scale - 0.2f) }) { Icon(Icons.Rounded.Remove, tr("Réduire", "Zoom out"), tint = Color.White) }
        Text("${(editor.scale * 100).roundToInt()} %", Modifier.clickable(onClickLabel = tr("Vue de départ", "Reset the view"), onClick = editor::resetView).padding(6.dp, 12.dp),
            fontSize = 15.sp, fontWeight = FontWeight.Bold)
        IconButton({ editor.zoom(editor.scale + 0.2f) }) { Icon(Icons.Rounded.Add, tr("Agrandir", "Zoom in"), tint = Color.White) }
    }
}

/** Valeurs des variables pendant l'exécution. */
@Composable
private fun Variables(app: AppModel) {
    val variables = app.execution.variables
    if (!app.execution.isRunning || variables.isEmpty()) return Spacer(Modifier)
    Column(Modifier.width(200.dp).clip(RoundedCornerShape(12.dp)).background(Theme.color(BlockCategory.DATA).copy(alpha = 0.9f)).padding(12.dp),
        Arrangement.spacedBy(4.dp)) {
        for ((name, value) in variables.toSortedMap()) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(name, fontSize = 15.sp)
            Text(Theme.format(value), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Corbeille : y déposer des blocs les supprime. */
@Composable
private fun TrashZone(editor: BlockEditor, modifier: Modifier) {
    val color by animateColorAsState(if (editor.isOverTrash) Theme.danger else Color.White.copy(alpha = 0.7f), label = "corbeille")
    Box(modifier.size(if (LocalCompact.current) 64.dp else 84.dp).onGloballyPositioned { editor.geometry.trash = it.boundsInRoot() }
        .background(color.copy(alpha = 0.15f), CircleShape).border(2.dp, color, CircleShape), Alignment.Center) {
        Icon(Icons.Rounded.Delete, tr("Corbeille", "Trash"), Modifier.size(32.dp), tint = color)
    }
}

// MARK: Palette

/** Palette en bas de l'écran : catégories, puis blocs à faire glisser vers le canvas. */
@Composable
private fun PaletteView(editor: BlockEditor) {
    val categories = remember { BlockCategory.entries.filter { editor.palette(it).isNotEmpty() } }
    var category by remember { mutableStateOf(categories.first()) }
    val compact = LocalCompact.current
    Column(Modifier.fillMaxWidth().onGloballyPositioned { editor.geometry.palette = it.boundsInRoot() }.background(Theme.panel)) {
        Row(Modifier.padding(14.dp, 8.dp, 14.dp, 0.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            for (item in categories) {
                Pill(item.title, Theme.symbol(item), Theme.color(item).copy(alpha = if (item == category) 1f else 0.35f), height = 36.dp, fontSize = 14) {
                    category = item
                }
            }
            Spacer(Modifier.weight(1f))
            if (!compact) Text(tr("Glisse un bloc vers le haut, ou touche-le pour l'ajouter", "Drag a block up, or tap it to add it"), color = Theme.faint, fontSize = 13.sp, maxLines = 1)
        }
        key(category) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(14.dp, if (compact) 8.dp else 14.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                for (opcode in editor.palette(category)) Template(editor, opcode)
            }
        }
    }
}

/** Modèle de la palette : le toucher l'ajoute, le tirer vers le haut le sort. */
@Composable
private fun Template(editor: BlockEditor, opcode: Opcode) {
    var position by remember { mutableStateOf<LayoutCoordinates?>(null) }
    BlockView(remember { BlockCatalog.makeBlock(opcode) }, null, Modifier
        .onGloballyPositioned { position = it }
        .semantics {
            contentDescription = tr("Bloc ${BlockCatalog.spec(opcode).name}", "${BlockCatalog.spec(opcode).name} block")
            onClick(tr("Ajouter", "Add")) {
                editor.addFromPalette(opcode)
                true
            }
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                var moved = Offset.Zero
                var isDragging = false
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        // Un geste d'abord horizontal fait défiler la palette.
                        if (change.isConsumed) break
                        moved += change.positionChange()
                        val finger = position?.takeIf { it.isAttached }?.localToRoot(change.position) ?: break
                        if (!change.pressed) {
                            if (isDragging) editor.endDrag() else editor.addFromPalette(opcode)
                            isDragging = false
                            change.consume()
                            break
                        }
                        if (isDragging) {
                            change.consume()
                            editor.moveDrag(finger)
                        } else if (moved.getDistance() > viewConfiguration.touchSlop) {
                            if (abs(moved.x) > abs(moved.y)) break
                            change.consume()
                            editor.startDrag(opcode, finger)
                            isDragging = true
                        }
                    }
                } finally {
                    if (isDragging) editor.cancelDrag()
                }
            }
        })
}

// MARK: Pavé numérique

@Composable
private fun NumberPad(prompt: EditorPrompt.Number, onDismiss: () -> Unit, onCommit: (Double) -> Unit) {
    var text by remember { mutableStateOf("") }
    val keyHeight = if (LocalCompact.current) 46.dp else 54.dp
    fun press(key: String) {
        text = when {
            key == "±" -> if (text.startsWith("-")) text.drop(1) else "-$text"
            key == Theme.decimalSeparator -> if (key in text) text else if (text.isEmpty() || text == "-") "${text}0$key" else text + key
            text.length < 9 -> text + key
            else -> text
        }
    }
    Overlay(onDismiss) {
        Panel(Modifier.width(290.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(text.ifEmpty { Theme.format(prompt.value) }, color = if (text.isEmpty()) Theme.faint else Color.White,
                        fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    if (prompt.min != null && prompt.max != null) {
                        Text(tr("de ${Theme.format(prompt.min)} à ${Theme.format(prompt.max)}", "from ${Theme.format(prompt.min)} to ${Theme.format(prompt.max)}"), color = Theme.faint, fontSize = 14.sp)
                    }
                }
                IconButton({ text = text.dropLast(1) }) { Icon(Icons.AutoMirrored.Rounded.Backspace, tr("Effacer", "Erase"), tint = Color.White) }
            }
            for (row in listOf("789", "456", "123", "±0${Theme.decimalSeparator}")) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                for (key in row) Box(Modifier.weight(1f).height(keyHeight).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.12f))
                    .clickable { press(key.toString()) }, Alignment.Center) {
                    Text(key.toString(), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Box(Modifier.fillMaxWidth().height(keyHeight).clip(RoundedCornerShape(10.dp)).background(Theme.accent).clickable {
                // Valeur saisie, bornée ; la valeur d'origine si rien n'a été saisi.
                val value = text.replace(',', '.').toDoubleOrNull() ?: prompt.value
                onDismiss()
                onCommit(value.coerceIn(prompt.min ?: -Double.MAX_VALUE, prompt.max ?: Double.MAX_VALUE))
            }, Alignment.Center) { Text("OK", color = Color.Black, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        }
    }
}
