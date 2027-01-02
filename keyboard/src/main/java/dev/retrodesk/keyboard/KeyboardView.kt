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
import android.os.SystemClock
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
private const val KAO_ADD = 22
private const val KAO = 23
private const val FLICK = 24
private const val MARK = 25
private const val LANG = 26
private const val SNIP_ADD = 27
private val WIDTH = Regex("^(.+)\\*(\\d+(?:\\.\\d+)?)$")

/** Letter rows for each layout. */
private val LAYOUTS = mapOf(
    "qwerty" to listOf("qwertyuiop", "asdfghjkl", "zxcvbnm"),
    "qwertz" to listOf("qwertzuiop", "asdfghjkl", "yxcvbnm"),
    "azerty" to listOf("azertyuiop", "qsdfghjklm", "wxcvbn"),
    "dvorak" to listOf("pyfgcrl", "aoeuidhtns", "qjkxbmwvz"),
    "colemak" to listOf("qwfpgjluy", "arstdhneio", "zxcvbkm"),
)

/** Something that can sit on the toolbar or in the Tools page, drawn with an [icon] or a few characters. */
private class Tool(val id: String, val name: String, val hint: String, val icon: String?, val glyph: String, val run: () -> Unit)

/** One tile of the quick settings page. */
private class Opt(val name: String, val value: String, val on: () -> Unit)

private class Key(val id: String, val label: String, val w: Float = 1f, val kind: Int = CHAR, val alts: String = "")
private class Placed(val key: Key, val vis: RectF, val hit: RectF)
private class Cell(
    val r: RectF, val text: String, val act: (() -> Unit)?, val icon: String? = null,
    /** The toolbar entry this is, if any; [full] is its unclipped place while the strip is scrolled. */
    val tool: String? = null, val full: RectF = r, val scrolls: Boolean = false, val selected: Boolean = false,
)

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

/** Accents put first when typing Spanish. */
private val SPANISH_ALTS = mapOf('a' to "á", 'e' to "é", 'i' to "í", 'o' to "ó", 'u' to "úü")

private const val DEFAULT_SYMBOLS = "© ® ™ ° ± × ÷ ≠ ≈ ∞\n€ £ ¥ ¢ ₹ ₩ ₿ § ¶ •\n← → ↑ ↓ ↔ ✓ ✗ ★ ♥ …\nα β γ δ π Σ Ω µ √ ∑"
/** Keys that can take a colour of their own, and which of them are not letters. */
private val FUNCTION_KEYS = intArrayOf(SHIFT, BACK, PAGE, MOD, PC, FN, EMOJI, CLIP, LANG)
private val TINTED = intArrayOf(CHAR, SPACE, FLICK, ENTER) + FUNCTION_KEYS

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
        var tool: String? = null
        var scrolls = false
        var dragging = false
        var plen = 0f
        val pts = ArrayList<Float>()
        var run: Runnable? = null
        /** Already typed because another finger came down. */
        var done = false
        var speed = 0f
        var at = 0L
    }
    /** Keys just let go, fading out. */
    private class Fade(val key: Placed, val at: Long, val x: Float, val y: Float)
    private val fades = ArrayList<Fade>()
    private val scroller = android.widget.OverScroller(ime)
    private var fitSoon = 0L
    private var fitLast = 0L
    private val touches = HashMap<Int, Touch>()
    private var lastShiftTap = 0L
    private val lastModTap = LongArray(3)

    private val skin get() = ime.skin

    /** How far the toolbar or the kaomoji tabs are scrolled, and where they sit. */
    private var stripScroll = 0f
    private var stripMax = 0f
    private var toolLeft = 0f
    private var toolWidth = 0f
    private var dragId: String? = null
    private var dragX = 0f
    private var dragY = 0f
    private var kaoTab = ""

    /** Candidates changed, so the strip starts from the left again. */
    fun resetStrip() { stripScroll = 0f }

    /** Scrolls the strip so candidate [i] is in view. */
    fun showCandidate(i: Int) { stripScroll = (i * toolWidth - toolWidth).coerceIn(0f, stripMax) }

    private val flickBoard get() = ime.lang == "ja" && ime.page == Page.LETTERS && ime.search == null

    /** Which way the finger has gone from a flick key: 0 nowhere, then left, up, right, down. */
    private fun flickDir(t: Touch): Int {
        val dx = t.x - t.x0; val dy = t.y - t.y0
        if (hypot(dx, dy) < 16 * d) return 0
        return if (abs(dx) > abs(dy)) (if (dx < 0) 1 else 3) else (if (dy < 0) 2 else 4)
    }
    private val unit get() = 46f * d * skin.scale
    private val usingCustom get() = skin.layout == "custom" && skin.customLayout.isNotEmpty()
    /** Rows on the letters page; other pages share its height. */
    private val baseRows get() = if (ime.lang == "ja") 4 else (if (usingCustom) skin.customLayout.size else if (skin.numbers) 5 else 4) +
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
        icons.reload()
        snippets = Snippets.all(context)
        if (!keepScroll) { scrollY = 0f; cat = 0; stripScroll = 0f; dragId = null }
        if (kaoTab.isEmpty()) kaoTab = if (Kaomoji.recents(context).isEmpty()) "happy" else "recent"
        alts = emptyList()
        fades.clear(); scroller.forceFinished(true); painter.clear()
        fitSoon = SystemClock.uptimeMillis() + 1500
        postInvalidateDelayed(300)
        KeyPainter.letters(text, skin, d)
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
        val rows = baseRows + if (ime.webImages) 3f else if (ime.page.isMedia || ime.page == Page.SETTINGS || ime.page == Page.TOOLS || ime.page == Page.KAOMOJI) 1.5f else 0f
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

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { fitSoon = SystemClock.uptimeMillis() + 1500; fades.clear(); layoutKeys(); syncWeb() }

    // ---- Pages ------------------------------------------------------------------------------

    private fun altsFor(c: Char): String = ((skin.customAlts[c] ?: "") + (if (ime.lang == "es") SPANISH_ALTS[c] ?: "" else "") + (ALTS[c] ?: "")).toList().distinct().joinToString("")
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
            Key(sep, sep, 1f, CHAR, altsFor(sep[0])),
        ) + (if (ime.languages.size > 1 && !onSym) listOf(Key("lang", "", 1f, LANG)) else emptyList()) + listOf(
            Key("space", "", (if (onSym) 0.75f else 1f) * skin.spaceWidth, SPACE), k("."), Key("enter", "", 1.4f, ENTER),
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
                "lang" -> Key("lang", "", w, LANG)
                "left", "right", "up", "down" -> Key(n, "", w, EDIT)
                "home", "end", "copy", "cut", "paste", "undo", "redo", "all" -> Key(n, n.replaceFirstChar { it.uppercase() }, w, EDIT)
                "tab", "esc", "del" -> Key(n, n.replaceFirstChar { it.uppercase() }, w, PC)
                "ctrl" -> Key("m0", "Ctrl", w, MOD)
                "alt" -> Key("m1", "Alt", w, MOD)
                "win" -> Key("m2", "Win", w, MOD)
                "tools", "settings", "edit", "gif", "sticker", "image", "kaomoji" -> Key("go:$n", n.replaceFirstChar { it.uppercase() }, w, GOTO)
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
        val pcOn = skin.pc && !flickBoard && !ime.page.isBody && ime.page != Page.EDIT && ime.search == null
        if (pcOn) out.add(pcRow())
        when (ime.page) {
            Page.NUM -> {
                val phone = ime.kind == Kind.PHONE
                out.add(row("123") + Key("back", "", 1f, BACK))
                out.add(row("456") + Key("space", "", 1f, SPACE))
                out.add(row("789") + Key("enter", "", 1f, ENTER))
                out.add(if (phone) row("*0#+") else row(",0.-"))
            }
            Page.LETTERS -> if (flickBoard) {
                fun f(c: String) = Key("flick:$c", c, 1.25f, FLICK, Kana.FLICK.getValue(c))
                out.add(listOf(Key("sym", "?123", 1f, PAGE), f("あ"), f("か"), f("さ"), Key("back", "", 1f, BACK)))
                out.add(listOf(Key("left", "", 1f, EDIT), f("た"), f("な"), f("は"), Key("right", "", 1f, EDIT)))
                out.add(listOf(Key("emoji", "", 1f, EMOJI), f("ま"), f("や"), f("ら"), Key("space", "", 1f, SPACE)))
                out.add(listOf(Key("lang", "", 1f, LANG), Key("mark", "゛゜小", 1.25f, MARK), f("わ"), f("、"), Key("enter", "", 1f, ENTER)))
            } else if (usingCustom) {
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
                out.add(padded(if (ime.lang == "es" && set[1].length < 10 && 'ñ' !in set[1]) set[1] + "ñ" else set[1]))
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
                out.add(listOf(Key("abc", "ABC", 1.5f, PAGE), Key("kao", "^_^", 1.3f, KAO), Key("cat:0", "🕒", 1f, CAT)) +
                    cats.indices.map { Key("cat:${it + 1}", cats[it].icon, 1f, CAT) } + Key("back", "", 1.5f, BACK))
            }
            Page.SNIPPETS -> out.add(listOf(Key("abc", "ABC", 1.5f, PAGE), Key("", "", 2f, SPACER), Key("sadd", "+", 1.5f, SNIP_ADD), Key("", "", 2f, SPACER), Key("back", "", 1.5f, BACK)))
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
            Page.KAOMOJI -> out.add(listOf(Key("abc", "ABC", 1.5f, PAGE), Key("", "", 2f, SPACER), Key("kadd", "+", 1.5f, KAO_ADD), Key("", "", 2f, SPACER), Key("back", "", 1.5f, BACK)))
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
        // Asking the system where we are is too slow for every frame.
        val now = SystemClock.uptimeMillis()
        if (now < fitSoon || now - fitLast > 500) { fitLast = now; checkFit() }
        if (scroller.computeScrollOffset()) { scrollY = scroller.currY.toFloat(); postInvalidateOnAnimation() }
        painter.backdrop(c, s, width.toFloat(), height.toFloat())
        val picture = background
        if (picture != null) {
            // Fill the keyboard, cropping the picture evenly.
            val scale = maxOf(width.toFloat() / picture.width, height.toFloat() / picture.height)
            val pw = picture.width * scale; val ph = picture.height * scale
            rf.set((width - pw) / 2, (height - ph) / 2, (width + pw) / 2, (height + ph) / 2)
            c.drawBitmap(picture, null, rf, null)
            val dim = (s.opt("look.dim", "").toIntOrNull() ?: 0).coerceIn(0, 80)
            if (dim > 0) c.drawColor(dim * 255 / 100 shl 24)
        }
        c.save(); c.translate(ox, 0f)
        drawStrip(c)
        when {
            ime.page == Page.EMOJI -> drawEmoji(c)
            ime.page == Page.CLIP -> drawClips(c)
            ime.page == Page.SNIPPETS -> drawSnippets(c)
            ime.page.isMedia -> drawMedia(c)
            ime.page == Page.SETTINGS || ime.page == Page.TOOLS -> drawOptions(c)
            ime.page == Page.KAOMOJI -> drawKaomoji(c)
        }
        val pressedKeys = touches.values.mapNotNull { if (!it.done && (!it.long || alts.isEmpty())) it.key else null }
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
            // A shrinking key dips while held and grows back as it fades.
            val shrink = if (s.fx != "shrink") 1f else KeyFx.scale(s.fx, if (pressed) 1f else
                fades.lastOrNull { it.key === p }?.let { (1f - (now - it.at) / maxOf(1, s.fxMs).toFloat()).coerceIn(0f, 1f) } ?: 0f)
            if (shrink != 1f) { c.save(); c.scale(shrink, shrink, p.vis.centerX(), p.vis.centerY()) }
            var tint: Int? = null
            if (s.borders || pressed || on) {
                tint = if (on || key.kind !in TINTED) null else painter.tint(
                    s, key.kind == ENTER, key.kind in FUNCTION_KEYS,
                    p.vis.centerX() / maxOf(1f, vw), (p.vis.centerY() - stripH) / maxOf(1f, height - nav - stripH),
                )
                val faded = (background != null || s.opt("look.c_back2", "").isNotEmpty()) && s.keyAlpha < 100 && !pressed && !on
                if (faded) c.saveLayerAlpha(p.vis, s.keyAlpha * 255 / 100)
                drawKey(c, p.vis, pressed, on, tint)
                if (faded) c.restore()
            }
            drawKeyFace(c, p, on, if (s.borders || pressed || on) painter.face(p.vis, s, d, pressed) else p.vis, tint)
            if (shrink != 1f) c.restore()
        }
        if (fades.isNotEmpty()) {
            fades.removeAll { now - it.at >= s.fxMs }
            val colour = KeyFx.colour(s.fxColour, s.c("selection"))
            for (f in fades) KeyFx.release(c, f.key.vis, s.fx, 1f - (now - f.at) / s.fxMs.toFloat(), colour, painter.radius(f.key.vis, s, d), f.x, f.y, d, paint)
            if (fades.isNotEmpty()) postInvalidateOnAnimation()
        }
        for (t in touches.values) if (t.gesture && t.pts.size >= 4 && s.trail > 0) {
            path.reset(); path.moveTo(t.pts[0], t.pts[1])
            var i = 2
            while (i < t.pts.size) { path.lineTo(t.pts[i], t.pts[i + 1]); i += 2 }
            paint.style = Paint.Style.STROKE; paint.strokeWidth = s.trail * d; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
            paint.shader = null; paint.color = (KeyFx.colour(s.trailColour, s.c("selection")) and 0x00FFFFFF) or 0xB0000000.toInt()
            c.drawPath(path, paint); paint.style = Paint.Style.FILL
        }
        if (s.popup && !ime.password && alts.isEmpty()) for (t in touches.values) {
            val p = t.key ?: continue
            if (p.key.kind != CHAR || t.done || t.gesture || t.long || p.vis.top - p.vis.height() < 0f) continue
            val up = KeyFx.popup(p.vis, s.popupSize, d)
            drawKey(c, up, pressed = false, on = false)
            val ch = if (ime.shift > 0 && p.key.label[0].isLetter()) p.key.label.uppercase() else p.key.label
            label(c, ch, up.centerX(), up.centerY(), up, s.c("text"), 0.55f)
        }
        for (t in touches.values) if (!t.done && t.key?.key?.kind == FLICK) drawFlick(c, t)
        drawDrag(c)
        c.restore()
    }

    private val painter = KeyPainter()

    /** The five kana around a held flick key, with the one the finger points at lit. */
    private fun drawFlick(c: Canvas, t: Touch) {
        val p = t.key ?: return
        val set = p.key.alts
        val w = p.vis.width() * 0.7f; val h = p.vis.height() * 0.85f
        val at = flickDir(t)
        val spots = listOf(0f to 0f, -1f to 0f, 0f to -1f, 1f to 0f, 0f to 1f)
        spots.forEachIndexed { i, (dx, dy) ->
            if (i >= set.length) return@forEachIndexed
            val x = (p.vis.centerX() + dx * w).coerceIn(w / 2, vw - w / 2)
            val y = (p.vis.centerY() + dy * h).coerceIn(h / 2, height - h / 2)
            val box = RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
            drawKey(c, box, pressed = false, on = i == at)
            label(c, set[i].toString(), x, y, box, skin.c(if (i == at) "selectionText" else "text"), 0.45f)
        }
    }

    private fun drawKey(c: Canvas, r: RectF, pressed: Boolean, on: Boolean, tint: Int? = null) = painter.key(c, r, skin, d, pressed, on, tint)

    private fun edges(c: Canvas, r: RectF, w: Float, tl: Int, br: Int) = painter.edges(c, r, w, tl, br)

    private fun drawKeyFace(c: Canvas, p: Placed, on: Boolean, r: RectF, tint: Int?) {
        val s = skin
        val key = p.key
        val col = if (on) s.c("selectionText") else tint?.let { KeyPainter.readable(it) } ?: s.c("text")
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
            }, cx, cy, ic, col, false, false)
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
            KAO_ADD, KAO, SNIP_ADD -> label(c, key.label, cx, cy, r, col, 0.36f)
            FLICK -> label(c, key.label, cx, cy, r, col, 0.42f)
            MARK -> label(c, key.label, cx, cy, r, col, 0.28f)
            LANG -> label(c, when (ime.lang) { "es" -> "ES"; "ja" -> "あ"; else -> "EN" }, cx, cy, r, col, 0.3f)
            SNIP, GOTO -> label(c, key.label.take(8), cx, cy, r, col, if (key.label.length > 4) 0.24f else 0.3f)
            EDIT -> when (key.id) {
                "left", "right", "up", "down" -> icon(c, key.id, cx, cy, ic * 0.6f, col, true, false)
                else -> label(c, key.label, cx, cy, r, col, 0.3f)
            }
            SPACE -> if (flickBoard) label(c, if (ime.kana.isEmpty()) "空白" else "変換", cx, cy, r, col, 0.28f)
            else if (ime.page != Page.NUM) {
                paint.style = Paint.Style.FILL; paint.color = if (tint != null) col else s.c("muted")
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
                    text.textSize = r.height() * 0.2f; text.color = if (tint != null) col else skin.c("muted")
                    c.drawText(key.alts.take(1), r.right - r.width() * 0.2f, r.top + r.height() * 0.27f, text)
                }
            }
        }
    }

    private fun label(c: Canvas, t: String, cx: Float, cy: Float, r: RectF, col: Int, size: Float) {
        text.textSize = r.height() * size * skin.text * KeyPainter.letterScale(skin)
        text.color = col
        c.drawText(t, cx, cy - (text.ascent() + text.descent()) / 2f, text)
    }

    private val icons = IconPainter(context)

    private fun icon(c: Canvas, kind: String, cx: Float, cy: Float, s: Float, col: Int, filled: Boolean, solid: Boolean) =
        icons.draw(c, kind, cx, cy, s, col, filled, solid)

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
        val pressedCell = touches.values.firstOrNull { it.cell >= 0 && !it.inBody && !it.moved }?.cell ?: -1
        var altIdx = 0
        stripCells().forEachIndexed { i, cell ->
            val hot = cell.selected || (i == pressedCell && cell.act != null) || (alts.isNotEmpty() && cell.icon == null && altIdx++ == altSel)
            c.save()
            if (cell.scrolls) c.clipRect(cell.r)
            val box = cell.full
            if (hot) { paint.style = Paint.Style.FILL; paint.color = s.c("selection"); c.drawRect(box, paint) }
            val fg = if (hot) s.c("selectionText") else s.c("text")
            val tool = cell.tool?.let { tool(it) }
            if (tool != null) {
                if (tool.id != dragId) toolFace(c, tool, box.centerX(), box.centerY(), stripH * 0.17f, fg)
            } else if (cell.icon != null) icon(c, cell.icon, box.centerX(), box.centerY(), stripH * 0.17f, if (cell.icon == "lock") s.c("muted") else fg, false, false)
            else {
                text.textSize = stripH * (if (cell.scrolls) 0.34f else 0.42f)
                text.color = fg
                val avail = box.width() - 8 * d
                val label = TextUtils.ellipsize(cell.text, android.text.TextPaint(text), avail, TextUtils.TruncateAt.END).toString()
                c.drawText(label, box.centerX(), box.centerY() - (text.ascent() + text.descent()) / 2f, text)
            }
            c.restore()
        }
    }

    private fun toolFace(c: Canvas, tool: Tool, cx: Float, cy: Float, size: Float, col: Int) {
        if (icons.own(c, tool.icon ?: tool.id, cx, cy, size, col)) return
        if (tool.icon != null) { icon(c, tool.icon, cx, cy, size, col, false, false); return }
        paint.style = Paint.Style.FILL
        text.textSize = size * (if (tool.glyph.length > 3) 1.6f else 2.1f)
        text.color = col
        c.drawText(tool.glyph, cx, cy - (text.ascent() + text.descent()) / 2f, text)
    }

    /** The picked-up tool under the finger, and where it would land. */
    private fun drawDrag(c: Canvas) {
        val tool = dragId?.let { tool(it) } ?: return
        val over = dragY < stripH * 1.5f
        if (over) {
            val at = toolLeft + dropIndex() * toolWidth - stripScroll
            paint.style = Paint.Style.FILL; paint.shader = null; paint.color = skin.c("selection")
            c.drawRect(at - 2 * d, 2 * d, at + 2 * d, stripH - 2 * d, paint)
        }
        val half = stripH * 0.65f
        val cy = maxOf(half, dragY - half * 1.4f)
        rf.set(dragX - half, cy - half, dragX + half, cy + half)
        drawKey(c, rf, pressed = false, on = false)
        toolFace(c, tool, dragX, cy, stripH * 0.2f, skin.c("text"))
        text.textSize = stripH * 0.3f; text.color = skin.c("text")
        c.drawText(if (over) tool.name else "${tool.name} → Tools", dragX.coerceIn(vw * 0.2f, vw * 0.8f), cy + half + stripH * 0.35f, text)
    }

    private fun allowed(id: String) = !(skin.secure && (id == "voice" || id == "gif" || id == "sticker" || id == "image" || id == "packs"))

    private fun toolbarIds() = skin.toolbar.distinct().filter { allowed(it) && tool(it) != null }

    private fun dropIndex(): Int {
        if (toolWidth <= 0f) return 0
        val count = toolbarIds().size
        return ((dragX - toolLeft + stripScroll) / toolWidth + 0.5f).toInt().coerceIn(0, count)
    }

    /** Puts the dragged tool on the toolbar, or takes it off. */
    private fun drop(id: String) {
        val full = skin.toolbar.distinct().filter { it != id && tool(it) != null }.toMutableList()
        if (dragY < stripH * 1.5f) {
            val shown = full.filter { allowed(it) }
            var i = dropIndex()
            // Taking the tool out of an earlier slot moves the target one to the left.
            val was = toolbarIds().indexOf(id)
            if (was in 0 until i) i--
            if (i < shown.size) full.add(full.indexOf(shown[i]), id) else full.add(id)
        }
        ime.setToolbar(full)
    }

    /** Lays out equal cells that scroll sideways when they do not fit. */
    private fun scrollingCells(out: ArrayList<Cell>, left: Float, right: Float, top: Float, bot: Float, count: Int, minW: Float, make: (Int, RectF, RectF) -> Cell) {
        toolLeft = left
        if (count == 0) { toolWidth = minW; stripMax = 0f; stripScroll = 0f; return }
        val cw = maxOf(minW, (right - left) / count)
        toolWidth = cw
        stripMax = maxOf(0f, cw * count - (right - left))
        stripScroll = stripScroll.coerceIn(0f, stripMax)
        for (i in 0 until count) {
            val x = left + i * cw - stripScroll
            if (x + cw <= left || x >= right) continue
            out.add(make(i, RectF(maxOf(x, left), top, minOf(x + cw, right), bot), RectF(x, top, x + cw, bot)))
        }
    }

    private fun toolCells(out: ArrayList<Cell>, left: Float, right: Float, top: Float, bot: Float) {
        val ids = toolbarIds()
        scrollingCells(out, left, right, top, bot, ids.size, stripH * 1.1f) { i, r, full ->
            Cell(r, "", { tool(ids[i])?.run?.invoke() }, tool = ids[i], full = full, scrolls = true)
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
            out.add(Cell(RectF(left, top, right, bot), if (q.isEmpty()) if (ime.searchPage == Page.KAOMOJI) "Search kaomoji" else "Search ${Media.sourceName(ime.searchPage, skin)}" else "$q|", null))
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
        val said = ime.voice.heard
        if (said != null && alts.isEmpty()) {
            out.add(Cell(RectF(left, top, right - stripH, bot), said.ifEmpty { "Listening…" }, { ime.voice.stop() }))
            out.add(Cell(RectF(right - stripH, top, right, bot), "", { ime.voice.stop() }, "close"))
            return finish()
        }
        if (ime.kana.isNotEmpty() && ime.page == Page.LETTERS && alts.isEmpty()) {
            val list = ime.candidates
            scrollingCells(out, left, right, top, bot, list.size, stripH * 2.2f) { i, r, full ->
                Cell(r, list[i].text, { ime.pickCandidate(i) }, full = full, scrolls = true, selected = i == ime.chosen)
            }
            return finish()
        }
        if (ime.page == Page.SETTINGS) {
            out.add(Cell(RectF(left, top, right, bot), "Quick settings", null))
            return finish()
        }
        // The Tools page shows the toolbar itself, so tools can be dragged between the two.
        if (ime.page == Page.TOOLS) {
            if (toolbarIds().isEmpty()) out.add(Cell(RectF(left, top, right, bot), "Drag tools here", null))
            toolCells(out, left, right, top, bot)
            return finish()
        }
        if (ime.page == Page.KAOMOJI) {
            right -= stripH
            val searching = ime.query(Page.KAOMOJI).isNotBlank()
            scrollingCells(out, left, right, top, bot, Kaomoji.TABS.size, stripH * 1.9f) { i, r, full ->
                val (id, name) = Kaomoji.TABS[i]
                Cell(r, name, { ime.clearQuery(Page.KAOMOJI); kaoTab = id; scrollY = 0f }, full = full, scrolls = true, selected = !searching && id == kaoTab)
            }
            out.add(Cell(RectF(right, top, right + stripH, bot), "", { ime.startSearch() }, "search"))
            return finish()
        }
        val clip = if (ime.page == Page.LETTERS) Clips.newest(120_000) else null
        val idle = alts.isEmpty() && ime.gestureAlts.isEmpty() && ime.suggestions.isEmpty() && (clip == null || ime.page == Page.CLIP)
        if (skin.toolsOn && alts.isEmpty()) {
            if (!idle && dragId == null) {
                out.add(Cell(RectF(left, top, left + stripH * 0.9f, bot), "", { ime.showTools = !ime.showTools; invalidate() }, "tools"))
                left += stripH * 0.9f
            }
            if (idle || ime.showTools || dragId != null) {
                // The way into the Tools page stays put; everything else can be moved.
                out.add(Cell(RectF(left, top, left + stripH, bot), "", { ime.goPage(Page.TOOLS) }, "kit"))
                toolCells(out, left + stripH, right, top, bot)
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

    private fun tool(id: String): Tool? = allTools.firstOrNull { it.id == id }

    private val allTools: List<Tool> by lazy {
        fun stamp(pattern: String) = java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault()).format(java.util.Date())
        fun page(id: String, name: String, icon: String?, p: Page, glyph: String = "") = Tool(id, name, "", icon, glyph) { ime.goPage(p) }
        fun change(id: String, name: String, hint: String, glyph: String, f: (String) -> String) = Tool(id, name, hint, null, glyph) { ime.transform(f) }
        fun act(id: String, name: String, hint: String, glyph: String, f: () -> Unit) = Tool(id, name, hint, null, glyph, f)
        listOf(
            Tool("voice", "Voice", "", "mic", "") { ime.startVoice() },
            page("snippets", "Snippets", null, Page.SNIPPETS, "Snip"),
            page("kaomoji", "Kaomoji", null, Page.KAOMOJI, "^_^"),
            page("emoji", "Emoji", "smile", Page.EMOJI),
            page("clip", "Clipboard", "clip", Page.CLIP),
            page("gif", "GIFs", "gif", Page.GIF),
            page("sticker", "Stickers", "sticker", Page.STICKER),
            page("image", "Images", "image", Page.IMAGE),
            page("edit", "Editing", "edit", Page.EDIT),
            page("settings", "Settings", "gear", Page.SETTINGS),
            Tool("incognito", "Incognito", "", "incognito", "") { ime.toggleIncognito() },
            page("numpad", "Number pad", null, Page.NUM, "123"),
            change("upper", "UPPER", "word or selection", "AA") { it.uppercase() },
            change("lower", "lower", "word or selection", "aa") { it.lowercase() },
            change("title", "Title", "word or selection", "Aa") { s -> s.lowercase().split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } } },
            change("quote", "\"Quote\"", "wrap", "\"\"") { "\"$it\"" },
            change("bracket", "(Bracket)", "wrap", "( )") { "($it)" },
            change("reverse", "Reverse", "", "⇄") { it.reversed() },
            change("sort", "Sort lines", "selection", "A↓") { it.lines().sortedBy { l -> l.lowercase() }.joinToString("\n") },
            change("unique", "No repeats", "selection", "1×") { it.lines().distinct().joinToString("\n") },
            change("trim", "Trim", "selection", "Trim") { it.lines().joinToString("\n") { l -> l.trim().replace(Regex(" {2,}"), " ") } },
            act("date", "Date", "", "Date") { ime.insert(stamp("yyyy-MM-dd")) },
            act("time", "Time", "", "Time") { ime.insert(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date())) },
            act("datetime", "Date + time", "", "D+T") { ime.insert(stamp("yyyy-MM-dd HH:mm")) },
            act("password", "Password", "16 characters", "***") {
                val set = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789!@#%^&*-_=+?"
                val rnd = java.security.SecureRandom()
                ime.insert((1..16).map { set[rnd.nextInt(set.length)] }.joinToString(""))
            },
            act("uuid", "UUID", "", "ID") { ime.insert(java.util.UUID.randomUUID().toString()) },
            act("random", "Random", "1 to 100", "1-99") { ime.insert((1..100).random().toString()) },
            act("count", "Count", "words", "#w") { ime.countWords() },
            act("layout", "Edit layout", "", "Keys") { ime.editLayout() },
            Tool("themes", "Themes", "", "palette", "") { ime.customize() },
            act("packs", "Sticker packs", "", "Pks") { ime.managePacks() },
        )
    }

    /** The Tools page holds whatever is not on the toolbar. */
    private fun menuTools(): List<Tool> {
        val onBar = toolbarIds()
        return allTools.filter { it.id !in onBar && allowed(it.id) }
    }

    private fun tools(): List<Opt> = menuTools().map { Opt(it.name, it.hint, it.run) }

    // ---- Kaomoji ----------------------------------------------------------------------------

    private fun kaoList(): List<String> {
        val q = ime.query(Page.KAOMOJI)
        return if (q.isNotBlank()) Kaomoji.search(context, q) else Kaomoji.list(context, kaoTab)
    }

    /** Faces packed into rows by their width, in scrolling-area coordinates. */
    private fun kaoCells(): List<Pair<RectF, String>> {
        text.textSize = unit * 0.3f
        val rh = unit * 0.85f
        var x = 0f; var y = 0f
        val rows = ArrayList<ArrayList<Pair<RectF, String>>>()
        var row = ArrayList<Pair<RectF, String>>()
        for (face in kaoList()) {
            val w = minOf(vw, maxOf(vw / 4f, text.measureText(face) + 20 * d))
            if (x + w > vw + 1 && row.isNotEmpty()) { rows.add(row); row = ArrayList(); x = 0f; y += rh }
            row.add(RectF(x, y, x + w, y + rh) to face)
            x += w
        }
        if (row.isNotEmpty()) rows.add(row)
        return rows.flatten()
    }

    private fun drawKaomoji(c: Canvas) {
        val cells = kaoCells()
        c.save(); c.clipRect(0f, bodyTop, vw, bodyBottom)
        val g = skin.gap * d / 2
        if (cells.isEmpty()) {
            text.textSize = 13 * d; text.color = skin.c("muted")
            val empty = when {
                ime.query(Page.KAOMOJI).isNotBlank() -> "Nothing found"
                kaoTab == "fav" -> "Hold a face to add it here"
                kaoTab == "mine" -> "Press + to add your own"
                else -> "Nothing yet"
            }
            c.drawText(empty, vw / 2, (bodyTop + bodyBottom) / 2, text)
        }
        for ((r, face) in cells) {
            val y = bodyTop + r.top - scrollY
            if (y > bodyBottom || y + r.height() < bodyTop) continue
            val tile = RectF(r.left + g, y + g, r.right - g, y + r.height() - g)
            drawKey(c, tile, pressed = false, on = false)
            text.textSize = unit * 0.3f; text.color = skin.c("text")
            val wide = text.measureText(face)
            if (wide > tile.width() - 4 * d) text.textSize *= (tile.width() - 4 * d) / wide
            c.drawText(face, tile.centerX(), tile.centerY() - (text.ascent() + text.descent()) / 2f, text)
        }
        c.restore()
    }

    private fun kaoAt(x: Float, y: Float) = kaoCells().firstOrNull { it.first.contains(x, y - bodyTop + scrollY) }?.second

    private fun options(): List<Opt> {
        if (ime.page == Page.TOOLS) return tools()
        val s = skin
        fun cycle(name: String, key: String, cur: String, choices: List<Pair<String, String>>): Opt {
            val i = choices.indexOfFirst { it.first == cur }
            val label = choices.getOrNull(i)?.second ?: cur
            return Opt(name, label) { ime.setOption(key, choices[(i + 1) % choices.size].first) }
        }
        fun toggle(name: String, key: String, on: Boolean) = Opt(name, if (on) "On" else "Off") { ime.setOption(key, if (on) "0" else "1") }
        fun language(name: String, l: String) = Opt(name, if (l in ime.languages) "On" else "Off") { ime.toggleLanguage(l) }
        return listOf(
            language("English", "en"), language("Español", "es"), language("日本語", "ja"),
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
            Opt("Key layout", "Edit") { ime.editLayout() },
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

    private var snippets: List<Snippets.Snippet> = emptyList()

    private fun drawSnippets(c: Canvas) {
        val w = vw
        c.save(); c.clipRect(0f, bodyTop, w, bodyBottom)
        val rh = clipRowH()
        if (snippets.isEmpty()) {
            text.textSize = 13 * d; text.color = skin.c("muted")
            c.drawText("Press + to save some text", w / 2, (bodyTop + bodyBottom) / 2, text)
        }
        snippets.forEachIndexed { i, s ->
            val y = bodyTop + i * rh - scrollY
            if (y > bodyBottom || y + rh < bodyTop) return@forEachIndexed
            paint.style = Paint.Style.FILL; paint.color = skin.c("shadow"); c.drawRect(8 * d, y + rh - 1, w - 8 * d, y + rh, paint)
            text.textAlign = Paint.Align.LEFT; text.textSize = rh * 0.34f; text.color = skin.c("text")
            val shown = if (s.name.isEmpty()) s.text else "${s.name}: ${s.text}"
            val t = TextUtils.ellipsize(shown.replace('\n', ' '), android.text.TextPaint(text), w - 24 * d, TextUtils.TruncateAt.END).toString()
            c.drawText(t, 12 * d, y + rh / 2 - (text.ascent() + text.descent()) / 2f, text)
            text.textAlign = Paint.Align.CENTER
        }
        c.restore()
    }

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

    @Suppress("DEPRECATION")
    private val vibrator by lazy { context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator }

    /** Types whatever other fingers are still resting on, so letters keep the order they were pressed in. */
    private fun rollOver() {
        if (alts.isNotEmpty()) return
        for (t in touches.values.toList()) {
            val p = t.key ?: continue
            val kind = p.key.kind
            if (t.done || t.long || t.gesture || t.dragging || t.swiped) continue
            if (kind != CHAR && kind != SPACE && kind != FLICK) continue
            t.run?.let { handler.removeCallbacks(it) }; t.run = null
            t.done = true
            fades.add(Fade(p, SystemClock.uptimeMillis(), t.x, t.y))
            if (kind == FLICK) p.key.alts.getOrNull(flickDir(t))?.let { ime.typeKana(it) }
            else act(p.key, p)
        }
    }

    private fun haptic() {
        if (skin.haptic) {
            val ms = skin.vibeMs
            if (ms > 0) runCatching {
                val v = vibrator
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
        else if (ime.page == Page.KAOMOJI) kaoCells().lastOrNull()?.first?.bottom ?: 0f
        else if (ime.page == Page.SNIPPETS) snippets.size * clipRowH()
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
        rollOver()
        val flinging = !scroller.isFinished
        scroller.forceFinished(true)
        val body = ime.page.isBody && y >= bodyTop && y < bodyBottom
        val t = if (y < stripH) Touch(null, cellAt(x, y), false, x, y)
        else if (body) Touch(null, -1, true, x, y)
        else Touch(keyAt(x, y), -1, false, x, y)
        touches[id] = t
        t.at = SystemClock.uptimeMillis()
        // A tap that stops a fling picks nothing.
        if (body && flinging) t.moved = true
        val key = t.key?.key
        if (key != null || t.cell >= 0) haptic()
        if (t.cell >= 0) {
            val cell = stripCells().getOrNull(t.cell)
            t.scrolls = cell?.scrolls == true
            t.tool = cell?.tool
        }
        if (body && ime.page == Page.TOOLS) {
            val col = (x / (vw / optionCols)).toInt().coerceIn(0, optionCols - 1)
            val row = ((y - bodyTop + scrollY) / unit).toInt()
            t.tool = menuTools().getOrNull(row * optionCols + col)?.id
        }
        t.tool?.let { picked ->
            val r = Runnable {
                if (dragId != null) return@Runnable
                t.long = true; t.dragging = true
                dragId = picked; dragX = t.x; dragY = t.y
                haptic(); invalidate()
            }
            t.run = r; handler.postDelayed(r, skin.longMs)
        }
        // Holding a clipboard entry opens it for editing.
        if (body && ime.page == Page.CLIP) Clips.visible().getOrNull(((y - bodyTop + scrollY) / clipRowH()).toInt())?.let { clip ->
            val r = Runnable { t.long = true; haptic(); ime.manageSnippets(clip.text) }
            t.run = r; handler.postDelayed(r, skin.longMs)
        }
        if (body && ime.page == Page.KAOMOJI) kaoAt(x, y)?.let { face ->
            val r = Runnable {
                t.long = true
                val added = Kaomoji.toggleFavorite(context, face)
                android.widget.Toast.makeText(context, if (added) "Added to favorites" else "Removed from favorites", android.widget.Toast.LENGTH_SHORT).show()
                haptic(); invalidate()
            }
            t.run = r; handler.postDelayed(r, skin.longMs)
        }
        if (key != null && key.kind == CHAR && key.label.length == 1 && key.label[0].isLetter() && ime.canSwipe && touches.values.count { !it.done } == 1) {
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
        if (t.done) return
        t.x = x; t.y = y
        if (abs(x - t.x0) > 8 * d || abs(y - t.y0) > 8 * d) t.moved = true
        if (t.dragging) {
            dragX = x; dragY = y
            // Nudge the toolbar along when held near an end.
            if (y < stripH * 1.5f) {
                if (x > vw - stripH * 2.5f) stripScroll = minOf(stripMax, stripScroll + 6 * d)
                else if (x < toolLeft + stripH * 0.6f) stripScroll = maxOf(0f, stripScroll - 6 * d)
            }
            invalidate(); return
        }
        if (t.scrolls && t.moved) {
            t.run?.let { handler.removeCallbacks(it) }; t.run = null
            if (!t.swiped) { t.swiped = true; t.lx = t.x0 }
            stripScroll = (stripScroll - (x - t.lx)).coerceIn(0f, stripMax)
            t.lx = x
            invalidate(); return
        }
        if (t.inBody) {
            if (t.moved && t.long) return
            if (t.moved) {
                t.run?.let { handler.removeCallbacks(it) }; t.run = null
                val max = bodyScrollMax()
                scrollY = (scrollY - (y - t.y0)).coerceIn(0f, max)
                // keep dragging relative to the new position
                val time = SystemClock.uptimeMillis()
                val nt = Touch(null, -1, true, x, y).also { it.moved = true; it.at = time }
                nt.speed = 0.4f * t.speed + 0.6f * ((t.y0 - y) * 1000f / maxOf(1L, time - t.at))
                touches[id] = nt
                invalidate()
            }
            return
        }
        // A flick key keeps the finger until it lifts.
        if (t.key?.key?.kind == FLICK) { invalidate(); return }
        if (t.swipeKey && !t.long) {
            if (touches.values.count { !it.done } > 1 && !t.gesture) t.swipeKey = false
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
        if (t.done) { invalidate(); return }
        t.key?.let { if (!cancel && !t.gesture) fades.add(Fade(it, SystemClock.uptimeMillis(), t.x, t.y)) }
        if (!cancel && skin.fling && t.inBody && t.moved && abs(t.speed) > 250 * d && SystemClock.uptimeMillis() - t.at < 90)
            scroller.fling(0, scrollY.toInt(), 0, t.speed.toInt(), 0, 0, 0, bodyScrollMax().toInt())
        if (t.dragging) {
            val picked = dragId
            dragId = null
            if (!cancel && picked != null && t.moved) { dragX = x; dragY = y; dragId = picked; drop(picked); dragId = null }
            invalidate(); return
        }
        if (t.gesture) {
            if (!cancel) finishGesture(t)
            invalidate(); return
        }
        if (t.swipeKey && !cancel) t.key = keyAt(x, y) ?: t.key
        val key = t.key?.key
        if (!cancel && key?.kind == FLICK) {
            t.x = x; t.y = y
            key.alts.getOrNull(flickDir(t))?.let { ime.typeKana(it) }
            invalidate(); return
        }
        if (!cancel) {
            if (t.inBody) { if (!t.moved && !t.long) tapBody(x, y) }
            else if (t.cell >= 0 && y < stripH && !t.swiped) {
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
            if (k.kind == CHAR && k.label.length == 1 && (k.label[0] in 'a'..'z' || k.label[0] == 'ñ')) {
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
            KAO -> ime.goPage(Page.KAOMOJI)
            KAO_ADD -> ime.manageKaomoji()
            MARK -> ime.markKana()
            LANG -> ime.nextLanguage()
            SNIP_ADD -> ime.manageSnippets()
            EDIT -> {}
            SNIP -> ime.paste(key.id)
            GOTO -> ime.goPage(when (key.id.substring(3)) {
                "tools" -> Page.TOOLS; "settings" -> Page.SETTINGS; "edit" -> Page.EDIT; "kaomoji" -> Page.KAOMOJI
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
        } else if (ime.page == Page.SNIPPETS) {
            snippets.getOrNull(((y - bodyTop + scrollY) / clipRowH()).toInt())?.let { haptic(); ime.snippet(it) }
        } else if (ime.page == Page.KAOMOJI) {
            kaoAt(x, y)?.let { haptic(); ime.kaomoji(it) }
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
