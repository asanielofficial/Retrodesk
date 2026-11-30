package dev.retrodesk.launcher

import android.content.Context
import androidx.core.content.edit

enum class SkinKind { CLASSIC, LUNA, AERO }

data class DeskItem(val key: String, val c: Int, val r: Int)

data class Folder(val id: String, val name: String, val items: List<String>) { val key get() = "f:$id" }

data class WidgetItem(val id: Int, val x: Float, val y: Float, val w: Float, val h: Float)

/** Small settings store. Lists are kept as delimited strings; keys never contain '|' or '@'. */
class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("retrodesk", Context.MODE_PRIVATE)

    val firstRun: Boolean get() = !p.contains("desk")

    /** Every setting as JSON, for Control Panel's backup. */
    fun export(): String {
        val o = org.json.JSONObject()
        p.all.forEach { (k, v) ->
            when (v) {
                is Boolean -> o.put(k, org.json.JSONObject().put("b", v))
                is Int -> o.put(k, org.json.JSONObject().put("i", v))
                is Long -> o.put(k, org.json.JSONObject().put("l", v))
                is Float -> o.put(k, org.json.JSONObject().put("f", v.toDouble()))
                is String -> o.put(k, org.json.JSONObject().put("s", v))
            }
        }
        return org.json.JSONObject().put("retrodesk", 1).put("prefs", o).toString(2)
    }

    /** Replaces every setting from a backup. Returns false if the text isn't a RetroDesk backup. */
    fun import(json: String): Boolean {
        val o = runCatching { org.json.JSONObject(json).getJSONObject("prefs") }.getOrNull() ?: return false
        p.edit(commit = true) {
            clear()
            o.keys().forEach { k ->
                val e = o.getJSONObject(k)
                when {
                    e.has("b") -> putBoolean(k, e.getBoolean("b"))
                    e.has("i") -> putInt(k, e.getInt("i"))
                    e.has("l") -> putLong(k, e.getLong("l"))
                    e.has("f") -> putFloat(k, e.getDouble("f").toFloat())
                    e.has("s") -> putString(k, e.getString("s"))
                }
            }
        }
        return true
    }

    /** Theme id (THEMING.md section 5). Migrates the old "skin" enum the first time. */
    var theme: String
        get() = p.getString("theme", null)
            ?: p.getString("skin", null)?.lowercase()?.takeIf { it in listOf("classic", "luna", "aero") }
            ?: "classic"
        set(v) = p.edit { putString("theme", v) }
    var darkMode: Boolean
        get() = p.getBoolean("darkMode", false)
        set(v) = p.edit { putBoolean("darkMode", v) }
    var colour: String
        get() = p.getString("colour", null) ?: "default"
        set(v) = p.edit { putString("colour", v) }
    /** Installed theme files, as their JSON text, in install order. */
    var themeFiles: List<String>
        get() = runCatching {
            val a = org.json.JSONArray(p.getString("themeFiles", "[]"))
            (0 until a.length()).map { a.getString(it) }
        }.getOrDefault(emptyList())
        set(v) = p.edit { putString("themeFiles", org.json.JSONArray(v).toString()) }

    var wall: String
        get() = p.getString("wall", "default") ?: "default"
        set(v) = p.edit { putString("wall", v) }

    var iconLarge: Boolean
        get() = p.getBoolean("iconLarge", true)
        set(v) = p.edit { putBoolean("iconLarge", v) }

    var tapDouble: Boolean
        get() = p.getBoolean("tapDouble", false)
        set(v) = p.edit { putBoolean("tapDouble", v) }

    var seconds: Boolean
        get() = p.getBoolean("seconds", false)
        set(v) = p.edit { putBoolean("seconds", v) }

    var trayIcons: Boolean
        get() = p.getBoolean("trayIcons", true)
        set(v) = p.edit { putBoolean("trayIcons", v) }

    var notes: String
        get() = p.getString("notes", "") ?: ""
        set(v) = p.edit { putString("notes", v) }

    var desk: List<DeskItem>
        get() = (p.getString("desk", "") ?: "").split('|').mapNotNull { s ->
            runCatching {
                val at = s.lastIndexOf('@')
                val (c, r) = s.substring(at + 1).split(',')
                DeskItem(s.substring(0, at), c.toInt(), r.toInt())
            }.getOrNull()
        }
        set(v) = p.edit { putString("desk", v.joinToString("|") { "${it.key}@${it.c},${it.r}" }) }

    var bin: List<String>
        get() = (p.getString("bin", "") ?: "").split('|').filter { it.isNotBlank() }
        set(v) = p.edit { putString("bin", v.joinToString("|")) }

    var quick: List<String>
        get() = (p.getString("quick", "") ?: "").split('|').filter { it.isNotBlank() }
        set(v) = p.edit { putString("quick", v.joinToString("|")) }

    /** Launch counts for the Start menu's frequently-used list, stored as key=count. */
    var usage: Map<String, Int>
        get() = (p.getString("usage", "") ?: "").split('|').mapNotNull { e ->
            val i = e.lastIndexOf('='); if (i <= 0) null else e.substring(i + 1).toIntOrNull()?.let { e.substring(0, i) to it }
        }.toMap()
        set(v) = p.edit { putString("usage", v.entries.joinToString("|") { "${it.key}=${it.value}" }) }

    /** Quiet mode: no notification balloons. */
    var quiet: Boolean
        get() = p.getBoolean("quiet", false)
        set(v) = p.edit { putBoolean("quiet", v) }

    /** Tray and clock in a bar across the status-bar strip instead of the taskbar. */
    /** Widgets line up with the desktop icon grid when dropped or resized. */
    var widgetSnap: Boolean
        get() = p.getBoolean("widgetSnap", true)
        set(v) = p.edit { putBoolean("widgetSnap", v) }
    var topBar: Boolean
        get() = p.getBoolean("topBar", true)
        set(v) = p.edit { putBoolean("topBar", v) }

    /** Open Android apps in freeform windows when the phone supports them. */
    /** How Android apps open: 0 full screen, 1 in RetroDesk windows (Shizuku), 2 in Android's floating windows. */
    var appWinMode: Int
        get() = p.getInt("appWinMode", 1)
        set(v) = p.edit { putInt("appWinMode", v) }

    var pixelIcons: Boolean
        get() = p.getBoolean("pixelIcons", false)
        set(v) = p.edit { putBoolean("pixelIcons", v) }

    /** Desktop folders as id~name~key,key. Keys never contain '~' or ','. */
    var folders: List<Folder>
        get() = (p.getString("folders", "") ?: "").split('|').mapNotNull { e ->
            val parts = e.split('~'); if (parts.size < 2 || parts[0].isBlank()) null
            else Folder(parts[0], parts[1], parts.getOrNull(2)?.split(',')?.filter { it.isNotBlank() } ?: emptyList())
        }
        set(v) = p.edit { putString("folders", v.joinToString("|") { "${it.id}~${it.name.replace(Regex("[~|]"), "")}~${it.items.joinToString(",")}" }) }

    /** Android widgets on the desktop as appWidgetId@x,y,w,h (dp). */
    var widgets: List<WidgetItem>
        get() = (p.getString("widgets", "") ?: "").split('|').mapNotNull { e ->
            runCatching {
                val (id, rest) = e.split('@'); val n = rest.split(',').map { it.toFloat() }
                WidgetItem(id.toInt(), n[0], n[1], n[2], n[3])
            }.getOrNull()
        }
        set(v) = p.edit { putString("widgets", v.joinToString("|") { "${it.id}@${it.x},${it.y},${it.w},${it.h}" }) }

    var pinned: List<String>
        get() = (p.getString("pinned", "") ?: "").split('|').filter { it.isNotBlank() }
        set(v) = p.edit { putString("pinned", v.joinToString("|")) }
}
