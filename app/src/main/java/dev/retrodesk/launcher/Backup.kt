package dev.retrodesk.launcher

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.io.File

/**
 * A backup is Prefs' settings JSON plus your own icons, the Start picture, alarm sounds and HyperBoard's
 * settings. Profiles are the same thing kept inside RetroDesk. RChat room passphrases are never included.
 */
object Backup {
    private const val KEYBOARD = "content://dev.retrodesk.keyboard.backup/"

    /** Settings that are yours rather than part of a setup: switching profiles leaves them alone. */
    private val KEEP = listOf(
        "webFavorites", "webHistory", "autoBackup", "lastAutoBackup", "alarms", "timers", "zones", "notes",
        "usage", "torWeb", "secureOn", "secureKeep", "catalogUrl", "kbWords",
    )

    /** [full] also takes the words HyperBoard has learned, which don't belong in an automatic or shared copy. */
    fun create(ctx: Context, prefs: Prefs, version: String, full: Boolean): String {
        val root = JSONObject(prefs.export(version))
        val icons = JSONObject()
        ctx.getSharedPreferences("icons", Context.MODE_PRIVATE).all.forEach { (k, v) -> if (v is String) icons.put(k, v) }
        root.put("icons", icons)
        val files = JSONObject()
        fun add(path: String) {
            val f = File(ctx.filesDir, path)
            if (f.isFile && f.length() < 8_000_000) files.put(path, Base64.encodeToString(f.readBytes(), Base64.NO_WRAP))
        }
        File(ctx.filesDir, "icons").list()?.forEach { add("icons/$it") }
        add("start_avatar.png")
        // Alarm sounds are the loose files the alarms setting names.
        val alarms = listOf("alarms", "timers").joinToString { root.getJSONObject("prefs").optJSONObject(it)?.optString("s").orEmpty() }
        ctx.filesDir.listFiles()?.filter { it.isFile && alarms.contains(it.name) }?.forEach { add(it.name) }
        root.put("files", files)
        readKeyboard(ctx, full)?.let { root.put("keyboard", it) }
        return root.toString()
    }

    private fun readKeyboard(ctx: Context, full: Boolean): String? = runCatching {
        ctx.contentResolver.openInputStream(Uri.parse(KEYBOARD + if (full) "export-full" else "export"))?.use { String(it.readBytes()) }
    }.getOrNull()

    private fun writeKeyboard(ctx: Context, json: String) {
        runCatching {
            ctx.contentResolver.openOutputStream(Uri.parse(KEYBOARD + "import"), "wt")?.use { it.write(json.toByteArray()) }
            ctx.contentResolver.call(Uri.parse(KEYBOARD), "apply", null, null)
        }
    }

    /**
     * Puts a backup or profile back. Returns false if [text] isn't one. With [keepPersonal], history,
     * alarms and the like stay as they are now. Backups from before this version only hold settings.
     */
    fun apply(ctx: Context, prefs: Prefs, text: String, keepPersonal: Boolean): Boolean {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return false
        val saved = root.optJSONObject("prefs") ?: return false
        if (keepPersonal) {
            val now = JSONObject(prefs.export()).getJSONObject("prefs")
            KEEP.forEach { k -> if (now.has(k)) saved.put(k, now.get(k)) else saved.remove(k) }
        }
        if (!prefs.import(root.toString())) return false
        root.optJSONObject("files")?.let { files ->
            File(ctx.filesDir, "icons").deleteRecursively()
            File(ctx.filesDir, "start_avatar.png").delete()
            files.keys().forEach { path ->
                val plain = !path.contains('/') || (path.startsWith("icons/") && path.count { it == '/' } == 1)
                if (plain && !path.contains("..")) runCatching {
                    val f = File(ctx.filesDir, path)
                    f.parentFile?.mkdirs()
                    f.writeBytes(Base64.decode(files.getString(path), Base64.NO_WRAP))
                }
            }
        }
        root.optJSONObject("icons")?.let { icons ->
            val e = ctx.getSharedPreferences("icons", Context.MODE_PRIVATE).edit().clear()
            icons.keys().forEach { e.putString(it, icons.getString(it)) }
            e.commit()
            IconStore.init(ctx)
        }
        root.optString("keyboard").takeIf { it.isNotEmpty() }?.let { writeKeyboard(ctx, it) }
        return true
    }

    // ---- Profiles ----

    private fun dir(ctx: Context) = File(ctx.filesDir, "profiles").apply { mkdirs() }
    private fun file(ctx: Context, name: String) = File(dir(ctx), name + ".json")

    /** Strips what a file name can't hold. */
    fun clean(name: String) = name.filter { it.isLetterOrDigit() || it in " _-" }.trim().take(24)

    fun profiles(ctx: Context): List<String> =
        dir(ctx).listFiles()?.filter { it.name.endsWith(".json") }?.map { it.name.removeSuffix(".json") }?.sortedBy { it.lowercase() }.orEmpty()

    fun save(ctx: Context, prefs: Prefs, version: String, name: String): Boolean =
        runCatching { file(ctx, name).writeText(create(ctx, prefs, version, full = false)) }.isSuccess

    fun read(ctx: Context, name: String): String? = runCatching { file(ctx, name).readText() }.getOrNull()

    fun delete(ctx: Context, name: String) { file(ctx, name).delete() }
}
