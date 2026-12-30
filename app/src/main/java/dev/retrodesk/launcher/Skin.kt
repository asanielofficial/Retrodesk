package dev.retrodesk.launcher

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp

// ======================================================================================
// The theme file. Every colour RetroDesk draws comes from here: the 17 tokens of the current
// palette (THEMING.md section 2, values from themes.json), roles derived from them, and the few
// fixed values the drawing recipes call for (section 4). Components read Pal.<token> only.
// ======================================================================================

/** One theme in one mode: an id, a name, a style ([SkinKind]) and the 17 tokens. */
data class Palette(
    val id: String,
    val name: String,
    val style: SkinKind,
    val face: Color, val window: Color, val text: Color, val light: Color,
    val shadow: Color, val dark: Color, val edge: Color, val border: Color,
    val selection: Color, val selectionText: Color,
    val title1: Color, val title2: Color, val titleText: Color,
    val wave: Color, val buttonTop: Color, val buttonBottom: Color, val hover: Color,
    // Optional tokens: when set they replace a fixed value from THEMING.md section 4.
    val buttonOutline: Color? = null, val hoverTop: Color? = null, val hoverBottom: Color? = null,
    val closeButton: Color? = null, val titleButton: Color? = null, val titleGlyph: Color? = null,
    val tooltip: Color? = null, val tooltipText: Color? = null, val tooltipOutline: Color? = null,
    /** Effect overrides from a theme file (see [Effects]); names left out keep the style's default. */
    val effects: Map<String, Float> = emptyMap(),
    /** RetroDesk-only extras (see [Rd]): numbers, element colours and the font key. Other frameworks ignore them. */
    val rd: Map<String, Float> = emptyMap(),
    val rdColors: Map<String, Color> = emptyMap(),
    val font: String = "system",
) {
    /** Dark when the face's perceived brightness is under half (THEMING.md section 2). */
    val isDark: Boolean
        get() = kotlin.math.sqrt(0.241f * face.red * face.red + 0.691f * face.green * face.green + 0.068f * face.blue * face.blue) < 0.5f
}

/**
 * The gloss, highlight, glow and gradient strengths of THEMING.md section 4 ("Effects"). Radii are dp, the rest 0 to 1.
 * Highlights and sheens are already halved here for dark palettes.
 */
data class Effects(
    val radius: Float, val titleRadius: Float, val gloss: Float, val innerHighlight: Float, val glow: Float,
    val titleSheen: Float, val windowSheen: Float, val windowGradient: Float,
    val selectionLift: Float = 0f, val selectionSink: Float = 0f, val selectionOutline: Float = 0f, val selectionRim: Float = 0f,
    val selectionGloss: Float = 0f, val inactiveSelection: Float = 0.55f, val fieldShade: Float = 0f,
) {
    fun get(name: String): Float = when (name) {
        "radius" -> radius; "titleRadius" -> titleRadius; "gloss" -> gloss; "innerHighlight" -> innerHighlight; "glow" -> glow
        "titleSheen" -> titleSheen; "windowSheen" -> windowSheen; "windowGradient" -> windowGradient
        "selectionLift" -> selectionLift; "selectionSink" -> selectionSink; "selectionOutline" -> selectionOutline
        "selectionRim" -> selectionRim; "selectionGloss" -> selectionGloss; "inactiveSelection" -> inactiveSelection
        else -> fieldShade
    }
    companion object {
        val NAMES = listOf("radius", "titleRadius", "gloss", "innerHighlight", "glow", "titleSheen", "windowSheen", "windowGradient",
            "selectionLift", "selectionSink", "selectionOutline", "selectionRim", "selectionGloss", "inactiveSelection", "fieldShade")
        fun defaults(style: SkinKind) = when (style) {
            SkinKind.CLASSIC -> Effects(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0.55f, 0f)
            SkinKind.LUNA -> Effects(3f, 7f, 0.28f, 0.55f, 0.6f, 0.18f, 0f, 0.03f, 0.18f, 0.12f, 0.4f, 0.33f, 0f, 0.55f, 0.08f)
            SkinKind.AERO -> Effects(3f, 6f, 0.45f, 0.7f, 0.8f, 0.4f, 0.22f, 0.06f, 0.1f, 0.15f, 0.4f, 0.32f, 0.27f, 0.55f, 0.08f)
        }
        fun resolve(style: SkinKind, dark: Boolean, o: Map<String, Float>): Effects {
            val d = defaults(style)
            val h = if (dark) 0.5f else 1f
            return Effects(
                radius = o["radius"] ?: d.radius, titleRadius = o["titleRadius"] ?: d.titleRadius,
                gloss = (o["gloss"] ?: d.gloss) * h, innerHighlight = (o["innerHighlight"] ?: d.innerHighlight) * h,
                glow = o["glow"] ?: d.glow, titleSheen = (o["titleSheen"] ?: d.titleSheen) * h,
                windowSheen = (o["windowSheen"] ?: d.windowSheen) * h, windowGradient = o["windowGradient"] ?: d.windowGradient,
                selectionLift = o["selectionLift"] ?: d.selectionLift, selectionSink = o["selectionSink"] ?: d.selectionSink,
                selectionOutline = o["selectionOutline"] ?: d.selectionOutline, selectionRim = (o["selectionRim"] ?: d.selectionRim) * h,
                selectionGloss = (o["selectionGloss"] ?: d.selectionGloss) * h, inactiveSelection = o["inactiveSelection"] ?: d.inactiveSelection,
                fieldShade = ((o["fieldShade"] ?: d.fieldShade) * (if (dark) 3.75f else 1f)).coerceAtMost(1f),
            )
        }
    }
}

/** RetroDesk-only theme extras, stored in the theme file's "retrodesk" block. */
object Rd {
    class Num(val key: String, val label: String, val min: Float, val max: Float, val def: Float, val unit: String = "")
    val NUMS = listOf(
        Num("fontScale", "Text size", 0.7f, 1.5f, 1f, "x"),
        Num("titleHeight", "Title bar height", -8f, 12f, 0f, "dp"),
        Num("frameWidth", "Window frame width", -2f, 8f, 0f, "dp"),
        Num("shadow", "Window shadow", 0f, 2f, 1f, "x"),
        Num("windowAlpha", "Window opacity", 0.3f, 1f, 1f, ""),
        Num("taskbarHeight", "Taskbar height", 36f, 64f, 48f, "dp"),
        Num("taskbarAlpha", "Taskbar opacity", 0.3f, 1f, 1f, ""),
        Num("topBarAlpha", "Top bar opacity", 0.3f, 1f, 1f, ""),
        Num("wallDim", "Wallpaper dimming", 0f, 0.8f, 0f, ""),
    )
    val COLOURS = listOf(
        "taskbar" to "Taskbar", "topBar" to "Top bar", "menu" to "Menus", "bannerTop" to "Start banner top",
        "bannerBottom" to "Start banner bottom", "desktopTint" to "Wallpaper tint", "deskLabel" to "Desktop labels",
    )
    val FONTS = listOf(
        "system" to "sans-serif", "light" to "sans-serif-light", "medium" to "sans-serif-medium",
        "condensed" to "sans-serif-condensed", "serif" to "serif", "mono" to "monospace",
        "casual" to "casual", "cursive" to "cursive", "black" to "sans-serif-black",
    )
    fun num(key: String) = NUMS.first { it.key == key }
    private val cache = HashMap<String, androidx.compose.ui.text.font.FontFamily>()
    fun family(key: String): androidx.compose.ui.text.font.FontFamily = cache.getOrPut(key) {
        val name = FONTS.firstOrNull { it.first == key }?.second ?: return@getOrPut androidx.compose.ui.text.font.FontFamily.SansSerif
        androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create(name, android.graphics.Typeface.NORMAL))
    }
}

private fun c(hex: String) = Color(android.graphics.Color.parseColor(hex))

/** Light palettes, from themes.json. */
private val LIGHT = listOf(
    Palette(
        "bevel", "Bevel", SkinKind.CLASSIC,
        face = c("#c0c0c0"),
        window = c("#ffffff"),
        text = c("#000000"),
        light = c("#dfdfdf"),
        shadow = c("#808080"),
        dark = c("#000000"),
        edge = c("#ffffff"),
        border = c("#808080"),
        selection = c("#000080"),
        selectionText = c("#ffffff"),
        title1 = c("#000080"),
        title2 = c("#1084d0"),
        titleText = c("#ffffff"),
        wave = c("#000080"),
        buttonTop = c("#c0c0c0"),
        buttonBottom = c("#c0c0c0"),
        hover = c("#c0c0c0"),
    ),
    Palette(
        "gel", "Gel", SkinKind.LUNA,
        face = c("#ece9d8"),
        window = c("#ffffff"),
        text = c("#000000"),
        light = c("#f6f5ee"),
        shadow = c("#aca899"),
        dark = c("#716f64"),
        edge = c("#ffffff"),
        border = c("#5a8fd0"),
        selection = c("#2a63d4"),
        selectionText = c("#ffffff"),
        title1 = c("#2e90ff"),
        title2 = c("#0050e2"),
        titleText = c("#ffffff"),
        wave = c("#1d5fe0"),
        buttonTop = c("#ffffff"),
        buttonBottom = c("#dedac6"),
        hover = c("#ffae12"),
    ),
    Palette(
        "glass", "Glass", SkinKind.AERO,
        face = c("#eef2f8"),
        window = c("#ffffff"),
        text = c("#000000"),
        light = c("#e8e8e8"),
        shadow = c("#c8c8c8"),
        dark = c("#707070"),
        edge = c("#ffffff"),
        border = c("#abadb3"),
        selection = c("#1585ff"),
        selectionText = c("#ffffff"),
        title1 = c("#c2e0ff"),
        title2 = c("#63a6f2"),
        titleText = c("#000000"),
        wave = c("#0f74d8"),
        buttonTop = c("#f3f3f3"),
        buttonBottom = c("#c9d6e8"),
        hover = c("#1f8fe0"),
    ),
)

/** Dark palettes, same order and ids as [LIGHT]. */
private val DARK = listOf(
    Palette(
        "bevel", "Bevel", SkinKind.CLASSIC,
        face = c("#3c3c3c"),
        window = c("#1e1e1e"),
        text = c("#e4e4e4"),
        light = c("#4a4a4a"),
        shadow = c("#1a1a1a"),
        dark = c("#000000"),
        edge = c("#707070"),
        border = c("#707070"),
        selection = c("#2f62b5"),
        selectionText = c("#ffffff"),
        title1 = c("#101850"),
        title2 = c("#2a5a8a"),
        titleText = c("#ffffff"),
        wave = c("#6fb3ff"),
        buttonTop = c("#3c3c3c"),
        buttonBottom = c("#3c3c3c"),
        hover = c("#3c3c3c"),
    ),
    Palette(
        "gel", "Gel", SkinKind.LUNA,
        face = c("#37352e"),
        window = c("#1f1e1a"),
        text = c("#ece9dc"),
        light = c("#45433a"),
        shadow = c("#1a1916"),
        dark = c("#8a8674"),
        edge = c("#5c594d"),
        border = c("#3f78c0"),
        selection = c("#2a68d8"),
        selectionText = c("#ffffff"),
        title1 = c("#1f78e8"),
        title2 = c("#04329c"),
        titleText = c("#ffffff"),
        wave = c("#5aa2ff"),
        buttonTop = c("#56534a"),
        buttonBottom = c("#3c3a33"),
        hover = c("#e89a0c"),
    ),
    Palette(
        "glass", "Glass", SkinKind.AERO,
        face = c("#2d2f33"),
        window = c("#1b1d20"),
        text = c("#e6e9ee"),
        light = c("#3a3d42"),
        shadow = c("#141517"),
        dark = c("#7a808a"),
        edge = c("#50545b"),
        border = c("#4d525a"),
        selection = c("#1a80e8"),
        selectionText = c("#ffffff"),
        title1 = c("#2f6ea8"),
        title2 = c("#143a66"),
        titleText = c("#ffffff"),
        wave = c("#4db4ff"),
        buttonTop = c("#4a4e55"),
        buttonBottom = c("#33363c"),
        hover = c("#39a8f0"),
    ),
)

/** Built-in themes plus any loaded from theme files. Light and dark lists stay in the same order. */
object Themes {
    const val DEFAULT = "bevel"
    /** Ids from before the rename (classic, luna, aero) still load. */
    fun canon(id: String?): String? = when (id) { "classic" -> "bevel"; "luna" -> "gel"; "aero" -> "glass"; else -> id }
    private val light = androidx.compose.runtime.mutableStateListOf(*LIGHT.toTypedArray())
    private val dark = androidx.compose.runtime.mutableStateListOf(*DARK.toTypedArray())
    val ids: List<String> get() = light.map { it.id }
    fun all(darkMode: Boolean): List<Palette> = if (darkMode) dark else light
    fun contains(id: String?) = canon(id).let { c -> light.any { it.id == c } }
    fun builtIn(id: String) = LIGHT.any { it.id == id }
    /** An unknown id falls back to Bevel, keeping the mode. */
    fun find(id: String?, darkMode: Boolean): Palette = canon(id).let { c -> all(darkMode).firstOrNull { it.id == c } } ?: all(darkMode).first()
    /** Adds a theme, or replaces the one with the same id. */
    fun add(l: Palette, d: Palette) {
        val i = light.indexOfFirst { it.id == l.id }
        if (i >= 0) { light[i] = l; dark[i] = d } else { light.add(l); dark.add(d) }
    }
    /** Drops loaded themes and colours, restoring the built-in lists. */
    fun reset() {
        light.clear(); light.addAll(LIGHT); dark.clear(); dark.addAll(DARK)
        Colours.reset()
    }
}

/** The Color setting (THEMING.md section 2, "Color"): recolours any theme, in either mode. */
class ColourChoice(val id: String, val name: String, val colour: Color?)

object Colours {
    const val DEFAULT = "default"
    private val BUILT_IN = listOf(
        ColourChoice("default", "Default", null),
        ColourChoice("blue", "Blue", c("#1456f0")),
        ColourChoice("sky", "Sky", c("#0095e8")),
        ColourChoice("teal", "Teal", c("#00929e")),
        ColourChoice("green", "Green", c("#279c14")),
        ColourChoice("lime", "Lime", c("#66b000")),
        ColourChoice("gold", "Gold", c("#d29a00")),
        ColourChoice("orange", "Orange", c("#ea6400")),
        ColourChoice("red", "Red", c("#d71920")),
        ColourChoice("pink", "Pink", c("#e01e86")),
        ColourChoice("purple", "Purple", c("#7d27d9")),
        ColourChoice("graphite", "Graphite", c("#5f6368")),
    )
    private val list = androidx.compose.runtime.mutableStateListOf(*BUILT_IN.toTypedArray())
    val all: List<ColourChoice> get() = list
    fun find(id: String?) = list.firstOrNull { it.id == id } ?: list.first()
    fun add(c: ColourChoice) {
        if (c.id.isEmpty() || c.id == DEFAULT) return
        val i = list.indexOfFirst { it.id == c.id }
        if (i >= 0) list[i] = c else list.add(c)
    }
    fun reset() { list.clear(); list.addAll(BUILT_IN) }
}

/** The palette in use, built from the three settings. Snapshot state, so everything redraws on a switch. */
object Theme {
    var themeId by mutableStateOf(Themes.DEFAULT); private set
    var dark by mutableStateOf(false); private set
    var colourId by mutableStateOf(Colours.DEFAULT); private set
    var current by mutableStateOf(Themes.find(Themes.DEFAULT, false)); private set

    /** The palette for all three settings. Unknown ids fall back to classic and default. */
    fun make(id: String?, darkMode: Boolean, colour: String?): Palette {
        val base = Themes.find(id, darkMode)
        val c = Colours.find(colour).colour ?: return base
        return withColour(base, c)
    }

    fun apply(id: String?, darkMode: Boolean, colour: String?) {
        themeId = if (Themes.contains(id)) Themes.canon(id)!! else Themes.DEFAULT
        dark = darkMode
        colourId = Colours.find(colour).id
        current = make(themeId, dark, colourId)
    }

    /** Re-applies after themes or colours were loaded or removed. */
    fun refresh() = apply(themeId, dark, colourId)
}

/** WCAG contrast ratio, 1 to 21. */
fun contrastRatio(a: Color, b: Color): Float {
    fun lin(v: Float) = if (v <= 0.04045f) v / 12.92f else Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    fun lum(c: Color) = 0.2126f * lin(c.red) + 0.7152f * lin(c.green) + 0.0722f * lin(c.blue)
    val x = lum(a); val y = lum(b)
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
}

/** HSB (hue 0..1) in floats, so the tint search is not quantised to 8 bits. */
private fun hsb(c: Color): FloatArray {
    val mx = maxOf(c.red, c.green, c.blue); val mn = minOf(c.red, c.green, c.blue); val d = mx - mn
    val sat = if (mx <= 0f) 0f else d / mx
    var h = when {
        d == 0f -> 0f
        mx == c.red -> ((c.green - c.blue) / d) / 6f
        mx == c.green -> ((c.blue - c.red) / d + 2f) / 6f
        else -> ((c.red - c.green) / d + 4f) / 6f
    }
    if (h < 0f) h += 1f
    return floatArrayOf(h, sat, mx)
}

private fun fromHsb(h: Float, sat: Float, b: Float, alpha: Float = 1f): Color {
    val s = sat.coerceIn(0f, 1f); val v = b.coerceIn(0f, 1f)
    val hh = ((h % 1f + 1f) % 1f) * 6f
    val i = hh.toInt() % 6; val f = hh - kotlin.math.floor(hh)
    val p = v * (1 - s); val q = v * (1 - s * f); val t = v * (1 - s * (1 - f))
    val (r, g, bl) = when (i) { 0 -> Triple(v, t, p); 1 -> Triple(q, v, p); 2 -> Triple(p, v, t); 3 -> Triple(p, q, v); 4 -> Triple(t, p, v); else -> Triple(v, p, q) }
    return Color(r, g, bl, alpha)
}

/** [c] with another hue and saturation, at the same luminance. */
private fun withHueAtSameLuminance(c: Color, hue: Float, saturation: Float): Color {
    fun lightness(x: Color) = contrastRatio(x, Color.Black)
    val target = lightness(c)
    val fade = lightness(fromHsb(hue, saturation, 1f)) < target
    fun trial(x: Float) = if (fade) fromHsb(hue, saturation * (1f - x), 1f) else fromHsb(hue, saturation, x)
    var low = 0f; var high = 1f
    repeat(16) {
        val mid = (low + high) * 0.5f
        if (lightness(trial(mid)) < target) low = mid else high = mid
    }
    return trial((low + high) * 0.5f).copy(alpha = c.alpha)
}

/** Black or white, whichever reads better on [bg]. */
fun bestText(bg: Color) = if (contrastRatio(bg, Color.White) >= contrastRatio(bg, Color.Black)) Color.White else Color.Black

/** Recolours the highlights: selection, its text and wave. */
fun withAccent(p: Palette, accent: Color): Palette =
    p.copy(selection = accent, selectionText = bestText(accent), wave = if (p.isDark) brighter(accent, 0.5f) else accent)

/** The Color recipe: title bars and edges take the colour's hue but keep their lightness. */
fun withColour(o: Palette, colour: Color): Palette {
    var p = withAccent(o, colour)
    val ch = hsb(colour)
    val strength = minOf(1f, ch[1] * 2f)
    fun tint(c: Color) = withHueAtSameLuminance(c, ch[0], hsb(c)[1] * strength)
    // Title bars take most of the accent's own saturation, so a vivid accent reads as vivid there too.
    fun rich(c: Color) = withHueAtSameLuminance(c, ch[0], maxOf(hsb(c)[1], ch[1] * 0.85f) * strength)
    val dark = o.isDark; val luna = o.style == SkinKind.LUNA; val aero = o.style == SkinKind.AERO
    p = p.copy(title1 = rich(o.title1), title2 = rich(o.title2), border = tint(o.border))
    fun worst(t: Color) = minOf(contrastRatio(t, p.title1), contrastRatio(t, p.title2))
    if (worst(p.titleText) < 3f) p = p.copy(titleText = if (worst(Color.White) >= worst(Color.Black)) Color.White else Color.Black)
    if (luna || aero) {
        val outline = if (luna) (if (dark) LUNA_LINE_DARK else LUNA_LINE) else o.dark
        val button = if (luna) CAP_LUNA else if (dark) CAP_AERO_DARK else CAP_AERO
        p = p.copy(buttonOutline = tint(o.buttonOutline ?: outline), titleButton = tint(o.titleButton ?: button))
    }
    if (aero) p = p.copy(
        hover = tint(o.hover),
        hoverTop = tint(o.hoverTop ?: if (dark) AERO_HOVER_TOP_DARK else AERO_HOVER_TOP),
        hoverBottom = tint(o.hoverBottom ?: if (dark) AERO_HOVER_BOTTOM_DARK else AERO_HOVER_BOTTOM),
    )
    return p
}

/**
 * Theme files shaped like themes.json (THEMING.md section 7). A theme may name a `base` and override
 * some colours; `accent` applies first. The whole file is validated before anything changes.
 * Returns null on success, or what is wrong.
 */
object ThemeFile {
    val TOKENS = listOf(
        "face", "window", "text", "light", "shadow", "dark", "edge", "border", "selection", "selectionText",
        "title1", "title2", "titleText", "wave", "buttonTop", "buttonBottom", "hover",
        "buttonOutline", "hoverTop", "hoverBottom", "closeButton", "titleButton", "titleGlyph",
        "tooltip", "tooltipText", "tooltipOutline",
    )

    private fun parse(v: Any?): Color? {
        val t = v as? String ?: return null
        if (!t.startsWith("#")) return null
        val hex = t.substring(1)
        if ((hex.length != 6 && hex.length != 8) || !hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        val n = hex.toLong(16)
        return Color(if (hex.length == 6) (0xFF000000L or n) else n)
    }

    private fun set(p: Palette, k: String, c: Color): Palette? = when (k) {
        "face" -> p.copy(face = c); "window" -> p.copy(window = c); "text" -> p.copy(text = c)
        "light" -> p.copy(light = c); "shadow" -> p.copy(shadow = c); "dark" -> p.copy(dark = c)
        "edge" -> p.copy(edge = c); "border" -> p.copy(border = c); "selection" -> p.copy(selection = c)
        "selectionText" -> p.copy(selectionText = c); "title1" -> p.copy(title1 = c); "title2" -> p.copy(title2 = c)
        "titleText" -> p.copy(titleText = c); "wave" -> p.copy(wave = c); "buttonTop" -> p.copy(buttonTop = c)
        "buttonBottom" -> p.copy(buttonBottom = c); "hover" -> p.copy(hover = c)
        "buttonOutline" -> p.copy(buttonOutline = c); "hoverTop" -> p.copy(hoverTop = c); "hoverBottom" -> p.copy(hoverBottom = c)
        "closeButton" -> p.copy(closeButton = c); "titleButton" -> p.copy(titleButton = c); "titleGlyph" -> p.copy(titleGlyph = c)
        "tooltip" -> p.copy(tooltip = c); "tooltipText" -> p.copy(tooltipText = c); "tooltipOutline" -> p.copy(tooltipOutline = c)
        else -> null
    }

    private fun hex(c: Color): String {
        val a = (c.alpha * 255f + 0.5f).toInt(); val v = c.toArgb() and 0xFFFFFF
        return if (a >= 255) "#%06x".format(v) else "#%02x%06x".format(a, v)
    }

    /** The palette's value for a token, with the Pal fallbacks for optional ones. */
    fun tokenValue(p: Palette, k: String): Color = when (k) {
        "face" -> p.face; "window" -> p.window; "text" -> p.text; "light" -> p.light; "shadow" -> p.shadow
        "dark" -> p.dark; "edge" -> p.edge; "border" -> p.border; "selection" -> p.selection
        "selectionText" -> p.selectionText; "title1" -> p.title1; "title2" -> p.title2; "titleText" -> p.titleText
        "wave" -> p.wave; "buttonTop" -> p.buttonTop; "buttonBottom" -> p.buttonBottom; "hover" -> p.hover
        "buttonOutline" -> p.buttonOutline ?: if (p.isDark) LUNA_LINE_DARK else LUNA_LINE
        "hoverTop" -> p.hoverTop ?: if (p.isDark) AERO_HOVER_TOP_DARK else AERO_HOVER_TOP
        "hoverBottom" -> p.hoverBottom ?: if (p.isDark) AERO_HOVER_BOTTOM_DARK else AERO_HOVER_BOTTOM
        "closeButton" -> p.closeButton ?: if (p.style == SkinKind.LUNA) CAP_CLOSE_LUNA else CAP_CLOSE_AERO
        "titleButton" -> p.titleButton ?: if (p.style == SkinKind.LUNA) CAP_LUNA else if (p.isDark) CAP_AERO_DARK else CAP_AERO
        "titleGlyph" -> p.titleGlyph ?: Color.White
        "tooltip" -> p.tooltip ?: if (p.isDark) p.window else TOOLTIP_LIGHT
        "tooltipText" -> p.tooltipText ?: p.text
        "tooltipOutline" -> p.tooltipOutline ?: if (p.isDark) p.border else Color.Black
        else -> Color.Magenta
    }

    /** Is [k] one of the optional tokens (can be cleared back to its fixed value)? */
    fun optional(k: String) = TOKENS.indexOf(k) >= 17

    fun clear(p: Palette, k: String): Palette = when (k) {
        "buttonOutline" -> p.copy(buttonOutline = null); "hoverTop" -> p.copy(hoverTop = null); "hoverBottom" -> p.copy(hoverBottom = null)
        "closeButton" -> p.copy(closeButton = null); "titleButton" -> p.copy(titleButton = null); "titleGlyph" -> p.copy(titleGlyph = null)
        "tooltip" -> p.copy(tooltip = null); "tooltipText" -> p.copy(tooltipText = null); "tooltipOutline" -> p.copy(tooltipOutline = null)
        else -> p
    }

    fun isSet(p: Palette, k: String): Boolean = !optional(k) || when (k) {
        "buttonOutline" -> p.buttonOutline != null; "hoverTop" -> p.hoverTop != null; "hoverBottom" -> p.hoverBottom != null
        "closeButton" -> p.closeButton != null; "titleButton" -> p.titleButton != null; "titleGlyph" -> p.titleGlyph != null
        "tooltip" -> p.tooltip != null; "tooltipText" -> p.tooltipText != null; "tooltipOutline" -> p.tooltipOutline != null
        else -> false
    }

    fun setToken(p: Palette, k: String, c: Color): Palette = set(p, k, c) ?: p

    private fun styleName(k: SkinKind) = when (k) { SkinKind.CLASSIC -> "bevel"; SkinKind.LUNA -> "gel"; SkinKind.AERO -> "glass" }

    /** Serialises one theme (both modes) in the standard format plus a "retrodesk" block. */
    fun toJson(l: Palette, d: Palette): String {
        val o = org.json.JSONObject(); o.put("version", 1)
        val t = org.json.JSONObject(); t.put("id", l.id); t.put("name", l.name); t.put("style", styleName(l.style))
        for ((mode, p) in listOf("light" to l, "dark" to d)) {
            val m = org.json.JSONObject()
            for (k in TOKENS) if (isSet(p, k)) m.put(k, hex(tokenValue(p, k)))
            t.put(mode, m)
        }
        if (l.effects.isNotEmpty()) { val fo = org.json.JSONObject(); l.effects.forEach { (k, v) -> fo.put(k, v.toDouble()) }; t.put("effects", fo) }
        val ro = org.json.JSONObject()
        if (l.font != "system") ro.put("font", l.font)
        l.rd.forEach { (k, v) -> ro.put(k, v.toDouble()) }
        for ((mode, p) in listOf("light" to l, "dark" to d)) if (p.rdColors.isNotEmpty()) {
            val co = org.json.JSONObject(); p.rdColors.forEach { (k, v) -> co.put(k, hex(v)) }; ro.put(mode, co)
        }
        if (ro.length() > 0) t.put("retrodesk", ro)
        o.put("themes", org.json.JSONArray().put(t))
        return o.toString(2)
    }

    /** Quick check used by Explorer before offering "Install theme". */
    fun looksLikeThemeFile(text: String) = runCatching {
        val o = org.json.JSONObject(text); o.has("themes") || o.has("colours")
    }.getOrDefault(false)

    fun load(json: String): String? {
        val root = try { org.json.JSONObject(json) } catch (e: Exception) { return "Not valid JSON: ${e.message}" }
        if (root.has("version") && root.optInt("version") != 1) return "Unsupported theme file version"
        val list = when {
            root.has("themes") -> root.optJSONArray("themes") ?: return "Expected a \"themes\" array"
            root.has("colours") -> org.json.JSONArray()
            else -> return "Expected a \"themes\" array"
        }
        val colours = mutableListOf<ColourChoice>()
        if (root.has("colours")) {
            val arr = root.optJSONArray("colours") ?: return "\"colours\" must be an array"
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: return "Every colour must be an object"
                val id = e.optString("id")
                if (id.isEmpty() || id == Colours.DEFAULT) return "Every colour needs an \"id\" other than \"default\""
                val col = parse(e.opt("value")) ?: return "$id: expected \"value\": \"#rrggbb\""
                colours += ColourChoice(id, e.optString("name").ifEmpty { id }, col)
            }
        }
        val loaded = mutableListOf<Pair<Palette, Palette>>()
        fun lookUp(id: String): Pair<Palette, Palette>? =
            loaded.lastOrNull { it.first.id == id } ?: if (Themes.contains(id)) Themes.find(id, false) to Themes.find(id, true) else null

        for (i in 0 until list.length()) {
            val e = list.optJSONObject(i) ?: return "Every theme must be an object"
            val id = Themes.canon(e.optString("id")) ?: ""
            if (id.isEmpty()) return "Every theme needs an \"id\""
            val existing = lookUp(id)
            var (l, d) = if (e.has("base")) lookUp(Themes.canon(e.optString("base")) ?: "") ?: return "$id: unknown base \"${e.optString("base")}\""
                else existing ?: lookUp(Themes.DEFAULT)!!
            val name = if (e.has("name")) e.optString("name") else existing?.first?.name ?: id
            val style = if (e.has("style")) when (e.optString("style")) {
                "bevel", "classic" -> SkinKind.CLASSIC; "gel", "luna" -> SkinKind.LUNA; "glass", "aero" -> SkinKind.AERO
                else -> return "$id: style must be bevel, gel or glass"
            } else l.style
            var fxMap = l.effects
            if (e.has("effects")) {
                val fo = e.optJSONObject("effects") ?: return "$id.effects must be an object"
                fxMap = fxMap.toMutableMap()
                for (k in fo.keys()) {
                    if (k !in Effects.NAMES) return "$id.effects: unknown effect \"$k\""
                    val v = fo.optDouble(k, Double.NaN)
                    val max = if (k == "radius" || k == "titleRadius") 32.0 else 1.0
                    if (v.isNaN() || v < 0.0 || v > max) return "$id.effects.$k: expected a number from 0 to ${if (max > 1) "32" else "1"}"
                    fxMap[k] = v.toFloat()
                }
            }
            var rdNums = l.rd; var rdFont = l.font
            var rdL = l.rdColors; var rdD = d.rdColors
            if (e.has("retrodesk")) {
                val ro = e.optJSONObject("retrodesk") ?: return "$id.retrodesk must be an object"
                rdNums = rdNums.toMutableMap()
                for (k in ro.keys()) {
                    when {
                        k == "font" -> {
                            rdFont = ro.optString("font")
                            if (Rd.FONTS.none { it.first == rdFont }) return "$id.retrodesk.font: expected one of ${Rd.FONTS.joinToString { it.first }}"
                        }
                        k == "light" || k == "dark" -> {
                            val co = ro.optJSONObject(k) ?: return "$id.retrodesk.$k must be an object"
                            val m = (if (k == "light") rdL else rdD).toMutableMap()
                            for (ck in co.keys()) {
                                if (Rd.COLOURS.none { it.first == ck }) return "$id.retrodesk.$k: unknown element \"$ck\""
                                m[ck] = parse(co.opt(ck)) ?: return "$id.retrodesk.$k.$ck: expected \"#rrggbb\" or \"#aarrggbb\""
                            }
                            if (k == "light") rdL = m else rdD = m
                        }
                        else -> {
                            val n = Rd.NUMS.firstOrNull { it.key == k } ?: return "$id.retrodesk: unknown setting \"$k\""
                            val v = ro.optDouble(k, Double.NaN)
                            if (v.isNaN() || v < n.min || v > n.max) return "$id.retrodesk.$k: expected a number from ${n.min} to ${n.max}"
                            rdNums[k] = v.toFloat()
                        }
                    }
                }
            }
            l = l.copy(id = id, name = name, style = style, effects = fxMap, rd = rdNums, font = rdFont, rdColors = rdL)
            d = d.copy(id = id, name = name, style = style, effects = fxMap, rd = rdNums, font = rdFont, rdColors = rdD)
            for (mode in listOf("light", "dark")) {
                var pal = if (mode == "dark") d else l
                val obj = if (e.has(mode)) e.optJSONObject(mode) ?: return "$id.$mode must be an object" else null
                val accent = obj?.opt("accent") ?: e.opt("accent")
                if (accent != null) pal = withAccent(pal, parse(accent) ?: return "$id: bad accent colour")
                if (obj != null) for (k in obj.keys()) {
                    if (k == "accent") continue
                    val col = parse(obj.opt(k)) ?: return "$id.$mode.$k: expected \"#rrggbb\" or \"#aarrggbb\""
                    pal = set(pal, k, col) ?: return "$id.$mode: unknown colour \"$k\""
                }
                if (mode == "dark") d = pal else l = pal
            }
            loaded += l to d
        }
        loaded.forEach { Themes.add(it.first, it.second) }
        colours.forEach { Colours.add(it) }
        return null
    }
}

/** `c / (1 + a)` per channel. */
fun darker(c: Color, a: Float) = Color(c.red / (1 + a), c.green / (1 + a), c.blue / (1 + a), c.alpha)
/** `1 - (1 - c) / (1 + a)` per channel. */
fun brighter(c: Color, a: Float) = Color(1 - (1 - c.red) / (1 + a), 1 - (1 - c.green) / (1 + a), 1 - (1 - c.blue) / (1 + a), c.alpha)
/** Mixes [c] toward [to] by [t]. */
fun mix(c: Color, to: Color, t: Float) = lerp(c, to, t)
/** Inactive title bars keep 30% of each colour's saturation. */
fun desaturate(c: Color, keep: Float = 0.3f): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    hsv[1] *= keep
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** Token access plus roles derived from tokens. */
object Pal {
    private val p get() = Theme.current
    val style get() = p.style
    val isDark get() = p.isDark

    // The 17 tokens.
    val face get() = p.face
    val window get() = p.window
    val text get() = p.text
    val light get() = p.light
    val shadow get() = p.shadow
    val dark get() = p.dark
    val edge get() = p.edge
    val border get() = p.border
    val selection get() = p.selection
    val selectionText get() = p.selectionText
    val title1 get() = p.title1
    val title2 get() = p.title2
    val titleText get() = p.titleText
    val wave get() = p.wave
    val buttonTop get() = p.buttonTop
    val buttonBottom get() = p.buttonBottom
    val hover get() = p.hover

    // Derived roles.
    /** Secondary text: captions, dates, hints. */
    val muted get() = p.text.copy(alpha = 0.62f)
    val disabled get() = p.text.copy(alpha = 0.45f)
    /** Thin outline of raised areas (luna, aero); the bevel's mid shade in classic. */
    val outline get() = p.shadow
    /** Group box rule. */
    val groupLine get() = if (p.style == SkinKind.CLASSIC) p.shadow else mix(p.shadow, p.face, 0.35f)
    /** Group box legend: plain text in classic, the selection blue in the others. */
    val legend get() = if (p.style == SkinKind.CLASSIC) p.text else if (p.isDark) brighter(p.selection, 0.6f) else darker(p.selection, 0.25f)
    /** Checkbox tick and radio dot. */
    val mark get() = if (p.style == SkinKind.CLASSIC) p.text else darker(p.selection, 0.3f)
    /** Radio ring: border, or in bevel shadow mixed 20% toward text. */
    val radioRing get() = if (p.style == SkinKind.CLASSIC) mix(p.shadow, p.text, 0.2f) else p.border
    /** Menus: face in bevel, otherwise window. */
    val menu get() = p.rdColors["menu"] ?: if (p.style == SkinKind.CLASSIC) p.face else p.window
    /** Front tab face; back tabs light. */
    val tabFront get() = p.face
    val tabBack get() = p.light
    /** Two-pixel stripe on the front tab: hover in luna, selection in aero. */
    val tabStripe get() = if (p.style == SkinKind.LUNA) p.hover else p.selection
    val tooltip get() = p.tooltip ?: if (p.isDark) p.window else TOOLTIP_LIGHT
    val tooltipBorder get() = p.tooltipOutline ?: if (p.isDark) p.border else Color.Black
    val tooltipText get() = p.tooltipText ?: p.text
    /** Pressed or toggled-on raised surface (luna, aero). */
    val pressedTop get() = darker(p.buttonBottom, 0.08f)
    val pressedBottom get() = darker(p.buttonTop, 0.08f)
    /** Luna button outline. */
    val lunaButtonLine get() = p.buttonOutline ?: if (p.isDark) LUNA_LINE_DARK else LUNA_LINE
    /** Aero button outline. */
    val aeroButtonLine get() = p.buttonOutline ?: p.dark
    /** Aero hover gradient. */
    val hoverTop get() = p.hoverTop ?: if (p.isDark) AERO_HOVER_TOP_DARK else AERO_HOVER_TOP
    val hoverBottom get() = p.hoverBottom ?: if (p.isDark) AERO_HOVER_BOTTOM_DARK else AERO_HOVER_BOTTOM
    /** RetroDesk extras: a number setting, an element colour override, the font key. */
    fun rd(k: String): Float = Looks.numbers[k] ?: themeRd(k)
    fun themeRd(k: String): Float = p.rd[k] ?: Rd.num(k).def
    fun rdc(k: String): Color? = Looks.colours[k] ?: p.rdColors[k]
    val fontKey get() = p.font
    /** Effect strengths for the current theme and mode. */
    val fx: Effects get() = Effects.resolve(p.style, p.isDark, p.effects)

    /** Window frame behind the client area (luna, aero), active or not. */
    fun frame(active: Boolean): Color = if (active) p.title2 else desaturate(p.title2)

    /** Title bar gradient: left to right in bevel, top to bottom otherwise. */
    fun titleBrush(active: Boolean): Brush = titleBrushFor(p, active)
    /** Aero's glass sheen over the top half of a title bar. */
    val titleSheen get() = Color.White.copy(alpha = if (p.isDark) 0.08f else 0.35f)

    /** Title button base colours (luna, aero). */
    fun capBase(close: Boolean): Color = (if (close) p.closeButton else p.titleButton) ?: when (p.style) {
        SkinKind.LUNA -> if (close) CAP_CLOSE_LUNA else CAP_LUNA
        else -> if (close) CAP_CLOSE_AERO else if (p.isDark) CAP_AERO_DARK else CAP_AERO
    }
    val capOutline get() = Color.White.copy(alpha = 0.8f)
    /** White glyphs, except black on minimise and maximise in light aero. */
    fun capGlyph(close: Boolean): Color = if (p.style == SkinKind.CLASSIC) p.text else p.titleGlyph ?: when {
        p.style == SkinKind.AERO && !p.isDark && !close -> Color.Black
        else -> Color.White
    }

    // Shell chrome (taskbar, Start), built from the title colours so it follows theme and mode.
    private fun overlay(c: Color): Brush =
        if (p.style == SkinKind.CLASSIC) SolidColor(c) else Brush.verticalGradient(listOf(brighter(c, 0.15f), c, darker(c, 0.25f)))
    fun taskbar(): Brush = p.rdColors["taskbar"]?.let { overlay(it) } ?: when (p.style) {
        SkinKind.CLASSIC -> SolidColor(p.face)
        SkinKind.LUNA -> Brush.verticalGradient(
            0f to darker(p.title2, 0.1f), 0.05f to brighter(p.title1, 0.35f), 0.16f to p.title1, 0.3f to mix(p.title2, p.title1, 0.35f),
            0.75f to mix(p.title2, p.title1, 0.25f), 0.92f to p.title2, 1f to darker(p.title2, 0.45f),
        )
        SkinKind.AERO -> Brush.verticalGradient(
            0f to darker(p.title2, 1.6f).copy(alpha = 0.9f), 0.5f to darker(p.title2, 2.2f).copy(alpha = 0.9f),
            0.5f to darker(p.title2, 3.2f).copy(alpha = 0.94f), 1f to darker(p.title2, 3.6f).copy(alpha = 0.94f),
        )
    }
    fun topBar(): Brush = p.rdColors["topBar"]?.let { overlay(it) } ?: taskbar()
    /** Text and glyphs on the taskbar and top bar. */
    val onTaskbar get() = p.rdColors["taskbar"]?.let { if (it.luminance() < 0.5f) Color.White else Color.Black }
        ?: if (p.style == SkinKind.CLASSIC) p.text else Color.White
    /** Notification area panel. */
    fun tray(): Brush = when (p.style) {
        SkinKind.CLASSIC -> SolidColor(p.face)
        SkinKind.LUNA -> Brush.verticalGradient(listOf(brighter(p.title1, 0.2f), brighter(p.title1, 0.45f), p.title1, darker(p.title2, 0.1f)))
        SkinKind.AERO -> SolidColor(Color.Transparent)
    }
    val trayEdge get() = darker(p.title2, 0.5f)
    /** Taskbar button for a window: up, or down when it's the active window. */
    fun taskButton(down: Boolean): Brush = when (p.style) {
        SkinKind.CLASSIC -> SolidColor(if (down) p.light else p.face)
        SkinKind.LUNA -> if (down) SolidColor(darker(p.title2, 0.35f)) else Brush.verticalGradient(listOf(brighter(p.title1, 0.35f), p.title1))
        SkinKind.AERO -> if (down) Brush.verticalGradient(listOf(p.selection.copy(alpha = 0.55f), p.selection.copy(alpha = 0.3f)))
        else Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.25f), Color.White.copy(alpha = 0.08f)))
    }
    val taskButtonLine get() = if (p.style == SkinKind.AERO) Color.Black.copy(alpha = 0.6f) else darker(p.title2, 0.6f)
    /** Luna's green Start button; Aero's orb uses the selection colour. */
    fun startButton(pressed: Boolean): Brush = when (p.style) {
        SkinKind.LUNA -> {
            val top = if (p.isDark) darker(LUNA_START_TOP, 0.35f) else LUNA_START_TOP
            val bottom = if (p.isDark) darker(LUNA_START_BOTTOM, 0.35f) else LUNA_START_BOTTOM
            if (pressed) Brush.verticalGradient(listOf(darker(bottom, 0.25f), bottom, top))
            else Brush.verticalGradient(0f to brighter(top, 0.5f), 0.18f to top, 0.55f to mix(top, bottom, 0.5f), 0.85f to bottom, 1f to darker(bottom, 0.3f))
        }
        SkinKind.AERO -> Brush.radialGradient(listOf(brighter(p.selection, if (pressed) 0.2f else 0.5f), p.selection, darker(p.selection, 1.2f)))
        SkinKind.CLASSIC -> SolidColor(p.face)
    }
    /** Start menu banner (classic side strip, luna and aero header). */
    fun startBanner(): Brush {
        val t = p.rdColors["bannerTop"]; val b = p.rdColors["bannerBottom"]
        if (t == null && b == null) return defaultBanner()
        return Brush.verticalGradient(listOf(t ?: b!!, b ?: t!!))
    }
    private fun defaultBanner(): Brush = when (p.style) {
        SkinKind.CLASSIC -> Brush.verticalGradient(listOf(p.title2, p.title1))
        SkinKind.LUNA -> Brush.verticalGradient(listOf(brighter(p.title1, 0.2f), p.title2))
        SkinKind.AERO -> Brush.verticalGradient(listOf(darker(p.title2, 1.4f), darker(p.title2, 2.6f)))
    }
    /** The right-hand column of the luna and aero Start menu. */
    val startSide get() = if (p.style == SkinKind.LUNA) mix(p.window, p.title1, 0.22f) else mix(p.window, p.title2, 0.28f)
    /** Start menu body in aero: dark glass. */
    val startGlass get() = darker(p.title2, 2.4f).copy(alpha = 0.92f)

    // Content that isn't part of the theme: desktop labels on wallpaper, app screens, scrims.
    val deskLabel get() = p.rdColors["deskLabel"] ?: Color.White
    val deskLabelShadow get() = Color.Black
    val appScreen get() = Color.Black
    val scrim get() = Color.Black.copy(alpha = 0.35f)
    /** Status glyph accents: the red cross on network and volume, low battery, the charging bolt. */
    val alert get() = ALERT
    val charge get() = CHARGE
    /** The four-colour mark on the classic Start button; white on luna and aero. */
    val startMark get() = if (p.style == SkinKind.CLASSIC) START_MARK else Color.White
    /** Subtle highlight and divider on the taskbar (pressed Quick Launch, separators, top line). */
    val taskbarHighlight get() = Color.White.copy(alpha = if (p.style == SkinKind.AERO) 0.3f else 0.2f)
    val taskbarDivider get() = Color.Black.copy(alpha = 0.25f)
    /** Stand By screen: black in classic, a title-colour backdrop otherwise. */
    fun standby(): Brush = if (p.style == SkinKind.CLASSIC) SolidColor(Color.Black)
        else Brush.verticalGradient(listOf(darker(p.title2, 1.5f), p.title1, darker(p.title2, 1.5f)))
    val standbyText get() = Color.White
    val standbyClassicText get() = STANDBY_ORANGE
    /** The rectangles of the open and minimise animation. */
    val zoomOutline get() = if (p.style == SkinKind.CLASSIC) p.shadow else Color.White.copy(alpha = 0.8f)
    /** Selected desktop icon: tinted with the selection colour; aero draws a glass box instead. */
    val iconTint get() = p.selection.copy(alpha = 0.5f)
    val iconGlass get() = p.selection.copy(alpha = 0.28f)
    val iconGlassLine get() = brighter(p.selection, 0.6f).copy(alpha = 0.6f)
    /** Dotted focus rectangle on a selected desktop label (classic). */
    val focusDots get() = FOCUS_DOTS
    /** Error text. */
    val danger get() = if (p.isDark) DANGER_DARK else DANGER
    /** Media "screen" backdrop. */
    val mediaScreen get() = darker(p.title2, if (p.isDark) 2.5f else 4f)

    /** Secondary text on a selection highlight. */
    val selectionMuted get() = p.selectionText.copy(alpha = 0.82f)
    /** Snap-zone preview pane. */
    val snapFill get() = if (p.style == SkinKind.AERO) Color.White.copy(alpha = if (p.isDark) 0.12f else 0.3f) else p.selection.copy(alpha = 0.25f)
    val snapLine get() = if (p.style == SkinKind.AERO) Color.White.copy(alpha = 0.7f) else p.selection
    /** Hairline separators inside lists. */
    val divider get() = p.text.copy(alpha = 0.14f)
    /** Granted / success marks. */
    val ok get() = if (p.isDark) OK_DARK else OK
    /** Section headings in property sheets. */
    val heading get() = if (p.style == SkinKind.LUNA) legend else p.text
    /** Text on the dark media screen. */
    val mediaScreenText get() = MEDIA_SCREEN_TEXT
    fun mediaScreenBrush(): Brush = if (p.style == SkinKind.CLASSIC) SolidColor(Color.Black)
        else Brush.verticalGradient(listOf(darker(p.title2, if (p.isDark) 1.6f else 2.2f), mediaScreen))
    /** Visualizer bars: phosphor green on Classic, a light tint of the theme elsewhere. */
    val visualizer get() = if (p.style == SkinKind.CLASSIC) PHOSPHOR else brighter(p.title2, 1.2f)
    val visualizerCap get() = Color.White.copy(alpha = 0.6f)
    /** Task Manager graph screen. */
    val graphScreen get() = Color.Black
    val graphGrid get() = GRAPH_GRID
    val graphCpu get() = PHOSPHOR
    val graphMem get() = GRAPH_MEM
    /** Slider (Luna/Aero). */
    val sliderTrack get() = p.window
    val sliderFill get() = p.selection
    val sliderLine get() = p.shadow
    val sliderThumb get() = p.window
    val sliderThumbRing get() = p.border
    /** Behind a picture in Image Viewer. */
    val imageBackdrop get() = if (p.style == SkinKind.CLASSIC) p.shadow else IMAGE_BACKDROP
    val imageBackdropText get() = Color.White
    /** Widget frame and grip. */
    fun widgetFrame(): Brush = when (p.style) {
        SkinKind.AERO -> SolidColor(startGlass.copy(alpha = 0.6f))
        else -> SolidColor(p.face)
    }
    val widgetFrameLine get() = if (p.style == SkinKind.AERO) Color.White.copy(alpha = 0.4f) else p.title2
    val widgetGrip get() = when (p.style) { SkinKind.CLASSIC -> p.selection; SkinKind.LUNA -> p.title2; SkinKind.AERO -> Color.White.copy(alpha = 0.2f) }
    val widgetGripText get() = if (p.style == SkinKind.CLASSIC) p.selectionText else Color.White
    val resizeGrip get() = p.shadow
    /** Outline on drawn glyphs such as the Favorites star. */
    val glyphOutline get() = Color.Black.copy(alpha = 0.45f)

    fun wallColor(w: String): Color? = when (w) {
        "teal" -> WALL_TEAL; "navy" -> WALL_NAVY; "plum" -> WALL_PLUM
        "slate" -> WALL_SLATE; "forest" -> WALL_FOREST; else -> null
    }
}

// Fixed values from THEMING.md section 4, and the few chrome colours the tokens don't cover.
private val TOOLTIP_LIGHT = c("#ffffe1")
private val LUNA_LINE = c("#003c74")
private val LUNA_LINE_DARK = c("#6d8fc2")
private val AERO_HOVER_TOP = c("#eaf6fd")
private val AERO_HOVER_BOTTOM = c("#a7d9f5")
private val AERO_HOVER_TOP_DARK = c("#40637f")
private val AERO_HOVER_BOTTOM_DARK = c("#27465f")
private val CAP_CLOSE_LUNA = c("#e8481c")
private val CAP_CLOSE_AERO = c("#d8352a")
private val CAP_LUNA = c("#1a5cf5")
private val CAP_AERO = c("#8fc0f4")
private val CAP_AERO_DARK = c("#2f6499")
private val LUNA_START_TOP = c("#46b82f")
private val LUNA_START_BOTTOM = c("#1f7d14")
private val DANGER = c("#b00020")
private val ALERT = c("#e53935")
private val STANDBY_ORANGE = c("#ff8c1a")
private val FOCUS_DOTS = c("#ffff80")
private val CHARGE = c("#ffd23f")
private val START_MARK = c("#c0392b")
private val DANGER_DARK = c("#ff8a80")
private val OK = c("#2e7d32")
private val OK_DARK = c("#81c784")
private val MEDIA_SCREEN_TEXT = c("#b8c4d0")
private val PHOSPHOR = c("#39ff14")
private val GRAPH_GRID = c("#0b5a1e")
private val GRAPH_MEM = c("#f4d03f")
private val IMAGE_BACKDROP = c("#2b2f36")
private fun titleBrushFor(p: Palette, active: Boolean): Brush {
    val a = if (active) p.title1 else desaturate(p.title1)
    val b = if (active) p.title2 else desaturate(p.title2)
    return when (p.style) {
        SkinKind.CLASSIC -> Brush.horizontalGradient(listOf(a, b))
        // A bright lip, a deep body and a second lift near the bottom.
        SkinKind.LUNA -> Brush.verticalGradient(
            0f to darker(b, 0.15f), 0.07f to brighter(a, 0.3f), 0.2f to a, 0.42f to b,
            0.68f to b, 0.9f to mix(b, a, 0.55f), 1f to darker(b, 0.3f),
        )
        SkinKind.AERO -> Brush.verticalGradient(0f to brighter(a, 0.35f), 0.45f to a, 0.5f to mix(a, b, 0.6f), 1f to b)
    }
}

/** Wallpapers made of colour alone, top left to bottom right. */
private val WALL_BLENDS = mapOf(
    "sunset" to listOf(c("#2a0a5e"), c("#c8146e"), c("#ff6a00"), c("#ffc21a")),
    "aurora" to listOf(c("#03123d"), c("#0a6fb0"), c("#00c983"), c("#063a52")),
    "ocean" to listOf(c("#00b4e6"), c("#0a5fd6"), c("#06206e")),
    "candy" to listOf(c("#ff3d9a"), c("#a43cf0"), c("#1f7bff")),
    "ember" to listOf(c("#1a0306"), c("#a8101c"), c("#f25c05")),
)

private val WALL_TEAL = c("#008080")
private val WALL_NAVY = c("#0b2a96")
private val WALL_PLUM = c("#7a1f9c")
private val WALL_SLATE = c("#2c567f")
private val WALL_FOREST = c("#1c7a30")

private fun DrawScope.edges(p: Float, inset: Float, tl: Color, br: Color) {
    val w = size.width; val h = size.height
    drawRect(tl, Offset(inset, inset), Size(w - 2 * inset, p))
    drawRect(tl, Offset(inset, inset), Size(p, h - 2 * inset))
    drawRect(br, Offset(inset, h - inset - p), Size(w - 2 * inset, p))
    drawRect(br, Offset(w - inset - p, inset), Size(p, h - 2 * inset))
}

/**
 * The `bevel` style edge: two 1 px rings. Raised: edge/dark outside, light/shadow inside.
 * Sunken: shadow/edge outside, dark/light inside.
 */
fun Modifier.bevel(sunken: Boolean = false, fill: Color? = null) = drawBehind {
    val p = 1.dp.toPx()
    drawRect(fill ?: Pal.face)
    if (!sunken) { edges(p, 0f, Pal.edge, Pal.dark); edges(p, p, Pal.light, Pal.shadow) }
    else { edges(p, 0f, Pal.shadow, Pal.edge); edges(p, p, Pal.dark, Pal.light) }
}

/** Sunken edge for any style: bevel rings, or a 1 px border outline. */
fun Modifier.sunken(k: SkinKind, fill: Color? = null, radius: Dp = 0.dp): Modifier =
    if (k == SkinKind.CLASSIC) bevel(sunken = true, fill = fill ?: Pal.window)
    else drawBehind {
        val r = CornerRadius(radius.toPx())
        drawRoundRect(fill ?: Pal.window, cornerRadius = r)
        drawRoundRect(Pal.border, cornerRadius = r, style = Stroke(1.dp.toPx()))
    }

/**
 * A raised surface (buttons, thumbs). bevel: face with the raised edge, sunken when pressed.
 * luna: buttonTop to buttonBottom with the luna outline. aero: the same gradient with a glass split
 * and a dark outline; hover swaps in the hover gradient. Pressed or on swaps the gradient ends.
 */
fun Modifier.raised(k: SkinKind, pressed: Boolean, hovered: Boolean = false): Modifier = when (k) {
    SkinKind.CLASSIC -> bevel(sunken = pressed)
    SkinKind.LUNA -> drawBehind {
        val top = if (pressed) Pal.pressedTop else Pal.buttonTop
        val bottom = if (pressed) Pal.pressedBottom else Pal.buttonBottom
        drawEffectButton(Pal.fx, SkinKind.LUNA, top, bottom, Pal.lunaButtonLine, pressed, hovered)
    }
    SkinKind.AERO -> drawBehind {
        val (top, bottom) = when {
            hovered -> Pal.hoverTop to Pal.hoverBottom
            pressed -> Pal.pressedTop to Pal.pressedBottom
            else -> Pal.buttonTop to Pal.buttonBottom
        }
        drawEffectButton(Pal.fx, SkinKind.AERO, top, bottom, if (hovered) Pal.hover else Pal.aeroButtonLine, pressed, hovered)
    }
}

/**
 * THEMING.md "Effects" for a button: base gradient, gloss (gel fades out over 55% of the height, glass is a hard
 * edge at 50%), inner highlight, outline, then the hover glow. A press drops the highlight and cuts the gloss to 30%.
 */
private fun DrawScope.drawEffectButton(fx: Effects, style: SkinKind, top: Color, bottom: Color, line: Color, pressed: Boolean, hovered: Boolean) {
    val rad = fx.radius.dp.toPx()
    val r = CornerRadius(rad)
    drawRoundRect(Brush.verticalGradient(listOf(top, bottom)), cornerRadius = r)
    val gloss = if (pressed) fx.gloss * 0.3f else fx.gloss
    if (gloss > 0f) {
        val path = androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, r)) }
        clipPath(path) {
            if (style == SkinKind.LUNA) drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = gloss), 1f to Color.Transparent, endY = size.height * 0.55f), size = Size(size.width, size.height * 0.55f))
            else drawRect(Color.White.copy(alpha = gloss), size = Size(size.width, size.height * 0.5f))
        }
    }
    if (fx.innerHighlight > 0f && !pressed) {
        val inset = maxOf(1f, rad * 0.6f)
        drawLine(Color.White.copy(alpha = fx.innerHighlight), Offset(inset, 1.5f.dp.toPx()), Offset(size.width - inset, 1.5f.dp.toPx()), 1.dp.toPx())
    }
    drawRoundRect(line, cornerRadius = r, style = Stroke(1.dp.toPx()))
    if (hovered && !pressed && fx.glow > 0f) {
        for (i in 1..3) {
            val o = i * 2.dp.toPx()
            drawRoundRect(
                Pal.hover.copy(alpha = fx.glow * (0.55f - 0.15f * (i - 1)) * Pal.hover.alpha), Offset(-o, -o), Size(size.width + 2 * o, size.height + 2 * o),
                CornerRadius(rad + o), style = Stroke(2.dp.toPx()),
            )
        }
    }
}

/** A window body: face colour, lightened toward the top by `windowGradient`, then the glass `windowSheen`. */
fun Modifier.windowFace(): Modifier = drawBehind {
    val fx = Pal.fx
    drawRect(Pal.face)
    if (fx.windowGradient > 0f) drawRect(Brush.verticalGradient(0f to lerp(Pal.face, Color.White, fx.windowGradient), 0.6f to Pal.face, 1f to Pal.face))
    if (fx.windowSheen > 0f) drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = fx.windowSheen), Color.Transparent), Offset.Zero, Offset(size.width * 0.38f, size.width * 0.38f)))
}

/** Caption bar effects: gel's white fade over the top 45%, glass's upper-half gloss and two diagonal reflections, and the inner highlight. */
fun DrawScope.drawTitleEffects(style: SkinKind) {
    val fx = Pal.fx
    if (style == SkinKind.LUNA && fx.titleSheen > 0f)
        drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = fx.titleSheen), 1f to Color.Transparent, endY = size.height * 0.45f), size = Size(size.width, size.height * 0.45f))
    if (style == SkinKind.AERO) {
        if (fx.gloss > 0f) drawRect(Color.White.copy(alpha = fx.gloss * 0.8f), size = Size(size.width, size.height / 2))
        if (fx.titleSheen > 0f) for ((pos, k) in listOf(0.3f to 1f, 0.7f to 0.6f)) {
            val cx = size.width * pos; val bw = size.width * 0.14f; val skew = size.height * 0.5f
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(cx - bw + skew, 0f); lineTo(cx + bw + skew, 0f); lineTo(cx + bw - skew, size.height); lineTo(cx - bw - skew, size.height); close()
            }
            drawPath(path, Brush.horizontalGradient(0f to Color.Transparent, 0.5f to Color.White.copy(alpha = fx.titleSheen * k), 1f to Color.Transparent, startX = cx - bw - skew, endX = cx + bw + skew))
        }
    }
    if (style != SkinKind.CLASSIC && fx.innerHighlight > 0f)
        drawLine(Color.White.copy(alpha = fx.innerHighlight), Offset(0f, 1.dp.toPx()), Offset(size.width, 1.dp.toPx()), 1.dp.toPx())
}

/** Fields, lists and trees are sunken, on the window colour. */
fun Modifier.field(k: SkinKind) = sunken(k, Pal.window, if (k == SkinKind.AERO) 2.dp else 0.dp).drawBehind {
    val a = Pal.fx.fieldShade
    if (a > 0f) drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = a), Color.Transparent), 0f, 6.dp.toPx()), Offset.Zero, Size(size.width, minOf(6.dp.toPx(), size.height)))
}

/** The selection look of THEMING.md section 4 ("Selection and backgrounds"): gradient, gloss, rim and outline per style. */
fun DrawScope.drawSelection(topLeft: Offset, area: Size, active: Boolean = true) {
    val fx = Pal.fx
    val base = if (active) Pal.selection
        else mix(desaturate(Pal.selection, 0.3f), Pal.face, fx.inactiveSelection)
    val top = if (fx.selectionLift > 0f) brighter(base, fx.selectionLift) else base
    val bottom = if (fx.selectionSink > 0f) darker(base, fx.selectionSink) else base
    val r = fx.radius.dp.toPx()
    if (r <= 0f && top == bottom && fx.selectionOutline <= 0f && fx.selectionRim <= 0f && fx.selectionGloss <= 0f) { drawRect(base, topLeft, area); return }
    val half = 0.5f
    val o = Offset(topLeft.x + half, topLeft.y + half); val sz = Size(area.width - 1f, area.height - 1f)
    val cr = CornerRadius(r)
    drawRoundRect(Brush.verticalGradient(listOf(top, bottom), o.y, o.y + sz.height), o, sz, cr)
    if (fx.selectionGloss > 0f) drawRoundRect(Color.White.copy(alpha = fx.selectionGloss), o, Size(sz.width, sz.height / 2f), cr)
    if (fx.selectionRim > 0f) {
        val c = Color.White.copy(alpha = fx.selectionRim)
        if (Pal.style == SkinKind.AERO) drawRoundRect(c, Offset(o.x + 1f, o.y + 1f), Size(sz.width - 2f, sz.height - 2f), CornerRadius(maxOf(0f, r - 1f)), style = Stroke(1f))
        else drawLine(c, Offset(o.x + r, o.y + 1f), Offset(o.x + sz.width - r, o.y + 1f), 1f)
    }
    if (fx.selectionOutline > 0f) drawRoundRect(darker(base, fx.selectionOutline * (if (active) 1f else 0.625f)), o, sz, cr, style = Stroke(1f))
}

/** A selected row, bar or block: the selection colour drawn in the current style. */
fun Modifier.selectionFill(active: Boolean? = null): Modifier = composed {
    val a = active ?: LocalActive.current
    drawBehind { drawSelection(Offset.Zero, size, a) }
}

/** False inside a window that does not have focus, so its selections draw muted. */
val LocalActive = androidx.compose.runtime.compositionLocalOf { true }

/** The shadow just inside the top edge of menus and lists (`fieldShade`). */
fun Modifier.topShade(): Modifier = drawBehind {
    val a = Pal.fx.fieldShade
    if (a > 0f) drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = a), Color.Transparent), 0f, 6.dp.toPx()), Offset.Zero, Size(size.width, minOf(6.dp.toPx(), size.height)))
}

/** Menus, dialogs, group panels and tab pages are raised, on the face colour. */
fun Modifier.panel(k: SkinKind) = when (k) {
    SkinKind.CLASSIC -> bevel()
    else -> drawBehind {
        val r = CornerRadius(3.dp.toPx())
        drawRoundRect(Pal.face, cornerRadius = r)
        drawRoundRect(Pal.outline, cornerRadius = r, style = Stroke(1.dp.toPx()))
    }
}

/** Draws a wallpaper clipped to its own bounds (the hills and light streaks overshoot on purpose). */
fun DrawScope.drawWallpaper(k: SkinKind, wall: String) = clipRect { drawWallpaperUnclipped(k, wall) }

private fun DrawScope.drawWallpaperUnclipped(k: SkinKind, wall: String) {
    val w = size.width; val h = size.height
    Pal.wallColor(wall)?.let { drawRect(it); return }
    WALL_BLENDS[wall]?.let { drawRect(Brush.linearGradient(it, Offset.Zero, Offset(w, h))); return }
    when (k) {
        SkinKind.CLASSIC -> drawRect(WALL_TEAL)
        SkinKind.LUNA -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF0F55D8), Color(0xFF2F86F0), Color(0xFF7FC0FF), Color(0xFFC4E8FF))))
            drawOval(Color(0x55FFFFFF), Offset(w * 0.12f, h * 0.48f), Size(w * 0.36f, h * 0.05f))
            drawOval(Color(0x44FFFFFF), Offset(w * 0.6f, h * 0.43f), Size(w * 0.26f, h * 0.035f))
            drawOval(Color(0xFF2F9A10), Offset(w * 0.2f, h * 0.76f), Size(w * 1.4f, h * 0.55f))
            drawOval(Color(0xFF52C418), Offset(-w * 0.6f, h * 0.72f), Size(w * 1.55f, h * 0.65f))
        }
        SkinKind.AERO -> {
            drawRect(Brush.linearGradient(listOf(Color(0xFF021650), Color(0xFF0759B8), Color(0xFF052A68)), Offset.Zero, Offset(w, h)))
            drawRect(Brush.radialGradient(listOf(Color(0x8078CDFF), Color.Transparent), Offset(w * 0.72f, h * 0.28f), w * 0.8f))
            drawRect(Brush.radialGradient(listOf(Color(0xAA0B74BB), Color.Transparent), Offset(w * 0.4f, h * 1.15f), w))
            rotate(-28f) {
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0x55AAE1FF), Color.Transparent), h * 0.42f, h * 0.52f),
                    Offset(-w * 0.5f, h * 0.42f), Size(w * 2f, h * 0.1f),
                )
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0x4050AAFF), Color.Transparent), h * 0.56f, h * 0.64f),
                    Offset(-w * 0.5f, h * 0.56f), Size(w * 2f, h * 0.08f),
                )
            }
        }
    }
}

@Composable
fun Wallpaper(k: SkinKind, wall: String, modifier: Modifier = Modifier, preview: Boolean = false) {
    val dim = Pal.rd("wallDim"); val tint = Pal.rdc("desktopTint")
    if (dim <= 0f && tint == null) { WallpaperBase(k, wall, modifier, preview); return }
    androidx.compose.foundation.layout.Box(modifier) {
        WallpaperBase(k, wall, Modifier, preview)
        Canvas(Modifier.fillMaxSize()) {
            tint?.let { drawRect(it) }
            if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
        }
    }
}

@Composable
private fun WallpaperBase(k: SkinKind, wall: String, modifier: Modifier = Modifier, preview: Boolean = false) {
    if (wall == SYSTEM_WALL) {
        // The window is transparent and Android draws the real wallpaper behind it.
        // A list preview gets a generic landscape, since reading the wallpaper image needs a permission.
        if (preview) Canvas(modifier.fillMaxSize()) {
            drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF5AA8E6), Color(0xFFBFE3F7))))
            val hill = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, size.height * 0.7f)
                quadraticTo(size.width * 0.35f, size.height * 0.35f, size.width, size.height * 0.65f)
                lineTo(size.width, size.height); lineTo(0f, size.height); close()
            }
            drawPath(hill, Color(0xFF4C9A2A))
        } else androidx.compose.foundation.layout.Box(modifier.fillMaxSize())
        return
    }
    Canvas(modifier.fillMaxSize().clipToBounds()) { drawWallpaper(k, wall) }
}

// ---------- Live preview (THEMING.md section 5) ----------
// Drawn from a Palette passed in, not from Theme.current, so the Themes tab can show a choice
// before it is applied. Same recipes as the real controls.

private fun DrawScope.raisedFor(pp: Palette) {
    val p = 1.dp.toPx()
    when (pp.style) {
        SkinKind.CLASSIC -> { drawRect(pp.face); edges(p, 0f, pp.edge, pp.dark); edges(p, p, pp.light, pp.shadow) }
        SkinKind.LUNA -> {
            val r = CornerRadius(3.dp.toPx())
            drawRoundRect(Brush.verticalGradient(listOf(pp.buttonTop, pp.buttonBottom)), cornerRadius = r)
            drawRoundRect(pp.buttonOutline ?: if (pp.isDark) LUNA_LINE_DARK else LUNA_LINE, cornerRadius = r, style = Stroke(p))
        }
        SkinKind.AERO -> {
            val r = CornerRadius(3.dp.toPx())
            drawRoundRect(
                Brush.verticalGradient(0f to pp.buttonTop, 0.48f to darker(pp.buttonTop, 0.03f), 0.52f to brighter(pp.buttonBottom, 0.05f), 1f to pp.buttonBottom),
                cornerRadius = r,
            )
            drawRoundRect(pp.buttonOutline ?: pp.dark, cornerRadius = r, style = Stroke(p))
        }
    }
}

private fun DrawScope.sunkenFor(pp: Palette) {
    val p = 1.dp.toPx()
    if (pp.style == SkinKind.CLASSIC) { drawRect(pp.window); edges(p, 0f, pp.shadow, pp.edge); edges(p, p, pp.dark, pp.light) }
    else {
        val r = CornerRadius(if (pp.style == SkinKind.AERO) 2.dp.toPx() else 0f)
        drawRoundRect(pp.window, cornerRadius = r)
        drawRoundRect(pp.border, cornerRadius = r, style = Stroke(p))
    }
}

/** Title bar, a list with one selected row and a button, in [pp]. */
@Composable
fun ThemePreview(pp: Palette, modifier: Modifier = Modifier) {
    val classic = pp.style == SkinKind.CLASSIC
    val aero = pp.style == SkinKind.AERO
    val title = titleBrushFor(pp, true)
    val topShape = if (classic) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)
    Column(
        modifier.drawBehind {
            if (classic) { val p = 1.dp.toPx(); drawRect(pp.face); edges(p, 0f, pp.light, pp.dark); edges(p, p, pp.edge, pp.shadow) }
            else {
                val r = CornerRadius(6.dp.toPx())
                drawRoundRect(pp.title2, cornerRadius = r)
                drawRoundRect(pp.shadow, cornerRadius = r, style = Stroke(1.dp.toPx()))
            }
        }.padding(if (classic) 3.dp else 3.dp),
    ) {
        // Title bar with a close button.
        Row(
            Modifier.fillMaxWidth().height(26.dp).background(title, topShape).drawBehind {
                if (aero) drawRect(Color.White.copy(alpha = if (pp.isDark) 0.08f else 0.35f), size = Size(size.width, size.height / 2))
            }.padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            T(pp.name, Modifier.weight(1f), color = pp.titleText, bold = true, size = 13.sp, maxLines = 1)
            val closeBase = pp.closeButton ?: when (pp.style) {
                SkinKind.LUNA -> CAP_CLOSE_LUNA; SkinKind.AERO -> CAP_CLOSE_AERO; SkinKind.CLASSIC -> pp.face
            }
            val glyph = if (classic) pp.text else pp.titleGlyph ?: Color.White
            Box(
                Modifier.size(if (classic) 18.dp else 21.dp, if (classic) 16.dp else 19.dp).drawBehind {
                    if (classic) raisedFor(pp)
                    else {
                        val r = CornerRadius(3.dp.toPx())
                        drawRoundRect(closeBase, cornerRadius = r)
                        drawRoundRect(Color.White.copy(alpha = 0.8f), cornerRadius = r, style = Stroke(1.dp.toPx()))
                    }
                },
                contentAlignment = Alignment.Center,
            ) { T("✕", color = glyph, size = 10.sp, bold = true) }
        }
        Column(Modifier.fillMaxWidth().background(pp.face).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.fillMaxWidth().drawBehind { sunkenFor(pp) }.padding(2.dp)) {
                listOf("Documents", "Pictures", "Music").forEachIndexed { i, n ->
                    val sel = i == 1
                    Box(Modifier.fillMaxWidth().then(if (sel) Modifier.background(pp.selection) else Modifier).padding(horizontal = 6.dp, vertical = 3.dp)) {
                        T(n, color = if (sel) pp.selectionText else pp.text, size = 13.sp, maxLines = 1)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(Modifier.size(76.dp, 28.dp).drawBehind { raisedFor(pp) }, contentAlignment = Alignment.Center) {
                    T("OK", color = pp.text, size = 13.sp)
                }
            }
        }
    }
}
