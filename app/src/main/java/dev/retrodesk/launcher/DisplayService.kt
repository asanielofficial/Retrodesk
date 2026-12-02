package dev.retrodesk.launcher

import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import java.util.concurrent.ConcurrentHashMap
import kotlin.system.exitProcess

/**
 * Runs in a separate process started by Shizuku as the shell user (the same rights `adb shell` has).
 * It owns one virtual display per RetroDesk app window: the display draws into the window's surface,
 * apps are started on it with `am start --display`, and touches are injected into it.
 * Nothing here uses Compose; the launcher talks to it only through [IDisplayService].
 */
class DisplayService() : IDisplayService.Stub() {

    /** Shizuku 13 passes a Context when a constructor takes one. */
    constructor(context: Context) : this() { baseContext = context }

    private var baseContext: Context? = null
    private val displays = ConcurrentHashMap<Int, VirtualDisplay>()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var error: String? = null

    /** A context that claims to be the shell package, so the system accepts calls from the shell uid. */
    private class ShellContext(base: Context) : ContextWrapper(base) {
        override fun getPackageName() = SHELL
        override fun getOpPackageName() = SHELL
        override fun getAttributionSource(): AttributionSource =
            if (Build.VERSION.SDK_INT >= 31) AttributionSource.Builder(Process.myUid()).setPackageName(SHELL).build()
            else super.getAttributionSource()
    }

    private val shell: Context by lazy { ShellContext(baseContext ?: systemContext()) }

    private val displayManager: DisplayManager by lazy {
        // A DisplayManager bound to the shell context; the one from getSystemService would carry our own package name.
        DisplayManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(shell)
    }

    private fun systemContext(): Context {
        val at = Class.forName("android.app.ActivityThread")
        var thread = runCatching { at.getMethod("currentActivityThread").invoke(null) }.getOrNull()
        if (thread == null) {
            thread = at.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            at.getDeclaredField("sCurrentActivityThread").apply { isAccessible = true }.set(null, thread)
        }
        return at.getDeclaredMethod("getSystemContext").apply { isAccessible = true }.invoke(thread) as Context
    }

    override fun destroy() {
        displays.values.forEach { runCatching { it.release() } }
        displays.clear()
        exitProcess(0)
    }

    override fun lastError(): String? = error

    override fun exec(command: String): String = runShell(command)

    override fun create(surface: Surface?, width: Int, height: Int, dpi: Int): Int = try {
        var flags = PUBLIC or OWN_CONTENT_ONLY or SUPPORTS_TOUCH or ROTATES_WITH_CONTENT or DESTROY_CONTENT_ON_REMOVAL
        if (Build.VERSION.SDK_INT >= 30) flags = flags or TRUSTED
        if (Build.VERSION.SDK_INT >= 33) flags = flags or OWN_DISPLAY_GROUP or ALWAYS_UNLOCKED or TOUCH_FEEDBACK_DISABLED
        val vd = displayManager.createVirtualDisplay(
            "RetroDesk window", width.coerceAtLeast(1), height.coerceAtLeast(1), dpi.coerceAtLeast(72), surface, flags, null, main,
        )
        if (vd == null) { error = "Android refused to create the display."; -1 }
        else { val id = vd.display.displayId; displays[id] = vd; error = null; id }
    } catch (t: Throwable) {
        error = (t.cause ?: t).toString(); -1
    }

    override fun resize(displayId: Int, width: Int, height: Int, dpi: Int) {
        runCatching { displays[displayId]?.resize(width.coerceAtLeast(1), height.coerceAtLeast(1), dpi.coerceAtLeast(72)) }
    }

    override fun setSurface(displayId: Int, surface: Surface?) {
        runCatching { displays[displayId]?.surface = surface }
    }

    override fun release(displayId: Int) {
        displays.remove(displayId)?.let { runCatching { it.release() } }
    }

    /** Starts an app on the display. Returns null on success, else what `am` printed. */
    override fun launch(displayId: Int, component: String): String? = try {
        // NEW_TASK | MULTIPLE_TASK, so an app already open full screen gets a fresh task here instead of jumping.
        val p = ProcessBuilder("am", "start", "--display", displayId.toString(), "-f", "0x18000000", "-n", component)
            .redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        if (out.contains("Error", ignoreCase = true) || out.contains("Exception")) out.trim() else null
    } catch (t: Throwable) {
        t.toString()
    }

    override fun touch(displayId: Int, event: MotionEvent?) {
        val ev = event ?: return
        ev.source = InputDevice.SOURCE_TOUCHSCREEN
        inject(ev, displayId)
        ev.recycle()
    }

    override fun key(displayId: Int, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            inject(KeyEvent(now, now, action, keyCode, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD), displayId)
        }
    }

    // InputManager.injectInputEvent and InputEvent.setDisplayId are hidden APIs; the shell user may call them.
    private val inputManager: Any? by lazy {
        runCatching {
            val cls = if (Build.VERSION.SDK_INT >= 34) Class.forName("android.hardware.input.InputManagerGlobal")
            else Class.forName("android.hardware.input.InputManager")
            cls.getDeclaredMethod("getInstance").invoke(null)
        }.getOrNull()
    }
    private val injectMethod by lazy {
        inputManager?.javaClass?.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
    }
    private val setDisplayId by lazy {
        runCatching { InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType) }.getOrNull()
    }

    private fun inject(ev: InputEvent, displayId: Int) {
        runCatching {
            setDisplayId?.invoke(ev, displayId)
            injectMethod?.invoke(inputManager, ev, 0) // 0 = asynchronous
        }.onFailure { error = it.toString() }
    }

    private companion object {
        const val SHELL = "com.android.shell"
        // DisplayManager.VIRTUAL_DISPLAY_FLAG_* (several are hidden, so they're spelled out).
        const val PUBLIC = 1
        const val OWN_CONTENT_ONLY = 1 shl 3
        const val SUPPORTS_TOUCH = 1 shl 6
        const val ROTATES_WITH_CONTENT = 1 shl 7
        const val DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
        const val TRUSTED = 1 shl 10
        const val OWN_DISPLAY_GROUP = 1 shl 11
        const val ALWAYS_UNLOCKED = 1 shl 12
        const val TOUCH_FEEDBACK_DISABLED = 1 shl 13
    }
}
