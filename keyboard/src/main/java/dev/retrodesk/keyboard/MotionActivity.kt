package dev.retrodesk.keyboard

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.hypot

/** A few real-looking keys to try every setting on: tap, hold and swipe. */
class FeelPreview(ctx: Context) : View(ctx) {
    var skin: KbSkin = KbSkin.cached(ctx)
        set(v) { field = v; painter.clear(); invalidate() }
    private val d = resources.displayMetrics.density
    private val painter = KeyPainter()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val keys = ArrayList<Pair<String, RectF>>()
    private val trail = Path()
    private var held: Pair<String, RectF>? = null
    private var since = 0L
    private var fx = 0f
    private var fy = 0f
    private var swiping = false
    private var let: Pair<String, RectF>? = null
    private var letAt = 0L

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        keys.clear()
        val rows = listOf("qwertyu", "asdfgh", "zxcvb")
        val top = h * 0.3f
        val rh = (h - top) / rows.size
        val kw = w / 7f
        val g = 2.5f * d
        rows.forEachIndexed { i, row ->
            var x = (w - kw * row.length) / 2
            for (ch in row) {
                keys.add(ch.toString() to RectF(x + g, top + i * rh + g, x + kw - g, top + (i + 1) * rh - g))
                x += kw
            }
        }
    }

    private fun label(c: Canvas, s: String, r: RectF, size: Float, colour: Int) {
        text.textSize = size; text.color = colour
        c.drawText(s, r.centerX(), r.centerY() - (text.ascent() + text.descent()) / 2f, text)
    }

    override fun onDraw(c: Canvas) {
        val s = skin
        val now = SystemClock.uptimeMillis()
        c.drawColor(s.cOr("kbBack", "face"))
        val accent = KeyFx.colour(s.fxColour, s.c("selection"))
        val rad = if (s.style == "bevel") 0f else (if (s.corner >= 0) s.corner.toFloat() else s.radius) * d
        val left = if (s.fxMs <= 0) 0f else (1f - (now - letAt) / s.fxMs.toFloat()).coerceIn(0f, 1f)
        var again = left > 0f
        for (k in keys) {
            val (ch, r) = k
            val down = held?.first == ch && !swiping
            val scale = KeyFx.scale(s.fx, if (down) 1f else if (let?.first == ch) left else 0f)
            c.save()
            c.scale(scale, scale, r.centerX(), r.centerY())
            painter.key(c, r, s, d, down, false)
            label(c, ch, r, r.height() * 0.42f, s.c("text"))
            c.restore()
        }
        let?.let { if (left > 0f) KeyFx.release(c, it.second, s.fx, left, accent, rad, fx, fy, d, paint) }
        val h = held
        if (swiping) {
            if (s.trail > 0) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = s.trail * d
                paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
                paint.color = (KeyFx.colour(s.trailColour, s.c("selection")) and 0x00FFFFFF) or 0xB0000000.toInt()
                c.drawPath(trail, paint)
                paint.style = Paint.Style.FILL
            }
        } else if (h != null) {
            val wait = (now - since) / s.longMs.toFloat()
            if (wait < 1f) again = true
            val up = KeyFx.popup(h.second, s.popupSize, d)
            if (s.popup) { painter.key(c, up, s, d, false, false); label(c, h.first, up, up.height() * 0.55f, s.c("text")) }
            // The hold timer filling up, then the extra letters.
            if (wait < 1f) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f * d; paint.color = accent
                val size = h.second.width() * 0.28f
                c.drawArc(RectF(fx - size, fy - size, fx + size, fy + size), -90f, 360f * wait, false, paint)
                paint.style = Paint.Style.FILL
            } else {
                val w = h.second.width()
                "àáâ".forEachIndexed { i, a ->
                    val r = RectF((h.second.left - w + i * w).coerceIn(0f, width - w * 3 + i * w), up.top - h.second.height(), 0f, up.top - 2 * d)
                    r.right = r.left + w
                    painter.key(c, r, s, d, false, i == 1)
                    label(c, a.toString(), r, r.height() * 0.45f, s.c(if (i == 1) "selectionText" else "text"))
                }
            }
        } else {
            text.textSize = 13 * d; text.color = s.c("muted")
            c.drawText("Tap, hold or swipe", width / 2f, height * 0.16f, text)
        }
        if (again) postInvalidateOnAnimation()
    }

    private fun buzz() {
        if (!skin.haptic) return
        val ms = skin.vibeMs
        if (ms > 0) runCatching {
            @Suppress("DEPRECATION")
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } else performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun keyAt(x: Float, y: Float) = keys.firstOrNull { it.second.contains(x, y) }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                held = keyAt(x, y); since = SystemClock.uptimeMillis(); fx = x; fy = y; swiping = false
                trail.reset(); trail.moveTo(x, y)
                if (held != null) buzz()
            }
            MotionEvent.ACTION_MOVE -> {
                trail.lineTo(x, y)
                val h = held
                if (h != null && !swiping && hypot(x - fx, y - fy) > h.second.width() * 1.2f) swiping = true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!swiping) { let = held; letAt = SystemClock.uptimeMillis() }
                held = null; swiping = false
            }
        }
        invalidate()
        return true
    }
}

/** One release effect playing over and over; tapping it chooses it. */
private class FxTile(ctx: Context, private val id: String, private val skin: () -> KbSkin) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val painter = KeyPainter()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val s = skin()
        val size = minOf(width, height) * 0.56f
        val r = RectF((width - size) / 2, (height - size) / 2, (width + size) / 2, (height + size) / 2)
        // Held for a moment, then let go, then a rest.
        val t = (SystemClock.uptimeMillis() % 1400L).toFloat()
        val ms = maxOf(s.fxMs, 1)
        val left = if (t < 300f) 1f else (1f - (t - 300f) / ms).coerceIn(0f, 1f)
        val scale = KeyFx.scale(id, left)
        c.drawColor(s.cOr("kbBack", "face"))
        c.save(); c.scale(scale, scale, r.centerX(), r.centerY())
        painter.key(c, r, s, d, t < 300f, false)
        c.restore()
        val rad = if (s.style == "bevel") 0f else (if (s.corner >= 0) s.corner.toFloat() else s.radius) * d
        if (t >= 300f) KeyFx.release(c, r, id, left, KeyFx.colour(s.fxColour, s.c("selection")), rad, r.centerX(), r.centerY(), d, paint)
        postInvalidateDelayed(16)
    }
}

/** How the keyboard moves and feels, set by eye. */
class MotionActivity : Activity() {
    private val d by lazy { resources.displayMetrics.density }
    private lateinit var preview: FeelPreview
    private lateinit var column: LinearLayout
    private lateinit var scroll: ScrollView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = "Motion and feel"
        val pad = (12 * d).toInt()
        preview = FeelPreview(this)
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad * 3) }
        scroll = ScrollView(this).apply { addView(column) }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        root.addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (230 * d).toInt()))
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        build()
    }

    private fun refresh() { preview.skin = KbSkin.cached(this) }
    private fun heading(s: String) = TextView(this).apply { text = s; textSize = 15f; setTypeface(typeface, android.graphics.Typeface.BOLD); setPadding(0, (10 * d).toInt(), 0, (6 * d).toInt()) }
    private fun set(name: String, value: String) { KeyFx.set(this, name, value); refresh() }

    private fun build() {
        val at = scroll.scrollY
        column.removeAllViews()
        refresh()
        val now = preview.skin

        column.addView(heading("When a key is let go"))
        val tiles = LinearLayout(this)
        KeyFx.STYLES.forEach { (id, name) ->
            val frame = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setGravity(Gravity.CENTER_HORIZONTAL)
                val p = (3 * d).toInt(); setPadding(p, p, p, p)
                if (now.fx == id) background = GradientDrawable().apply { setStroke((2.5f * d).toInt(), now.c("selection")); setCornerRadius(6 * d) }
                addView(FxTile(this@MotionActivity, id) { preview.skin }, LinearLayout.LayoutParams((58 * d).toInt(), (58 * d).toInt()))
                addView(TextView(this@MotionActivity).apply { text = name; textSize = 12f; gravity = Gravity.CENTER })
                setOnClickListener { set("fx", id); build() }
            }
            tiles.addView(frame, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        column.addView(tiles)
        slider("Effect length", 0, 500, now.fxMs, { "$it ms" }) { set("fxms", "$it") }
        dots("Effect colour", now.fxColour) { set("fxcol", it); build() }

        column.addView(heading("Swiping"))
        slider("Trail width", 0, 12, now.trail, { if (it == 0) "Hidden" else "$it" }) { set("trail", "$it") }
        dots("Trail colour", now.trailColour) { set("trailcol", it); build() }

        column.addView(heading("Press and hold"))
        check("Show the large letter above the finger", now.popup) { set("popup", if (it) "1" else "0") }
        slider("Large letter size", 70, 160, now.popupSize, { "$it%" }) { set("popupsize", "$it") }
        slider("Hold time", 150, 800, now.longMs.toInt(), { "$it ms" }) { set("longms", "$it") }
        slider("Vibration", 0, 80, now.vibeMs.toInt(), { if (it == 0) "Phone's own" else "$it ms" }) { set("vibe", "$it") }

        column.addView(heading("Lists"))
        check("Keep scrolling after a flick", now.fling) { set("fling", if (it) "1" else "0") }

        column.addView(Button(this).apply { text = "Reset to defaults"; setAllCaps(false); setOnClickListener { KeyFx.reset(this@MotionActivity); build() } })
        scroll.post { scroll.scrollTo(0, at) }
    }

    private fun check(name: String, on: Boolean, set: (Boolean) -> Unit) {
        column.addView(CheckBox(this).apply { text = name; isChecked = on; setOnCheckedChangeListener { _, v -> set(v) } })
    }

    private fun dots(name: String, chosen: String, pick: (String) -> Unit) {
        column.addView(TextView(this).apply { text = name })
        val row = LinearLayout(this)
        listOf("", "#FFFFFF", "#E53935", "#FB8C00", "#FDD835", "#43A047", "#00ACC1", "#8E24AA", "#EC407A").forEach { hex ->
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    setShape(GradientDrawable.OVAL)
                    setColor(KeyFx.colour(hex, preview.skin.c("selection")))
                    setStroke(((if (hex == chosen) 3 else 1) * d).toInt(), if (hex == chosen) preview.skin.c("text") else 0x80808080.toInt())
                }
                contentDescription = hex.ifEmpty { "Theme colour" }
                setOnClickListener { pick(hex) }
            }
            val cell = LinearLayout(this).apply { setGravity(Gravity.CENTER); addView(dot, LinearLayout.LayoutParams((30 * d).toInt(), (30 * d).toInt())) }
            row.addView(cell, LinearLayout.LayoutParams(0, (42 * d).toInt(), 1f))
        }
        column.addView(row)
    }

    private fun slider(name: String, lo: Int, hi: Int, value: Int, show: (Int) -> String, set: (Int) -> Unit) {
        val label = TextView(this).apply { text = "$name  ${show(value)}" }
        column.addView(label)
        column.addView(SeekBar(this).apply {
            max = hi - lo
            progress = (value - lo).coerceIn(0, hi - lo)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    label.text = "$name  ${show(lo + v)}"
                    set(lo + v)
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        })
    }
}
