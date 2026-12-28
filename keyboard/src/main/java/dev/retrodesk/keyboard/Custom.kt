package dev.retrodesk.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import org.json.JSONObject
import java.io.File

/**
 * Your own theme, letter layout and extra key row. They live in the keyboard, not in RetroDesk, and a
 * theme of your own is laid over RetroDesk's semantic tokens.
 */
object Custom {
    /** The five colours a theme is made from; every other token is worked out from them. */
    val PARTS = listOf("back" to "Background", "key" to "Keys", "text" to "Text", "accent" to "Accent", "field" to "Top strip")
    val STYLES = listOf("bevel" to "Bevel", "gel" to "Gel", "glass" to "Glass", "flat" to "Flat")

    class Theme(val name: String, val style: String, val colours: List<String>)

    val PRESETS = listOf(
        Theme("Midnight", "glass", listOf("#101418", "#232A33", "#E8EEF5", "#3D7BFF", "#1A2028")),
        Theme("Black", "flat", listOf("#000000", "#141414", "#FFFFFF", "#00BFA5", "#000000")),
        Theme("Paper", "flat", listOf("#E8E8E8", "#FFFFFF", "#111111", "#1565C0", "#FFFFFF")),
        Theme("Sepia", "bevel", listOf("#D8C9A8", "#E3D5B6", "#3B2F1E", "#8B5A2B", "#F5ECD7")),
        Theme("Terminal", "bevel", listOf("#001100", "#062A06", "#33FF66", "#17802E", "#000800")),
        Theme("Rose", "gel", listOf("#F7DDE4", "#FFF0F3", "#4A1C2A", "#D6336C", "#FFFFFF")),
        Theme("Contrast", "flat", listOf("#000000", "#000000", "#FFFF00", "#FFFFFF", "#000000")),
    )

    const val SAMPLE_LAYOUT = "q|1 w|2 e|3 r|4 t|5 y|6 u|7 i|8 o|9 p|0\na s d f g h j k l\n{shift}*1.5 z x c v b n m {back}*1.5\n{sym}*1.4 {emoji} , {space}*4 . {enter}*1.4"

    fun prefs(ctx: Context) = ctx.getSharedPreferences("custom", Context.MODE_PRIVATE)
    fun backgroundFile(ctx: Context) = File(ctx.filesDir, "background.jpg")

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, y: Int) = (x + (y - x) * t).toInt().coerceIn(0, 255)
        return Color.rgb(ch(Color.red(a), Color.red(b)), ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b)))
    }

    private fun readable(on: Int) = if (Color.red(on) * 299 + Color.green(on) * 587 + Color.blue(on) * 114 > 140_000) Color.BLACK else Color.WHITE

    /** Adds the keyboard's own choices to the rows that came from RetroDesk. */
    fun overlay(ctx: Context, base: Map<String, String>): Map<String, String> {
        val p = prefs(ctx)
        val m = HashMap(base)
        m["layouttext"] = p.getString("layout", "").orEmpty()
        m["extrarow"] = p.getString("extrarow", "").orEmpty()
        m["keyalpha"] = p.getInt("keyalpha", 100).toString()
        p.all.forEach { (k, v) ->
            if (k.startsWith("feel.") && v is String) {
                m[k] = v
                // These also exist in RetroDesk's Control Panel; the keyboard's choice wins.
                if (k == "feel.longms" || k == "feel.vibe" || k == "feel.popup") m[k.removePrefix("feel.")] = v
            }
        }
        // Once arranged on the keyboard itself, the toolbar is the keyboard's own.
        p.getString("toolbar", null)?.let { m["toolbar"] = it }
        if (!p.getBoolean("owntheme", false)) return m
        val colours = PARTS.indices.map { i -> parse(p.getString("c_${PARTS[i].first}", null), PRESETS[0].colours[i]) }
        paintTheme(m, colours, p.getString("style", "flat") ?: "flat")
        return m
    }

    fun parse(hex: String?, fallback: String): Int = runCatching { Color.parseColor(hex ?: fallback) }.getOrDefault(Color.GRAY)

    fun hex(c: Int): String = String.format(java.util.Locale.ROOT, "#%06X", c and 0xFFFFFF)

    /** Works out every token from the five colours of a theme. */
    private fun paintTheme(m: HashMap<String, String>, colours: List<Int>, style: String) {
        val back = colours[0]; val key = colours[1]; val text = colours[2]; val accent = colours[3]; val field = colours[4]
        fun put(k: String, c: Int) { m["c.$k"] = (c.toLong() and 0xFFFFFFFFL).toString() }
        m["style"] = if (style == "flat") "gel" else style
        put("kbBack", back); put("face", key); put("window", field); put("text", text)
        put("selection", accent); put("selectionText", readable(accent))
        put("light", mix(key, Color.WHITE, 0.6f)); put("edge", mix(key, Color.WHITE, 0.25f))
        put("shadow", mix(key, Color.BLACK, 0.35f)); put("dark", mix(key, Color.BLACK, 0.7f))
        put("border", mix(key, text, 0.25f)); put("muted", mix(text, key, 0.35f)); put("disabled", mix(text, key, 0.55f))
        val flat = style == "flat"
        put("buttonTop", if (flat) key else mix(key, Color.WHITE, 0.12f)); put("buttonBottom", if (flat) key else mix(key, Color.BLACK, 0.1f))
        put("pressedTop", mix(key, accent, 0.35f)); put("pressedBottom", mix(key, accent, 0.45f))
        put("lunaButtonLine", if (flat) key else mix(key, Color.BLACK, 0.45f)); put("aeroButtonLine", mix(key, Color.BLACK, 0.45f))
        if (flat) { m["fx.gloss"] = "0"; m["fx.highlight"] = "0" }
        else { m.remove("fx.gloss"); m.remove("fx.highlight") }
    }

    /** What the keyboard would look like in [t], for thumbnails. */
    fun sample(t: Theme): KbSkin {
        val m = HashMap<String, String>()
        paintTheme(m, t.colours.map { parse(it, "#808080") }, t.style)
        return KbSkin.parse(m)
    }

    /** Starts a theme of your own from whatever is on screen now, so editing one colour changes only that. */
    fun ownFromCurrent(ctx: Context) {
        val p = prefs(ctx)
        if (p.getBoolean("owntheme", false)) return
        val s = KbSkin.cached(ctx)
        val now = listOf(s.cOr("kbBack", "face"), s.c("face"), s.c("text"), s.c("selection"), s.c("window"))
        val e = p.edit().putBoolean("owntheme", true).putString("style", if (s.style == "bevel") "bevel" else if (s.style == "glass") "glass" else "gel")
        PARTS.forEachIndexed { i, part -> e.putString("c_${part.first}", hex(now[i])) }
        e.apply()
    }

    /** Themes you have saved. */
    fun saved(ctx: Context): List<Theme> = runCatching {
        val a = org.json.JSONArray(prefs(ctx).getString("mythemes", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val c = o.getJSONArray("c")
            Theme(o.getString("n"), o.getString("s"), (0 until PARTS.size).map { c.getString(it) })
        }
    }.getOrDefault(emptyList())

    private fun store(ctx: Context, list: List<Theme>) {
        val a = org.json.JSONArray()
        list.forEach { t -> a.put(JSONObject().put("n", t.name).put("s", t.style).put("c", org.json.JSONArray(t.colours))) }
        prefs(ctx).edit().putString("mythemes", a.toString()).apply()
    }

    fun saveCurrent(ctx: Context) {
        ownFromCurrent(ctx)
        val p = prefs(ctx)
        val list = saved(ctx)
        var n = 1
        while (list.any { it.name == "Mine $n" }) n++
        val colours = PARTS.indices.map { p.getString("c_${PARTS[it].first}", PRESETS[0].colours[it])!! }
        store(ctx, (list + Theme("Mine $n", p.getString("style", "flat") ?: "flat", colours)).takeLast(24))
    }

    fun deleteSaved(ctx: Context, name: String) = store(ctx, saved(ctx).filter { it.name != name })

    fun usePreset(ctx: Context, t: Theme) {
        val e = prefs(ctx).edit().putBoolean("owntheme", true).putString("style", t.style)
        PARTS.forEachIndexed { i, part -> e.putString("c_${part.first}", t.colours[i]) }
        e.apply()
    }

    private val TEXT_KEYS = listOf("layout", "extrarow", "style", "toolbar") + PARTS.map { "c_${it.first}" }

    /** Theme and layouts as one line of text, for keeping or moving to another phone. */
    fun export(ctx: Context): String {
        val p = prefs(ctx)
        val o = JSONObject().put("hyperboard", 1).put("owntheme", p.getBoolean("owntheme", false)).put("keyalpha", p.getInt("keyalpha", 100))
        TEXT_KEYS.forEach { k -> p.getString(k, null)?.let { o.put(k, it) } }
        return o.toString()
    }

    fun import(ctx: Context, s: String): Boolean = runCatching {
        val o = JSONObject(s)
        check(o.has("hyperboard") && s.length < 20_000)
        val e = prefs(ctx).edit().putBoolean("owntheme", o.optBoolean("owntheme")).putInt("keyalpha", o.optInt("keyalpha", 100).coerceIn(30, 100))
        TEXT_KEYS.forEach { k -> if (o.has(k)) e.putString(k, o.getString(k)) }
        e.apply()
        true
    }.getOrDefault(false)

    /** Saves a picked photo, scaled down, as the picture behind the keys. */
    fun setBackground(ctx: Context, uri: Uri): Boolean = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1080 || bounds.outHeight / (sample * 2) >= 1600) sample *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })!! }
        backgroundFile(ctx).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        true
    }.getOrDefault(false)
}
