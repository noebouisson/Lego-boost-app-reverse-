package fr.blockwork.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.blockwork.app.AdventureLevel
import fr.blockwork.app.AdventureStore
import fr.blockwork.app.AdventureTrack
import fr.blockwork.app.DocumentKind
import fr.blockwork.app.DocumentStore
import fr.blockwork.app.HubDeviceAdapter
import fr.blockwork.app.MissionDevice
import fr.blockwork.app.MissionProgress
import fr.blockwork.blocks.ExecutionState
import fr.blockwork.blocks.Interpreter
import fr.blockwork.blocks.Project
import fr.blockwork.blocks.SoundId
import fr.blockwork.hub.HubLogEntry
import fr.blockwork.hub.HubSession
import fr.blockwork.hub.HubState
import fr.blockwork.hub.Injection
import fr.blockwork.hub.SimulatedTransport
import fr.blockwork.hub.TransportState
import fr.blockwork.i18n.tr
import fr.blockwork.python.PythonRunner
import fr.blockwork.python.PythonState
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class HubMode {
    REAL, SIMULATED;

    val title get() = if (this == REAL) tr("Hub réel", "Real hub") else "Simulation"
}

/** Tentative en cours dans un niveau du mode Aventures. */
sealed interface MissionStatus {
    data class Running(val progress: MissionProgress) : MissionStatus
    data class Failed(val progress: MissionProgress) : MissionStatus
    data class Succeeded(val stars: Int) : MissionStatus
}

/** Robot piloté par l'app : connexion, et moteurs d'exécution branchés dessus. */
private class Rig(val session: HubSession, val simulated: SimulatedTransport?, sounds: SoundPlayer) {
    val device = MissionDevice(HubDeviceAdapter(session, sounds))
    val interpreter = Interpreter(device)
    val python = PythonRunner(device)
}

/** État partagé de l'app : connexion au hub (réel ou simulé) et exécution des programmes. */
class AppModel(application: Application) : AndroidViewModel(application) {
    private val context: Context = application

    var mode by mutableStateOf(HubMode.REAL)
        private set
    var hub by mutableStateOf(HubState())
        private set
    var execution by mutableStateOf(ExecutionState())
        private set
    var python by mutableStateOf(PythonState())
        private set
    var mission by mutableStateOf<MissionStatus?>(null)
        private set
    var log by mutableStateOf(emptyList<HubLogEntry>())
        private set
    var simulatorLog by mutableStateOf(emptyList<String>())
        private set

    // MARK: Sauvegardes

    private fun folder(name: String) = File(context.filesDir, name)
    val blockProjects = DocumentStore(folder("Projets"), DocumentKind.blocks)
    val pythonProjects = DocumentStore(folder("Projets Python"), DocumentKind.python)
    val adventures = AdventureTrack.entries.associateWith { AdventureStore(it, folder(it.folderName)) }

    private val sounds = SoundPlayer()
    private var listeners: Job? = null
    private var missionJob: Job? = null
    private var rig = build()

    // MARK: Connexion

    fun changeMode(newMode: HubMode) {
        if (newMode == mode) return
        clearMission()
        val old = rig
        mode = newMode
        rig = build()
        dispose(old)
    }

    fun connect() = rig.session.connect()
    fun disconnect() = rig.session.disconnect()

    /** Vrai pendant la recherche ou la connexion. */
    val isConnecting get() = when (hub.connection) {
        TransportState.Scanning, TransportState.Connecting, TransportState.Reconnecting -> true
        else -> false
    }

    val connectionText get() = when (val connection = hub.connection) {
        TransportState.Idle -> tr("Non connecté", "Not connected")
        is TransportState.Unavailable -> connection.reason
        TransportState.Scanning -> tr("Recherche du hub…", "Looking for the hub…")
        TransportState.Connecting -> tr("Connexion…", "Connecting…")
        is TransportState.Connected -> if (mode == HubMode.SIMULATED) tr("Hub simulé", "Simulated hub") else connection.name
        TransportState.Reconnecting -> tr("Reconnexion…", "Reconnecting…")
    }

    // MARK: Exécution

    fun run(project: Project) {
        val interpreter = rig.interpreter
        viewModelScope.launch { interpreter.start(project) }
    }

    fun run(code: String) {
        val runner = rig.python
        viewModelScope.launch { runner.start(code) }
    }

    fun stop() {
        clearMission()
        val rig = rig
        viewModelScope.launch {
            rig.interpreter.stop()
            rig.python.stop()
        }
    }

    /** Oublie la sortie et l'erreur du dernier programme Python. */
    fun clearPythonOutput() {
        if (!python.isRunning) python = PythonState()
    }

    // MARK: Aventures

    /** Lance le programme d'un niveau en blocs et juge la mission pendant qu'il tourne. */
    fun run(project: Project, level: AdventureLevel) {
        val interpreter = rig.interpreter
        attempt(level, AdventureLevel.blockCount(project), { interpreter.start(project) }, interpreter::stop) {
            interpreter.state.value.isRunning
        }
    }

    /** Même chose pour un niveau Python. */
    fun run(code: String, level: AdventureLevel) {
        val runner = rig.python
        attempt(level, PythonRunner.lineCount(code), { runner.start(code) }, runner::stop) { runner.state.value.isRunning }
    }

    private fun attempt(level: AdventureLevel, size: Int, start: suspend () -> Unit, stop: suspend () -> Unit, isRunning: () -> Boolean) {
        clearMission()
        val device = rig.device
        mission = MissionStatus.Running(MissionProgress())
        missionJob = viewModelScope.launch {
            stop()
            device.begin(level)
            try {
                start()
                while (isActive) {
                    // L'état est lu avant la progression : un programme fini a déjà tout signalé.
                    val running = isRunning()
                    val progress = device.progress
                    if (progress.isComplete) {
                        device.end()
                        mission = MissionStatus.Succeeded(level.stars(size))
                        // Laisse voir la dernière action avant de tout arrêter.
                        delay(800)
                        stop()
                        sounds.play(SoundId.success)
                        return@launch
                    }
                    if (progress.brokeRule || !running) {
                        device.end()
                        mission = MissionStatus.Failed(progress)
                        stop()
                        return@launch
                    }
                    mission = MissionStatus.Running(progress)
                    delay(80)
                }
            } finally {
                // Arrêté en cours de route : le programme ne doit pas continuer seul.
                if (!isActive) withContext(NonCancellable) { stop() }
            }
        }
    }

    /** Abandonne la tentative : rien de ce qui suit ne compte. */
    private fun clearMission() {
        missionJob?.cancel()
        missionJob = null
        rig.device.end()
        mission = null
    }

    // MARK: Simulation

    fun inject(injection: Injection) { rig.simulated?.inject(injection) }

    /** Simule une secousse : un aller-retour brusque de l'inclinaison. */
    fun simulateShake(restingX: Int, restingY: Int) = simulate(120, Injection.Tilt(restingX + 45, restingY), Injection.Tilt(restingX, restingY))

    /** Simule un appui bref sur le bouton du hub. */
    fun simulateButtonPress() = simulate(300, Injection.Button(true), Injection.Button(false))

    private fun simulate(milliseconds: Long, before: Injection, after: Injection) {
        val simulated = rig.simulated ?: return
        simulated.inject(before)
        viewModelScope.launch {
            delay(milliseconds)
            simulated.inject(after)
        }
    }

    fun clearLogs() {
        log = emptyList()
        simulatorLog = emptyList()
    }

    // MARK: Construction

    /** Crée transport, session et moteurs pour le mode courant, et suit leurs états. */
    private fun build(): Rig {
        listeners?.cancel()
        execution = ExecutionState()
        python = PythonState()
        val simulated = if (mode == HubMode.SIMULATED) SimulatedTransport() else null
        val rig = Rig(HubSession(simulated ?: BleTransport(context)), simulated, sounds)
        listeners = viewModelScope.launch {
            launch { rig.session.state.collect { hub = it } }
            launch { rig.interpreter.state.collect { execution = it } }
            launch { rig.python.state.collect { python = it } }
            launch { rig.session.log.collect { log = (log + it).takeLast(200) } }
            if (simulated != null) launch { simulated.commandLog.collect { simulatorLog = (simulatorLog + it).takeLast(200) } }
        }
        return rig
    }

    /** Arrête et libère un robot, même si l'app se ferme. */
    private fun dispose(rig: Rig) {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            rig.interpreter.stop()
            rig.python.stop()
            rig.session.close()
        }
    }

    override fun onCleared() = dispose(rig)
}
