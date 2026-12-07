package dev.retrodesk.launcher

import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * Secure Mode: a session that leaves nothing behind. While it is on, every RetroDesk program works inside a
 * private sandbox folder instead of the phone's storage, and RetroDesk's settings are put back exactly as
 * they were when it ends (the process is then restarted so nothing stays in memory either).
 */
object SecureMode {
    var on by mutableStateOf(false)
    /** The sandbox folder while on; every storage lookup in RetroDesk goes through [phoneRoot] and [phoneDir]. */
    @Volatile var root: File? = null
    /** Set while exiting: nothing may write settings back to storage, because the process is about to be replaced. */
    @Volatile var ending = false

    private const val SNAPSHOT = "secure_snapshot.json"
    private const val LOCKAPP = "secure_lockapp.txt"
    private val FOLDERS = listOf(
        Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_DCIM, Environment.DIRECTORY_PICTURES,
        Environment.DIRECTORY_DOCUMENTS, Environment.DIRECTORY_MUSIC, Environment.DIRECTORY_MOVIES,
    )

    fun sandbox(ctx: Context): File = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "secure")
    fun snapshotFile(ctx: Context) = File(ctx.filesDir, SNAPSHOT)
    fun lockAppFile(ctx: Context) = File(ctx.filesDir, LOCKAPP)

    /** A fresh, empty sandbox with the usual folders. */
    fun create(ctx: Context): File {
        val r = sandbox(ctx)
        r.deleteRecursively()
        FOLDERS.forEach { File(r, it).mkdirs() }
        return r
    }

    /** Whether [path] is inside the sandbox (always true when Secure Mode is off). */
    fun inside(path: String?): Boolean {
        val r = root ?: return true
        if (path == null) return false
        return runCatching {
            val c = File(path).canonicalPath; val b = r.canonicalPath
            c == b || c.startsWith("$b/")
        }.getOrDefault(false)
    }

    /** Deletes the sandbox, cached files and the clipboard. */
    fun wipe(ctx: Context) {
        runCatching { sandbox(ctx).deleteRecursively() }
        runCatching { ctx.cacheDir.listFiles()?.forEach { it.deleteRecursively() } }
        runCatching { ctx.externalCacheDir?.listFiles()?.forEach { it.deleteRecursively() } }
        clearClipboard(ctx)
    }

    fun clearClipboard(ctx: Context) {
        runCatching {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip() else cm.setPrimaryClip(android.content.ClipData.newPlainText("", ""))
        }
    }

    /** Puts RetroDesk's settings back as they were before the session. */
    fun restore(ctx: Context, prefs: Prefs) {
        val f = snapshotFile(ctx)
        val ok = f.exists() && runCatching { prefs.import(f.readText()) }.getOrDefault(false)
        if (!ok) prefs.secureOn = false
        f.delete()
    }

    /**
     * The process died while Secure Mode was on (a crash, a reboot, a swipe away): erase the session now,
     * before anything is shown. Returns true if there was something to clean up.
     */
    fun recover(ctx: Context, prefs: Prefs): Boolean {
        if (on || !prefs.secureOn) return false
        wipe(ctx)
        restore(ctx, prefs)
        return true
    }
}

/** The phone's storage root, or the sandbox while Secure Mode is on. */
fun phoneRoot(): File = SecureMode.root ?: Environment.getExternalStorageDirectory()

/** A standard folder (Download, Pictures…) of [phoneRoot]. */
fun phoneDir(type: String): File = SecureMode.root?.let { File(it, type) } ?: Environment.getExternalStoragePublicDirectory(type)
