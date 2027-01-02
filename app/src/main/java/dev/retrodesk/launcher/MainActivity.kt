package dev.retrodesk.launcher

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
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
    private var automation: android.content.BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideSystemBars()

        prefs = Prefs(this)
        // A Secure Mode session that was cut short is erased before anything is shown.
        val secureRecovered = SecureMode.recover(this, prefs)
        // Theme files first, then the three settings, all before the first frame.
        Themes.reset()
        prefs.themeFiles.forEach { ThemeFile.load(it) }
        Theme.apply(prefs.theme, prefs.darkMode, prefs.colour)
        Programs.reload(this)
        Plugins.reload(this)
        repo = AppRepo(this, lifecycleScope)
        state = LauncherState(this, repo, prefs)
        state.widgetCtl = WidgetController(this, state)
        repo.start()
        ShizukuBridge.init(this)
        automation = AutomationReceiver(state).also {
            ContextCompat.registerReceiver(this, it, AutomationReceiver.filter(), ContextCompat.RECEIVER_NOT_EXPORTED)
        }

        // A launcher never exits on Back; it closes the topmost menu or window instead.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = state.back()
        })

        setContent {
            // First run: seed the desktop and Start menu once the app list has loaded.
            LaunchedEffect(repo.apps) {
                if (prefs.firstRun && repo.apps.isNotEmpty()) { state.seedDefaults(); prefs.seededWeb = true }
                else if (repo.apps.isNotEmpty()) state.seedWebOnce()
            }
            // Show what went wrong if the last run crashed, with a way to copy it.
            LaunchedEffect(Unit) {
                if (secureRecovered) { kotlinx.coroutines.delay(600); state.msgBox(DialogSpec("Secure Mode", MsgIcon.INFO, "Secure Mode ended unexpectedly. Its data was erased and your settings are back as they were.")) }
                if (!SecureMode.on && state.appsPending > 0) {
                    kotlinx.coroutines.delay(800)
                    state.msgBox(DialogSpec("Secure Mode", MsgIcon.WARNING, "${state.appsPending} apps are still turned off by Secure Mode. They come back automatically once Shizuku is running, or open Android Settings > Apps and enable them.", listOf("App settings" to { state.openIntent(Intent(android.provider.Settings.ACTION_APPLICATION_SETTINGS)) }, "OK" to {})))
                }
                kotlinx.coroutines.delay(900)
                RetroApp.takeCrash(this@MainActivity)?.let { report ->
                    state.msgBox(DialogSpec(
                        "RetroDesk crashed last time", MsgIcon.ERROR,
                        report.take(900) + if (report.length > 900) "\n…" else "",
                        listOf("Copy" to { state.copyText(report) }, "OK" to {}),
                        width = 340f,
                    ))
                }
            }
            // Opened from an alarm notification after a cold start: wait for the desktop to lay out first.
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(1200)
                intent?.getStringExtra("open")?.let { state.launch(it) }
            }
            val dens0 = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dens0.density, dens0.fontScale * Pal.rd("fontScale")),
            ) { LauncherScreen(state) }
        }
    }

    override fun onStart() {
        super.onStart()
        state.widgetCtl?.start()
        // Re-attach widgets restored from a backup, and note where current ones come from.
        state.widgetCtl?.repair()
    }

    override fun onStop() {
        state.autoBackupNow()
        state.widgetCtl?.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        Plugins.foreground = true
        Plugins.reload(this)
        state.repin()
        state.notifAccess = NotifHub.hasAccess(this)
        state.filesAccess = hasFilesAccess()
        state.filesChanged()
        state.runTimeRules()
        state.freeformOk = Freeform.supported(this)
        state.usageOk = hasUsageAccess(this)
        state.calOk = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        ShizukuBridge.refresh()
        state.refreshAndroidWins()
    }

    private fun hasFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    @Deprecated("Widget bind/configure screens still report back through this callback")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (state.widgetCtl?.onResult(requestCode, resultCode, data) == true) return
        if (state.onDocResult(requestCode, resultCode, data)) return
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        state.filesAccess = hasFilesAccess()
        state.calOk = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        state.camOk = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        state.micOk = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    /** Home pressed while the launcher is already showing. */
    override fun onPause() {
        super.onPause()
        Plugins.foreground = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) state.home()
        intent.getStringExtra("open")?.let { state.launch(it) }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        (::state.isInitialized && state.onKey(event)) || super.dispatchKeyEvent(event)

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        automation?.let { runCatching { unregisterReceiver(it) } }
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
