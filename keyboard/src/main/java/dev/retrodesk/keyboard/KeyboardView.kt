package dev.retrodesk.keyboard

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import kotlin.math.abs

private const val CHAR = 0
private const val SHIFT = 1
private const val BACK = 2
private const val ENTER = 3
private const val SPACE = 4
private const val PAGE = 5
private const val MOD = 6
private const val PC = 7
private const val SPACER = 8
private const val EMOJI = 9
private const val CLIP = 10
private const val FN = 11
private const val CAT = 12
private const val CLEAR = 13

private class Key(val id: String, val label: String, val w: Float = 1f, val kind: Int = CHAR, val alts: String = "")
private class Placed(val key: Key, val vis: RectF, val hit: RectF)
private class Cell(val r: RectF, val text: String, val act: (() -> Unit)?, val icon: String? = null)

private val KEYCODES = mapOf(
    "esc" to KeyEvent.KEYCODE_ESCAPE, "tab" to KeyEvent.KEYCODE_TAB, "del" to KeyEvent.KEYCODE_FORWARD_DEL,
    "up" to KeyEvent.KEYCODE_DPAD_UP, "down" to KeyEvent.KEYCODE_DPAD_DOWN, "left" to KeyEvent.KEYCODE_DPAD_LEFT, "right" to KeyEvent.KEYCODE_DPAD_RIGHT,
    "home" to KeyEvent.KEYCODE_MOVE_HOME, "end" to KeyEvent.KEYCODE_MOVE_END,
) + (1..12).associate { "f$it" to KeyEvent.KEYCODE_F1 + it - 1 }

private val ALTS = mapOf(
    'q' to "1", 'w' to "2", 'e' to "3èéêëēę", 'r' to "4", 't' to "5", 'y' to "6ý", 'u' to "7ùúûüū", 'i' to "8ìíîïī", 'o' to "9òóôöõøō", 'p' to "0",
    'a' to "àáâäãåāæ", 's' to "ßśš", 'd' to "ð", 'z' to "žźż", 'c' to "çćč", 'n' to "ñń", 'l' to "ł", 'g' to "ğ",
    '.' to ",?!:;…", ',' to "'\"", '-' to "_–—", '$' to "€£¥¢", '!' to "¡", '?' to "¿", '\'' to "\"`‘’", '=' to "≠≈", '+' to "±", '<' to "≤«", '>' to "≥»",
)

@SuppressLint("ViewConstructor")
class KeyboardView(private val ime: RetroIme) : View(ime) {
    private val d = resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.SANS_SERIF; textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val rf = RectF()

    private var placed: List<List<Placed>> = emptyList()
    private var stripH = 0f
    private var bodyTop = 0f
    private var bodyBottom = 0f
    private var scrollY = 0f
    private var cat = 0
    private var alts: List<String> = emptyList()
    private var altSel = 0

    /** A finger on the keyboard. */
    private class Touch(var key: Placed?, var cell: Int, val inBody: Boolean, var x: Float, var y: Float) {
        val x0 = x; val y0 = y
        var long = false
        var moved = false
        var run: Runnable? = null
    }
    private val touches = HashMap<Int, Touch>()
    private var lastShiftTap = 0L
    private val lastModTap = LongArray(3)

    private val skin get() = ime.skin
    private val unit get() = 46f * d * skin.scale
    private val baseRows get() = (if (skin.numbers) 5 else 4) + (if (skin.pc) 1 else 0)

    fun relayout() {
        scrollY = 0f; cat = 0; alts = emptyList()
        requestLayout(); layoutKeys(); invalidate()
    }

    /** Space under the keys taken by the gesture or navigation bar. */
    private var nav = 0

    @Suppress("DEPRECATION")
    override fun onApplyWindowInsets(i: android.view.WindowInsets): android.view.WindowInsets {
        val b = if (android.os.Build.VERSION.SDK_INT >= 30) i.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom else i.systemWindowInsetBottom
        if (b != nav) { nav = b; requestLayout() }
        return i
    }

    override fun onMeasure(w: Int, h: Int) {
        val want = (stripH0() + unit * baseRows).toInt() + nav
        setMeasuredDimension(MeasureSpec.getSize(w), resolveSize(want, h))
    }

    private fun stripH0() = 40f * d * skin.scale

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { layoutKeys() }

    // ---- Pages ------------------------------------------------------------------------------

    private fun k(c: String, w: Float = 1f) = Key(c, c, w, CHAR, ALTS[c[0]] ?: "")
    private fun row(s: String) = s.map { k(it.toString()) }

    private fun bottomRow(): List<Key> {
        val sep = when (ime.kind) { Kind.EMAIL -> "@"; Kind.URI -> "/"; else -> "," }
        return listOf(
            Key("sym", if (ime.page == Page.LETTERS) "?123" else "ABC", 1.4f, PAGE),
            Key("emoji", "", 1f, EMOJI), Key("clip", "", 1f, CLIP),
            k(sep), Key("space", "", 4f, SPACE), k("."), Key("enter", "", 1.4f, ENTER),
        )
    }

    private fun pcRow(): List<Key> = if (ime.fnRow) (1..12).map { Key("f$it", "F$it", 1f, PC) } + Key("fn", "ABC", 1.3f, FN)
    else listOf(
        Key("esc", "Esc", 1.2f, PC), Key("tab", "Tab", 1.2f, PC),
        Key("m0", "Ctrl", 1.3f, MOD), Key("m1", "Alt", 1.1f, MOD), Key("m2", "Win", 1.2f, MOD),
        Key("left", "", 1f, PC), Key("up", "", 1f, PC), Key("down", "", 1f, PC), Key("right", "", 1f, PC),
        Key("del", "Del", 1.1f, PC), Key("fn", "Fn", 1f, FN),
    )

    private fun rowsFor(): List<List<Key>> {
        val out = ArrayList<List<Key>>()
        val pcOn = skin.pc && ime.page != Page.EMOJI && ime.page != Page.CLIP
        if (pcOn) out.add(pcRow())
        when (ime.page) {
            Page.NUM -> {
                val phone = ime.kind == Kind.PHONE
                out.add(row("123") + Key("back", "", 1f, BACK))
                out.add(row("456") + Key("space", "", 1f, SPACE))
                out.add(row("789") + Key("enter", "", 1f, ENTER))
                out.add(if (phone) row("*0#+") else row(",0.-"))
            }
            Page.LETTERS -> {
                if (skin.numbers) out.add(row("1234567890"))
                out.add(row("qwertyuiop"))
                out.add(listOf(Key("", "", 0.5f, SPACER)) + row("asdfghjkl") + Key("", "", 0.5f, SPACER))
                out.add(listOf(Key("shift", "", 1.5f, SHIFT)) + row("zxcvbnm") + Key("back", "", 1.5f, BACK))
                out.add(bottomRow())
            }
            Page.SYM1 -> {
                out.add(row("1234567890"))
                out.add(row("@#\$_&-+()/"))
                out.add(listOf(Key("sym2", "=\\<", 1.5f, PAGE)) + row("*\"':;!?") + Key("back", "", 1.5f, BACK))
                out.add(bottomRow())
            }
            Page.SYM2 -> {
                out.add(row("1234567890"))
                out.add(row("~`|{}[]^<>"))
                out.add(listOf(Key("sym1", "?123", 1.5f, PAGE)) + row("%=\\£€¥•") + Key("back", "", 1.5f, BACK))
                out.add(bottomRow())
            }
            Page.EMOJI -> {
                val cats = Emoji.cats()
                out.add(listOf(Key("abc", "ABC", 1.5f, PAGE), Key("cat:0", "🕒", 1f, CAT)) +
                    cats.indices.map { Key("cat:${it + 1}", cats[it].icon, 1f, CAT) } + Key("back", "", 1.5f, BACK))
            }
            Page.CLIP -> out.add(listOf(Key("abc", "ABC", 1.5f, PAGE), Key("clear", "", 1f, CLEAR), Key("", "", 3f, SPACER), Key("back", "", 1.5f, BACK)))
        }
        return out
    }

    private fun layoutKeys() {
        val w = width.toFloat(); val h = (height - nav).toFloat()
        if (w <= 0f || h <= 0f) return
        stripH = stripH0()
        val rows = rowsFor()
        val body = ime.page == Page.EMOJI || ime.page == Page.CLIP
        val rowH = if (body) unit else (h - stripH) / rows.size
        val list = ArrayList<List<Placed>>()
        val g = 3f * d
        var y = if (body) h - unit else stripH
        if (body) { bodyTop = stripH; bodyBottom = h - unit }
        for (r in rows) {
            val total = r.sumOf { it.w.toDouble() }.toFloat()
            var x = 0f
            val rowList = ArrayList<Placed>()
            val ry = y
            for (key in r) {
                val kw = w * key.w / total
                val hit = RectF(x, ry, x + kw, ry + rowH)
                val vis = RectF(hit.left + g / 2, hit.top + g / 2, hit.right - g / 2, hit.bottom - g / 2)
                rowList.add(Placed(key, vis, hit))
                x += kw
            }
            list.add(rowList)
            y += rowH
        }
        placed = list
    }

    // ---- Drawing ----------------------------------------------------------------------------

    private fun style() = skin.style

    override fun onDraw(c: Canvas) {
        val s = skin
        c.drawColor(s.c("face"))
        drawStrip(c)
        if (ime.page == Page.EMOJI) drawEmoji(c) else if (ime.page == Page.CLIP) drawClips(c)
        val pressedKeys = touches.values.mapNotNull { if (!it.long || alts.isEmpty()) it.key else null }
        for (row in placed) for (p in row) {
            val key = p.key
            if (key.kind == SPACER) continue
            val pressed = pressedKeys.any { it === p }
            val on = when (key.kind) {
                SHIFT -> ime.shift > 0
                MOD -> ime.mods[key.id.substring(1).toInt()] > 0
                FN -> false
                CAT -> key.id == "cat:$cat"
                else -> false
            }
            drawKey(c, p.vis, pressed, on, accent = key.kind == ENTER)
            drawKeyFace(c, p, on)
        }
    }

    private fun drawKey(c: Canvas, r: RectF, pressed: Boolean, on: Boolean, accent: Boolean = false) {
        val s = skin
        val w = maxOf(1f, d)
        val sel = on
        if (style() == "classic") {
            paint.style = Paint.Style.FILL; paint.shader = null
            paint.color = if (sel) s.c("selection") else s.c("face"); c.drawRect(r, paint)
            val down = pressed || on
            val tl1 = if (down) s.c("shadow") else s.c("light"); val br1 = if (down) s.c("light") else s.c("dark")
            val tl2 = if (down) s.c("dark") else s.c("edge"); val br2 = if (down) s.c("edge") else s.c("shadow")
            edges(c, r, w, tl1, br1)
            rf.set(r.left + w, r.top + w, r.right - w, r.bottom - w)
            edges(c, rf, w, tl2, br2)
        } else {
            val rad = 4f * d
            val top = if (sel) s.c("selection") else if (pressed) s.c("pressedTop") else s.c("buttonTop")
            val bot = if (sel) s.c("selection") else if (pressed) s.c("pressedBottom") else s.c("buttonBottom")
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(r.left, r.top, r.left, r.bottom, top, bot, Shader.TileMode.CLAMP)
            c.drawRoundRect(r, rad, rad, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE; paint.strokeWidth = w
            paint.color = if (style() == "luna") s.c("lunaButtonLine") else s.c("aeroButtonLine")
            rf.set(r.left + w / 2, r.top + w / 2, r.right - w / 2, r.bottom - w / 2)
            c.drawRoundRect(rf, rad, rad, paint)
            if (style() == "aero" && !pressed) {
                paint.color = (s.c("light") and 0x00FFFFFF) or 0x99000000.toInt()
                rf.set(r.left + w * 1.5f, r.top + w * 1.5f, r.right - w * 1.5f, r.bottom - w * 1.5f)
                c.drawRoundRect(rf, rad - w, rad - w, paint)
            }
            paint.style = Paint.Style.FILL
        }
    }

    private fun edges(c: Canvas, r: RectF, w: Float, tl: Int, br: Int) {
        paint.style = Paint.Style.FILL; paint.shader = null
        paint.color = tl
        c.drawRect(r.left, r.top, r.right, r.top + w, paint)
        c.drawRect(r.left, r.top, r.left + w, r.bottom, paint)
        paint.color = br
        c.drawRect(r.left, r.bottom - w, r.right, r.bottom, paint)
        c.drawRect(r.right - w, r.top, r.right, r.bottom, paint)
    }

    private fun drawKeyFace(c: Canvas, p: Placed, on: Boolean) {
        val s = skin
        val key = p.key
        val col = if (on) s.c("selectionText") else s.c("text")
        val r = p.vis
        val cx = r.centerX(); val cy = r.centerY()
        val ic = minOf(r.height(), r.width()) * 0.42f
        when (key.kind) {
            SHIFT -> icon(c, "shift", cx, cy, ic, col, false, ime.shift > 0)
            BACK -> icon(c, "back", cx, cy, ic, col, false, false)
            ENTER -> icon(c, when (ime.enterAction) {
                EditorInfo.IME_ACTION_SEARCH -> "search"
                EditorInfo.IME_ACTION_DONE -> "check"
                EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_SEND -> "go"
                else -> "enter"
            }, cx, cy, ic, s.c("text"), false, false)
            EMOJI -> icon(c, "smile", cx, cy, ic, col, false, false)
            CLIP -> icon(c, "clip", cx, cy, ic, col, false, false)
            CLEAR -> icon(c, "trash", cx, cy, ic, col, false, false)
            SPACE -> if (ime.page != Page.NUM) {
                paint.style = Paint.Style.FILL; paint.color = s.c("muted")
                c.drawRect(cx - r.width() * 0.18f, cy - d, cx + r.width() * 0.18f, cy + d, paint)
            }
            PC -> when (key.id) {
                "left", "right", "up", "down" -> icon(c, key.id, cx, cy, ic * 0.8f, col, true, false)
                else -> label(c, key.label, cx, cy, r, col, 0.3f)
            }
            CAT -> label(c, key.label, cx, cy, r, if (on) s.c("selectionText") else s.c("text"), 0.42f)
            MOD -> {
                label(c, key.label, cx, cy, r, col, 0.3f)
                if (ime.mods[key.id.substring(1).toInt()] == 2) {
                    paint.style = Paint.Style.FILL; paint.color = col
                    c.drawRect(cx - 5 * d, r.bottom - 5 * d, cx + 5 * d, r.bottom - 3.5f * d, paint)
                }
            }
            PAGE, FN -> label(c, key.label, cx, cy, r, col, 0.3f)
            CHAR -> label(c, if (ime.shift > 0 && key.label[0].isLetter()) key.label.uppercase() else key.label, cx, cy, r, col, if (key.label[0].isLetter()) 0.44f else 0.4f)
        }
    }

    private fun label(c: Canvas, t: String, cx: Float, cy: Float, r: RectF, col: Int, size: Float) {
        text.textSize = r.height() * size
        text.color = col
        c.drawText(t, cx, cy - (text.ascent() + text.descent()) / 2f, text)
    }

    private fun icon(c: Canvas, kind: String, cx: Float, cy: Float, s: Float, col: Int, filled: Boolean, solid: Boolean) {
        paint.color = col; paint.shader = null
        val sw = maxOf(1.5f, 1.6f * d)
        paint.strokeWidth = sw; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        paint.style = if (filled || solid) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        path.reset()
        val h = s
        when (kind) {
            "shift" -> {
                path.moveTo(cx, cy - h); path.lineTo(cx + h, cy); path.lineTo(cx + h / 2, cy); path.lineTo(cx + h / 2, cy + h)
                path.lineTo(cx - h / 2, cy + h); path.lineTo(cx - h / 2, cy); path.lineTo(cx - h, cy); path.close(); c.drawPath(path, paint)
            }
            "back" -> {
                paint.style = Paint.Style.STROKE
                path.moveTo(cx - h * 1.1f, cy); path.lineTo(cx - h * 0.4f, cy - h * 0.8f); path.lineTo(cx + h * 1.1f, cy - h * 0.8f)
                path.lineTo(cx + h * 1.1f, cy + h * 0.8f); path.lineTo(cx - h * 0.4f, cy + h * 0.8f); path.close(); c.drawPath(path, paint)
                c.drawLine(cx - h * 0.1f, cy - h * 0.35f, cx + h * 0.6f, cy + h * 0.35f, paint)
                c.drawLine(cx + h * 0.6f, cy - h * 0.35f, cx - h * 0.1f, cy + h * 0.35f, paint)
            }
            "enter" -> {
                paint.style = Paint.Style.STROKE
                path.moveTo(cx + h, cy - h * 0.7f); path.lineTo(cx + h, cy + h * 0.1f); path.lineTo(cx - h, cy + h * 0.1f)
                path.moveTo(cx - h * 0.4f, cy - h * 0.5f); path.lineTo(cx - h, cy + h * 0.1f); path.lineTo(cx - h * 0.4f, cy + h * 0.7f); c.drawPath(path, paint)
            }
            "go" -> {
                paint.style = Paint.Style.STROKE
                path.moveTo(cx - h, cy); path.lineTo(cx + h, cy); path.moveTo(cx + h * 0.3f, cy - h * 0.7f); path.lineTo(cx + h, cy); path.lineTo(cx + h * 0.3f, cy + h * 0.7f); c.drawPath(path, paint)
            }
            "check" -> {
                paint.style = Paint.Style.STROKE
                path.moveTo(cx - h, cy); path.lineTo(cx - h * 0.3f, cy + h * 0.7f); path.lineTo(cx + h, cy - h * 0.7f); c.drawPath(path, paint)
            }
            "search" -> {
                paint.style = Paint.Style.STROKE
                c.drawCircle(cx - h * 0.2f, cy - h * 0.2f, h * 0.65f, paint)
                c.drawLine(cx + h * 0.25f, cy + h * 0.25f, cx + h, cy + h, paint)
            }
            "smile" -> {
                paint.style = Paint.Style.STROKE
                c.drawCircle(cx, cy, h, paint)
                paint.style = Paint.Style.FILL
                c.drawCircle(cx - h * 0.35f, cy - h * 0.25f, sw * 0.7f, paint); c.drawCircle(cx + h * 0.35f, cy - h * 0.25f, sw * 0.7f, paint)
                paint.style = Paint.Style.STROKE
                rf.set(cx - h * 0.55f, cy - h * 0.35f, cx + h * 0.55f, cy + h * 0.55f); c.drawArc(rf, 20f, 140f, false, paint)
            }
            "clip" -> {
                paint.style = Paint.Style.STROKE
                rf.set(cx - h * 0.75f, cy - h * 0.85f, cx + h * 0.75f, cy + h); c.drawRoundRect(rf, 2 * d, 2 * d, paint)
                paint.style = Paint.Style.FILL
                rf.set(cx - h * 0.35f, cy - h * 1.05f, cx + h * 0.35f, cy - h * 0.6f); c.drawRect(rf, paint)
            }
            "trash" -> {
                paint.style = Paint.Style.STROKE
                c.drawLine(cx - h * 0.9f, cy - h * 0.6f, cx + h * 0.9f, cy - h * 0.6f, paint)
                rf.set(cx - h * 0.65f, cy - h * 0.6f, cx + h * 0.65f, cy + h); c.drawRect(rf, paint)
                c.drawLine(cx - h * 0.3f, cy - h * 0.9f, cx + h * 0.3f, cy - h * 0.9f, paint)
            }
            "hide" -> {
                paint.style = Paint.Style.STROKE
                path.moveTo(cx - h, cy - h * 0.4f); path.lineTo(cx, cy + h * 0.5f); path.lineTo(cx + h, cy - h * 0.4f); c.drawPath(path, paint)
            }
            "lock" -> {
                paint.style = Paint.Style.FILL
                rf.set(cx - h * 0.8f, cy - h * 0.1f, cx + h * 0.8f, cy + h * 0.9f); c.drawRect(rf, paint)
                paint.style = Paint.Style.STROKE
                rf.set(cx - h * 0.5f, cy - h * 0.9f, cx + h * 0.5f, cy + h * 0.3f); c.drawArc(rf, 180f, 180f, false, paint)
                c.drawLine(cx - h * 0.5f, cy - h * 0.3f, cx - h * 0.5f, cy, paint); c.drawLine(cx + h * 0.5f, cy - h * 0.3f, cx + h * 0.5f, cy, paint)
            }
            "left", "right", "up", "down" -> {
                paint.style = Paint.Style.FILL
                when (kind) {
                    "right" -> { path.moveTo(cx + h, cy); path.lineTo(cx - h * 0.7f, cy - h * 0.8f); path.lineTo(cx - h * 0.7f, cy + h * 0.8f) }
                    "left" -> { path.moveTo(cx - h, cy); path.lineTo(cx + h * 0.7f, cy - h * 0.8f); path.lineTo(cx + h * 0.7f, cy + h * 0.8f) }
                    "up" -> { path.moveTo(cx, cy - h * 0.9f); path.lineTo(cx + h * 0.9f, cy + h * 0.6f); path.lineTo(cx - h * 0.9f, cy + h * 0.6f) }
                    else -> { path.moveTo(cx, cy + h * 0.9f); path.lineTo(cx + h * 0.9f, cy - h * 0.6f); path.lineTo(cx - h * 0.9f, cy - h * 0.6f) }
                }
                path.close(); c.drawPath(path, paint)
            }
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawStrip(c: Canvas) {
        val s = skin
        val w = width.toFloat()
        val g = 3f * d
        rf.set(g, g / 2, w - g, stripH - g / 2)
        paint.style = Paint.Style.FILL; paint.shader = null
        paint.color = s.c("window"); c.drawRect(rf, paint)
        if (style() == "classic") {
            val ww = maxOf(1f, d)
            edges(c, rf, ww, s.c("shadow"), s.c("light"))
            val i = RectF(rf.left + ww, rf.top + ww, rf.right - ww, rf.bottom - ww)
            edges(c, i, ww, s.c("dark"), s.c("edge"))
        } else {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = maxOf(1f, d); paint.color = s.c("border")
            c.drawRect(rf, paint); paint.style = Paint.Style.FILL
        }
        val pressedCell = touches.values.firstOrNull { it.cell >= 0 && !it.inBody }?.cell ?: -1
        var altIdx = 0
        stripCells().forEachIndexed { i, cell ->
            val hot = (i == pressedCell && cell.act != null) || (alts.isNotEmpty() && cell.icon == null && altIdx++ == altSel)
            if (hot) { paint.color = s.c("selection"); c.drawRect(cell.r, paint) }
            val fg = if (hot) s.c("selectionText") else s.c("text")
            if (cell.icon != null) icon(c, cell.icon, cell.r.centerX(), cell.r.centerY(), stripH * 0.17f, if (cell.icon == "lock") s.c("muted") else fg, false, false)
            else {
                text.textSize = stripH * 0.42f
                text.color = fg
                val avail = cell.r.width() - 8 * d
                val t = TextUtils.ellipsize(cell.text, android.text.TextPaint(text), avail, TextUtils.TruncateAt.END).toString()
                c.drawText(t, cell.r.centerX(), cell.r.centerY() - (text.ascent() + text.descent()) / 2f, text)
            }
        }
    }

    /** What the strip shows: held-key alternates, suggestions, the latest copied text, plus the hide button. */
    private fun stripCells(): List<Cell> {
        val out = ArrayList<Cell>()
        val w = width.toFloat()
        val g = 3f * d
        val top = g / 2 + 1; val bot = stripH - g / 2 - 1
        val hideW = stripH * 1.0f
        var left = g
        if (skin.secure) { out.add(Cell(RectF(left, top, left + stripH * 0.7f, bot), "", null, "lock")); left += stripH * 0.7f }
        val right = w - g - hideW
        val list: List<String>
        val act: (Int) -> Unit
        if (alts.isNotEmpty()) { list = alts; act = { } }
        else if (ime.suggestions.isNotEmpty()) { list = ime.suggestions; act = { ime.pick(it) } }
        else {
            val clip = if (ime.page == Page.LETTERS) Clips.newest(120_000) else null
            if (ime.page == Page.CLIP) { list = emptyList(); act = { } }
            else if (clip != null) { list = listOf(clip.text.replace('\n', ' ')); act = { ime.paste(clip.text) } }
            else { list = emptyList(); act = { } }
        }
        if (list.isNotEmpty()) {
            val cw = (right - left) / list.size
            list.forEachIndexed { i, t ->
                val r = RectF(left + i * cw, top, left + (i + 1) * cw, bot)
                out.add(Cell(r, t, if (alts.isNotEmpty()) null else ({ act(i) })))
            }
        }
        out.add(Cell(RectF(w - g - hideW, top, w - g, bot), "", { ime.hide() }, "hide"))
        return out
    }

    private fun drawEmoji(c: Canvas) {
        val list = if (cat == 0) Emoji.recents else Emoji.cats().getOrNull(cat - 1)?.list ?: emptyList()
        val cols = 8
        val cw = width.toFloat() / cols
        c.save(); c.clipRect(0f, bodyTop, width.toFloat(), bodyBottom)
        text.textSize = cw * 0.55f; text.color = skin.c("text")
        list.forEachIndexed { i, e ->
            val x = (i % cols) * cw + cw / 2; val y = bodyTop + (i / cols) * cw + cw / 2 - scrollY
            if (y > bodyTop - cw && y < bodyBottom + cw) c.drawText(e, x, y - (text.ascent() + text.descent()) / 2f, text)
        }
        c.restore()
    }

    private fun clipRowH() = unit

    private fun drawClips(c: Canvas) {
        val items = Clips.visible()
        val w = width.toFloat()
        c.save(); c.clipRect(0f, bodyTop, w, bodyBottom)
        val rh = clipRowH()
        items.forEachIndexed { i, it ->
            val y = bodyTop + i * rh - scrollY
            if (y > bodyBottom || y + rh < bodyTop) return@forEachIndexed
            paint.style = Paint.Style.FILL; paint.color = skin.c("shadow"); c.drawRect(8 * d, y + rh - 1, w - 8 * d, y + rh, paint)
            text.textAlign = Paint.Align.LEFT; text.textSize = rh * 0.34f; text.color = skin.c("text")
            val t = TextUtils.ellipsize(it.text.replace('\n', ' '), android.text.TextPaint(text), w - rh - 20 * d, TextUtils.TruncateAt.END).toString()
            c.drawText(t, 12 * d, y + rh / 2 - (text.ascent() + text.descent()) / 2f, text)
            text.textAlign = Paint.Align.CENTER
            paint.color = if (it.pinned) skin.c("selection") else skin.c("shadow")
            paint.style = if (it.pinned) Paint.Style.FILL else Paint.Style.STROKE; paint.strokeWidth = maxOf(1.5f, d)
            c.drawCircle(w - rh / 2, y + rh / 2, rh * 0.14f, paint)
            paint.style = Paint.Style.FILL
        }
        c.restore()
    }

    // ---- Touch ------------------------------------------------------------------------------

    private fun haptic() { if (skin.haptic) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }

    private fun keyAt(x: Float, y: Float): Placed? {
        for (row in placed) for (p in row) if (p.key.kind != SPACER && p.hit.contains(x, y)) return p
        return null
    }

    private fun cellAt(x: Float, y: Float): Int = stripCells().indexOfFirst { it.r.contains(x, y) || (it.r.left <= x && x < it.r.right && y < stripH) }

    private fun bodyScrollMax(): Float {
        val n = if (ime.page == Page.EMOJI) {
            val list = if (cat == 0) Emoji.recents.size else Emoji.cats().getOrNull(cat - 1)?.list?.size ?: 0
            ((list + 7) / 8) * (width / 8f)
        } else Clips.visible().size * clipRowH()
        return maxOf(0f, n - (bodyBottom - bodyTop))
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) move(e.getPointerId(i), e.getX(i), e.getY(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                up(e.getPointerId(i), e.getX(i), e.getY(i), false)
            }
            MotionEvent.ACTION_CANCEL -> touches.keys.toList().forEach { up(it, 0f, 0f, true) }
        }
        return true
    }

    private fun down(id: Int, x: Float, y: Float) {
        val body = (ime.page == Page.EMOJI || ime.page == Page.CLIP) && y >= bodyTop && y < bodyBottom
        val t = if (y < stripH) Touch(null, cellAt(x, y), false, x, y)
        else if (body) Touch(null, -1, true, x, y)
        else Touch(keyAt(x, y), -1, false, x, y)
        touches[id] = t
        val key = t.key?.key
        if (key != null || t.cell >= 0) haptic()
        if (key != null) {
            if (key.kind == BACK) {
                ime.backspace()
                val r = object : Runnable { override fun run() { ime.backspace(); handler.postDelayed(this, 45) } }
                t.run = r; handler.postDelayed(r, 380)
            } else if (key.kind == CHAR && key.alts.isNotEmpty() || key.kind == SPACE) {
                val r = Runnable {
                    t.long = true
                    if (key.kind == SPACE) { ime.picker() }
                    else {
                        alts = key.alts.map { it.toString() }.map { if (ime.shift > 0 && it[0].isLetter()) it.uppercase() else it }
                        altSel = 0
                    }
                    invalidate()
                }
                t.run = r; handler.postDelayed(r, 380)
            }
        }
        invalidate()
    }

    private fun move(id: Int, x: Float, y: Float) {
        val t = touches[id] ?: return
        t.x = x; t.y = y
        if (abs(x - t.x0) > 8 * d || abs(y - t.y0) > 8 * d) t.moved = true
        if (t.inBody) {
            if (t.moved) {
                val max = bodyScrollMax()
                scrollY = (scrollY - (y - t.y0)).coerceIn(0f, max)
                // keep dragging relative to the new position
                val nt = Touch(null, -1, true, x, y).also { it.moved = true }
                touches[id] = nt
                invalidate()
            }
            return
        }
        if (t.long && alts.isNotEmpty()) {
            if (y < stripH) {
                val cells = stripCells().filter { it.icon == null }
                val i = cells.indexOfFirst { x >= it.r.left && x < it.r.right }
                if (i >= 0) altSel = i
            } else altSel = 0
            invalidate(); return
        }
        val key = t.key
        if (key != null && !t.long && !key.hit.contains(x, y) && key.key.kind != BACK && t.cell < 0) {
            handler.removeCallbacks(t.run ?: return)
            t.run = null
            t.key = keyAt(x, y)
            invalidate()
        }
    }

    private fun up(id: Int, x: Float, y: Float, cancel: Boolean) {
        val t = touches.remove(id) ?: return
        t.run?.let { handler.removeCallbacks(it) }
        val key = t.key?.key
        if (!cancel) {
            if (t.inBody) { if (!t.moved) tapBody(x, y) }
            else if (t.cell >= 0 && y < stripH) {
                stripCells().getOrNull(t.cell)?.act?.invoke()
            } else if (key != null) {
                if (t.long && alts.isNotEmpty()) {
                    alts.getOrNull(altSel)?.let { ime.type(it) }
                } else if (!t.long) act(key, t.key!!)
            }
        }
        if (alts.isNotEmpty() && touches.values.none { it.long }) alts = emptyList()
        invalidate()
    }

    private fun act(key: Key, p: Placed) {
        when (key.kind) {
            CHAR -> ime.type(key.label)
            SPACE -> ime.space()
            ENTER -> ime.enter()
            SHIFT -> {
                val now = System.currentTimeMillis()
                ime.toggleShift(now - lastShiftTap < 350 && ime.shift == 1)
                lastShiftTap = now
            }
            MOD -> {
                val i = key.id.substring(1).toInt()
                val now = System.currentTimeMillis()
                ime.toggleMod(i, now - lastModTap[i] < 350 && ime.mods[i] == 1)
                lastModTap[i] = now
            }
            PC -> ime.sendKey(KEYCODES[key.id] ?: return)
            FN -> { ime.fnRow = !ime.fnRow; relayout() }
            PAGE -> ime.goPage(when (key.id) {
                "sym" -> if (ime.page == Page.LETTERS) Page.SYM1 else Page.LETTERS
                "sym1" -> Page.SYM1
                "sym2" -> Page.SYM2
                else -> if (ime.kind == Kind.NUMBER || ime.kind == Kind.PHONE) Page.NUM else Page.LETTERS
            })
            EMOJI -> ime.goPage(Page.EMOJI)
            CLIP -> ime.goPage(Page.CLIP)
            CAT -> { cat = key.id.substring(4).toInt(); scrollY = 0f }
            CLEAR -> Clips.clearUnpinned()
            BACK -> {}
        }
    }

    private fun tapBody(x: Float, y: Float) {
        if (ime.page == Page.EMOJI) {
            val list = if (cat == 0) Emoji.recents else Emoji.cats().getOrNull(cat - 1)?.list ?: return
            val cw = width / 8f
            val col = (x / cw).toInt().coerceIn(0, 7)
            val row = ((y - bodyTop + scrollY) / cw).toInt()
            list.getOrNull(row * 8 + col)?.let { ime.emoji(it) }
        } else {
            val items = Clips.visible()
            val i = ((y - bodyTop + scrollY) / clipRowH()).toInt()
            val clip = items.getOrNull(i) ?: return
            if (x > width - clipRowH()) Clips.togglePin(clip) else ime.paste(clip.text)
        }
    }
}
