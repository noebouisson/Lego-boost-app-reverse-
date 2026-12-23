package fr.blockwork.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TurnRight
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.blockwork.blocks.BlockCategory
import fr.blockwork.blocks.BlockShape
import fr.blockwork.blocks.Opcode
import fr.blockwork.i18n.plural
import fr.blockwork.i18n.tr
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * Endroit neutre qui prend le focus pour fermer le clavier.
 * `clearFocus` ne suffit pas : avant Android 9, le système redonne aussitôt le focus au champ de texte.
 */
val LocalRest = staticCompositionLocalOf { FocusRequester() }

/** Vrai sur un écran bas, comme un téléphone. */
val LocalCompact = staticCompositionLocalOf { false }

/** Couleurs, dimensions et symboles de l'interface. */
object Theme {
    val blockHeight = 52.dp
    val canvas = Color(0xFF1A1C26)
    val panel = Color(0xFF262936)
    val accent = Color(0xFF5CC79E)
    val star = Color(0xFFFFCC38)
    val faint = Color.White.copy(alpha = 0.6f)
    val run = Color(0xFF2EB359)
    val danger = Color(0xFFD9342B)
    val warning = Color(0xFFFFA040)

    fun color(category: BlockCategory) = when (category) {
        BlockCategory.TRIGGERS -> Color(0xFFEDA829)
        BlockCategory.ACTIONS -> Color(0xFF3D8CEB)
        BlockCategory.CONTROL -> Color(0xFFE37338)
        BlockCategory.SENSORS -> Color(0xFF33AD9E)
        BlockCategory.DATA -> Color(0xFF9E6BDB)
    }

    fun symbol(category: BlockCategory) = when (category) {
        BlockCategory.TRIGGERS -> Icons.Rounded.Bolt
        BlockCategory.ACTIONS -> Icons.Rounded.Settings
        BlockCategory.CONTROL -> Icons.Rounded.Repeat
        BlockCategory.SENSORS -> Icons.Rounded.Sensors
        BlockCategory.DATA -> Icons.Rounded.Tag
    }

    fun symbol(opcode: Opcode): ImageVector? = when (opcode) {
        Opcode.whenStarted -> Icons.Rounded.PlayArrow
        Opcode.whenColor -> Icons.Rounded.Palette
        Opcode.whenDistanceBelow -> Icons.Rounded.Straighten
        Opcode.whenTilted -> Icons.Rounded.ScreenRotation
        Opcode.whenShaken -> Icons.Rounded.Vibration
        Opcode.whenButton -> Icons.Rounded.RadioButtonChecked
        Opcode.motorRunForSeconds -> Icons.Rounded.Timer
        Opcode.motorRunForDegrees -> Icons.AutoMirrored.Rounded.RotateRight
        Opcode.motorStart -> Icons.Rounded.PlayCircle
        Opcode.motorStop -> Icons.Rounded.StopCircle
        Opcode.tankRunForSeconds -> Icons.Rounded.DirectionsCar
        Opcode.tankRunForDegrees -> Icons.Rounded.TurnRight
        Opcode.resetRotation -> Icons.Rounded.RestartAlt
        Opcode.setLight -> Icons.Rounded.Lightbulb
        Opcode.playSound -> Icons.AutoMirrored.Rounded.VolumeUp
        Opcode.wait -> Icons.Rounded.HourglassBottom
        Opcode.repeatTimes -> Icons.Rounded.Repeat
        Opcode.forever -> Icons.Rounded.AllInclusive
        Opcode.ifElse -> Icons.AutoMirrored.Rounded.CallSplit
        Opcode.waitUntil -> Icons.Rounded.HourglassTop
        Opcode.stopProgram -> Icons.Rounded.Block
        Opcode.setVariable -> Icons.Rounded.Edit
        Opcode.changeVariable -> Icons.Rounded.Add
        // Valeurs et conditions : sans symbole.
        else -> null
    }

    fun worldColor(id: Int) = when (id) {
        1 -> Color(0xFF3D9E80)
        2 -> Color(0xFFE07542)
        3 -> Color(0xFF4085E0)
        else -> Color(0xFF9966DB)
    }

    fun worldSymbol(id: Int) = when (id) {
        1 -> Icons.AutoMirrored.Rounded.DirectionsWalk
        2 -> Icons.Rounded.Repeat
        3 -> Icons.Rounded.Visibility
        else -> Icons.Rounded.Psychology
    }

    /** Pastille de couleur d'un choix « couleur » (lumière ou capteur), null pour les autres choix. */
    fun swatch(option: String): Color? = when (option) {
        "off" -> Color(0xFF404040)
        "black" -> Color.Black
        "pink" -> Color(0xFFFF73BF)
        "purple" -> Color(0xFF9E52E6)
        "blue" -> Color(0xFF2659F2)
        "lightBlue" -> Color(0xFF73B8FF)
        "cyan" -> Color(0xFF33D9CC)
        "green" -> Color(0xFF33C74D)
        "yellow" -> Color(0xFFFAD926)
        "orange" -> Color(0xFFFF8C1A)
        "red" -> Color(0xFFEB3333)
        "white" -> Color.White
        else -> null
    }

    /** Virgule en français, point en anglais. */
    val decimalSeparator get() = tr(",", ".")

    /** Nombre affiché sans décimales inutiles. */
    fun format(value: Double): String =
        if (value == Math.rint(value) && abs(value) < 1e9) value.toLong().toString()
        else String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.').replace(".", decimalSeparator)

    /** Forme à bouts pointus des blocs « condition ». */
    val pointed: Shape = GenericShape { size, _ ->
        val inset = min(size.height, size.width) / 2
        moveTo(0f, size.height / 2)
        lineTo(inset, 0f)
        lineTo(size.width - inset, 0f)
        lineTo(size.width, size.height / 2)
        lineTo(size.width - inset, size.height)
        lineTo(inset, size.height)
        close()
    }

    fun outline(shape: BlockShape): Shape = when (shape) {
        BlockShape.TRIGGER -> RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp, topEnd = 10.dp, bottomEnd = 10.dp)
        BlockShape.STATEMENT, BlockShape.CONTAINER -> RoundedCornerShape(10.dp)
        BlockShape.NUMBER -> CircleShape
        BlockShape.BOOLEAN -> pointed
    }
}

// MARK: Éléments communs

/** Bouton arrondi avec un texte et un symbole. */
@Composable
fun Pill(text: String, icon: ImageVector? = null, color: Color = Theme.panel, content: Color = Color.White, height: Dp = 48.dp,
         fontSize: Int = 16, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.height(height).clip(CircleShape).background(color).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = height * 0.36f), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size((fontSize + 4).dp), tint = content)
        Text(text, color = content, fontSize = fontSize.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun CircleButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).background(Theme.panel).clickable(role = Role.Button, onClick = onClick), Alignment.Center) {
        Icon(icon, label, Modifier.size(24.dp), tint = Color.White)
    }
}

/** Rangée de 3 étoiles, pleines ou vides. */
@Composable
fun StarRow(count: Int, size: Dp, modifier: Modifier = Modifier) {
    Row(modifier.clearAndSetSemantics { contentDescription = tr("${plural(count, "étoile")} sur 3", "${plural(count, "star")} out of 3") }) {
        for (index in 1..3) {
            Icon(if (index <= count) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, Modifier.size(size),
                tint = if (index <= count) Theme.star else Color.White.copy(alpha = 0.35f))
        }
    }
}

/** Fenêtre au-dessus de l'écran, fermée par un toucher à côté ou par le retour. */
@Composable
fun Overlay(onDismiss: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pointerInput(Unit) { detectTapGestures { onDismiss() } }
        .imePadding().padding(12.dp), Alignment.Center) {
        content()
    }
}

/** Panneau d'une fenêtre : garde pour lui les touchers. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(Theme.panel).pointerInput(Unit) { detectTapGestures { } }.padding(20.dp),
        Arrangement.spacedBy(14.dp), content = content)
}

/** Question avec deux réponses, et un texte à saisir si `initialText` n'est pas null. */
@Composable
fun Question(title: String, message: String? = null, initialText: String? = null, confirm: String, color: Color = Theme.accent,
             onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var field by remember { mutableStateOf(TextFieldValue(initialText.orEmpty(), TextRange(0, initialText.orEmpty().length))) }
    val focus = remember { FocusRequester() }
    fun validate() {
        onDismiss()
        onConfirm(field.text)
    }
    Overlay(onDismiss) {
        Panel(Modifier.widthIn(min = 320.dp, max = 460.dp)) {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (message != null) Text(message, fontSize = 16.sp)
            if (initialText != null) {
                NameField(field, tr("Nom", "Name"), { field = it }, Modifier.focusRequester(focus), Color.White.copy(alpha = 0.1f), ::validate)
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Pill(tr("Annuler", "Cancel"), color = Color.White.copy(alpha = 0.12f), onClick = onDismiss)
                Pill(confirm, color = color, content = Color.Black, onClick = ::validate)
            }
        }
    }
}

/** Champ de texte d'une ligne. */
@Composable
fun NameField(value: TextFieldValue, hint: String, onChange: (TextFieldValue) -> Unit, modifier: Modifier = Modifier,
              color: Color = Theme.panel, onDone: () -> Unit) {
    BasicTextField(value, onChange, modifier.height(48.dp).clip(CircleShape).background(color).padding(horizontal = 18.dp),
        textStyle = TextStyle(Color.White, 18.sp, FontWeight.Bold), singleLine = true, cursorBrush = SolidColor(Theme.star),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions { onDone() }) { field ->
        Box(contentAlignment = Alignment.CenterStart) {
            if (value.text.isEmpty()) Text(hint, color = Theme.faint, fontSize = 18.sp)
            field()
        }
    }
}
