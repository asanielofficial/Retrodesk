package dev.retrodesk.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import kotlin.math.abs
import kotlin.math.hypot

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
private const val TAB = 14
private const val SOURCE = 15
private const val NEXT_PACK = 16
private const val ADD_PACK = 17
private const val WEB_BACK = 18
private const val EDIT = 19
private const val SNIP = 20
private const val GOTO = 21
private val WIDTH = Regex("^(.+)\\*(\\d+(?:\\.\\d+)?)$")

/** Letter rows for each layout. */
private val LAYOUTS = mapOf(
    "qwerty" to listOf("qwertyuiop", "asdfghjkl", "zxcvbnm"),
    "qwertz" to listOf("qwertzuiop", "asdfghjkl", "yxcvbnm"),
    "azerty" to listOf("azertyuiop", "qsdfghjklm", "wxcvbn"),
    "dvorak" to listOf("pyfgcrl", "aoeuidhtns", "qjkxbmwvz"),
    "colemak" to listOf("qwfpgjluy", "arstdhneio", "zxcvbkm"),
)

/** One tile of the quick settings page. */
private class Opt(val name: String, val value: String, val on: () -> Unit)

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

private const val DEFAULT_SYMBOLS = "© ® ™ ° ± × ÷ ≠ ≈ ∞\n€ £ ¥ ¢ ₹ ₩ ₿ § ¶ •\n← → ↑ ↓ ↔ ✓ ✗ ★ ♥ …\nα β γ δ π Σ Ω µ √ ∑"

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
        var swiped = false
        var lx = x
        var swipeKey = false
        var gesture = false
        var plen = 0f
        val pts = ArrayList<Float>()
        var run: Runnable? = null
    }
    private val touches = HashMap<Int, Touch>()
    private var lastShiftTap = 0L
    private val lastModTap = LongArray(3)

    private val skin get() = ime.skin
    private val unit get() = 46f * d * skin.scale
    private val usingCustom get() = skin.layout == "custom" && skin.customLayout.isNotEmpty()
    /** Rows on the letters page; other pages share its height. */
    private val baseRows get() = (if (usingCustom) skin.customLayout.size else if (skin.numbers) 5 else 4) +
        (if (skin.pc) 1 else 0) + (if (skin.extraRow.isNotEmpty()) 1 else 0)

    private var background: android.graphics.Bitmap? = null
    private var backgroundStamp = 0L

    private fun loadBackground() {
        val f = Custom.backgroundFile(context)
        val stamp = if (f.isFile) f.lastModified() else 0L
        if (stamp == backgroundStamp) return
        backgroundStamp = stamp
        background = if (stamp == 0L) null else android.graphics.BitmapFactory.decodeFile(f.path)
    }

    fun relayout(keepScroll: Boolean = false) {
        loadBackground()
        if (!keepScroll) { scrollY = 0f; cat = 0 }
        alts = emptyList()
        text.typeface = Typeface.create(
            when (skin.font) { "serif" -> Typeface.SERIF; "mono" -> Typeface.MONOSPACE; else -> Typeface.SANS_SERIF },
            if (skin.bold) Typeface.BOLD else Typeface.NORMAL,
        )
        Media.changed = { if (ime.page.isMedia) invalidate() }
        requestLayout(); layoutKeys(); invalidate(); syncWeb()
    }

    /** Space under the keys taken by the gesture or navigation bar. */
    private var nav = 0
    /** Pixels the system leaves out of our window (found at run time), and the user's own bottom margin. */
    private var squeeze = 0
    /** Left edge and width of the keys; narrower than the screen in one-handed mode. */
    private var ox = 0f
    private var vw = 0f

    @Suppress("DEPRECATION")
    override fun onApplyWindowInsets(i: android.view.WindowInsets): android.view.WindowInsets {
        val b = if (android.os.Build.VERSION.SDK_INT >= 30) i.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom else i.systemWindowInsetBottom
        if (b != nav) { nav = b; requestLayout() }
        return i
    }

    override fun onMeasure(w: Int, h: Int) {
        val cap = (screenHeight() * (if (resources.displayMetrics.widthPixels > screenHeight()) 0.62f else 0.5f)).toInt()
        val rows = baseRows + if (ime.webImages) 3f else if (ime.page.isMedia || ime.page == Page.SETTINGS || ime.page == Page.TOOLS) 1.5f else 0f
        val want = minOf((stripH0() + unit * rows).toInt() + nav, cap)
        setMeasuredDimension(MeasureSpec.getSize(w), resolveSize(want, h))
    }

    private fun screenHeight(): Int = runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 30)
            (context.getSystemService(android.view.WindowManager::class.java)).currentWindowMetrics.bounds.height()
        else resources.displayMetrics.heightPixels
    }.getOrDefault(resources.displayMetrics.heightPixels)

    /** Looks at how much of the view is really on screen, and fits the rows into that. */
    private fun checkFit() {
        if (height <= 0) return
        val loc = IntArray(2); getLocationOnScreen(loc)
        val r = android.graphics.Rect()
        var avail = height
        if (getGlobalVisibleRect(r)) avail = minOf(avail, r.height())
        avail = minOf(avail, screenHeight() - loc[1])
        val sq = (height - avail).coerceAtLeast(0)
        if (sq != squeeze) { squeeze = sq; layoutKeys(); syncWeb() }
    }

    /** Where the scrolling area sits, in this view's pixels. */
    fun bodyRect(out: android.graphics.Rect) = out.set(ox.toInt(), bodyTop.toInt(), (ox + vw).toInt(), bodyBottom.toInt())

    private fun syncWeb() { post { (parent as? KeyboardRoot)?.sync() } }

    private fun stripH0() = 40f * d * skin.scale * skin.stripHeight

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { layoutKeys(); syncWeb() }

    // ---- Pages ------------------------------------------------------------------------------

    private fun altsFor(c: Char): String = ((skin.customAlts[c] ?: "") + (ALTS[c] ?: "")).toList().distinct().joinToString("")
    private fun k(c: String, w: Float = 1f) = Key(c, c, w, CHAR, altsFor(c[0]))

    /** One key per symbol: split on spaces when the line has any, otherwise one per character. */
    private fun tokens(line: String): List<String> =
        if (line.any { it.isWhitespace() }) line.trim().split(Regex("\\s+"))
        else line.codePoints().toArray().map { String(Character.toChars(it)) }
    private fun row(s: String) = s.map { k(it.toString()) }

    private fun bottomRow(): List<Key> {
        val sep = when (ime.kind) {
            Kind.EMAIL -> "@"
            Kind.URI -> "/"
            else -> skin.leftKey.takeIf { it.length == 1 } ?: ","
        }
        val onSym = ime.page == Page.SYM1 || ime.page == Page.SYM2 || ime.page == Page.USER
        return listOf(
            Key("sym", if (ime.page == Page.LETTERS) "?123" else "ABC", 1.4f, PAGE),
        ) + (if (skin.emojiKey) listOf(Key("emoji", "", 1f, EMOJI)) else emptyList()) +
            (if (skin.clipKey) listOf(Key("clip", "", 1f, CLIP)) else emptyList()) + (if (onSym) listOf(Key("user", "", 1f, PAGE)) else emptyList()) + listOf(
            k(sep), Key("space", "", (if (onSym) 0.75f else 1f) * skin.spaceWidth, SPACE), k("."), Key("enter", "", 1.4f, ENTER),
        )
    }

    private fun pcRow(): List<Key> = if (ime.fnRow) (1..12).map { Key("f$it", "F$it", 1f, PC) } + Key("fn", "ABC", 1.3f, FN)
    else listOf(
        Key("esc", "Esc", 1.2f, PC), Key("tab", "Tab", 1.2f, PC),
        Key("m0", "Ctrl", 1.3f, MOD), Key("m1", "Alt", 1.1f, MOD), Key("m2", "Win", 1.2f, MOD),
        Key("left", "", 1f, PC), Key("up", "", 1f, PC), Key("down", "", 1f, PC), Key("right", "", 1f, PC),
        Key("del", "Del", 1.1f, PC), Key("fn", "Fn", 1f, FN),
    )

    /** One key from a line of the user's layout; see the Customize screen for the format. */
    private fun customKey(token: String): Key {
        val m = WIDTH.find(token)
        val body = m?.groupValues?.get(1) ?: token
        val w = (m?.groupValues?.get(2)?.toFloatOrNull() ?: 1f).coerceIn(0.3f, 10f)
        if (body.length > 2 && body.startsWith("{") && body.endsWith("}")) {
            return when (val n = body.substring(1, body.length - 1).lowercase()) {
                "shift" -> Key("shift", "", w, SHIFT)
                "back" -> Key("back", "", w, BACK)
                "enter" -> Key("enter", "", w, ENTER)
                "space" -> Key("space", "", w, SPACE)
                "sym" -> Key("sym", "?123", w, PAGE)
                "emoji" -> Key("emoji", "", w, EMOJI)
                "clip" -> Key("clip", "", w, CLIP)
                "left", "right", "up", "down" -> Key(n, "", w, EDIT)
                "home", "end", "copy", "cut", "paste", "undo", "redo", "all" -> Key(n, n.replaceFirstChar { it.uppercase() }, w, EDIT)
                "tab", "esc", "del" -> Key(n, n.replaceFirstChar { it.uppercase() }, w, PC)
                "ctrl" -> Key("m0", "Ctrl", w, MOD)
                "alt" -> Key("m1", "Alt", w, MOD)
                "win" -> Key("m2", "Win", w, MOD)
                "tools", "settings", "edit", "gif", "sticker", "image" -> Key("go:$n", n.replaceFirstChar { it.uppercase() }, w, GOTO)
                else -> Key("", "", w, SPACER)
            }
        }
        val eq = body.indexOf('=')
        if (eq > 0 && eq < body.length - 1) {
            val typed = body.substring(eq + 1).replace("\\s", " ").replace("\\n", "\n")
            return Key(typed, body.substring(0, eq), w, SNIP)
        }
        val bar = body.indexOf('|')
        if (bar > 0 && bar < body.length - 1) {
            val label = body.substring(0, bar)
            return Key(label, label, w, CHAR, body.substring(bar + 1))
        }
        return if (body.length == 1) Key(body, body, w, CHAR, altsFor(body[0])) else Key(body, body, w, CHAR)
    }

    private fun customRow(line: String) = line.split(Regex("\\s+")).filter { it.isNotEmpty() }.take(14).map { customKey(it) }

    private fun rowsFor(): List<List<Key>> {
        val out = ArrayList<List<Key>>()
        val pcOn = skin.pc && !ime.page.isBody && ime.page != Page.EDIT && ime.search == null
        if (pcOn) out.add(pcRow())
        when (ime.page) {
            Page.NUM -> {
                val phone = ime.kind == Kind.PHONE
                out.add(row("123") + Key("back", "", 1f, BACK))
                out.add(row("456") + Key("space", "", 1f, SPACE))
                out.add(row("789") + Key("enter", "", 1f, ENTER))
                out.add(if (phone) row("*0#+") else row(",0.-"))
            }
            Page.LETTERS -> if (usingCustom) {
                if (skin.extraRow.isNotEmpty() && ime.search == null) out.add(customRow(skin.extraRow))
                val rows = skin.customLayout.map { customRow(it) }.filter { it.isNotEmpty() }
                out.addAll(rows)
                // A layout without these would leave no way to type a space, delete or finish.
                val kinds = rows.flatten().map { it.kind }
                if (SPACE !in kinds || BACK !in kinds || ENTER !in kinds) out.add(bottomRow() + Key("back", "", 1.3f, BACK))
            } else {
                if (skin.extraRow.isNotEmpty() && ime.search == null) out.add(customRow(skin.extraRow))
                if (skin.numbers) out.add(row("1234567890"))
                val set = LAYOUTS[skin.layout] ?: LAYOUTS.getValue("qwerty")
                fun padded(s: String): List<Key> {
                    val side = (10 - s.length) / 2f
                    return if (side <= 0f) row(s) else listOf(Key("", "", side, SPACER)) + row(s) + Key("", "", side, SPACER)
                }
                out.add(padded(set[0]))
                out.add(padded(set[1]))
                val edge = maxOf(1.2f, (10 - set[2].length) / 2f)
                out.add(listOf(Key("shift", "", edge, SHIFT)) + row(set[2]) + Key("back", "", edge, BACK))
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
            Page.USER -> {
                val src = if (skin.symbols.isBlank()) DEFAULT_SYMBOLS else skin.symbols
                val lines = src.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(4)
                lines.forEachIndexed { i, l ->
                    val ks = tokens(l).take(12).map { t -> Key(t, t, 1f, CHAR) }
                    out.add(if (i == lines.size - 1) ks + Key("back", "", 1.5f, BACK) else ks)
                }
                out.add(bottomRow())
            }
            Page.EMOJI -> {
                val cats = Emoji.cats()
                out.add(listOf(Key("abc", "ABC", 1.5f, PAGE), Key("cat:0", "🕒", 1f, CAT)) +
                    cats.indices.map { Key("cat:${it + 1}", cats[it].icon, 1f, CAT) } + Key("back", "", 1.5f, BACK))
            }
            Page.CLIP -> out.add(listOf(Key("abc", "ABC", 1.5f, PAGE), Key("clear", "", 1f, CLEAR), Key("", "", 3f, SPACER), Key("back", "", 1.5f, BACK)))
            Page.GIF, Page.STICKER, Page.IMAGE -> {
                val packs = ime.page == Page.STICKER && skin.stickerPacks
                out.add(
                    listOf(
                        Key("abc", "ABC", 1.4f, PAGE), Key("tab:GIF", "GIF", 1.1f, TAB), Key("tab:STICKER", "", 1.1f, TAB), Key("tab:IMAGE", "", 1.1f, TAB),
                        Key("source", Media.sourceName(ime.page, skin), if (packs || ime.webImages) 1.7f else 2.6f, SOURCE),
                    ) + (if (packs) listOf(Key("nextpack", "", 1f, NEXT_PACK), Key("addpack", "+", 1f, ADD_PACK)) else emptyList()) +
                        (if (ime.webImages) listOf(Key("webback", "", 1f, WEB_BACK)) else emptyList()) +
                        Key("back", "", 1.3f, BACK),
                )
            }
            Page.EDIT -> {
                fun e(id: String, label: String = "") = Key(id, label, 1f, EDIT)
                out.add(listOf(e("undo", "Undo"), e("redo", "Redo"), e("all", "All"), e("cut", "Cut")))
                out.add(listOf(e("home", "Home"), e("up"), e("end", "End"), e("copy", "Copy")))
                out.add(listOf(e("left"), e("select", "Select"), e("right"), e("paste", "Paste")))
                out.add(listOf(Key("abc", "ABC", 1f, PAGE), e("down"), Key("space", "", 1f, SPACE), Key("back", "", 1f, BACK)))
            }
            Page.TOOLS -> out.add(listOf(Key("abc", "ABC", 1.5f, PAGE), Key("", "", 5f, SPACER), Key("back", "", 1.5f, BACK)))
            Page.SETTINGS -> out.add(listOf(Key("abc", "ABC", 1.5f, PAGE), Key("", "", 5f, SPACER), Key("back", "", 1.5f, BACK)))
        }
        return out
    }

    private fun layoutKeys() {
        val frac = if (skin.oneHand == "off" || ime.expanded) 1f else 0.8f
        vw = width * frac
        ox = if (skin.oneHand == "right" && frac < 1f) width - vw else 0f
        val w = vw; val h = (height - nav - squeeze - (skin.margin * d).toInt()).toFloat()
        if (w <= 0f || h <= 0f) return
        stripH = stripH0()
        val rows = rowsFor()
        val body = ime.page.isBody
        val rowH = if (body) unit else (h - stripH) / rows.size
        val list = ArrayList<List<Placed>>()
        val g = skin.gap * d
        var y = if (body) h - unit else stripH
        if (body) { bodyTop = stripH; bodyBottom = h - unit }
        // The number row can be made shorter than the letter rows.
        val weights = rows.map { if (!body && ime.page == Page.LETTERS && it.first().id == "1") skin.numberHeight else 1f }
        val total0 = weights.sum()
        for ((index, r) in rows.withIndex()) {
            val total = r.sumOf { it.w.toDouble() }.toFloat()
            var x = 0f
            val rowList = ArrayList<Placed>()
            val ry = y
            val tall = if (body) rowH else (h - stripH) * weights[index] / total0
            for (key in r) {
                val kw = w * key.w / total
                val hit = RectF(x, ry, x + kw, ry + tall)
                val vis = RectF(hit.left + g / 2, hit.top + g / 2, hit.right - g / 2, hit.bottom - g / 2)
                rowList.add(Placed(key, vis, hit))
                x += kw
            }
            list.add(rowList)
            y += tall
        }
        placed = list
    }

    // ---- Drawing ----------------------------------------------------------------------------

    private fun style() = skin.style

    override fun onDraw(c: Canvas) {
        val s = skin
        checkFit()
        c.drawColor(s.cOr("kbBack", "face"))
        val picture = background
        if (picture != null) {
            // Fill the keyboard, cropping the picture evenly.
            val scale = maxOf(width.toFloat() / picture.width, height.toFloat() / picture.height)
            val pw = picture.width * scale; val ph = picture.height * scale
            rf.set((width - pw) / 2, (height - ph) / 2, (width + pw) / 2, (height + ph) / 2)
            c.drawBitmap(picture, null, rf, null)
        }
        c.save(); c.translate(ox, 0f)
        drawStrip(c)
        when {
            ime.page == Page.EMOJI -> drawEmoji(c)
            ime.page == Page.CLIP -> drawClips(c)
            ime.page.isMedia -> drawMedia(c)
            ime.page == Page.SETTINGS || ime.page == Page.TOOLS -> drawOptions(c)
        }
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
                TAB -> key.id == "tab:${ime.page.name}"
                EDIT -> key.id == "select" && ime.selecting
                else -> false
            }
            if (s.borders || pressed || on) {
                val faded = background != null && s.keyAlpha < 100 && !pressed && !on
                if (faded) c.saveLayerAlpha(p.vis, s.keyAlpha * 255 / 100)
                drawKey(c, p.vis, pressed, on, accent = key.kind == ENTER)
                if (faded) c.restore()
            }
            drawKeyFace(c, p, on)
        }
        for (t in touches.values) if (t.gesture && t.pts.size >= 4) {
            path.reset(); path.moveTo(t.pts[0], t.pts[1])
            var i = 2
            while (i < t.pts.size) { path.lineTo(t.pts[i], t.pts[i + 1]); i += 2 }
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 5f * d; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
            paint.shader = null; paint.color = (s.c("selection") and 0x00FFFFFF) or 0xB0000000.toInt()
            c.drawPath(path, paint); paint.style = Paint.Style.FILL
        }
        if (s.popup && !ime.password && alts.isEmpty()) for (t in touches.values) {
            val p = t.key ?: continue
            if (p.key.kind != CHAR || t.gesture || t.long || p.vis.top - p.vis.height() < 0f) continue
            val grow = p.vis.width() * 0.18f
            val up = RectF(p.vis.left - grow, p.vis.top - p.vis.height() * 1.1f, p.vis.right + grow, p.vis.top - 2 * d)
            drawKey(c, up, pressed = false, on = false)
            val ch = if (ime.shift > 0 && p.key.label[0].isLetter()) p.key.label.uppercase() else p.key.label
            label(c, ch, up.centerX(), up.centerY(), up, s.c("text"), 0.55f)
        }
        c.restore()
    }

    private fun drawKey(c: Canvas, r: RectF, pressed: Boolean, on: Boolean, accent: Boolean = false) {
        val s = skin
        val w = maxOf(1f, d)
        val sel = on
        if (style() == "bevel") {
            paint.style = Paint.Style.FILL; paint.shader = null
            paint.color = if (sel) s.c("selection") else s.cOr("key", "face"); c.drawRect(r, paint)
            val down = pressed || on
            val tl1 = if (down) s.c("shadow") else s.c("light"); val br1 = if (down) s.c("light") else s.c("dark")
            val tl2 = if (down) s.c("dark") else s.c("edge"); val br2 = if (down) s.c("edge") else s.c("shadow")
            edges(c, r, w, tl1, br1)
            rf.set(r.left + w, r.top + w, r.right - w, r.bottom - w)
            edges(c, rf, w, tl2, br2)
        } else {
            val rad = (if (s.corner >= 0) s.corner.toFloat() else s.radius) * d
            val top = if (sel) s.c("selection") else if (pressed) s.c("pressedTop") else s.c("buttonTop")
            val bot = if (sel) s.c("selection") else if (pressed) s.c("pressedBottom") else s.c("buttonBottom")
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(r.left, r.top, r.left, r.bottom, top, bot, Shader.TileMode.CLAMP)
            c.drawRoundRect(r, rad, rad, paint)
            paint.shader = null
            // Gloss: gel fades out over 55% of the height, glass is a hard edge at 50%. A press cuts it to 30%.
            val gloss = if (pressed) s.gloss * 0.3f else s.gloss
            if (gloss > 0f) {
                path.reset(); path.addRoundRect(r, rad, rad, Path.Direction.CW)
                c.save(); c.clipPath(path)
                val a = (gloss * 255).toInt().coerceIn(0, 255)
                if (style() == "gel") {
                    paint.shader = LinearGradient(r.left, r.top, r.left, r.top + r.height() * 0.55f, (a shl 24) or 0xFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
                    c.drawRect(r.left, r.top, r.right, r.top + r.height() * 0.55f, paint)
                    paint.shader = null
                } else {
                    paint.color = (a shl 24) or 0xFFFFFF
                    c.drawRect(r.left, r.top, r.right, r.top + r.height() * 0.5f, paint)
                }
                c.restore()
            }
            if (s.highlight > 0f && !pressed) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = w
                paint.color = ((s.highlight * 255).toInt().coerceIn(0, 255) shl 24) or 0xFFFFFF
                val inset = maxOf(w, rad * 0.6f)
                c.drawLine(r.left + inset, r.top + w * 1.5f, r.right - inset, r.top + w * 1.5f, paint)
            }
            paint.style = Paint.Style.STROKE; paint.strokeWidth = w
            paint.color = if (style() == "gel") s.c("lunaButtonLine") else s.c("aeroButtonLine")
            rf.set(r.left + w / 2, r.top + w / 2, r.right - w / 2, r.bottom - w / 2)
            c.drawRoundRect(rf, rad, rad, paint)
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
            ENTER -> icon(c, when (if (ime.search != null) EditorInfo.IME_ACTION_SEARCH else ime.enterAction) {
                EditorInfo.IME_ACTION_SEARCH -> "search"
                EditorInfo.IME_ACTION_DONE -> "check"
                EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_SEND -> "go"
                else -> "enter"
            }, cx, cy, ic, s.c("text"), false, false)
            EMOJI -> icon(c, "smile", cx, cy, ic, col, false, false)
            CLIP -> icon(c, "clip", cx, cy, ic, col, false, false)
            CLEAR -> icon(c, "trash", cx, cy, ic, col, false, false)
            TAB -> when (key.id) {
                "tab:STICKER" -> icon(c, "sticker", cx, cy, ic, col, false, false)
                "tab:IMAGE" -> icon(c, "image", cx, cy, ic, col, false, false)
                else -> label(c, key.label, cx, cy, r, col, 0.32f)
            }
            SOURCE -> label(c, key.label, cx, cy, r, col, 0.3f)
            NEXT_PACK -> icon(c, "right", cx, cy, ic * 0.7f, col, true, false)
            ADD_PACK -> label(c, key.label, cx, cy, r, col, 0.5f)
            WEB_BACK -> icon(c, "left", cx, cy, ic * 0.7f, col, true, false)
            SNIP, GOTO -> label(c, key.label.take(8), cx, cy, r, col, if (key.label.length > 4) 0.24f else 0.3f)
            EDIT -> when (key.id) {
                "left", "right", "up", "down" -> icon(c, key.id, cx, cy, ic * 0.6f, col, true, false)
                else -> label(c, key.label, cx, cy, r, col, 0.3f)
            }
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
            PAGE, FN -> if (key.id == "user") icon(c, "star", cx, cy, ic, col, false, false) else label(c, key.label, cx, cy, r, col, 0.3f)
            CHAR -> {
                val n = key.label.codePointCount(0, key.label.length)
                val base = if (key.label[0].isLetter()) 0.44f else 0.4f
                label(c, if (ime.shift > 0 && key.label[0].isLetter()) key.label.uppercase() else key.label, cx, cy, r, col, if (n > 3) base * 0.5f else if (n > 1) base * 0.7f else base)
                if (skin.hints && key.alts.isNotEmpty()) {
                    text.textSize = r.height() * 0.2f; text.color = skin.c("muted")
                    c.drawText(key.alts.take(1), r.right - r.width() * 0.2f, r.top + r.height() * 0.27f, text)
                }
            }
        }
    }

    private fun label(c: Canvas, t: String, cx: Float, cy: Float, r: RectF, col: Int, size: Float) {
        text.textSize = r.height() * size * skin.text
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
            "star" -> {
                paint.style = Paint.Style.FILL_AND_STROKE
                for (i in 0 until 10) {
                    val rad = if (i % 2 == 0) h else h * 0.42f
                    val ang = Math.PI * i / 5 - Math.PI / 2
                    val px = cx + (rad * Math.cos(ang)).toFloat(); val py = cy + (rad * Math.sin(ang)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close(); c.drawPath(path, paint)
            }
            "gear" -> {
                paint.style = Paint.Style.STROKE
                c.drawCircle(cx, cy, h * 0.6f, paint)
                c.drawCircle(cx, cy, h * 0.2f, paint)
                for (i in 0 until 8) {
                    val a = Math.PI * i / 4
                    val co = Math.cos(a).toFloat(); val si = Math.sin(a).toFloat()
                    c.drawLine(cx + co * h * 0.65f, cy + si * h * 0.65f, cx + co * h, cy + si * h, paint)
                }
            }
            "tools" -> {
                paint.style = Paint.Style.STROKE
                for (dx in listOf(-0.75f, 0.1f)) for (dy in listOf(-0.75f, 0.1f)) c.drawRect(cx + dx * h, cy + dy * h, cx + (dx + 0.65f) * h, cy + (dy + 0.65f) * h, paint)
            }
            "sticker" -> {
                paint.style = Paint.Style.STROKE
                path.moveTo(cx - h, cy - h); path.lineTo(cx + h, cy - h); path.lineTo(cx + h, cy + h * 0.2f); path.lineTo(cx + h * 0.2f, cy + h)
                path.lineTo(cx - h, cy + h); path.close(); c.drawPath(path, paint)
                c.drawLine(cx + h * 0.2f, cy + h, cx + h * 0.2f, cy + h * 0.2f, paint); c.drawLine(cx + h * 0.2f, cy + h * 0.2f, cx + h, cy + h * 0.2f, paint)
            }
            "image" -> {
                paint.style = Paint.Style.STROKE
                c.drawRect(cx - h, cy - h * 0.8f, cx + h, cy + h * 0.8f, paint)
                path.moveTo(cx - h, cy + h * 0.5f); path.lineTo(cx - h * 0.3f, cy - h * 0.2f); path.lineTo(cx + h * 0.2f, cy + h * 0.3f)
                path.lineTo(cx + h * 0.5f, cy); path.lineTo(cx + h, cy + h * 0.5f); c.drawPath(path, paint)
            }
            "edit" -> {
                paint.style = Paint.Style.STROKE
                c.drawLine(cx, cy - h, cx, cy + h, paint)
                c.drawLine(cx - h * 0.4f, cy - h, cx + h * 0.4f, cy - h, paint); c.drawLine(cx - h * 0.4f, cy + h, cx + h * 0.4f, cy + h, paint)
            }
            "kit" -> {
                paint.style = Paint.Style.STROKE
                c.drawRect(cx - h, cy - h * 0.3f, cx + h, cy + h * 0.8f, paint)
                c.drawRect(cx - h * 0.4f, cy - h * 0.8f, cx + h * 0.4f, cy - h * 0.3f, paint)
                c.drawLine(cx - h, cy + h * 0.15f, cx + h, cy + h * 0.15f, paint)
            }
            "incognito" -> {
                paint.style = Paint.Style.STROKE
                c.drawCircle(cx - h * 0.55f, cy + h * 0.3f, h * 0.4f, paint); c.drawCircle(cx + h * 0.55f, cy + h * 0.3f, h * 0.4f, paint)
                c.drawLine(cx - h * 0.15f, cy + h * 0.3f, cx + h * 0.15f, cy + h * 0.3f, paint)
                c.drawLine(cx - h, cy - h * 0.3f, cx + h, cy - h * 0.3f, paint)
                c.drawLine(cx - h * 0.5f, cy - h * 0.3f, cx - h * 0.3f, cy - h * 0.9f, paint); c.drawLine(cx - h * 0.3f, cy - h * 0.9f, cx + h * 0.3f, cy - h * 0.9f, paint)
                c.drawLine(cx + h * 0.3f, cy - h * 0.9f, cx + h * 0.5f, cy - h * 0.3f, paint)
            }
            "gif" -> {
                paint.style = Paint.Style.FILL
                text.textSize = h * 1.5f; text.color = col
                c.drawText("GIF", cx, cy - (text.ascent() + text.descent()) / 2f, text)
            }
            "close" -> {
                paint.style = Paint.Style.STROKE
                c.drawLine(cx - h * 0.7f, cy - h * 0.7f, cx + h * 0.7f, cy + h * 0.7f, paint); c.drawLine(cx + h * 0.7f, cy - h * 0.7f, cx - h * 0.7f, cy + h * 0.7f, paint)
            }
            "expand" -> {
                paint.style = Paint.Style.STROKE
                path.moveTo(cx - h * 0.2f, cy - h * 0.6f); path.lineTo(cx - h, cy); path.lineTo(cx - h * 0.2f, cy + h * 0.6f)
                path.moveTo(cx + h * 0.2f, cy - h * 0.6f); path.lineTo(cx + h, cy); path.lineTo(cx + h * 0.2f, cy + h * 0.6f); c.drawPath(path, paint)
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
        val w = vw
        val g = skin.gap * d
        rf.set(g, g / 2, w - g, stripH - g / 2)
        paint.style = Paint.Style.FILL; paint.shader = null
        paint.color = s.c("window"); c.drawRect(rf, paint)
        if (style() == "bevel") {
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
        val w = vw
        val g = skin.gap * d
        val top = g / 2 + 1; val bot = stripH - g / 2 - 1
        val hideW = stripH * 1.0f
        var left = g
        if (skin.secure) { out.add(Cell(RectF(left, top, left + stripH * 0.7f, bot), "", null, "lock")); left += stripH * 0.7f }
        if (ime.incognito) {
            // Tapping the mark turns incognito off again.
            out.add(Cell(RectF(left, top, left + stripH * 0.8f, bot), "", { ime.toggleIncognito() }, "incognito")); left += stripH * 0.8f
        }
        val handW = if (skin.oneHand != "off") stripH * 1.0f else 0f
        var right = w - g - hideW - handW
        fun finish(): List<Cell> {
            if (handW > 0f) out.add(Cell(RectF(w - g - hideW - handW, top, w - g - hideW, bot), "", { ime.toggleExpanded() }, "expand"))
            out.add(Cell(RectF(w - g - hideW, top, w - g, bot), "", { ime.hide() }, "hide"))
            return out
        }
        val q = ime.search
        if (q != null && alts.isEmpty()) {
            right -= stripH * 2
            out.add(Cell(RectF(left, top, right, bot), if (q.isEmpty()) "Search ${Media.sourceName(ime.searchPage, skin)}" else "$q|", null))
            out.add(Cell(RectF(right, top, right + stripH, bot), "", { ime.cancelSearch() }, "close"))
            out.add(Cell(RectF(right + stripH, top, right + stripH * 2, bot), "", { ime.runSearch() }, "search"))
            return finish()
        }
        if (ime.page.isMedia) {
            val cur = ime.query(ime.page)
            out.add(Cell(RectF(left, top, right - stripH, bot), cur.ifEmpty { "Search ${Media.sourceName(ime.page, skin)}" }, { ime.startSearch() }))
            out.add(Cell(RectF(right - stripH, top, right, bot), "", { ime.startSearch() }, "search"))
            return finish()
        }
        if (ime.page == Page.SETTINGS || ime.page == Page.TOOLS) {
            out.add(Cell(RectF(left, top, right, bot), if (ime.page == Page.TOOLS) "Tools" else "Quick settings", null))
            return finish()
        }
        val clip = if (ime.page == Page.LETTERS) Clips.newest(120_000) else null
        val idle = alts.isEmpty() && ime.gestureAlts.isEmpty() && ime.suggestions.isEmpty() && (clip == null || ime.page == Page.CLIP)
        if (skin.toolsOn && alts.isEmpty()) {
            if (!idle) {
                out.add(Cell(RectF(left, top, left + stripH * 0.9f, bot), "", { ime.showTools = !ime.showTools; invalidate() }, "tools"))
                left += stripH * 0.9f
            }
            if (idle || ime.showTools) {
                val names = skin.toolbar.filter { !(skin.secure && (it == "gif" || it == "sticker" || it == "image")) }
                if (names.isNotEmpty()) {
                    val cw = (right - left) / names.size
                    names.forEachIndexed { i, name ->
                        val icon = when (name) { "settings" -> "gear"; "emoji" -> "smile"; else -> name }
                        val target = when (name) {
                            "settings" -> Page.SETTINGS; "gif" -> Page.GIF; "sticker" -> Page.STICKER
                            "image" -> Page.IMAGE; "emoji" -> Page.EMOJI; "edit" -> Page.EDIT; "kit" -> Page.TOOLS; else -> Page.CLIP
                        }
                        val tap = { if (name == "incognito") ime.toggleIncognito() else ime.goPage(target) }
                        out.add(Cell(RectF(left + i * cw, top, left + (i + 1) * cw, bot), "", tap, icon))
                    }
                }
                return finish()
            }
        }
        val list: List<String>
        val act: (Int) -> Unit
        if (alts.isNotEmpty()) { list = alts; act = { } }
        else if (ime.gestureAlts.isNotEmpty()) { list = ime.gestureAlts; act = { ime.pickGesture(it) } }
        else if (ime.suggestions.isNotEmpty()) { list = ime.suggestions; act = { ime.pick(it) } }
        else {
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
        return finish()
    }

    private val mediaCols get() = if (ime.page == Page.STICKER) 4 else 3

    private fun drawMedia(c: Canvas) {
        val items = Media.items
        val cols = mediaCols
        val cw = vw / cols
        c.save(); c.clipRect(0f, bodyTop, vw, bodyBottom)
        if (items.isEmpty()) {
            text.textSize = 13 * d; text.color = skin.c("muted")
            val t = TextUtils.ellipsize(Media.status, android.text.TextPaint(text), vw - 16 * d, TextUtils.TruncateAt.END).toString()
            c.drawText(t, vw / 2, (bodyTop + bodyBottom) / 2, text)
        }
        val g = skin.gap * d / 2
        items.forEachIndexed { i, item ->
            val x = (i % cols) * cw; val y = bodyTop + (i / cols) * cw - scrollY
            if (y > bodyBottom || y + cw < bodyTop) return@forEachIndexed
            rf.set(x + g, y + g, x + cw - g, y + cw - g)
            paint.style = Paint.Style.FILL; paint.shader = null; paint.color = skin.c("window")
            c.drawRect(rf, paint)
            val bmp = Media.thumb(item.thumb) ?: return@forEachIndexed
            val scale = minOf(rf.width() / bmp.width, rf.height() / bmp.height)
            val bw = bmp.width * scale; val bh = bmp.height * scale
            val dst = RectF(rf.centerX() - bw / 2, rf.centerY() - bh / 2, rf.centerX() + bw / 2, rf.centerY() + bh / 2)
            paint.color = 0xFF000000.toInt()
            c.drawBitmap(bmp, null, dst, paint)
        }
        c.restore()
    }

    private val optionCols get() = if (ime.page == Page.TOOLS) 3 else 2

    private fun tools(): List<Opt> {
        fun t(name: String, hint: String = "", on: () -> Unit) = Opt(name, hint, on)
        fun stamp(pattern: String) = java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault()).format(java.util.Date())
        fun change(name: String, hint: String, f: (String) -> String) = t(name, hint) { ime.transform(f) }
        return listOf(
            change("UPPER", "word or selection") { it.uppercase() },
            change("lower", "word or selection") { it.lowercase() },
            change("Title", "word or selection") { s -> s.lowercase().split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } } },
            change("\"Quote\"", "wrap") { "\"$it\"" },
            change("(Bracket)", "wrap") { "($it)" },
            change("esreveR", "reverse") { it.reversed() },
            change("Sort lines", "selection") { it.lines().sortedBy { l -> l.lowercase() }.joinToString("\n") },
            change("No repeats", "selection") { it.lines().distinct().joinToString("\n") },
            change("Trim", "selection") { it.lines().joinToString("\n") { l -> l.trim().replace(Regex(" {2,}"), " ") } },
            t("Date") { ime.insert(stamp("yyyy-MM-dd")) },
            t("Time") { ime.insert(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date())) },
            t("Date + time") { ime.insert(stamp("yyyy-MM-dd HH:mm")) },
            t("Password", "16 characters") {
                val set = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789!@#%^&*-_=+?"
                val rnd = java.security.SecureRandom()
                ime.insert((1..16).map { set[rnd.nextInt(set.length)] }.joinToString(""))
            },
            t("UUID") { ime.insert(java.util.UUID.randomUUID().toString()) },
            t("Random", "1 to 100") { ime.insert((1..100).random().toString()) },
            t("Count", "words") { ime.countWords() },
            t("Number pad") { ime.goPage(Page.NUM) },
            t("Editing") { ime.goPage(Page.EDIT) },
            t("Themes", "and layouts") { ime.customize() },
            t("Stickers", "packs") { ime.managePacks() },
        )
    }

    private fun options(): List<Opt> {
        if (ime.page == Page.TOOLS) return tools()
        val s = skin
        fun cycle(name: String, key: String, cur: String, choices: List<Pair<String, String>>): Opt {
            val i = choices.indexOfFirst { it.first == cur }
            val label = choices.getOrNull(i)?.second ?: cur
            return Opt(name, label) { ime.setOption(key, choices[(i + 1) % choices.size].first) }
        }
        fun toggle(name: String, key: String, on: Boolean) = Opt(name, if (on) "On" else "Off") { ime.setOption(key, if (on) "0" else "1") }
        return listOf(
            cycle("Height", "height", Math.round(s.scale * 100).toString(), listOf("85" to "Small", "100" to "Normal", "120" to "Large", "140" to "Extra large")),
            cycle("Layout", "layout", s.layout, listOf("qwerty" to "QWERTY", "qwertz" to "QWERTZ", "azerty" to "AZERTY", "dvorak" to "Dvorak", "colemak" to "Colemak", "custom" to "Custom")),
            toggle("Number row", "numbers", s.numbers),
            toggle("PC keys", "pc", s.pc),
            cycle("One-handed", "onehand", s.oneHand, listOf("off" to "Off", "left" to "Left", "right" to "Right")),
            cycle("Bottom margin", "margin", s.margin.toString(), listOf("0", "8", "16", "24", "32", "48", "64").map { it to "$it dp" }),
            cycle("Spacing", "gap", s.gap.toInt().toString(), listOf("2" to "Tight", "3" to "Normal", "5" to "Wide")),
            cycle("Corners", "corner", s.corner.toString(), listOf("-1" to "Theme", "0" to "Square", "6" to "Soft", "12" to "Round", "22" to "Pill")),
            cycle("Font", "font", s.font, listOf("sans" to "Sans", "serif" to "Serif", "mono" to "Mono")),
            toggle("Bold", "bold", s.bold),
            toggle("Key popup", "popup", s.popup),
            toggle("Key hints", "hints", s.hints),
            cycle("Long press", "longms", s.longMs.toString(), listOf("250" to "Short", "380" to "Normal", "550" to "Long")),
            toggle("Vibrate", "haptic", s.haptic),
            toggle("Click sound", "click", s.click),
            toggle("Swipe typing", "swipe", s.swipe),
            toggle("Suggestions", "suggest", s.suggest),
            toggle("Auto-correct", "autofix", s.autoFix),
            toggle("Safe search", "safe", s.safe),
            toggle("Key borders", "borders", s.borders),
            cycle("Number row height", "numh", Math.round(s.numberHeight * 100).toString(), listOf("100" to "Full", "80" to "Short", "65" to "Shortest")),
            cycle("Top strip", "striph", Math.round(s.stripHeight * 100).toString(), listOf("85" to "Small", "100" to "Normal", "125" to "Large")),
            cycle("Space bar", "spacew", s.spaceWidth.toString(), listOf("3" to "Narrow", "4" to "Normal", "6" to "Wide")),
            cycle("Left key", "leftkey", s.leftKey, listOf("auto" to "Auto", "'" to "'", "-" to "-", "!" to "!", "?" to "?")),
            toggle("Swipe delete", "swipedel", s.swipeDelete),
            toggle("Calculator", "calc", s.calc),
            Opt("Incognito", if (ime.incognito) "On" else "Off") { ime.toggleIncognito() },
            Opt("Paste KLIPY key", if (s.klipyKey.isEmpty()) "None" else "Set") { ime.pasteKey("klipykey") },
            Opt("Paste GIPHY key", if (s.giphyKey.isEmpty()) "None" else "Set") { ime.pasteKey("giphykey") },
            Opt("Sticker packs", "Manage") { ime.managePacks() },
            Opt("Themes and layouts", "Edit") { ime.customize() },
            Opt("Use Control Panel", "Reset") { ime.resetOptions() },
        )
    }

    private fun drawOptions(c: Canvas) {
        val cols = optionCols
        val cw = vw / cols
        c.save(); c.clipRect(0f, bodyTop, vw, bodyBottom)
        val g = skin.gap * d / 2
        options().forEachIndexed { i, o ->
            val x = (i % cols) * cw; val y = bodyTop + (i / cols) * unit - scrollY
            if (y > bodyBottom || y + unit < bodyTop) return@forEachIndexed
            val r = RectF(x + g, y + g, x + cw - g, y + unit - g)
            drawKey(c, r, pressed = false, on = false)
            text.textSize = unit * 0.24f
            text.color = skin.c("text"); c.drawText(o.name, r.centerX(), r.top + r.height() * 0.42f, text)
            text.color = skin.c("muted"); c.drawText(o.value, r.centerX(), r.top + r.height() * 0.8f, text)
        }
        c.restore()
    }

    private fun drawEmoji(c: Canvas) {
        val list = if (cat == 0) Emoji.recents else Emoji.cats().getOrNull(cat - 1)?.list ?: emptyList()
        val cols = 8
        val cw = vw / cols
        c.save(); c.clipRect(0f, bodyTop, vw, bodyBottom)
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
        val w = vw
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

    private fun haptic() {
        if (skin.haptic) {
            val ms = skin.vibeMs
            if (ms > 0) runCatching {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        if (skin.click) playSoundEffect(android.view.SoundEffectConstants.CLICK)
    }

    private fun keyAt(x: Float, y: Float): Placed? {
        for (row in placed) for (p in row) if (p.key.kind != SPACER && p.hit.contains(x, y)) return p
        return null
    }

    private fun cellAt(x: Float, y: Float): Int = stripCells().indexOfFirst { it.r.contains(x, y) || (it.r.left <= x && x < it.r.right && y < stripH) }

    private fun bodyScrollMax(): Float {
        val n = if (ime.page == Page.EMOJI) {
            val list = if (cat == 0) Emoji.recents.size else Emoji.cats().getOrNull(cat - 1)?.list?.size ?: 0
            ((list + 7) / 8) * (vw / 8f)
        } else if (ime.page.isMedia) ((Media.items.size + mediaCols - 1) / mediaCols) * (vw / mediaCols)
        else if (ime.page == Page.SETTINGS || ime.page == Page.TOOLS) ((options().size + optionCols - 1) / optionCols) * unit
        else Clips.visible().size * clipRowH()
        return maxOf(0f, n - (bodyBottom - bodyTop))
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                val x = e.getX(i) - ox
                if (x >= 0f && x <= vw) down(e.getPointerId(i), x, e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) move(e.getPointerId(i), e.getX(i) - ox, e.getY(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                up(e.getPointerId(i), e.getX(i) - ox, e.getY(i), false)
            }
            MotionEvent.ACTION_CANCEL -> touches.keys.toList().forEach { up(it, 0f, 0f, true) }
        }
        return true
    }

    private fun down(id: Int, x: Float, y: Float) {
        val body = ime.page.isBody && y >= bodyTop && y < bodyBottom
        val t = if (y < stripH) Touch(null, cellAt(x, y), false, x, y)
        else if (body) Touch(null, -1, true, x, y)
        else Touch(keyAt(x, y), -1, false, x, y)
        touches[id] = t
        val key = t.key?.key
        if (key != null || t.cell >= 0) haptic()
        if (key != null && key.kind == CHAR && key.label.length == 1 && key.label[0].isLetter() && ime.canSwipe && touches.size == 1) {
            t.swipeKey = true; t.pts.add(x); t.pts.add(y)
        }
        if (key != null) {
            if (key.kind == BACK || key.kind == EDIT) {
                val press = { if (key.kind == BACK) ime.backspace() else ime.edit(key.id) }
                press()
                val repeats = key.kind == BACK || key.id in setOf("up", "down", "left", "right")
                val r = object : Runnable { override fun run() { if (repeats) { press(); handler.postDelayed(this, skin.repeatMs) } } }
                t.run = r; handler.postDelayed(r, skin.longMs)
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
                t.run = r; handler.postDelayed(r, skin.longMs)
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
        if (t.swipeKey && !t.long) {
            if (touches.size > 1 && !t.gesture) t.swipeKey = false
            else {
                val n = t.pts.size
                val seg = hypot(x - t.pts[n - 2], y - t.pts[n - 1])
                if (seg > 2 * d) { t.pts.add(x); t.pts.add(y); t.plen += seg }
                val start = t.key
                if (!t.gesture && start != null && t.plen > start.hit.width() * 1.4f && !start.hit.contains(x, y)) {
                    t.gesture = true
                    t.run?.let { handler.removeCallbacks(it) }; t.run = null
                    alts = emptyList()
                }
                if (t.gesture) invalidate()
                return
            }
        }
        if (t.long && alts.isNotEmpty()) {
            if (y < stripH) {
                val cells = stripCells().filter { it.icon == null }
                val i = cells.indexOfFirst { x >= it.r.left && x < it.r.right }
                if (i >= 0) altSel = i
            } else altSel = 0
            invalidate(); return
        }
        val sk = t.key
        if (sk != null && sk.key.kind == BACK && skin.swipeDelete && (t.swiped || t.x0 - x > 24 * d)) {
            if (!t.swiped) { t.swiped = true; t.run?.let { handler.removeCallbacks(it) }; t.run = null; t.lx = t.x0 }
            while (t.lx - x >= 28 * d) { ime.deleteWord(); t.lx -= 28 * d; haptic() }
            return
        }
        if (sk != null && sk.key.kind == SPACE && !t.long && (t.swiped || abs(x - t.x0) > 12 * d)) {
            if (!t.swiped) { t.swiped = true; t.run?.let { handler.removeCallbacks(it) }; t.run = null; t.lx = t.x0 }
            val step = skin.cursorStep * d
            while (abs(x - t.lx) >= step) {
                val dir = if (x > t.lx) 1 else -1
                ime.moveCursor(dir); t.lx += dir * step
                if (skin.haptic) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            return
        }
        val key = t.key
        if (key != null && !t.long && !key.hit.contains(x, y) && key.key.kind != BACK && key.key.kind != EDIT && t.cell < 0) {
            handler.removeCallbacks(t.run ?: return)
            t.run = null
            t.key = keyAt(x, y)
            invalidate()
        }
    }

    private fun up(id: Int, x: Float, y: Float, cancel: Boolean) {
        val t = touches.remove(id) ?: return
        t.run?.let { handler.removeCallbacks(it) }
        if (t.gesture) {
            if (!cancel) finishGesture(t)
            invalidate(); return
        }
        if (t.swipeKey && !cancel) t.key = keyAt(x, y) ?: t.key
        val key = t.key?.key
        if (!cancel) {
            if (t.inBody) { if (!t.moved) tapBody(x, y) }
            else if (t.cell >= 0 && y < stripH) {
                stripCells().getOrNull(t.cell)?.act?.invoke()
            } else if (key != null) {
                if (t.long && alts.isNotEmpty()) {
                    alts.getOrNull(altSel)?.let { ime.type(it) }
                } else if (!t.long && !t.swiped) act(key, t.key!!)
            }
        }
        if (alts.isNotEmpty() && touches.values.none { it.long }) alts = emptyList()
        invalidate()
    }

    private fun finishGesture(t: Touch) {
        val centers = HashMap<Char, Pair<Float, Float>>()
        var wsum = 0f; var cnt = 0
        for (row in placed) for (p in row) {
            val k = p.key
            if (k.kind == CHAR && k.label.length == 1 && k.label[0] in 'a'..'z') {
                centers[k.label[0]] = p.vis.centerX() to p.vis.centerY(); wsum += p.hit.width(); cnt++
            }
        }
        if (cnt == 0) return
        ime.refresh()
        val found = ime.dict.swipe(t.pts, centers, wsum / cnt, ime.prevWord)
        if (found.isNotEmpty()) ime.gesture(found)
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
                "user" -> if (ime.page == Page.USER) Page.SYM1 else Page.USER
                "sym1" -> Page.SYM1
                "sym2" -> Page.SYM2
                else -> if (ime.kind == Kind.NUMBER || ime.kind == Kind.PHONE) Page.NUM else Page.LETTERS
            })
            EMOJI -> ime.goPage(Page.EMOJI)
            CLIP -> ime.goPage(Page.CLIP)
            CAT -> { cat = key.id.substring(4).toInt(); scrollY = 0f }
            CLEAR -> Clips.clearUnpinned()
            TAB -> ime.goPage(Page.valueOf(key.id.substring(4)))
            SOURCE -> ime.cycleSource()
            NEXT_PACK -> ime.nextPack()
            ADD_PACK -> ime.managePacks()
            WEB_BACK -> ime.webBack()
            EDIT -> {}
            SNIP -> ime.paste(key.id)
            GOTO -> ime.goPage(when (key.id.substring(3)) {
                "tools" -> Page.TOOLS; "settings" -> Page.SETTINGS; "edit" -> Page.EDIT
                "gif" -> Page.GIF; "sticker" -> Page.STICKER; else -> Page.IMAGE
            })
            BACK -> {}
        }
    }

    private fun tapBody(x: Float, y: Float) {
        if (ime.page == Page.EMOJI) {
            val list = if (cat == 0) Emoji.recents else Emoji.cats().getOrNull(cat - 1)?.list ?: return
            val cw = vw / 8f
            val col = (x / cw).toInt().coerceIn(0, 7)
            val row = ((y - bodyTop + scrollY) / cw).toInt()
            list.getOrNull(row * 8 + col)?.let { ime.emoji(it) }
        } else if (ime.page.isMedia) {
            val cw = vw / mediaCols
            val col = (x / cw).toInt().coerceIn(0, mediaCols - 1)
            val row = ((y - bodyTop + scrollY) / cw).toInt()
            val item = Media.items.getOrNull(row * mediaCols + col)
            if (item != null) { haptic(); ime.sendMedia(item) }
            else if (Media.items.isEmpty()) Media.load(context, ime.page, ime.query(ime.page), skin)
        } else if (ime.page == Page.SETTINGS || ime.page == Page.TOOLS) {
            val col = (x / (vw / optionCols)).toInt().coerceIn(0, optionCols - 1)
            val row = ((y - bodyTop + scrollY) / unit).toInt()
            options().getOrNull(row * optionCols + col)?.let { haptic(); it.on(); invalidate() }
        } else {
            val items = Clips.visible()
            val i = ((y - bodyTop + scrollY) / clipRowH()).toInt()
            val clip = items.getOrNull(i) ?: return
            if (x > vw - clipRowH()) Clips.togglePin(clip) else ime.paste(clip.text)
        }
    }
}
