package dev.retrodesk.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ======================================================================================
// Theme editor (Control Panel > Editor). Edits a copy of the current theme, applied live, and
// saves it as a standard theme file (THEMING.md) with the RetroDesk extras in a "retrodesk" block.
// ======================================================================================

private object Draft {
    var active by mutableStateOf(false)
    var id by mutableStateOf("")
    var light by mutableStateOf<Palette?>(null)
    var dark by mutableStateOf<Palette?>(null)
    var openToken by mutableStateOf<String?>(null)
    var origId = Themes.DEFAULT; var origDark = false; var origColour = Colours.DEFAULT

    val mode get() = if (Theme.dark) dark!! else light!!

    fun begin(s: LauncherState, fresh: Boolean) {
        origId = Theme.themeId; origDark = Theme.dark; origColour = Theme.colourId
        val l0 = Themes.find(origId, false); val d0 = Themes.find(origId, true)
        val keep = !fresh && !Themes.builtIn(origId)
        var nid = origId
        var name = l0.name
        if (!keep) {
            var n = 1
            val base = if (Themes.builtIn(origId)) "my-$origId" else "$origId-copy"
            nid = base
            while (Themes.contains(nid)) { n++; nid = "$base-$n" }
            name = if (Themes.builtIn(origId)) "My ${l0.name}" else "${l0.name} copy"
        }
        id = nid
        light = l0.copy(id = nid, name = name); dark = d0.copy(id = nid, name = name)
        openToken = null; active = true
        push()
    }

    fun push() {
        Themes.add(light!!, dark!!)
        Theme.apply(id, Theme.dark, Colours.DEFAULT)
    }

    /** Applies [f] to the palette of the mode being edited, or to both when [shared]. */
    fun edit(shared: Boolean = false, f: (Palette) -> Palette) {
        if (shared) { light = f(light!!); dark = f(dark!!) } else if (Theme.dark) dark = f(dark!!) else light = f(light!!)
        push()
    }

    fun end(s: LauncherState) {
        active = false; openToken = null
        s.reloadThemes()
        Theme.apply(origId, origDark, origColour)
    }
}

private fun fmt(v: Float, unit: String): String {
    val t = if (kotlin.math.abs(v) >= 10f || unit == "dp") "%.0f".format(v) else "%.2f".format(v)
    return t + (if (unit == "dp") " dp" else if (unit == "x") "×" else "")
}

private fun effectDefault(style: SkinKind, name: String) = Effects.defaults(style).let {
    when (name) {
        "radius" -> it.radius; "titleRadius" -> it.titleRadius; "gloss" -> it.gloss; "innerHighlight" -> it.innerHighlight
        "glow" -> it.glow; "titleSheen" -> it.titleSheen; "windowSheen" -> it.windowSheen; else -> it.windowGradient
    }
}

private fun parseHex(t: String): Color? {
    val h = t.trim().removePrefix("#")
    if ((h.length != 6 && h.length != 8) || !h.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    val n = h.toLong(16)
    return Color(if (h.length == 6) (0xFF000000L or n) else n)
}

private fun hexOf(c: Color, alpha: Boolean): String {
    val v = c.toArgb() and 0xFFFFFF
    return if (alpha) "#%02x%06x".format((c.alpha * 255f + 0.5f).toInt(), v) else "#%06x".format(v)
}

@Composable
private fun TextInput(k: SkinKind, value: String, modifier: Modifier = Modifier, onValue: (String) -> Unit) {
    BasicTextField(
        value, onValue, modifier.field(k).padding(horizontal = 8.dp, vertical = 8.dp), singleLine = true,
        textStyle = TextStyle(fontSize = 14.sp, color = Pal.text, fontFamily = UiFont),
        cursorBrush = SolidColor(Pal.text),
    )
}

@Composable
private fun ValueSlider(k: SkinKind, label: String, value: Float, min: Float, max: Float, unit: String, def: Float, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            T(label, Modifier.weight(1f), size = 13.sp, maxLines = 1)
            T(fmt(value, unit), size = 12.sp, color = if (value == def) Pal.muted else Pal.text)
            Pressable(onClick = { onChange(def) }) { Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { T("↺", size = 14.sp, color = if (value == def) Pal.disabled else Pal.text) } }
        }
        SkinSlider(k, ((value - min) / (max - min)).coerceIn(0f, 1f), Modifier.fillMaxWidth()) { onChange(min + it * (max - min)) }
    }
}

/** Hue, saturation, value (and optionally alpha) sliders with a hex field. */
@Composable
private fun ColourPicker(k: SkinKind, key: String, color: Color, alpha: Boolean, onChange: (Color) -> Unit) {
    var hsv by remember(key) {
        val a = FloatArray(3); android.graphics.Color.colorToHSV(color.toArgb(), a); mutableStateOf(a.toList())
    }
    var al by remember(key) { mutableStateOf(color.alpha) }
    var hex by remember(key) { mutableStateOf(hexOf(color, alpha)) }
    fun emit(h: List<Float>, a: Float) {
        hsv = h; al = a
        val c = Color(android.graphics.Color.HSVToColor(floatArrayOf(h[0], h[1], h[2]))).copy(alpha = if (alpha) a else 1f)
        hex = hexOf(c, alpha); onChange(c)
    }
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 6.dp)) {
        T("Hue", size = 11.sp, color = Pal.muted)
        SkinSlider(k, hsv[0] / 360f, Modifier.fillMaxWidth()) { emit(listOf(it * 360f, hsv[1], hsv[2]), al) }
        T("Saturation", size = 11.sp, color = Pal.muted)
        SkinSlider(k, hsv[1], Modifier.fillMaxWidth()) { emit(listOf(hsv[0], it, hsv[2]), al) }
        T("Brightness", size = 11.sp, color = Pal.muted)
        SkinSlider(k, hsv[2], Modifier.fillMaxWidth()) { emit(listOf(hsv[0], hsv[1], it), al) }
        if (alpha) {
            T("Opacity", size = 11.sp, color = Pal.muted)
            SkinSlider(k, al, Modifier.fillMaxWidth()) { emit(hsv, it) }
        }
        TextInput(k, hex, Modifier.fillMaxWidth().padding(top = 4.dp)) { t ->
            hex = t
            parseHex(t)?.let { c ->
                val a = FloatArray(3); android.graphics.Color.colorToHSV(c.toArgb(), a)
                hsv = a.toList(); al = c.alpha
                onChange(if (alpha) c else c.copy(alpha = 1f))
            }
        }
    }
}

@Composable
private fun ColourRow(k: SkinKind, key: String, label: String, color: Color?, onReset: (() -> Unit)?, open: Boolean, onToggle: () -> Unit) {
    Pressable(Modifier.fillMaxWidth(), onClick = onToggle) {
        Row(Modifier.fillMaxWidth().height(38.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(26.dp, 20.dp).background(color ?: Color.Transparent).border(1.dp, Pal.outline))
            T(label, Modifier.weight(1f), color = if (color == null) Pal.muted else Pal.text, maxLines = 1)
            T(if (color == null) "auto" else hexOf(color, color.alpha < 1f), size = 11.sp, color = Pal.muted)
            if (onReset != null && color != null) Pressable(onClick = onReset) { Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { T("↺", size = 14.sp) } }
            T(if (open) "▾" else "▸", size = 12.sp, color = Pal.muted)
        }
    }
}

@Composable
fun ThemeEditorTab(s: LauncherState) {
    val k = s.skin
    if (!Draft.active) {
        Group(k, "Theme editor") {
            T("Edit the current theme live: colours, effects, shape, fonts and shell colours. Built-in themes are copied, never changed.", size = 13.sp, color = Pal.muted)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SkinButton(k, if (Themes.builtIn(Theme.themeId)) "Edit a copy" else "Edit") { Draft.begin(s, fresh = false) }
                if (!Themes.builtIn(Theme.themeId)) SkinButton(k, "Duplicate") { Draft.begin(s, fresh = true) }
            }
        }
        return
    }
    val l = Draft.light!!; val d = Draft.dark!!
    val p = Draft.mode

    Group(k, "Preview") { ThemePreview(Theme.current, Modifier.fillMaxWidth()) }

    Group(k, "Theme") {
        var name by remember { mutableStateOf(l.name) }
        TextInput(k, name, Modifier.fillMaxWidth()) { name = it; Draft.edit(shared = true) { q -> q.copy(name = it.ifBlank { "Untitled" }) } }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.weight(1f)) { Choice(k, "Editing light", !Theme.dark, radio = true) { Theme.apply(Draft.id, false, Colours.DEFAULT) } }
            Box(Modifier.weight(1f)) { Choice(k, "Editing dark", Theme.dark, radio = true) { Theme.apply(Draft.id, true, Colours.DEFAULT) } }
        }
        listOf(SkinKind.CLASSIC to "Bevel", SkinKind.LUNA to "Gel", SkinKind.AERO to "Glass").forEach { (st, n) ->
            Choice(k, "Style: $n", l.style == st, radio = true) { Draft.edit(shared = true) { q -> q.copy(style = st) } }
        }
    }

    Group(k, "Colors") {
        T("Tap a colour to change it. Optional colours show \"auto\" until you set them.", size = 12.sp, color = Pal.muted)
        ThemeFile.TOKENS.forEach { t ->
            val set = ThemeFile.isSet(p, t)
            val c = ThemeFile.tokenValue(p, t)
            val key = t + Theme.dark
            val open = Draft.openToken == key
            ColourRow(k, key, t, if (set) c else null, if (ThemeFile.optional(t)) ({ Draft.edit { q -> ThemeFile.clear(q, t) } }) else null, open) {
                Draft.openToken = if (open) null else key
            }
            // Unset optional tokens still open at their fallback value, so the picker has a start point.
            if (open) ColourPicker(k, key, c, alpha = false) { nc -> Draft.edit { q -> ThemeFile.setToken(q, t, nc) } }
        }
    }

    Group(k, "Effects") {
        Effects.NAMES.forEach { n ->
            val big = n == "radius" || n == "titleRadius"
            val def = effectDefault(l.style, n)
            ValueSlider(k, n, l.effects[n] ?: def, 0f, if (big) 32f else 1f, if (big) "dp" else "", def) { v ->
                Draft.edit(shared = true) { q -> q.copy(effects = q.effects + (n to (if (big) Math.round(v).toFloat() else Math.round(v * 100f) / 100f))) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
            SkinButton(k, "Style defaults") { Draft.edit(shared = true) { q -> q.copy(effects = emptyMap()) } }
        }
    }

    Group(k, "Shape and size") {
        Rd.NUMS.forEach { n ->
            ValueSlider(k, n.label, l.rd[n.key] ?: n.def, n.min, n.max, n.unit, n.def) { v ->
                val r = Math.round(v * 100f) / 100f
                Draft.edit(shared = true) { q -> q.copy(rd = if (r == n.def) q.rd - n.key else q.rd + (n.key to r)) }
            }
        }
    }

    Group(k, "Font") {
        Rd.FONTS.forEach { (id, _) ->
            Row(Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Choice(k, id.replaceFirstChar { it.uppercase() }, l.font == id, radio = true) { Draft.edit(shared = true) { q -> q.copy(font = id) } }
                }
                T("Aa Bb 123", family = Rd.family(id), size = 14.sp)
            }
        }
    }

    Group(k, "Shell colors") {
        T("Override the taskbar, menus, Start banner and desktop. Opacity applies to the tint.", size = 12.sp, color = Pal.muted)
        Rd.COLOURS.forEach { (key, label) ->
            val c = p.rdColors[key]
            val tk = "rd$key${Theme.dark}"
            val open = Draft.openToken == tk
            ColourRow(k, tk, label, c, { Draft.edit { q -> q.copy(rdColors = q.rdColors - key) } }, open) { Draft.openToken = if (open) null else tk }
            if (open) ColourPicker(k, tk, c ?: Color(0xFF3A6EA5), alpha = true) { nc -> Draft.edit { q -> q.copy(rdColors = q.rdColors + (key to nc)) } }
        }
    }

    Group(k, "Save") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SkinButton(k, "Save") { s.saveEditedTheme(Draft.id, ThemeFile.toJson(Draft.light!!, Draft.dark!!)); Draft.active = false; Draft.openToken = null }
            SkinButton(k, "Discard") { Draft.end(s) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SkinButton(k, "Share…") { s.shareText(ThemeFile.toJson(Draft.light!!, Draft.dark!!)) }
            SkinButton(k, "Copy") { s.copyText(ThemeFile.toJson(Draft.light!!, Draft.dark!!)) }
            if (s.isSavedTheme(Draft.id)) SkinButton(k, "Delete") { val id = Draft.id; Draft.active = false; s.deleteEditedTheme(id) }
        }
    }
}
