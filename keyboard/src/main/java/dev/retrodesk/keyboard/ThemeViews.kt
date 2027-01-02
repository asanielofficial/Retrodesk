package dev.retrodesk.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View

/**
 * A small keyboard drawn in [skin]. With [onPart] set, tapping a part of it reports which colour
 * that part uses.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class ThemePreview(context: Context, private val big: Boolean, private val onPart: ((String) -> Unit)? = null) : View(context) {
    var skin: KbSkin = KbSkin.default()
        set(v) { field = v; invalidate() }
    var picture: Bitmap? = null
        private set

    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val painter = KeyPainter()
    private val enter = RectF()
    private val keys = ArrayList<RectF>()
    private var stripH = 0f

    fun loadPicture() {
        val f = Custom.backgroundFile(context)
        picture = if (f.isFile) BitmapFactory.decodeFile(f.path) else null
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val s = skin
        val w = width.toFloat(); val h = height.toFloat()
        painter.backdrop(c, s, w, h)
        KeyPainter.letters(text, s, d)
        picture?.let { p ->
            val scale = maxOf(w / p.width, h / p.height)
            val pw = p.width * scale; val ph = p.height * scale
            c.drawBitmap(p, null, RectF((w - pw) / 2, (h - ph) / 2, (w + pw) / 2, (h + ph) / 2), null)
            val dim = (s.opt("look.dim", "").toIntOrNull() ?: 0).coerceIn(0, 80)
            if (dim > 0) c.drawColor(dim * 255 / 100 shl 24)
        }
        stripH = h * 0.18f
        val g = if (big) s.gap * d else 1.5f * d
        paint.color = s.c("window"); c.drawRect(g, g / 2, w - g, stripH, paint)
        if (big) {
            text.textSize = stripH * 0.45f; text.color = s.c("text")
            listOf("the", "theme", "there").forEachIndexed { i, t -> c.drawText(t, w * (i + 0.5f) / 3, stripH / 2 - (text.ascent() + text.descent()) / 2, text) }
        }
        val rows = if (big) listOf("qwertyuiop", "asdfghjkl", "⇧zxcvbnm⌫", "?,␣.↵") else listOf("qwert", "asdf", "␣↵")
        val rh = (h - stripH) / rows.size
        keys.clear()
        val cols = if (big) 10f else 5f
        rows.forEachIndexed { ri, row ->
            val widths = row.map { ch -> if (ch == '␣') (if (big) 4f else 2.5f) else if (ch == '⇧' || ch == '⌫') 1.5f else if (ch == '?' || ch == '↵') 1.5f else 1f }
            var x = (w - widths.sum() * w / cols) / 2
            row.forEachIndexed { i, ch ->
                val kw = widths[i] * w / cols
                run {
                    val r = RectF(x + g / 2, stripH + ri * rh + g / 2, x + kw - g / 2, stripH + (ri + 1) * rh - g / 2)
                    keys.add(r)
                    if (ch == '↵') enter.set(r)
                    val tint = if (s.borders) painter.tint(s, ch == '↵', ch == '⇧' || ch == '⌫' || ch == '?', r.centerX() / w, (r.centerY() - stripH) / (h - stripH)) else null
                    val faded = (picture != null || s.opt("look.c_back2", "").isNotEmpty()) && s.keyAlpha < 100
                    if (faded) c.saveLayerAlpha(r, s.keyAlpha * 255 / 100)
                    if (s.borders) painter.key(c, r, s, d, pressed = false, on = false, tint = tint)
                    if (faded) c.restore()
                    if (big && ch != '␣') {
                        val f = painter.face(r, s, d, false)
                        text.textSize = f.height() * 0.42f * KeyPainter.letterScale(s)
                        text.color = tint?.let { KeyPainter.readable(it) } ?: s.c("text")
                        c.drawText(if (ch == '?') "?123" else ch.toString(), f.centerX(), f.centerY() - (text.ascent() + text.descent()) / 2, text)
                    }
                }
                x += kw
            }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val pick = onPart ?: return super.onTouchEvent(e)
        if (e.action == MotionEvent.ACTION_UP) {
            pick(
                when {
                    e.y < stripH -> "field"
                    enter.contains(e.x, e.y) -> "accent"
                    keys.any { it.contains(e.x, e.y) } -> "key"
                    else -> "back"
                },
            )
        }
        return true
    }
}

/** A square for strength and brightness with a hue bar under it. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class ColourPicker(context: Context, private val onStart: () -> Unit, private val onColour: (Int) -> Unit) : View(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hsv = floatArrayOf(0f, 0f, 0f)
    private val bar get() = 34 * d
    private val square get() = height - bar - 12 * d
    private var onHue = false

    var colour: Int
        get() = Color.HSVToColor(hsv)
        set(v) { Color.colorToHSV(v, hsv); invalidate() }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (210 * d).toInt())

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        paint.shader = LinearGradient(0f, 0f, w, 0f, Color.WHITE, Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, square, paint)
        paint.shader = LinearGradient(0f, 0f, 0f, square, 0, Color.BLACK, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, square, paint)
        paint.shader = LinearGradient(0f, 0f, w, 0f, IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f)) }, null, Shader.TileMode.CLAMP)
        c.drawRect(0f, height - bar, w, height.toFloat(), paint)
        paint.shader = null
        fun ring(x: Float, y: Float) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4 * d; paint.color = Color.BLACK; c.drawCircle(x, y, 10 * d, paint)
            paint.strokeWidth = 2 * d; paint.color = Color.WHITE; c.drawCircle(x, y, 10 * d, paint)
            paint.style = Paint.Style.FILL
        }
        ring(hsv[1] * w, (1 - hsv[2]) * square)
        ring(hsv[0] / 360 * w, height - bar / 2)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(true)
        if (e.action == MotionEvent.ACTION_DOWN) { onStart(); onHue = e.y > square + 6 * d }
        val x = (e.x / width).coerceIn(0f, 1f)
        if (onHue) hsv[0] = x * 359.9f
        else { hsv[1] = x; hsv[2] = 1 - (e.y / square).coerceIn(0f, 1f) }
        invalidate()
        if (e.action != MotionEvent.ACTION_CANCEL) onColour(colour)
        return true
    }
}
