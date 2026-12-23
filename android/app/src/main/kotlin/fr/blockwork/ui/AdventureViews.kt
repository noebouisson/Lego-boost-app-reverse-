package fr.blockwork.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SportsScore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import fr.blockwork.app.AdventureLevel
import fr.blockwork.app.AdventureProgress
import fr.blockwork.app.AdventureStore
import fr.blockwork.app.AdventureTrack
import fr.blockwork.i18n.plural
import fr.blockwork.i18n.tr
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

// MARK: Carte

private val COLUMN = 150.dp
private val BUBBLE = 84.dp

/** Chemin horizontal de niveaux, un tronçon par monde. */
@Composable
fun AdventureMap(store: AdventureStore, open: (AdventureLevel) -> Unit) {
    val track = store.track
    val progress = remember { store.loadProgress() }
    val current = track.currentLevel(progress)
    Column {
        Row(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Icon(Icons.Rounded.Star, tr("étoiles", "stars"), tint = Theme.star)
            Text("${progress.totalStars} / ${track.levels.size * 3}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Écart vertical d'un niveau par rapport au milieu : dessine les virages du chemin.
            // Le titre du monde est au-dessus du niveau, ses étoiles en dessous.
            val height = maxHeight
            val swing = min(150.dp, (height - 220.dp) / 2).coerceAtLeast(0.dp)
            fun center(index: Int): Dp = height / 2 + swing * sin(index * 1.05f)
            val density = LocalDensity.current
            // Le niveau en cours est au milieu de l'écran.
            val scroll = rememberScrollState(with(density) { (COLUMN * (current.id - 0.5f) - maxWidth / 2).toPx() }.roundToInt().coerceAtLeast(0))
            Row(Modifier.fillMaxHeight().horizontalScroll(scroll).drawBehind {
                fun path(count: Int) = Path().apply {
                    for (index in 0 until count) {
                        val x = COLUMN.toPx() * (index + 0.5f)
                        val y = center(index).toPx()
                        val middle = x - COLUMN.toPx() / 2
                        if (index == 0) moveTo(x, y) else cubicTo(middle, center(index - 1).toPx(), middle, y, x, y)
                    }
                }
                track.worlds.forEachIndexed { index, world ->
                    val width = COLUMN.toPx() * world.levels.size
                    drawRect(Brush.verticalGradient(listOf(Theme.worldColor(world.id).copy(alpha = 0.12f), Theme.worldColor(world.id).copy(alpha = 0.38f))),
                        androidx.compose.ui.geometry.Offset(width * index, 0f), androidx.compose.ui.geometry.Size(width, size.height))
                }
                val stroke = Stroke(16.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawPath(path(track.levels.size), Color.White.copy(alpha = 0.14f), style = stroke)
                drawPath(path(current.id), Theme.star.copy(alpha = 0.75f), style = stroke)
            }) {
                for (world in track.worlds) Box {
                    Row {
                        for (level in world.levels) Box(Modifier.width(COLUMN).fillMaxHeight()) {
                            LevelBubble(level, Theme.worldColor(world.id), progress, level.id == current.id,
                                Modifier.offset(y = center(level.id - 1) - BUBBLE / 2)) { open(level) }
                        }
                    }
                    Row(Modifier.padding(16.dp, 10.dp).clip(CircleShape).background(Theme.worldColor(world.id)).padding(16.dp, 8.dp),
                        Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Icon(Theme.worldSymbol(world.id), null)
                        Text(tr("Monde ${world.id} · ${world.title}", "World ${world.id} · ${world.title}"), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun LevelBubble(level: AdventureLevel, color: Color, progress: AdventureProgress, isCurrent: Boolean, modifier: Modifier, open: () -> Unit) {
    val isUnlocked = progress.isUnlocked(level)
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(BUBBLE).clip(CircleShape).background(if (isUnlocked) color else Color(0xFF474747))
            .border(if (isCurrent) 7.dp else 4.dp, if (isCurrent) Theme.star else Color.White.copy(alpha = if (isUnlocked) 0.85f else 0.2f), CircleShape)
            .clickable(isUnlocked, onClick = open)
            .clearAndSetSemantics { contentDescription = tr("Niveau ${level.id}, ${level.title}${if (isUnlocked) "" else tr(", verrouillé", ", locked")}", "Level ${level.id}, ${level.title}${if (isUnlocked) "" else tr(", verrouillé", ", locked")}") },
            Alignment.Center) {
            if (isUnlocked) Text("${level.id}", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
            else Icon(Icons.Rounded.Lock, null, Modifier.size(30.dp), tint = Color.White.copy(alpha = 0.6f))
        }
        StarRow(progress.stars(level), 20.dp)
        Text(level.title, Modifier.padding(horizontal = 6.dp), Color.White.copy(alpha = if (isUnlocked) 1f else 0.5f), 14.sp,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// MARK: Partie

/** Éditeur d'un niveau, et écran de victoire. Passe au niveau suivant sans revenir à la carte. */
@Composable
fun AdventurePlay(app: AppModel, track: AdventureTrack, first: AdventureLevel, onClose: () -> Unit) {
    val store = app.adventures.getValue(track)
    var level by remember { mutableStateOf(first) }
    val stars = (app.mission as? MissionStatus.Succeeded)?.stars
    LaunchedEffect(stars) { if (stars != null) runCatching { store.save(store.loadProgress().record(stars, level)) } }
    Box {
        key(level.id) {
            if (track == AdventureTrack.BLOCKS) BlockEditorScreen(app, remember { store.program(level) }, store.programs, level, onClose)
            else PythonScreen(app, remember { store.code(level) }, store.codes, level, onClose)
        }
        AnimatedVisibility(stars != null, enter = fadeIn(), exit = fadeOut()) {
            // La valeur est gardée pendant la disparition.
            val won = remember { stars ?: 1 }
            Victory(level, track.sizeUnit, won, app::stop, {
                app.stop()
                onClose()
            }, track.levelAfter(level)?.let { next ->
                {
                    app.stop()
                    level = next
                }
            })
        }
    }
}

/** Mission, avancement, indice et barème, sous la barre du haut. */
@Composable
fun MissionPanel(app: AppModel, level: AdventureLevel, track: AdventureTrack, size: Int) {
    var showsHint by remember { mutableStateOf(false) }
    val compact = LocalCompact.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 820.dp).clip(RoundedCornerShape(18.dp)).background(Theme.panel).padding(16.dp, if (compact) 6.dp else 12.dp),
            Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Icon(Icons.Rounded.SportsScore, null, Modifier.size(28.dp), tint = Theme.star)
                Text(level.mission, Modifier.weight(1f), fontSize = if (compact) 16.sp else 18.sp, fontWeight = FontWeight.Bold)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    StarRow(level.stars(size), 18.dp)
                    Text("${plural(size, track.sizeUnit)} · 3★ = ${level.threeStars}", color = Theme.faint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Pill(tr("Indice", "Hint"), Icons.Rounded.Lightbulb, Color.White.copy(alpha = if (showsHint) 0.25f else 0.12f), height = 44.dp, fontSize = 15) {
                    showsHint = !showsHint
                }
            }
            if (showsHint) {
                Text(level.hint, fontSize = 16.sp)
                if (level.usesSensors && app.mode == HubMode.SIMULATED) {
                    Text(tr("En simulation : lance, puis touche le bouton du hub en haut pour régler les capteurs.", "In simulation: press Run, then tap the hub button at the top to set the sensors."), color = Theme.faint, fontSize = 14.sp)
                }
            }
            val (text, icon, color) = when (val mission = app.mission) {
                is MissionStatus.Running ->
                    Triple(tr("Étapes : ${mission.progress.completedSteps} / ${level.stepCount}", "Steps: ${mission.progress.completedSteps} / ${level.stepCount}"), Icons.AutoMirrored.Rounded.DirectionsRun, Theme.accent)
                is MissionStatus.Failed -> Triple(
                    if (mission.progress.brokeRule) tr("Trop tôt ! Une condition n'était pas remplie. Réessaie.", "Too soon! A condition was not met. Try again.")
                    else tr("Presque ! ${plural(mission.progress.completedSteps, "étape")} sur ${level.stepCount}. Réessaie.",
                        "Almost! ${plural(mission.progress.completedSteps, "step")} out of ${level.stepCount}. Try again."),
                    Icons.Rounded.Replay, Theme.warning)
                else -> return@Column
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = color)
                Text(text, color = color, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Écran de victoire : étoiles qui apparaissent une à une. `onNext` est null au dernier niveau. */
@Composable
private fun Victory(level: AdventureLevel, unit: String, stars: Int, onReplay: () -> Unit, onMap: () -> Unit, onNext: (() -> Unit)?) {
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        repeat(stars) {
            delay(300)
            shown++
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f)).pointerInput(Unit) { detectTapGestures { } }, Alignment.Center) {
        Column(Modifier.clip(RoundedCornerShape(32.dp)).background(Theme.panel).padding(36.dp, if (LocalCompact.current) 20.dp else 36.dp),
            Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
            Text(if (onNext == null) tr("Aventure terminée !", "Adventure complete!") else tr("Mission réussie !", "Mission complete!"), fontSize = 36.sp, fontWeight = FontWeight.ExtraBold)
            Row(Modifier.semantics(mergeDescendants = true) { contentDescription = tr("${plural(stars, "étoile")} sur 3", "${plural(stars, "star")} out of 3") }, Arrangement.spacedBy(10.dp),
                Alignment.CenterVertically) {
                for (index in 1..3) {
                    val isWon = index <= stars
                    val scale by animateFloatAsState(if (!isWon || index <= shown) 1f else 0f, spring(0.5f, 300f), label = "étoile")
                    Icon(if (isWon) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, Modifier.size(if (index == 2) 96.dp else 76.dp).graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }, tint = if (isWon) Theme.star else Color.White.copy(alpha = 0.25f))
                }
            }
            Text(if (stars == 3) tr("Parfait !", "Perfect!") else tr("Essaie avec ${plural(level.threeStars, unit)} ou moins pour 3 étoiles.",
                "Try with ${plural(level.threeStars, unit)} or fewer for 3 stars."),
                color = Color.White.copy(alpha = 0.8f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                val quiet = Color.White.copy(alpha = 0.15f)
                Pill(tr("Carte", "Map"), Icons.Rounded.Map, quiet, height = 56.dp, fontSize = 18, onClick = onMap)
                Pill(tr("Rejouer", "Replay"), Icons.Rounded.Replay, quiet, height = 56.dp, fontSize = 18, onClick = onReplay)
                if (onNext != null) Pill(tr("Suivant", "Next"), Icons.AutoMirrored.Rounded.ArrowForward, Theme.worldColor(1), height = 56.dp, fontSize = 18, onClick = onNext)
            }
        }
    }
}
