package dev.retrodesk.keyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface

/** Draws keys and the space behind them; shared by the keyboard and the theme editor. */
class KeyPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rf = RectF()
    private val faceRect = RectF()
    private val baseRect = RectF()
    private data class Grad(val top: Int, val bottom: Int, val height: Int)
    private val grads = HashMap<Grad, LinearGradient>()
    private var backKey = ""
    private var backShader: LinearGradient? = null

    fun clear() { grads.clear(); backKey = "" }

    /** A top-to-bottom gradient starting at y = 0, built once for each size and pair of colours. */
    private fun grad(top: Int, bottom: Int, height: Float) = grads.getOrPut(Grad(top, bottom, height.toInt())) {
        if (grads.size > 256) grads.clear()
        LinearGradient(0f, 0f, 0f, maxOf(1f, height), top, bottom, Shader.TileMode.CLAMP)
    }

    /** The colour, or gradient, behind all the keys. */
    fun backdrop(c: Canvas, s: KbSkin, w: Float, h: Float) {
        val from = s.cOr("kbBack", "face")
        c.drawColor(from)
        val to = colour(s.opt("look.c_back2", "")) ?: return
        val dir = s.opt("look.backdir", "down")
        val key = "$from $to $dir $w $h"
        if (key != backKey) {
            backKey = key
            backShader = LinearGradient(0f, 0f, if (dir == "down") 0f else w, if (dir == "across") 0f else h, from, to, Shader.TileMode.CLAMP)
        }
        paint.style = Paint.Style.FILL; paint.color = -0x1000000; paint.shader = backShader
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
    }

    /**
     * A key's own colour, or null for the theme's. [x] and [y] say where the key sits, from 0 to 1,
     * for rainbow colouring.
     */
    fun tint(s: KbSkin, enter: Boolean, function: Boolean, x: Float, y: Float): Int? {
        if (enter) {
            val set = s.opt("look.c_enter", "")
            if (set != "plain") return colour(set) ?: s.c("selection")
        }
        if (function || enter) return colour(s.opt("look.c_fn", ""))
        val at = when (s.opt("look.colouring", "")) {
            "rows" -> y
            "across" -> x
            "diagonal" -> (x + y) / 2
            else -> return null
        }
        return Color.HSVToColor(floatArrayOf((at.coerceIn(0f, 1f) * 300f), 0.82f, 0.92f))
    }

    private fun depth(s: KbSkin) = (s.opt("look.depth", "").toIntOrNull() ?: 0).coerceIn(0, 6)

    /** Where the top face of a key is, which is where its label belongs. */
    fun face(r: RectF, s: KbSkin, d: Float, pressed: Boolean): RectF {
        faceRect.set(r)
        val deep = depth(s) * d
        if (deep > 0f) { if (pressed) faceRect.top += deep else faceRect.bottom -= deep }
        return faceRect
    }

    /** The corner radius in pixels for a key of this size. */
    fun radius(r: RectF, s: KbSkin, d: Float): Float {
        val most = minOf(r.width(), r.height()) / 2
        return when (s.opt("look.shape", "")) {
            "square" -> 0f
            "round" -> minOf(most, 10 * d)
            "pill", "circle" -> most
            "cut" -> minOf(most, 9 * d)
            else -> if (s.style == "bevel" && s.corner < 0) 0f else minOf(most, (if (s.corner >= 0) s.corner.toFloat() else s.radius) * d)
        }
    }

    private fun shape(p: Path, r: RectF, s: KbSkin, d: Float) {
        p.reset()
        val kind = s.opt("look.shape", "")
        val rad = radius(r, s, d)
        when {
            kind == "circle" && r.width() < r.height() * 1.4f -> p.addCircle(r.centerX(), r.centerY(), minOf(r.width(), r.height()) / 2, Path.Direction.CW)
            kind == "cut" -> {
                p.moveTo(r.left + rad, r.top); p.lineTo(r.right - rad, r.top); p.lineTo(r.right, r.top + rad)
                p.lineTo(r.right, r.bottom - rad); p.lineTo(r.right - rad, r.bottom); p.lineTo(r.left + rad, r.bottom)
                p.lineTo(r.left, r.bottom - rad); p.lineTo(r.left, r.top + rad); p.close()
            }
            else -> p.addRoundRect(r, rad, rad, Path.Direction.CW)
        }
    }

    fun key(c: Canvas, r: RectF, s: KbSkin, d: Float, pressed: Boolean, on: Boolean, tint: Int? = null) {
        val w = maxOf(1f, d)
        val down = pressed || on
        val bevel = s.style == "bevel"
        val own = if (on) null else tint
        val flat = s.gloss <= 0f && s.highlight <= 0f
        val base = own ?: if (on) s.c("selection") else if (bevel) s.cOr("key", "face") else s.c("buttonBottom")
        val deep = depth(s)
        if (deep > 0) {
            baseRect.set(r); baseRect.top += deep * d
            shape(path, baseRect, s, d)
            paint.style = Paint.Style.FILL; paint.shader = null; paint.color = mix(base, Color.BLACK, 0.5f)
            c.drawPath(path, paint)
        }
        val f = face(r, s, d, pressed)
        val outline = s.opt("look.outline", "")
        val plainBox = s.opt("look.shape", "").let { it == "" || it == "square" } && radius(f, s, d) <= 0f
        shape(path, f, s, d)
        paint.style = Paint.Style.FILL; paint.shader = null
        if (bevel) {
            paint.color = if (own != null && pressed) mix(own, Color.BLACK, 0.2f) else own ?: if (on) s.c("selection") else s.cOr("key", "face")
            c.drawPath(path, paint)
        } else {
            val top: Int
            val bottom: Int
            when {
                on -> { top = s.c("selection"); bottom = top }
                own != null -> {
                    val shade = if (pressed) mix(own, Color.BLACK, 0.22f) else own
                    top = if (flat) shade else mix(shade, Color.WHITE, 0.16f)
                    bottom = if (flat) shade else mix(shade, Color.BLACK, 0.14f)
                }
                pressed -> { top = s.c("pressedTop"); bottom = s.c("pressedBottom") }
                else -> { top = s.c("buttonTop"); bottom = s.c("buttonBottom") }
            }
            paint.color = -0x1000000
            paint.shader = grad(top, bottom, f.height())
            c.save(); c.translate(0f, f.top)
            path.offset(0f, -f.top)
            c.drawPath(path, paint)
            path.offset(0f, f.top)
            c.restore()
            paint.shader = null
        }
        // Gloss: gel fades out over 55% of the height, glass is a hard edge at 50%. A press cuts it to 30%.
        val gloss = if (pressed) s.gloss * 0.3f else s.gloss
        if (gloss > 0f) {
            c.save(); c.clipPath(path)
            val a = (gloss * 255).toInt().coerceIn(0, 255)
            if (s.style == "glass") {
                paint.color = (a shl 24) or 0xFFFFFF
                c.drawRect(f.left, f.top, f.right, f.top + f.height() * 0.5f, paint)
            } else {
                val part = f.height() * 0.55f
                paint.shader = grad((a shl 24) or 0xFFFFFF, 0x00FFFFFF, part); paint.color = -0x1000000
                c.save(); c.translate(0f, f.top)
                c.drawRect(f.left, 0f, f.right, part, paint)
                c.restore()
                paint.shader = null
            }
            c.restore()
        }
        if (bevel && outline != "none") {
            val tl1 = if (own != null) mix(own, Color.WHITE, 0.55f) else s.c("light")
            val br1 = if (own != null) mix(own, Color.BLACK, 0.65f) else s.c("dark")
            if (plainBox) {
                val tl2 = if (own != null) mix(own, Color.WHITE, 0.25f) else s.c("edge")
                val br2 = if (own != null) mix(own, Color.BLACK, 0.35f) else s.c("shadow")
                edges(c, f, w, if (down) br2 else tl1, if (down) tl1 else br1)
                rf.set(f.left + w, f.top + w, f.right - w, f.bottom - w)
                edges(c, rf, w, if (down) br1 else tl2, if (down) tl2 else br2)
            } else {
                // A raised edge on any shape: the outline, nudged each way and clipped to the key.
                c.save(); c.clipPath(path)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = w * 2
                c.save(); c.translate(w, w); paint.color = if (down) br1 else tl1; c.drawPath(path, paint); c.restore()
                c.save(); c.translate(-w, -w); paint.color = if (down) tl1 else br1; c.drawPath(path, paint); c.restore()
                c.restore()
                paint.style = Paint.Style.FILL
            }
        }
        if (!bevel && s.highlight > 0f && !pressed) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = w
            paint.color = ((s.highlight * 255).toInt().coerceIn(0, 255) shl 24) or 0xFFFFFF
            val inset = maxOf(w, radius(f, s, d) * 0.8f)
            if (inset * 2 < f.width()) c.drawLine(f.left + inset, f.top + w * 1.5f, f.right - inset, f.top + w * 1.5f, paint)
            paint.style = Paint.Style.FILL
        }
        val chosen = colour(s.opt("look.c_line", ""))
        val line = when {
            outline == "none" -> null
            chosen != null -> chosen
            outline == "thin" || outline == "thick" -> mix(base, Color.BLACK, 0.6f)
            bevel -> null
            own != null -> if (flat) null else mix(own, Color.BLACK, 0.45f)
            else -> if (s.style == "gel") s.c("lunaButtonLine") else s.c("aeroButtonLine")
        }
        if (line != null) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = if (outline == "thick") w * 2.5f else w
            paint.color = line
            c.drawPath(path, paint)
            paint.style = Paint.Style.FILL
        }
    }

    fun edges(c: Canvas, r: RectF, w: Float, tl: Int, br: Int) {
        paint.style = Paint.Style.FILL; paint.shader = null
        paint.color = tl
        c.drawRect(r.left, r.top, r.right, r.top + w, paint)
        c.drawRect(r.left, r.top, r.left + w, r.bottom, paint)
        paint.color = br
        c.drawRect(r.left, r.bottom - w, r.right, r.bottom, paint)
        c.drawRect(r.right - w, r.top, r.right, r.bottom, paint)
    }

    companion object {
        fun colour(hex: String): Int? = if (hex.startsWith("#")) runCatching { Color.parseColor(hex) }.getOrNull() else null

        fun mix(a: Int, b: Int, t: Float): Int {
            fun ch(x: Int, y: Int) = (x + (y - x) * t).toInt().coerceIn(0, 255)
            return Color.rgb(ch(Color.red(a), Color.red(b)), ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b)))
        }

        /** Black or white, whichever can be read on [on]. */
        fun readable(on: Int) = if (Color.red(on) * 299 + Color.green(on) * 587 + Color.blue(on) * 114 > 140_000) Color.BLACK else Color.WHITE

        val FONTS = listOf(
            "sans" to "Sans", "medium" to "Medium", "black" to "Heavy", "light" to "Light", "condensed" to "Narrow",
            "serif" to "Serif", "mono" to "Mono", "casual" to "Casual", "cursive" to "Script", "smallcaps" to "Caps",
        )

        fun typeface(name: String, bold: Boolean): Typeface {
            val family = when (name) {
                "medium" -> "sans-serif-medium"
                "black" -> "sans-serif-black"
                "light" -> "sans-serif-light"
                "condensed" -> "sans-serif-condensed"
                "serif" -> "serif"
                "mono" -> "monospace"
                "casual" -> "casual"
                "cursive" -> "cursive"
                "smallcaps" -> "sans-serif-smallcaps"
                else -> "sans-serif"
            }
            return Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

        /** Sets the letter style of [p] from the skin. */
        fun letters(p: Paint, s: KbSkin, d: Float) {
            p.typeface = typeface(s.opt("look.font", "").ifEmpty { s.font }, s.bold)
            if (s.opt("look.shadow", "") == "1") p.setShadowLayer(1.5f * d, 0f, d, 0x99000000.toInt()) else p.clearShadowLayer()
        }

        fun letterScale(s: KbSkin) = (s.opt("look.size", "").toIntOrNull() ?: 100).coerceIn(70, 140) / 100f
    }
}
