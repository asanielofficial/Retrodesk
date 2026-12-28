package dev.retrodesk.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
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

    /** Earlier and undone states, and which part of the editor is showing. */
    val history = mutableStateListOf<Pair<Palette, Palette>>()
    val future = mutableStateListOf<Pair<Palette, Palette>>()
    var section by mutableStateOf(0)
    /** Bumped by undo and redo so the colour picker starts again from the restored colour. */
    var revision by mutableStateOf(0)
    private var lastSnapshot = 0L

    fun step(back: Boolean) {
        val from = if (back) history else future
        val dest = if (back) future else history
        if (from.isEmpty()) return
        dest.add(light!! to dark!!)
        val (l, d) = from.removeAt(from.size - 1)
        light = l; dark = d
        revision++; lastSnapshot = 0L
        push()
    }

    fun begin(s: LauncherState, fresh: Boolean) {
        history.clear(); future.clear(); lastSnapshot = 0L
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
        // A drag makes many edits; they count as one step.
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastSnapshot > 700) {
            history.add(light!! to dark!!)
            if (history.size > 40) history.removeAt(0)
            future.clear()
        }
        lastSnapshot = now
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

private fun effectDefault(style: SkinKind, name: String) = Effects.defaults(style).get(name)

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
internal fun ValueSlider(k: SkinKind, label: String, value: Float, min: Float, max: Float, unit: String, def: Float, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            T(label, Modifier.weight(1f), size = 13.sp, maxLines = 1)
            T(fmt(value, unit), size = 12.sp, color = if (value == def) Pal.muted else Pal.text)
            Pressable(onClick = { onChange(def) }) { Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { T("↺", size = 14.sp, color = if (value == def) Pal.disabled else Pal.text) } }
        }
        SkinSlider(k, ((value - min) / (max - min)).coerceIn(0f, 1f), Modifier.fillMaxWidth()) { onChange(min + it * (max - min)) }
    }
}

/** A square for saturation and brightness, a hue bar, optionally an opacity bar, and a hex field. */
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
    val pure = Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)))
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Touchable(key, Modifier.fillMaxWidth().height(150.dp), { x, y -> emit(listOf(hsv[0], x, 1f - y), al) }) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, pure)))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            ring(hsv[1] * size.width, (1f - hsv[2]) * size.height)
        }
        Touchable(key, Modifier.fillMaxWidth().height(30.dp), { x, _ -> emit(listOf(x * 359.9f, hsv[1], hsv[2]), al) }) {
            drawRect(Brush.horizontalGradient(List(7) { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }))
            ring(hsv[0] / 360f * size.width, size.height / 2)
        }
        if (alpha) {
            T("Opacity", size = 11.sp, color = Pal.muted)
            SkinSlider(k, al, Modifier.fillMaxWidth()) { emit(hsv, it) }
        }
        TextInput(k, hex, Modifier.fillMaxWidth()) { typed ->
            hex = typed
            parseHex(typed)?.let { c ->
                val a = FloatArray(3); android.graphics.Color.colorToHSV(c.toArgb(), a)
                hsv = a.toList(); al = c.alpha
                onChange(if (alpha) c else c.copy(alpha = 1f))
            }
        }
    }
}

/** A canvas that reports where a finger is, from 0 to 1 each way, and keeps the window from scrolling meanwhile. */
@Composable
private fun Touchable(key: String, modifier: Modifier, onPoint: (Float, Float) -> Unit, draw: DrawScope.() -> Unit) {
    val report by rememberUpdatedState(onPoint)
    Canvas(
        modifier.pointerInput(key) {
            awaitEachGesture {
                fun send(p: Offset) = report((p.x / size.width).coerceIn(0f, 1f), (p.y / size.height).coerceIn(0f, 1f))
                val down = awaitFirstDown()
                down.consume()
                send(down.position)
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    send(change.position)
                    change.consume()
                }
            }
        },
        onDraw = draw,
    )
}

private fun DrawScope.ring(x: Float, y: Float) {
    drawCircle(Color.Black, 10.dp.toPx(), Offset(x, y), style = Stroke(4.dp.toPx()))
    drawCircle(Color.White, 10.dp.toPx(), Offset(x, y), style = Stroke(2.dp.toPx()))
}

/** One colour in the grid: its swatch and name. */
private class Swatch(val id: String, val label: String, val colour: Color?)

@Composable
private fun SwatchGrid(items: List<Swatch>) {
    items.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { item ->
                val on = Draft.openToken == item.id
                Column(
                    Modifier.weight(1f).clickable { Draft.openToken = if (on) null else item.id }.padding(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(34.dp).background(item.colour ?: Color.Transparent)
                            .border(if (on) 3.dp else 1.dp, if (on) Pal.selection else Pal.outline),
                        contentAlignment = Alignment.Center,
                    ) { if (item.colour == null) T("auto", size = 11.sp, color = Pal.muted) }
                    T(item.label, size = 10.sp, maxLines = 1)
                }
            }
            repeat(4 - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}

private fun open(token: String) { Draft.openToken = token; Draft.section = 0 }

/** A little desktop window in the theme: tap any part to edit its colour. */
@Composable
private fun TapPreview(p: Palette) {
    Column(Modifier.fillMaxWidth().border(2.dp, p.shadow).background(p.face)) {
        Row(Modifier.fillMaxWidth().height(34.dp).background(Brush.horizontalGradient(listOf(p.title1, p.title2))), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clickable { open("titleText") }.padding(horizontal = 8.dp, vertical = 7.dp)) { T("Title bar", color = p.titleText, bold = true, size = 13.sp) }
            Box(Modifier.weight(1f).height(34.dp).clickable { open("title1") })
            Box(Modifier.weight(1f).height(34.dp).clickable { open("title2") })
            Box(
                Modifier.padding(end = 6.dp).size(24.dp).background(p.closeButton ?: p.face).border(1.dp, p.dark).clickable { open("closeButton") },
                contentAlignment = Alignment.Center,
            ) { T("✕", color = p.titleGlyph ?: p.text, size = 11.sp) }
        }
        Column(Modifier.fillMaxWidth().clickable { open("face") }.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.fillMaxWidth().background(p.window).border(1.dp, p.border).clickable { open("window") }.padding(6.dp)) {
                Box(Modifier.clickable { open("text") }.padding(4.dp)) { T("Plain text", color = p.text, size = 13.sp) }
                Row(Modifier.fillMaxWidth().background(p.selection).clickable { open("selection") }) {
                    Box(Modifier.clickable { open("selectionText") }.padding(horizontal = 4.dp, vertical = 5.dp)) { T("Selected item", color = p.selectionText, size = 13.sp) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(
                    Modifier.size(96.dp, 34.dp).background(Brush.verticalGradient(listOf(p.buttonTop, p.buttonBottom))).border(1.dp, p.dark).clickable { open("buttonTop") },
                    contentAlignment = Alignment.Center,
                ) { T("Button", color = p.text, size = 13.sp) }
            }
        }
    }
}

private val ACCENTS = listOf(0xFF000080, 0xFF0A55D8, 0xFF00796B, 0xFF2E7D32, 0xFF8D6E00, 0xFFC2410C, 0xFFB71C1C, 0xFFAD1457, 0xFF6A1B9A, 0xFF37474F).map { Color(it) }

private fun shade(c: Color, to: Color, f: Float) = Color(c.red + (to.red - c.red) * f, c.green + (to.green - c.green) * f, c.blue + (to.blue - c.blue) * f, 1f)

/** Title bar and selection from one colour. */
private fun accent(c: Color) = Draft.edit { q ->
    val on = if (c.red * 0.3f + c.green * 0.59f + c.blue * 0.11f > 0.55f) Color.Black else Color.White
    q.copy(title1 = c, title2 = shade(c, Color.White, 0.4f), titleText = on, selection = c, selectionText = on)
}

@Composable
fun ThemeEditorTab(s: LauncherState) {
    val k = s.skin
    if (!Draft.active) {
        Group(k, "Theme editor") {
            ThemePreview(Theme.current, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SkinButton(k, if (Themes.builtIn(Theme.themeId)) "Edit a copy" else "Edit") { Draft.begin(s, fresh = false) }
                if (!Themes.builtIn(Theme.themeId)) SkinButton(k, "Duplicate") { Draft.begin(s, fresh = true) }
            }
        }
        return
    }
    val l = Draft.light!!
    val p = Draft.mode

    TapPreview(p)
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SkinButton(k, "Undo", enabled = Draft.history.isNotEmpty()) { Draft.step(back = true) }
        SkinButton(k, "Redo", enabled = Draft.future.isNotEmpty()) { Draft.step(back = false) }
        SkinButton(k, if (Theme.dark) "Dark" else "Light") { Theme.apply(Draft.id, !Theme.dark, Colours.DEFAULT); Draft.openToken = null }
    }
    Tabs(k, listOf("Colors", "Style", "Effects", "Shape", "Font", "Shell", "Save"), Draft.section) { Draft.section = it; Draft.openToken = null }

    when (Draft.section) {
        0 -> Group(k, "Colors") {
            T("Accent", size = 12.sp, color = Pal.muted)
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                ACCENTS.forEach { c -> Box(Modifier.weight(1f).height(28.dp).background(c).border(1.dp, Pal.outline).clickable { accent(c); Draft.revision++ }) }
            }
            val token = Draft.openToken?.takeIf { it in ThemeFile.TOKENS }
            // The picker sits above the grid, so it is in view as soon as a part is tapped.
            if (token != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    T(token, Modifier.weight(1f), bold = true)
                    if (ThemeFile.optional(token) && ThemeFile.isSet(p, token)) SkinButton(k, "Auto") { Draft.edit { q -> ThemeFile.clear(q, token) }; Draft.revision++ }
                }
                ColourPicker(k, "$token ${Theme.dark} ${Draft.revision}", ThemeFile.tokenValue(p, token), alpha = false) { nc -> Draft.edit { q -> ThemeFile.setToken(q, token, nc) } }
            }
            SwatchGrid(ThemeFile.TOKENS.map { Swatch(it, it, if (ThemeFile.isSet(p, it)) ThemeFile.tokenValue(p, it) else null) })
        }
        1 -> Group(k, "Style") {
            var name by remember(Draft.revision) { mutableStateOf(l.name) }
            T("Name", size = 12.sp, color = Pal.muted)
            TextInput(k, name, Modifier.fillMaxWidth()) { name = it; Draft.edit(shared = true) { q -> q.copy(name = it.ifBlank { "Untitled" }) } }
            listOf(SkinKind.CLASSIC to "Bevel", SkinKind.LUNA to "Gel", SkinKind.AERO to "Glass").forEach { (st, n) ->
                Choice(k, n, l.style == st, radio = true) { Draft.edit(shared = true) { q -> q.copy(style = st) } }
            }
        }
        2 -> Group(k, "Effects") {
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
        3 -> Group(k, "Shape and size") {
            Rd.NUMS.forEach { n ->
                ValueSlider(k, n.label, l.rd[n.key] ?: n.def, n.min, n.max, n.unit, n.def) { v ->
                    val r = Math.round(v * 100f) / 100f
                    Draft.edit(shared = true) { q -> q.copy(rd = if (r == n.def) q.rd - n.key else q.rd + (n.key to r)) }
                }
            }
        }
        4 -> Group(k, "Font") {
            Rd.FONTS.forEach { (id, _) ->
                Row(Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Choice(k, id.replaceFirstChar { it.uppercase() }, l.font == id, radio = true) { Draft.edit(shared = true) { q -> q.copy(font = id) } }
                    }
                    T("Aa Bb 123", family = Rd.family(id), size = 14.sp)
                }
            }
        }
        5 -> Group(k, "Shell colors") {
            T("Taskbar, menus, Start banner and desktop.", size = 12.sp, color = Pal.muted)
            val picked = Rd.COLOURS.firstOrNull { "rd:${it.first}" == Draft.openToken }
            if (picked != null) {
                val key = picked.first
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    T(picked.second, Modifier.weight(1f), bold = true)
                    if (p.rdColors[key] != null) SkinButton(k, "Auto") { Draft.edit { q -> q.copy(rdColors = q.rdColors - key) }; Draft.revision++ }
                }
                ColourPicker(k, "rd $key ${Theme.dark} ${Draft.revision}", p.rdColors[key] ?: Color(0xFF3A6EA5), alpha = true) { nc -> Draft.edit { q -> q.copy(rdColors = q.rdColors + (key to nc)) } }
            }
            SwatchGrid(Rd.COLOURS.map { (key, label) -> Swatch("rd:$key", label, p.rdColors[key]) })
        }
        else -> Group(k, "Save") {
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
}
