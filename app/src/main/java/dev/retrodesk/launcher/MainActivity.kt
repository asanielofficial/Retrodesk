package dev.retrodesk.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope

class MainActivity : ComponentActivity() {
    private lateinit var repo: AppRepo
    private lateinit var prefs: Prefs
    private lateinit var state: LauncherState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideSystemBars()

        prefs = Prefs(this)
        repo = AppRepo(this, lifecycleScope)
        state = LauncherState(this, repo, prefs)
        repo.start()

        // A launcher never exits on Back; it closes the topmost menu or window instead.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = state.back()
        })

        setContent {
            // First run: seed the desktop and Start menu once the app list has loaded.
            LaunchedEffect(repo.apps) {
                if (prefs.firstRun && repo.apps.isNotEmpty()) state.seedDefaults()
            }
            LauncherScreen(state)
        }
    }

    override fun onResume() {
        super.onResume()
        state.notifAccess = NotifHub.hasAccess(this)
    }

    /** Home pressed while the launcher is already showing. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) state.home()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        repo.stop()
        super.onDestroy()
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
