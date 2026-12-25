package dev.retrodesk.launcher

import android.app.Application
import android.content.Context
import java.io.File

/** Saves the stack trace of any crash so the next launch can show it. */
class RetroApp : Application() {
    override fun onCreate() {
        super.onCreate()
        IconStore.init(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val trace = android.util.Log.getStackTraceString(e)
                File(filesDir, CRASH_FILE).writeText("RetroDesk ${versionName(this)} on Android ${android.os.Build.VERSION.RELEASE} (${android.os.Build.MODEL})\n\n$trace")
            }
            previous?.uncaughtException(t, e)
        }
    }

    companion object {
        private const val CRASH_FILE = "last-crash.txt"

        /** The last crash report, removed once read. */
        fun takeCrash(ctx: Context): String? {
            val f = File(ctx.filesDir, CRASH_FILE)
            if (!f.exists()) return null
            return runCatching { f.readText() }.getOrNull().also { f.delete() }
        }

        private fun versionName(ctx: Context) =
            runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
    }
}
