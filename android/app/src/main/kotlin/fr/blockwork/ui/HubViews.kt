package fr.blockwork.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.blockwork.blocks.BlockCatalog
import fr.blockwork.hub.HubLogEntry
import fr.blockwork.hub.Injection
import fr.blockwork.hub.LogicalPort
import fr.blockwork.hub.SensorColor
import fr.blockwork.i18n.tr
import kotlin.math.roundToInt

/** Pastille d'état : connexion et batterie du hub. */
@Composable
fun HubStatusButton(app: AppModel, showsDetails: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.height(48.dp).widthIn(max = 300.dp).clip(CircleShape).background(Theme.panel).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (app.isConnecting) CircularProgressIndicator(Modifier.size(14.dp), Color.White, 2.dp)
        else Box(Modifier.size(12.dp).background(if (app.hub.isConnected) Theme.run else Color.Gray, CircleShape))
        Text(if (app.hub.isConnected) app.connectionText else if (app.isConnecting) tr("Recherche…", "Searching…") else tr("Connecter", "Connect"),
            fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!showsDetails) return@Row
        if (app.mode == HubMode.SIMULATED) Icon(Icons.Rounded.Computer, "simulation", Modifier.size(18.dp))
        app.hub.batteryPercent?.let { Battery(it) }
    }
}

@Composable
private fun Battery(percent: Int) {
    val isLow = percent <= 15
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (isLow) Icons.Rounded.BatteryAlert else Icons.Rounded.BatteryFull, tr("batterie", "battery"), Modifier.size(18.dp),
            tint = if (isLow) Color(0xFFFF6B60) else Color.White)
        Text("$percent %", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

// MARK: Feuilles

/** Grande fenêtre à contenu défilant. */
@Composable
fun Sheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Overlay(onDismiss) {
        Panel(Modifier.widthIn(max = 640.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Pill(tr("Fermer", "Close"), Icons.Rounded.Close, Color.White.copy(alpha = 0.12f), height = 44.dp, onClick = onDismiss)
            }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
fun SheetTitle(text: String) = Text(text, Modifier.padding(top = 8.dp), color = Theme.accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Note(text: String) = Text(text, color = Theme.faint, fontSize = 15.sp)

/** Feuille de connexion : choix du mode, état, commandes du simulateur, journal. */
@Composable
fun HubSheet(app: AppModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var isRefused by remember { mutableStateOf(false) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        isRefused = answers.values.any { !it }
        app.connect()
    }
    Sheet("Hub", onDismiss) {
        Row(Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).padding(4.dp), Arrangement.spacedBy(4.dp)) {
            for (mode in HubMode.entries) {
                Pill(mode.title, color = if (mode == app.mode) Theme.accent else Color.Transparent,
                    content = if (mode == app.mode) Color.Black else Color.White, height = 44.dp) { app.changeMode(mode) }
            }
        }
        Note(if (app.mode == HubMode.REAL) tr("Allume le hub en appuyant sur son bouton, puis touche « Connecter ».", "Turn the hub on by pressing its button, then tap “Connect”.")
            else tr("Aucun matériel requis : un faux hub exécute les commandes et les note ici.", "No hardware needed: a pretend hub runs the commands and lists them here."))

        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(app.connectionText, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (app.isConnecting) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            app.hub.batteryPercent?.let { Battery(it) }
            if (app.hub.isConnected || app.isConnecting) Pill(tr("Déconnecter", "Disconnect"), color = Theme.danger, height = 44.dp, onClick = app::disconnect)
            else Pill(tr("Connecter", "Connect"), color = Theme.accent, content = Color.Black, height = 44.dp) {
                if (app.mode == HubMode.SIMULATED) app.connect() else permissions.launch(BleTransport.permissions().toTypedArray())
            }
        }
        if (app.mode == HubMode.REAL && isRefused) {
            Note(tr("L'app a besoin de cette autorisation pour trouver le hub.", "The app needs this permission to find the hub."))
            Pill(tr("Ouvrir les réglages", "Open the settings"), color = Color.White.copy(alpha = 0.12f), height = 44.dp) {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }
        }
        if (app.hub.isConnected) SensorSummary(app)
        if (app.mode == HubMode.SIMULATED && app.hub.isConnected) {
            SimulatorControls(app)
            SheetTitle(tr("Commandes reçues par le faux hub", "Commands received by the pretend hub"))
            LogLines(app.simulatorLog)
        }
        SheetTitle(tr("Journal", "Log"))
        LogLines(app.log.filter { it.kind == HubLogEntry.Kind.INFO || it.kind == HubLogEntry.Kind.WARNING }
            .map { (if (it.kind == HubLogEntry.Kind.WARNING) "⚠ " else "") + it.text })
        Pill(tr("Effacer les journaux", "Clear the logs"), color = Color.White.copy(alpha = 0.12f), height = 44.dp, onClick = app::clearLogs)
    }
}

@Composable
private fun LogLines(lines: List<String>) {
    if (lines.isEmpty()) Note(tr("Rien pour l'instant.", "Nothing yet."))
    else Text(lines.takeLast(30).reversed().joinToString("\n"), fontSize = 13.sp, fontFamily = FontFamily.Monospace)
}

/** Nom français d'une couleur du capteur. */
private fun label(color: SensorColor) = BlockCatalog.detectedColorOptions.firstOrNull { it.id == color.name.lowercase() }?.label ?: color.name

@Composable
private fun SensorSummary(app: AppModel) {
    val hub = app.hub
    fun position(port: LogicalPort) = hub.motorPosition(port)?.let { "$it°" } ?: tr("absent", "missing")
    Note(tr("Couleur : ${hub.color?.let(::label) ?: tr("aucune", "none")} · Distance : ${hub.distance ?: tr("rien en vue", "nothing in sight")}\n", "Color: ${hub.color?.let(::label) ?: tr("aucune", "none")} · Distance: ${hub.distance ?: tr("rien en vue", "nothing in sight")}\n") +
        tr("Inclinaison : ${hub.tiltX}° / ${hub.tiltY}° · Bouton : ${if (hub.buttonPressed) tr("pressé", "pressed") else tr("relâché", "released")}\n", "Tilt: ${hub.tiltX}° / ${hub.tiltY}° · Button: ${if (hub.buttonPressed) tr("pressé", "pressed") else tr("relâché", "released")}\n") +
        tr("Moteurs : A ${position(LogicalPort.MOTOR_A)} · B ${position(LogicalPort.MOTOR_B)} · externe ${position(LogicalPort.MOTOR_EXTERNAL)}", "Motors: A ${position(LogicalPort.MOTOR_A)} · B ${position(LogicalPort.MOTOR_B)} · external ${position(LogicalPort.MOTOR_EXTERNAL)}"))
}

// MARK: Simulateur

/** Réglage à la main des capteurs du faux hub. Part de son état : la feuille a pu être fermée entre-temps. */
@Composable
private fun SimulatorControls(app: AppModel) {
    var color by remember { mutableStateOf(app.hub.color) }
    var hasObject by remember { mutableStateOf(app.hub.distance != null) }
    var distance by remember { mutableFloatStateOf((app.hub.distance ?: 5).toFloat()) }
    var tiltX by remember { mutableFloatStateOf(app.hub.tiltX.toFloat()) }
    var tiltY by remember { mutableFloatStateOf(app.hub.tiltY.toFloat()) }
    fun sendDistance() = app.inject(Injection.Distance(if (hasObject) distance.roundToInt() else null))
    fun sendTilt() = app.inject(Injection.Tilt(tiltX.roundToInt(), tiltY.roundToInt()))

    SheetTitle(tr("Capteurs simulés", "Simulated sensors"))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Pill(tr("Appuyer sur le bouton", "Press the button"), color = Theme.worldColor(3), height = 44.dp, onClick = app::simulateButtonPress)
        Pill(tr("Secouer", "Shake"), color = Theme.worldColor(3), height = 44.dp) { app.simulateShake(tiltX.roundToInt(), tiltY.roundToInt()) }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Text(tr("Couleur", "Color"), fontSize = 16.sp)
        Spacer(Modifier.weight(1f))
        for (item in listOf(null) + SensorColor.entries) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(item?.let { Theme.swatch(it.name.lowercase()) } ?: Color.White.copy(alpha = 0.1f))
                .border(if (item == color) 4.dp else 1.dp, if (item == color) Theme.accent else Color.Gray, CircleShape)
                .semantics { contentDescription = item?.let(::label) ?: tr("aucune couleur", "no color") }
                .clickable {
                    color = item
                    app.inject(Injection.Color(item))
                }, Alignment.Center) {
                if (item == null) Icon(Icons.Rounded.Close, null, Modifier.size(18.dp))
            }
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(tr("Objet devant le capteur", "Object in front of the sensor"), fontSize = 16.sp)
        Switch(hasObject, {
            hasObject = it
            sendDistance()
        }, Modifier.semantics { contentDescription = tr("Objet devant le capteur", "Object in front of the sensor") })
    }
    if (hasObject) Setting("Distance ${distance.roundToInt()}", distance, 0f..10f, 9) {
        distance = it
        sendDistance()
    }
    Setting(tr("Penché gauche-droite ${tiltX.roundToInt()}°", "Tilt left-right ${tiltX.roundToInt()}°"), tiltX, -90f..90f, 35) {
        tiltX = it
        sendTilt()
    }
    Setting(tr("Penché avant-arrière ${tiltY.roundToInt()}°", "Tilt front-back ${tiltY.roundToInt()}°"), tiltY, -90f..90f, 35) {
        tiltY = it
        sendTilt()
    }
}

@Composable
private fun Setting(text: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.width(230.dp), fontSize = 16.sp)
        Slider(value, onChange, Modifier.weight(1f).semantics { contentDescription = text }, valueRange = range, steps = steps)
    }
}
