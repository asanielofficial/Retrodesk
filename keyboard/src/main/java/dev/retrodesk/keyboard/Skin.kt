package dev.retrodesk.keyboard

import android.content.Context
import android.net.Uri

/** RetroDesk's look and the keyboard settings, as sent by RetroDesk's theme provider. */
class KbSkin(
    val style: String,
    private val col: Map<String, Int>,
    val scale: Float,
    val numbers: Boolean,
    val pc: Boolean,
    val haptic: Boolean,
    val suggest: Boolean,
    val secure: Boolean,
) {
    fun c(k: String): Int = col[k] ?: DEFAULT_COLOURS[k] ?: 0xFF000000.toInt()

    companion object {
        private const val URI = "content://dev.retrodesk.launcher.theme/theme"

        /** Windows Classic, used until RetroDesk answers (or when it is not installed). */
        private val DEFAULT_COLOURS = mapOf(
            "face" to 0xFFC0C0C0.toInt(), "window" to 0xFFFFFFFF.toInt(), "text" to 0xFF000000.toInt(),
            "light" to 0xFFFFFFFF.toInt(), "shadow" to 0xFF808080.toInt(), "dark" to 0xFF000000.toInt(),
            "edge" to 0xFFDFDFDF.toInt(), "border" to 0xFF808080.toInt(),
            "selection" to 0xFF000080.toInt(), "selectionText" to 0xFFFFFFFF.toInt(),
            "buttonTop" to 0xFFC0C0C0.toInt(), "buttonBottom" to 0xFFC0C0C0.toInt(),
            "pressedTop" to 0xFFB0B0B0.toInt(), "pressedBottom" to 0xFFB0B0B0.toInt(),
            "lunaButtonLine" to 0xFF003C74.toInt(), "aeroButtonLine" to 0xFF707070.toInt(),
            "muted" to 0x9E000000.toInt(), "disabled" to 0x73000000.toInt(),
        )

        fun default() = KbSkin("classic", emptyMap(), 1f, true, true, true, true, false)

        fun parse(m: Map<String, String>): KbSkin {
            val col = HashMap<String, Int>()
            m.forEach { (k, v) -> if (k.startsWith("c.")) v.toLongOrNull()?.let { col[k.substring(2)] = it.toInt() } }
            return KbSkin(
                style = m["style"] ?: "classic",
                col = col,
                scale = ((m["height"]?.toIntOrNull() ?: 100).coerceIn(70, 140)) / 100f,
                numbers = m["numbers"] != "0",
                pc = m["pc"] != "0",
                haptic = m["haptic"] != "0",
                suggest = m["suggest"] != "0",
                secure = m["secure"] == "1",
            )
        }

        fun cached(ctx: Context): KbSkin {
            val raw = ctx.getSharedPreferences("skin", Context.MODE_PRIVATE).getString("raw", null) ?: return default()
            val m = HashMap<String, String>()
            raw.lines().forEach { l -> val i = l.indexOf('='); if (i > 0) m[l.substring(0, i)] = l.substring(i + 1) }
            return if (m.isEmpty()) default() else parse(m)
        }

        /** Asks RetroDesk for its current look. Null when RetroDesk is missing or refuses. Call off the main thread. */
        fun fetch(ctx: Context): KbSkin? = try {
            val m = HashMap<String, String>()
            ctx.contentResolver.query(Uri.parse(URI), null, null, null, null)?.use { c ->
                while (c.moveToNext()) m[c.getString(0)] = c.getString(1)
            }
            if (m.isEmpty()) null else {
                ctx.getSharedPreferences("skin", Context.MODE_PRIVATE).edit()
                    .putString("raw", m.entries.joinToString("\n") { it.key + "=" + it.value }).apply()
                parse(m)
            }
        } catch (e: Exception) { null }
    }
}
