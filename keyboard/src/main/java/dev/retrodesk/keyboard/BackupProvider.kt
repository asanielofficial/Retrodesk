package dev.retrodesk.keyboard

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Lets RetroDesk put HyperBoard's own settings into its backups and profiles. Only an app signed with the
 * same key may use it. Clipboard history and sticker packs are never included.
 *
 * open "export" or "export-full" for reading, or "import" for writing and then call "apply".
 * "export-full" also holds the words the keyboard has learned.
 */
class BackupProvider : ContentProvider() {
    private val looks = listOf("custom", "local", "kaomoji", "icons", "emoji", "lang", "snippets")
    private val typed = listOf("learn", "pairs", "learn_es", "pairs_es", "jalearn")

    private fun check(ctx: Context) {
        val uid = Binder.getCallingUid()
        if (uid != Process.myUid() && ctx.packageManager.checkSignatures(uid, Process.myUid()) != PackageManager.SIGNATURE_MATCH)
            throw SecurityException("Not signed by RetroDesk")
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw SecurityException("No context")
        check(ctx)
        val what = uri.lastPathSegment
        if (what == "import") {
            return ParcelFileDescriptor.open(File(ctx.cacheDir, "import.json"),
                ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE)
        }
        val out = File(ctx.cacheDir, "export.json")
        out.writeText(export(ctx, what == "export-full"))
        return ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context ?: throw SecurityException("No context")
        check(ctx)
        var ok = false
        if (method == "apply") {
            val f = File(ctx.cacheDir, "import.json")
            ok = runCatching { apply(ctx, JSONObject(f.readText())) }.isSuccess
            f.delete()
        }
        return Bundle().apply { putBoolean("ok", ok) }
    }

    private fun export(ctx: Context, full: Boolean): String {
        val prefs = JSONObject()
        (if (full) looks + typed else looks).forEach { name ->
            val o = JSONObject()
            ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (k, v) ->
                when (v) {
                    is Boolean -> o.put(k, JSONObject().put("b", v))
                    is Int -> o.put(k, JSONObject().put("i", v))
                    is Long -> o.put(k, JSONObject().put("l", v))
                    is Float -> o.put(k, JSONObject().put("f", v.toDouble()))
                    is String -> o.put(k, JSONObject().put("s", v))
                    is Set<*> -> o.put(k, JSONObject().put("set", JSONArray(v.toList())))
                }
            }
            prefs.put(name, o)
        }
        val files = JSONObject()
        fun add(path: String) {
            val f = File(ctx.filesDir, path)
            if (f.isFile && f.length() < 8_000_000) files.put(path, Base64.encodeToString(f.readBytes(), Base64.NO_WRAP))
        }
        add("background.jpg")
        File(ctx.filesDir, "icons").list()?.forEach { add("icons/$it") }
        return JSONObject().put("hyperboard", 1).put("prefs", prefs).put("files", files).toString()
    }

    private fun apply(ctx: Context, root: JSONObject) {
        require(root.has("hyperboard"))
        val files = root.getJSONObject("files")
        File(ctx.filesDir, "background.jpg").delete()
        File(ctx.filesDir, "icons").deleteRecursively()
        files.keys().forEach { path ->
            if (path == "background.jpg" || (path.startsWith("icons/") && !path.contains(".."))) {
                val f = File(ctx.filesDir, path)
                f.parentFile?.mkdirs()
                f.writeBytes(Base64.decode(files.getString(path), Base64.NO_WRAP))
            }
        }
        // Pictures first: the preference changes below are what make the keyboard redraw.
        val prefs = root.getJSONObject("prefs")
        (looks + typed).forEach { name ->
            val o = prefs.optJSONObject(name) ?: return@forEach
            val e = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            o.keys().forEach { k ->
                val v = o.getJSONObject(k)
                when {
                    v.has("b") -> e.putBoolean(k, v.getBoolean("b"))
                    v.has("i") -> e.putInt(k, v.getInt("i"))
                    v.has("l") -> e.putLong(k, v.getLong("l"))
                    v.has("f") -> e.putFloat(k, v.getDouble("f").toFloat())
                    v.has("s") -> e.putString(k, v.getString("s"))
                    v.has("set") -> v.getJSONArray("set").let { a -> e.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                }
            }
            e.apply()
        }
    }

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
