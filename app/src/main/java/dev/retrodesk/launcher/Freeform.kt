package dev.retrodesk.launcher

import android.app.ActivityOptions
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings

/** An Android app RetroDesk opened in a freeform window; shown as a taskbar button. */
class AndroidWin(val key: String, val pkg: String, val since: Long)

/**
 * Android's own floating windows. RetroDesk asks for a window at a given size and place; Android
 * draws and manages it. Needs the device feature, or the "Enable freeform windows" developer option
 * plus a restart.
 */
object Freeform {
    private const val FULLSCREEN = 1
    private const val FREEFORM = 5

    fun devOption(ctx: Context) = runCatching { Settings.Global.getInt(ctx.contentResolver, "enable_freeform_support", 0) != 0 }.getOrDefault(false)
    fun forceResizable(ctx: Context) = runCatching { Settings.Global.getInt(ctx.contentResolver, "force_resizable_activities", 0) != 0 }.getOrDefault(false)

    fun supported(ctx: Context): Boolean =
        ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT) || devOption(ctx)

    /** Launch options for a floating window at [bounds] (screen pixels), or for full screen. */
    fun options(bounds: Rect?, fullscreen: Boolean = false): Bundle {
        val o = ActivityOptions.makeBasic()
        // setLaunchWindowingMode isn't in the public SDK; every freeform launcher calls it this way.
        runCatching {
            ActivityOptions::class.java.getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType)
                .invoke(o, if (fullscreen) FULLSCREEN else FREEFORM)
        }
        if (bounds != null && !fullscreen) o.setLaunchBounds(bounds)
        return o.toBundle()
    }

    /**
     * Latest visibility event per package since each window opened: 1 = in front, 2 = behind
     * another window, 23 = no longer visible. Empty without usage access.
     */
    fun states(ctx: Context, wins: List<AndroidWin>): Map<String, Pair<Int, Long>> {
        if (wins.isEmpty()) return emptyMap()
        val usm = ctx.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val since = wins.associate { it.pkg to it.since }
        val now = System.currentTimeMillis()
        val ev = runCatching { usm.queryEvents(wins.minOf { it.since } - 2000, now) }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, Pair<Int, Long>>()
        val e = UsageEvents.Event()
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            val start = since[e.packageName] ?: continue
            if (e.timeStamp < start - 2000) continue
            if (e.eventType == 1 || e.eventType == 2 || e.eventType == 23) out[e.packageName] = e.eventType to e.timeStamp
        }
        return out
    }
}
