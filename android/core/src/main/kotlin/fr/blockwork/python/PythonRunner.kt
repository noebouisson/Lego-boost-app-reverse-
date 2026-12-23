package fr.blockwork.python

import fr.blockwork.blocks.RobotDevice
import fr.blockwork.i18n.tr
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Problème à montrer à l'utilisateur. */
data class PythonError(val line: Int?, val text: String) {
    val message get() = line?.let { tr("Ligne $it : $text", "Line $it: $text") } ?: text
}

/** État d'un programme Python, pour l'affichage. */
data class PythonState(
    val isRunning: Boolean = false,
    /** Ligne en cours, à partir de 1. */
    val line: Int? = null,
    /** Dernières lignes affichées par `print`. */
    val output: List<String> = emptyList(),
    val error: PythonError? = null,
)

/** Lance et arrête un programme Python sur un robot. */
@OptIn(ExperimentalCoroutinesApi::class, DelicateCoroutinesApi::class)
class PythonRunner(private val device: RobotDevice) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher())
    private val control = Mutex()
    private val mutableState = MutableStateFlow(PythonState())
    private var job: Job? = null

    /** Mis à jour avant chaque action longue, à chaque `print` et à la fin. */
    val state: StateFlow<PythonState> = mutableState.asStateFlow()

    /** Lance le programme, après avoir arrêté une exécution en cours. */
    suspend fun start(source: String) = control.withLock {
        job?.cancelAndJoin()
        mutableState.value = PythonState(isRunning = true)
        // ATOMIC : même annulé aussitôt, le programme passe par son nettoyage final.
        job = scope.launch(start = CoroutineStart.ATOMIC) { execute(source) }
    }

    /** Arrête le programme et le matériel, et attend la fin effective. */
    suspend fun stop() = control.withLock { job?.cancelAndJoin() ?: Unit }

    /** Lance le programme et attend sa fin. */
    suspend fun run(source: String) {
        start(source)
        job?.join()
    }

    private suspend fun execute(source: String) {
        var failure: PythonError? = null
        var machine: PythonMachine? = null
        try {
            val program = Parser.parse(source)
            // La ligne en cours n'est publiée que quand le programme attend : inutile de redessiner à chaque calcul.
            machine = PythonMachine(device,
                onPrint = { text -> mutableState.update { it.copy(output = (it.output + text).takeLast(MAXIMUM_OUTPUT)) } },
                onWait = { line -> if (mutableState.value.line != line) mutableState.update { it.copy(line = line) } })
            machine.run(program)
        } catch (_: CancellationException) {
            // Arrêt demandé : rien à signaler.
        } catch (error: PythonException) {
            failure = PythonError(error.line, error.text)
        } catch (_: StackOverflowError) {
            failure = PythonError(machine?.line, tr("trop de choses imbriquées. Découpe en plusieurs lignes.", "too many things inside each other. Split it into several lines."))
        } catch (error: Exception) {
            failure = PythonError(machine?.line, error.message ?: error.toString())
        }
        withContext(NonCancellable) { device.stopEverything() }
        mutableState.update { it.copy(isRunning = false, line = null, error = failure) }
    }

    companion object {
        private const val MAXIMUM_OUTPUT = 200
        /** Les fonctions qui s'appellent elles-mêmes demandent une grande pile. */
        private const val STACK_SIZE = 64L * 1024 * 1024

        private fun dispatcher() = ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, LinkedBlockingQueue()) { task ->
            Thread(null, task, "python", STACK_SIZE).apply { isDaemon = true }
        }.apply { allowCoreThreadTimeOut(true) }.asCoroutineDispatcher()

        /** Vérifie l'écriture d'un programme sans le lancer. */
        fun check(source: String): PythonError? = try {
            Parser.parse(source)
            null
        } catch (error: PythonException) {
            PythonError(error.line, error.text)
        }

        /** Lignes de code, sans les lignes vides ni les commentaires. */
        fun lineCount(source: String) = source.lines().count { line -> line.trim().let { it.isNotEmpty() && !it.startsWith("#") } }
    }
}
