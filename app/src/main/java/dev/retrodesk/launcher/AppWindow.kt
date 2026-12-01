package dev.retrodesk.launcher

import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/** Apps see a slightly lower density than the phone, so more of them fits in a window. */
private const val APP_DENSITY_SCALE = 0.8f

/**
 * An Android app inside a RetroDesk window. The app runs on its own virtual display (made by
 * [DisplayService] under Shizuku) that draws into this window's TextureView; touches on the
 * view are passed to that display.
 */
@Composable
fun AppWindow(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    val app = s.repo.find(w.arg ?: "")
    if (app == null) { T("This app is no longer installed.", Modifier.padding(12.dp), color = Pal.muted); return }
    val status = ShizukuBridge.status

    if (status != ShizukuBridge.Status.READY) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T(ShizukuBridge.describe(status), color = Pal.text)
            if (status == ShizukuBridge.Status.NO_PERMISSION) SkinButton(k, "Allow") { ShizukuBridge.requestPermission() }
            if (status == ShizukuBridge.Status.NOT_RUNNING) SkinButton(k, "Open Shizuku") {
                ctx.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let { s.openIntent(it) }
            }
            SkinButton(k, "Open full screen") { s.close(w); s.repo.launch(app) }
        }
        return
    }

    var error by remember(w.id) { mutableStateOf<String?>(null) }
    val dpi = (ctx.resources.displayMetrics.densityDpi * APP_DENSITY_SCALE).toInt()
    val bridge = remember(w.id) { AppSurface(s, w, app.component.flattenToString(), dpi) { error = it } }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f).background(Pal.appScreen)) {
            AndroidView(
                factory = { c -> TextureView(c).apply { surfaceTextureListener = bridge; setOnTouchListener(bridge) } },
                modifier = Modifier.fillMaxSize(),
            )
            error?.let { e ->
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Pal.face).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    T(e, size = 12.sp, maxLines = 4, color = Pal.text)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallButton(k, "Retry") { error = null; bridge.relaunch() }
                        SmallButton(k, "Open full screen") { s.close(w); s.repo.launch(app) }
                    }
                }
            }
        }
        // Navigation for the app inside, since the phone's own buttons act on RetroDesk.
        Row(
            Modifier.fillMaxWidth().background(Pal.face).horizontalScroll(rememberScrollState()).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            SmallButton(k, "◀") { bridge.key(KeyEvent.KEYCODE_BACK) }
            SmallButton(k, "Menu") { bridge.key(KeyEvent.KEYCODE_MENU) }
            SmallButton(k, "Restart") { error = null; bridge.relaunch() }
            SmallButton(k, "Full screen") { s.close(w); s.repo.launch(app) }
        }
    }
}

/** Connects one window's TextureView to its virtual display. Lives as long as the window. */
private class AppSurface(
    val s: LauncherState,
    val w: Win,
    val component: String,
    val dpi: Int,
    val onError: (String?) -> Unit,
) : TextureView.SurfaceTextureListener, View.OnTouchListener {
    private val main = Handler(Looper.getMainLooper())
    private var surface: Surface? = null
    private val displayId: Int? get() = s.appDisplays[w.id]

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        val svc = ShizukuBridge.service ?: return onError("Shizuku disconnected. Start it again, then tap Retry.")
        val sf = Surface(st)
        surface = sf
        runCatching {
            val id = displayId
            if (id != null) {
                // Coming back from minimized: same display, new surface.
                svc.setSurface(id, sf)
                svc.resize(id, width, height, dpi)
            } else {
                val made = svc.create(sf, width, height, dpi)
                if (made < 0) { onError("Couldn't make the window's display: " + (svc.lastError() ?: "unknown error")); return }
                s.appDisplays[w.id] = made
                start(made)
            }
        }.onFailure { onError(it.message ?: it.toString()) }
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
        val id = displayId ?: return
        runCatching { ShizukuBridge.service?.resize(id, width, height, dpi) }
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        // The display keeps running without output while the window is minimized.
        displayId?.let { id -> runCatching { ShizukuBridge.service?.setSurface(id, null) } }
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    override fun onTouch(v: View, ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) { s.focus(w); s.startOpen = false; s.menu = null }
        val id = displayId ?: return true
        runCatching { ShizukuBridge.service?.touch(id, MotionEvent.obtain(ev)) }
        return true
    }

    fun key(code: Int) {
        val id = displayId ?: return
        runCatching { ShizukuBridge.service?.key(id, code) }
    }

    fun relaunch() { displayId?.let { start(it) } }

    /** `am start` takes a moment, so it runs off the main thread. */
    private fun start(id: Int) {
        val svc = ShizukuBridge.service ?: return
        Thread {
            val result = runCatching { svc.launch(id, component) }.getOrElse { it.toString() }
            main.post { onError(result?.let { "The app didn't start here: $it" }) }
        }.start()
    }
}
