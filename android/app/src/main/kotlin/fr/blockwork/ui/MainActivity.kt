package fr.blockwork.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val app: AppModel by viewModels()

    /** Sur téléphone, tout est dessiné un peu plus petit pour laisser de la place au programme. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        val screen = base.resources.configuration
        if (screen.smallestScreenWidthDp < 560) {
            applyOverrideConfiguration(Configuration().apply { densityDpi = (screen.densityDpi * 0.8f).toInt() })
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        hideSystemBars()
        setContent {
            MaterialTheme(darkColorScheme(primary = Theme.accent, onPrimary = Color.Black, surface = Theme.panel,
                background = Theme.canvas, onSurface = Color.White, surfaceContainer = Theme.panel)) {
                Surface(Modifier.fillMaxSize().focusRequester(LocalRest.current).focusTarget(), color = Theme.canvas, contentColor = Color.White) {
                    // Les barres du système sont cachées ; les vieux Android en gardent pourtant la place.
                    BoxWithConstraints(Modifier.windowInsetsPadding(WindowInsets.displayCutout)) {
                        CompositionLocalProvider(LocalCompact provides (maxHeight < 600.dp), LocalContentColor provides Color.White) {
                            Root(app)
                        }
                    }
                }
            }
            // Les vieux Android rouvrent les barres du système avec le clavier, sans les refermer ensuite.
            val hasKeyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            LaunchedEffect(hasKeyboard) {
                if (hasKeyboard) return@LaunchedEffect
                delay(300)
                hideSystemBars()
            }
            // L'écran reste allumé pendant qu'un programme pilote le robot.
            val isRunning = app.execution.isRunning || app.python.isRunning
            LaunchedEffect(isRunning) {
                if (isRunning) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    /** L'app n'est plus visible : le robot ne doit pas continuer seul. */
    override fun onStop() {
        super.onStop()
        app.stop()
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
