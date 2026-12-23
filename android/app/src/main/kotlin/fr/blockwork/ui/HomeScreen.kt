package fr.blockwork.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.blockwork.app.AdventureLevel
import fr.blockwork.app.AdventureTrack
import fr.blockwork.app.DocumentStore
import fr.blockwork.app.PythonProject
import fr.blockwork.blocks.Project
import fr.blockwork.blocks.allIds
import fr.blockwork.i18n.AppLanguage
import fr.blockwork.i18n.plural
import fr.blockwork.i18n.tr
import fr.blockwork.python.PythonRunner
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private enum class HomeTab(val icon: ImageVector) {
    PROJECTS(Icons.Rounded.Layers), ADVENTURES(Icons.Rounded.Map);

    val title get() = if (this == PROJECTS) tr("Mes projets", "My projects") else tr("Aventures", "Adventures")
}

private enum class Language(val icon: ImageVector, val track: AdventureTrack) {
    BLOCKS(Icons.Rounded.Extension, AdventureTrack.BLOCKS), PYTHON(Icons.Rounded.Code, AdventureTrack.PYTHON);

    val title get() = if (this == BLOCKS) tr("Blocs", "Blocks") else "Python"
}

/** Écran affiché : l'accueil, ou un programme ouvert par-dessus. */
private sealed interface Screen {
    data object Home : Screen
    class Blocks(val project: Project) : Screen
    class Python(val project: PythonProject) : Screen
    class Play(val track: AdventureTrack, val level: AdventureLevel) : Screen
}

@Composable
fun Root(app: AppModel) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    val settings = homeSettings()
    var appLanguage by remember { mutableStateOf(savedLanguage(settings).also { AppLanguage.current = it }) }
    val home = { screen = Screen.Home }
    val changeLanguage = { chosen: AppLanguage ->
        AppLanguage.current = chosen
        appLanguage = chosen
        settings.edit().putString("langue", chosen.code).apply()
    }
    // Tout l'écran est refait dans la nouvelle langue.
    key(appLanguage) { when (val current = screen) {
        Screen.Home -> HomeScreen(app, changeLanguage) { screen = it }
        is Screen.Blocks -> BlockEditorScreen(app, current.project, app.blockProjects, onClose = home)
        is Screen.Python -> PythonScreen(app, current.project, app.pythonProjects, onClose = home)
        is Screen.Play -> AdventurePlay(app, current.track, current.level, onClose = home)
    } }
}

@Composable
private fun homeSettings() = LocalContext.current.getSharedPreferences("accueil", Context.MODE_PRIVATE)

/** Langue choisie ; au premier lancement, celle de l'appareil. */
private fun savedLanguage(settings: SharedPreferences) =
    AppLanguage.of(settings.getString("langue", null)) ?: AppLanguage.matching(Locale.getDefault())

/** Accueil : projets libres et carte des aventures, en blocs ou en Python. */
@Composable
private fun HomeScreen(app: AppModel, changeLanguage: (AppLanguage) -> Unit, open: (Screen) -> Unit) {
    val settings = homeSettings()
    var tab by remember { mutableStateOf(HomeTab.entries[settings.getInt("onglet", 0)]) }
    var language by remember { mutableStateOf(Language.entries[settings.getInt("langage", 0)]) }
    var showsHub by remember { mutableStateOf(false) }
    val compact = LocalCompact.current

    Box {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = if (compact) 16.dp else 24.dp, vertical = if (compact) 10.dp else 16.dp),
                Arrangement.spacedBy(if (compact) 8.dp else 12.dp), Alignment.CenterVertically) {
                for (item in HomeTab.entries) {
                    Pill(item.title, item.icon, if (item == tab) Theme.accent else Theme.panel, if (item == tab) Color.Black else Color.White,
                        fontSize = if (compact) 16 else 19) {
                        tab = item
                        settings.edit().putInt("onglet", item.ordinal).apply()
                    }
                }
                // Le langage vaut pour les projets et pour les aventures.
                Row(Modifier.clip(CircleShape).background(Theme.panel).padding(4.dp), Arrangement.spacedBy(4.dp)) {
                    for (item in Language.entries) {
                        Pill(item.title, item.icon.takeIf { !compact }, if (item == language) Theme.star else Color.Transparent,
                            if (item == language) Color.Black else Color.White, 40.dp) {
                            language = item
                            settings.edit().putInt("langage", item.ordinal).apply()
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                // Français ou anglais, pour toute l'app.
                Row(Modifier.clip(CircleShape).background(Theme.panel).padding(4.dp)) {
                    for (item in AppLanguage.entries) {
                        val isChosen = item == AppLanguage.current
                        Text(if (compact) item.code.uppercase() else item.title,
                            Modifier.clip(CircleShape).background(Color.White.copy(alpha = if (isChosen) 0.2f else 0f))
                                .clickable(role = Role.Button) { changeLanguage(item) }
                                .semantics { contentDescription = item.title; selected = isChosen }
                                .padding(horizontal = if (compact) 9.dp else 12.dp, vertical = 10.dp),
                            color = Color.White.copy(alpha = if (isChosen) 1f else 0.6f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                // Sur un téléphone, la place manque : la batterie se lit dans l'éditeur.
                HubStatusButton(app, showsDetails = !compact) { showsHub = true }
            }
            key(tab, language) {
                if (tab == HomeTab.ADVENTURES) AdventureMap(app.adventures.getValue(language.track)) { open(Screen.Play(language.track, it)) }
                else if (language == Language.BLOCKS) ProjectGrid(app.blockProjects, language.icon, ::summary) { open(Screen.Blocks(it)) }
                else ProjectGrid(app.pythonProjects, language.icon, ::summary) { open(Screen.Python(it)) }
            }
        }
        if (showsHub) HubSheet(app) { showsHub = false }
    }
}

private fun summary(project: Project) =
    "${plural(project.scripts.count { it.isRunnable }, "script")} · ${plural(project.scripts.sumOf { it.blocks.allIds().size }, tr("bloc", "block"))}"

private fun summary(project: PythonProject) = PythonRunner.lineCount(project.code).let {
    tr("${plural(it, "ligne")} de code", "${plural(it, "line")} of code")
}

/** Grille de projets : ouvrir, créer, renommer, dupliquer, supprimer. */
@Composable
private fun <D> ProjectGrid(store: DocumentStore<D>, icon: ImageVector, summary: (D) -> String, open: (D) -> Unit) {
    val kind = store.kind
    var projects by remember { mutableStateOf(store.loadAll()) }
    var renaming by remember { mutableStateOf<D?>(null) }
    var deleting by remember { mutableStateOf<D?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    /** Exécute une opération sur le stockage, garde l'erreur éventuelle, puis recharge la liste. */
    fun perform(operation: () -> Unit) {
        runCatching(operation).onFailure { error = it.localizedMessage ?: it.toString() }
        projects = store.loadAll()
    }

    Box {
        LazyVerticalGrid(GridCells.Adaptive(230.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp, 8.dp, 24.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            item {
                Column(Modifier.fillMaxWidth().height(160.dp).clip(CARD).border(2.dp, Theme.accent.copy(alpha = 0.7f), CARD)
                    .clickable { perform { open(store.create(tr("Projet ${projects.size + 1}", "Project ${projects.size + 1}"))) } },
                    Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.AddCircle, null, Modifier.size(48.dp), tint = Theme.accent)
                    Text(tr("Nouveau projet", "New project"), color = Theme.accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
            items(projects, key = kind.id) { project ->
                Card(kind.name(project), summary(project), kind.modifiedAt(project), icon, { open(project) }, { renaming = project },
                    { perform { store.duplicate(project) } }, { deleting = project })
            }
        }
        renaming?.let { project ->
            Question(tr("Renommer le projet", "Rename the project"), initialText = kind.name(project), confirm = tr("Renommer", "Rename"), onDismiss = { renaming = null }) { name ->
                if (name.isNotBlank()) perform { store.rename(project, name.trim()) }
            }
        }
        deleting?.let { project ->
            Question(tr("Supprimer ce projet ?", "Delete this project?"), tr("« ${kind.name(project)} » sera supprimé définitivement.", "“${kind.name(project)}” will be deleted forever."), confirm = tr("Supprimer", "Delete"),
                color = Theme.warning, onDismiss = { deleting = null }) { perform { store.delete(project) } }
        }
        error?.let { message ->
            Overlay({ error = null }) {
                Panel {
                    Text(tr("Erreur", "Error"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(message)
                    Pill("OK", color = Theme.accent, content = Color.Black) { error = null }
                }
            }
        }
    }
}

private val CARD = RoundedCornerShape(20.dp)

@Composable
private fun Card(name: String, summary: String, modifiedAt: Double, icon: ImageVector, onOpen: () -> Unit, onRename: () -> Unit,
                 onDuplicate: () -> Unit, onDelete: () -> Unit) {
    var showsMenu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().height(160.dp).clip(CARD).background(Theme.panel).clickable(onClick = onOpen).padding(18.dp, 8.dp, 6.dp, 16.dp),
        Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(28.dp), tint = Theme.accent)
            Box {
                IconButton({ showsMenu = true }) { Icon(Icons.Rounded.MoreVert, tr("Options de $name", "Options for $name"), tint = Theme.faint) }
                DropdownMenu(showsMenu, { showsMenu = false }) {
                    for ((label, symbol, action) in listOf(Triple(tr("Renommer", "Rename"), Icons.Rounded.Edit, onRename),
                        Triple(tr("Dupliquer", "Duplicate"), Icons.Rounded.ContentCopy, onDuplicate), Triple(tr("Supprimer", "Delete"), Icons.Rounded.Delete, onDelete))) {
                        DropdownMenuItem({ Text(label, fontSize = 16.sp) }, {
                            showsMenu = false
                            action()
                        }, leadingIcon = { Icon(symbol, null) })
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(name, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(summary, color = Theme.faint, fontSize = 14.sp)
        Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, AppLanguage.current.locale).format(Date((modifiedAt * 1000).toLong())),
            color = Theme.faint, fontSize = 13.sp)
    }
}
