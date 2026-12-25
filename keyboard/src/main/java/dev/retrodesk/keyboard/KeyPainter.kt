package dev.retrodesk.keyboard

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader

/** Draws a key face in the current style; shared by the keyboard and the theme editor. */
class KeyPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rf = RectF()

    fun key(c: Canvas, r: RectF, s: KbSkin, d: Float, pressed: Boolean, on: Boolean) {
        val w = maxOf(1f, d)
        val sel = on
        if (s.style == "bevel") {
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
                if (s.style == "gel") {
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
            paint.color = if (s.style == "gel") s.c("lunaButtonLine") else s.c("aeroButtonLine")
            rf.set(r.left + w / 2, r.top + w / 2, r.right - w / 2, r.bottom - w / 2)
            c.drawRoundRect(rf, rad, rad, paint)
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
}
