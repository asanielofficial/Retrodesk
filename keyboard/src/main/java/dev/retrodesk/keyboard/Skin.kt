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
    val oneHand: String = "off",
    val margin: Int = 0,
    val gap: Float = 3f,
    val text: Float = 1f,
    val click: Boolean = false,
    val autoFix: Boolean = true,
    val autoCap: Boolean = true,
    val doubleSpace: Boolean = true,
    val swipe: Boolean = true,
    /** Your words and shortcuts, your symbols page, and your extra long-press letters (from Control Panel). */
    val words: String = "",
    val symbols: String = "",
    val altsRaw: String = "",
    /** Button effects from Classic-Look: corner radius (dp), gloss and inner highlight strengths. */
    val radius: Float = 3f,
    val gloss: Float = 0f,
    val highlight: Float = 0f,
) {
    /** Long-press letters from lines like "a = àáâ". */
    val customAlts: Map<Char, String> by lazy {
        val m = HashMap<Char, String>()
        altsRaw.lines().forEach { l ->
            val i = l.indexOf('=')
            if (i > 0) {
                val key = l.substring(0, i).trim()
                val v = l.substring(i + 1).filter { !it.isWhitespace() }
                if (key.isNotEmpty() && v.isNotEmpty()) m[key[0].lowercaseChar()] = v
            }
        }
        m
    }

    fun c(k: String): Int = col[k] ?: DEFAULT_COLOURS[k] ?: 0xFF000000.toInt()

    companion object {
        private const val URI = "content://dev.retrodesk.launcher.theme/theme"

        /** Bevel, used until RetroDesk answers (or when it is not installed). */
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

        fun default() = KbSkin("bevel", emptyMap(), 1f, true, true, true, true, false)

        fun parse(m: Map<String, String>): KbSkin {
            val col = HashMap<String, Int>()
            m.forEach { (k, v) -> if (k.startsWith("c.")) v.toLongOrNull()?.let { col[k.substring(2)] = it.toInt() } }
            return KbSkin(
                style = when (m["style"]) { "gel", "luna" -> "gel"; "glass", "aero" -> "glass"; else -> "bevel" },
                col = col,
                scale = ((m["height"]?.toIntOrNull() ?: 100).coerceIn(70, 140)) / 100f,
                numbers = m["numbers"] != "0",
                pc = m["pc"] != "0",
                haptic = m["haptic"] != "0",
                suggest = m["suggest"] != "0",
                secure = m["secure"] == "1",
                oneHand = m["onehand"]?.takeIf { it == "left" || it == "right" } ?: "off",
                margin = (m["margin"]?.toIntOrNull() ?: 0).coerceIn(0, 120),
                gap = (m["gap"]?.toFloatOrNull() ?: 3f).coerceIn(1f, 8f),
                text = ((m["text"]?.toIntOrNull() ?: 100).coerceIn(70, 140)) / 100f,
                click = m["click"] == "1",
                autoFix = m["autofix"] != "0",
                autoCap = m["autocap"] != "0",
                doubleSpace = m["doublespace"] != "0",
                swipe = m["swipe"] != "0",
                words = m["words"] ?: "",
                symbols = m["symbols"] ?: "",
                altsRaw = m["alts"] ?: "",
                radius = (m["fx.radius"]?.toFloatOrNull() ?: 3f).coerceIn(0f, 32f),
                gloss = (m["fx.gloss"]?.toFloatOrNull() ?: when (m["style"]) { "gel", "luna" -> 0.28f; "glass", "aero" -> 0.45f; else -> 0f }).coerceIn(0f, 1f),
                highlight = (m["fx.highlight"]?.toFloatOrNull() ?: when (m["style"]) { "gel", "luna" -> 0.55f; "glass", "aero" -> 0.7f; else -> 0f }).coerceIn(0f, 1f),
            )
        }

        fun cached(ctx: Context): KbSkin {
            val raw = ctx.getSharedPreferences("skin", Context.MODE_PRIVATE).getString("json", null) ?: return default()
            val m = HashMap<String, String>()
            runCatching { val o = org.json.JSONObject(raw); o.keys().forEach { k -> m[k] = o.getString(k) } }
            return if (m.isEmpty()) default() else parse(m)
        }

        /** Asks RetroDesk for its current look. Null when RetroDesk is missing or refuses. Call off the main thread. */
        fun fetch(ctx: Context): KbSkin? = try {
            val m = HashMap<String, String>()
            ctx.contentResolver.query(Uri.parse(URI), null, null, null, null)?.use { c ->
                while (c.moveToNext()) m[c.getString(0)] = c.getString(1)
            }
            if (m.isEmpty()) null else {
                val o = org.json.JSONObject()
                m.forEach { (k, v) -> o.put(k, v) }
                ctx.getSharedPreferences("skin", Context.MODE_PRIVATE).edit().putString("json", o.toString()).apply()
                parse(m)
            }
        } catch (e: Exception) { null }
    }
}
