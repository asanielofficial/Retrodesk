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
    /** Every row as received, for the options below. */
    private val raw: Map<String, String> = emptyMap(),
) {
    fun opt(k: String, def: String): String = raw[k] ?: def
    fun sameAs(o: KbSkin) = raw == o.raw
    /** This look with some options changed, for sample tiles. */
    fun with(extra: Map<String, String>) = parse(raw + extra)
    private fun flag(k: String, def: Boolean) = opt(k, if (def) "1" else "0") == "1"
    private fun num(k: String, def: Int, lo: Int, hi: Int) = (opt(k, "").toIntOrNull() ?: def).coerceIn(lo, hi)

    val layout get() = opt("layout", "qwerty")
    /** Corner radius chosen for the keyboard, or -1 to follow the theme. */
    val corner get() = num("corner", -1, -1, 32)
    val font get() = opt("font", "sans")
    val bold get() = flag("bold", false)
    val popup get() = flag("popup", true)
    // Motion and feel, set on the keyboard's own screen.
    val fx get() = opt("feel.fx", "glow")
    val fxMs get() = num("feel.fxms", 130, 0, 500)
    val fxColour get() = opt("feel.fxcol", "")
    val trail get() = num("feel.trail", 5, 0, 12)
    val trailColour get() = opt("feel.trailcol", "")
    val popupSize get() = num("feel.popupsize", 100, 70, 160)
    val fling get() = flag("feel.fling", true)
    val hints get() = flag("hints", false)
    val longMs get() = num("longms", 380, 150, 800).toLong()
    /** 0 uses the system's key tap; otherwise a buzz of this many milliseconds. */
    val vibeMs get() = num("vibe", 0, 0, 80).toLong()
    val cursorStep get() = num("cursor", 14, 6, 30)
    val repeatMs get() = num("repeat", 45, 20, 120).toLong()
    val emojiKey get() = flag("emojikey", true)
    val clipKey get() = flag("clipkey", true)
    val toolsOn get() = flag("tools", true)
    val toolbar get() = opt("toolbar", "themes,settings,gif,sticker,image,emoji,clip,edit,kit").split(',').filter { it.isNotBlank() }
    val gifSource get() = opt("gifsrc", "klipy")
    val imgSource get() = opt("imgsrc", "openverse")
    val klipyKey get() = opt("klipykey", "")
    val giphyKey get() = opt("giphykey", "")
    val safe get() = flag("safe", true)
    val calc get() = flag("calc", true)
    val swipeDelete get() = flag("swipedel", true)
    /** The key left of the space bar; "auto" follows the field (comma, @ or /). */
    val leftKey get() = opt("leftkey", "auto")
    val spaceWidth get() = num("spacew", 4, 3, 6)
    val numberHeight get() = num("numh", 100, 60, 100) / 100f
    val stripHeight get() = num("striph", 100, 80, 140) / 100f
    val borders get() = flag("borders", true)
    /** Your own letter layout and the row above it, typed on the Customize screen. */
    val customLayout get() = opt("layouttext", "").lines().map { it.trim() }.filter { it.isNotEmpty() }.take(6)
    val extraRow get() = opt("extrarow", "").trim()
    val keyAlpha get() = num("keyalpha", 100, 30, 100)
    fun cOr(k: String, other: String): Int = col[k] ?: c(other)
    /** The sticker page shows saved packs instead of an online search. */
    val stickerPacks get() = flag("packs", false)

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
                raw = m,
            )
        }

        private fun launcherRows(ctx: Context): Map<String, String> {
            val raw = ctx.getSharedPreferences("skin", Context.MODE_PRIVATE).getString("json", null) ?: return emptyMap()
            val m = HashMap<String, String>()
            runCatching { val o = org.json.JSONObject(raw); o.keys().forEach { k -> m[k] = o.getString(k) } }
            return m
        }

        /**
         * Changes made in the keyboard's own quick settings sit on top of RetroDesk's. Each remembers
         * the RetroDesk value it replaced, and is dropped once that value changes in Control Panel.
         */
        private fun merged(ctx: Context, base: Map<String, String>): Map<String, String> {
            val local = ctx.getSharedPreferences("local", Context.MODE_PRIVATE)
            if (local.all.isEmpty()) return base
            val m = HashMap(base)
            val stale = ArrayList<String>()
            local.all.forEach { (k, v) ->
                val parts = runCatching { org.json.JSONArray(v as String) }.getOrNull()
                if (parts != null && parts.optString(1) == (base[k] ?: "")) m[k] = parts.optString(0) else stale.add(k)
            }
            // Only trust a mismatch when RetroDesk has really been heard from.
            if (base.isNotEmpty() && stale.isNotEmpty()) local.edit().apply { stale.forEach { remove(it) } }.apply()
            return m
        }

        fun setLocal(ctx: Context, k: String, v: String) {
            val pair = org.json.JSONArray().put(v).put(launcherRows(ctx)[k] ?: "")
            ctx.getSharedPreferences("local", Context.MODE_PRIVATE).edit().putString(k, pair.toString()).apply()
        }

        fun localValues(ctx: Context): Map<String, String> =
            ctx.getSharedPreferences("local", Context.MODE_PRIVATE).all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

        fun restoreLocal(ctx: Context, values: Map<String, String>) {
            val e = ctx.getSharedPreferences("local", Context.MODE_PRIVATE).edit().clear()
            values.forEach { (k, v) -> e.putString(k, v) }
            e.apply()
        }

        fun clearLocal(ctx: Context) = ctx.getSharedPreferences("local", Context.MODE_PRIVATE).edit().clear().apply()

        /** RetroDesk's look without the keyboard's own theme. */
        fun launcher(ctx: Context): KbSkin = parse(launcherRows(ctx))

        fun cached(ctx: Context): KbSkin = parse(Custom.overlay(ctx, merged(ctx, launcherRows(ctx))))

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
                parse(Custom.overlay(ctx, merged(ctx, m)))
            }
        } catch (e: Exception) { null }
    }
}
