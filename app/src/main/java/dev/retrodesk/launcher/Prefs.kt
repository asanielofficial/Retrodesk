package dev.retrodesk.launcher

import android.content.Context
import androidx.core.content.edit

enum class SkinKind { CLASSIC, LUNA, AERO }

data class DeskItem(val key: String, val c: Int, val r: Int)

/** Small settings store. Lists are kept as delimited strings; keys never contain '|' or '@'. */
class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("retrodesk", Context.MODE_PRIVATE)

    val firstRun: Boolean get() = !p.contains("desk")

    var skin: SkinKind
        get() = runCatching { SkinKind.valueOf(p.getString("skin", null) ?: "CLASSIC") }.getOrDefault(SkinKind.CLASSIC)
        set(v) = p.edit { putString("skin", v.name) }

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

    var pinned: List<String>
        get() = (p.getString("pinned", "") ?: "").split('|').filter { it.isNotBlank() }
        set(v) = p.edit { putString("pinned", v.joinToString("|")) }
}
