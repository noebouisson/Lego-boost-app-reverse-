package fr.blockwork.ui

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.blockwork.i18n.tr
import fr.blockwork.python.CodeEditing
import fr.blockwork.python.CodeEditing.Highlight

/** Zone de texte pour le code : couleurs, numéros de ligne, décalage automatique. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CodeEditor(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, activeLine: Int?, errorLine: Int?, modifier: Modifier = Modifier) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val measurer = rememberTextMeasurer()
    // Le clavier ne doit ni corriger ni compléter du code.
    InterceptPlatformTextInput({ request, next ->
        next.startInputMethod(object : PlatformTextInputMethodRequest {
            override fun createInputConnection(outAttributes: EditorInfo): InputConnection = request.createInputConnection(outAttributes).also {
                outAttributes.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            }
        })
    }) {
        BoxWithConstraints(modifier.clipToBounds()) {
            BasicTextField(value, { onChange(indented(value, it)) },
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).fillMaxWidth()
                    .semantics { contentDescription = tr("Code Python", "Python code") }
                    .drawBehind {
                        val result = layout ?: return@drawBehind
                        val top = PADDING.toPx()
                        eachLine(result) { number, y, height ->
                            val color = if (number == errorLine) Color(0x59FF3B30) else if (number == activeLine) Theme.star.copy(alpha = 0.22f) else null
                            if (color != null) drawRect(color, Offset(0f, top + y), Size(size.width, height))
                            val label = measurer.measure("$number", LINE_NUMBER)
                            drawText(label, topLeft = Offset(GUTTER.toPx() - 10.dp.toPx() - label.size.width, top + y + 3.dp.toPx()))
                        }
                    }
                    .padding(start = GUTTER, top = PADDING, end = 12.dp, bottom = 40.dp),
                textStyle = TextStyle(Color.White, 18.sp, fontFamily = FontFamily.Monospace, lineHeight = 26.sp),
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false),
                cursorBrush = SolidColor(Theme.star), visualTransformation = Colors, onTextLayout = { layout = it })
        }
    }
}

private val GUTTER = 48.dp
private val PADDING = 12.dp
private val LINE_NUMBER = TextStyle(Color(0xFF8C8C8C), 14.sp, fontFamily = FontFamily.Monospace)

/** Parcourt les lignes du code (et non les lignes affichées) : numéro, position et hauteur. */
private inline fun eachLine(layout: TextLayoutResult, body: (Int, Float, Float) -> Unit) {
    val text = layout.layoutInput.text.text
    var start = 0
    var number = 1
    while (true) {
        val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
        val top = layout.getLineTop(layout.getLineForOffset(start))
        body(number++, top, layout.getLineBottom(layout.getLineForOffset(end)) - top)
        if (end == text.length) return
        start = end + 1
    }
}

/** Remplace un retour à la ligne ou un effacement simple par sa version « code », avec décalage. */
private fun indented(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
    val start = old.selection.min
    val end = old.selection.max
    val edit = when (new.text) {
        old.text -> null
        old.text.replaceRange(start, end, "\n") -> CodeEditing.newline(old.text, start, end)
        else -> if (start == end && start > 0 && new.text == old.text.removeRange(start - 1, start)) CodeEditing.backspace(old.text, start) else null
    }
    return edit?.let { old.edited(it) } ?: new
}

fun TextFieldValue.edited(edit: CodeEditing.Edit) = TextFieldValue(edit.applied(text), TextRange(edit.cursor))

private object Colors : VisualTransformation {
    override fun filter(text: AnnotatedString) = TransformedText(
        AnnotatedString(text.text, CodeEditing.highlights(text.text).map {
            AnnotatedString.Range(SpanStyle(color(it.kind)), it.start, it.end)
        }), OffsetMapping.Identity)

    private fun color(kind: Highlight) = when (kind) {
        Highlight.KEYWORD -> Color(0xFFFF8CBF)
        Highlight.BUILTIN -> Color(0xFF73CCFF)
        Highlight.STRING -> Color(0xFF9EE080)
        Highlight.NUMBER -> Color(0xFFFFBF66)
        Highlight.COMMENT -> Color(0xFF9E9E9E)
    }
}
