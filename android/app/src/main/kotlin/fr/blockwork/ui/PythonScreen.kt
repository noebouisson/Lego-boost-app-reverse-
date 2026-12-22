package fr.blockwork.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import fr.blockwork.app.AdventureLevel
import fr.blockwork.app.AdventureTrack
import fr.blockwork.app.DocumentStore
import fr.blockwork.app.PythonProject
import fr.blockwork.blocks.BlockCategory
import fr.blockwork.blocks.now
import fr.blockwork.python.CodeEditing
import fr.blockwork.python.CodeSnippet
import fr.blockwork.python.PythonLibrary
import fr.blockwork.python.PythonRunner

/** Éditeur plein écran d'un programme Python, ou d'un niveau Python. */
@Composable
fun PythonScreen(app: AppModel, opened: PythonProject, store: DocumentStore<PythonProject>, level: AdventureLevel? = null, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var project by remember { mutableStateOf(opened) }
    val autoSave = remember { AutoSave(scope) { store.save(project) } }
    var code by remember { mutableStateOf(TextFieldValue(opened.code, TextRange(opened.code.length))) }
    var showsHub by remember { mutableStateOf(false) }
    var showsGuide by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val compact = LocalCompact.current
    // Clavier ouvert sur un téléphone : tout l'espace restant va au code.
    val isTyping = compact && WindowInsets.ime.getBottom(LocalDensity.current) > 0

    fun change(value: PythonProject) {
        project = value.copy(modifiedAt = now())
        autoSave.schedule()
    }
    fun edit(value: TextFieldValue) {
        code = value
        if (value.text == project.code) return
        change(project.copy(code = value.text))
        // Une erreur signalée ne vaut plus dès que le code change.
        if (app.python.error != null) app.clearPythonOutput()
    }
    val close = {
        app.stop()
        autoSave.flush()
        onClose()
    }
    BackHandler(onBack = close)
    DisposableEffect(Unit) {
        app.clearPythonOutput()
        onDispose(autoSave::flush)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { autoSave.flush() }
    LaunchedEffect(app.mission) {
        if (app.mission !is MissionStatus.Succeeded) return@LaunchedEffect
        // La victoire s'affiche sous les feuilles et le clavier : on les referme.
        showsHub = false
        showsGuide = false
        focus.clearFocus()
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.imePadding(), Arrangement.spacedBy(8.dp)) {
            if (!isTyping) {
                TopBar(app, level, project.name, { change(project.copy(name = it)) }, app.python.isRunning, close, { showsHub = true },
                    extra = { CircleButton(Icons.Rounded.QuestionMark, "Aide Python") { showsGuide = true } }) {
                    if (level != null) app.run(project.code, level) else app.run(project.code)
                }
                if (level != null) MissionPanel(app, level, AdventureTrack.PYTHON, PythonRunner.lineCount(project.code))
            }
            Row(Modifier.weight(1f).padding(horizontal = 16.dp).padding(top = if (isTyping) 8.dp else 0.dp), Arrangement.spacedBy(12.dp)) {
                CodeEditor(code, ::edit, app.python.line, app.python.error?.line,
                    Modifier.weight(1f).fillMaxHeight().clip(CORNER).background(Color.Black.copy(alpha = 0.35f)))
                if (!isTyping) Console(app, Modifier.width(if (compact) 250.dp else 300.dp))
            }
            Snippets(compact) { edit(code.edited(CodeEditing.insert(it, code.text, code.selection.min, code.selection.max))) }
        }
        if (showsHub) HubSheet(app) { showsHub = false }
        if (showsGuide) PythonGuide { showsGuide = false }
    }
}

private val CORNER = RoundedCornerShape(16.dp)

/** Ce que le programme affiche, et son erreur. */
@Composable
private fun Console(app: AppModel, modifier: Modifier) {
    val state = app.python
    val scroll = rememberScrollState()
    LaunchedEffect(state.output) { scroll.scrollTo(Int.MAX_VALUE) }
    Column(modifier.fillMaxHeight().clip(CORNER).background(Theme.panel).padding(14.dp), Arrangement.spacedBy(8.dp)) {
        Text("Résultat", color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, fontWeight = FontWeight.Bold)
        state.error?.let {
            Text(it.message, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Theme.danger).padding(12.dp),
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        SelectionContainer(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
            if (state.output.isEmpty() && state.error == null) Text("print(…) écrit ici.", color = Theme.faint, fontSize = 15.sp)
            else Text(state.output.joinToString("\n"), fontSize = 16.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

/** Boutons qui écrivent le code ; ils restent au-dessus du clavier. */
@Composable
private fun Snippets(compact: Boolean, insert: (CodeSnippet) -> Unit) {
    LazyRow(Modifier.fillMaxWidth().background(Theme.panel), horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(16.dp, if (compact) 6.dp else 8.dp)) {
        items(CodeSnippet.all) { snippet ->
            Box(Modifier.height(44.dp).clip(RoundedCornerShape(10.dp))
                .background(Theme.color(if (snippet.isStatement) BlockCategory.ACTIONS else BlockCategory.SENSORS).copy(alpha = 0.75f))
                .clickable { insert(snippet) }.padding(horizontal = 14.dp), Alignment.Center) {
                Text(snippet.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

private fun names(options: List<Pair<String, *>>) = options.joinToString(", ") { it.first }

private val GUIDE = listOf(
    "Bouger" to listOf(
        "robot.avance(2)" to "avance 2 secondes",
        "robot.avance(2, 80)" to "avance 2 secondes, vitesse 80",
        "robot.recule(1)" to "recule 1 seconde",
        "robot.tourne(1)" to "tourne. Vitesse négative : l'autre sens",
        "robot.demarre()" to "roule sans s'arrêter",
        "robot.stop()" to "arrête le robot",
        "robot.roule(50, 20, 1)" to "vitesse du moteur A, du moteur B, durée",
        "robot.moteur(\"externe\", 50, 1)" to "un seul moteur : \"A\", \"B\" ou \"externe\""),
    "Lumière et sons" to listOf(
        "robot.lumiere(\"vert\")" to names(PythonLibrary.lights),
        "robot.son(\"bip\")" to names(PythonLibrary.sounds),
        "attendre(1)" to "fait une pause d'une seconde",
        "print(\"bonjour\")" to "écrit dans le panneau Résultat"),
    "Capteurs" to listOf(
        "robot.distance()" to "de 0 (tout près) à 10 (loin ou rien)",
        "robot.couleur()" to names(PythonLibrary.colors) + ", ou None",
        "robot.bouton()" to "vrai si le bouton du hub est pressé",
        "robot.secoue()" to "vrai si on vient de secouer le robot",
        "robot.penche(\"gauche\")" to "gauche, droite, avant ou arrière"),
    "Python" to listOf(
        "for i in range(3):" to "répète 3 fois les lignes décalées",
        "while robot.distance() > 5:" to "répète tant que c'est vrai",
        "if x == 3:   elif …:   else:" to "choisit quoi faire",
        "def danse():" to "crée ta propre commande",
        "couleurs = [\"rouge\", \"bleu\"]" to "une liste",
        "hasard(1, 6)" to "un nombre au hasard"))

/** Aide-mémoire des commandes. */
@Composable
private fun PythonGuide(onDismiss: () -> Unit) {
    Sheet("Aide Python", onDismiss) {
        for ((title, lines) in GUIDE) {
            SheetTitle(title)
            for ((code, text) in lines) Column {
                Text(code, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                Text(text, color = Theme.faint, fontSize = 15.sp)
            }
        }
    }
}
