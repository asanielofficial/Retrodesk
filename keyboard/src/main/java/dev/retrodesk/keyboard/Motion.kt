package dev.retrodesk.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** How keys answer a finger. Shared by the keyboard and its editor, so the preview shows the real thing. */
object KeyFx {
    val STYLES = listOf("glow" to "Glow", "ripple" to "Ripple", "ring" to "Ring", "shrink" to "Shrink", "none" to "None")

    fun colour(hex: String, fallback: Int): Int = if (hex.isEmpty()) fallback else runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

    private fun alpha(colour: Int, a: Float) = (colour and 0x00FFFFFF) or ((a * 255).toInt().coerceIn(0, 255) shl 24)

    private val path = Path()
    private val rf = RectF()

    /** How big a shrinking key is drawn; [left] is 1 while held and falls to 0 after. */
    fun scale(style: String, left: Float) = if (style == "shrink") 1f - 0.14f * left else 1f

    /** The mark over a key just let go. [left] falls from 1 to 0; [x], [y] are where the finger was. */
    fun release(c: Canvas, r: RectF, style: String, left: Float, colour: Int, rad: Float, x: Float, y: Float, d: Float, paint: Paint) {
        if (left <= 0f) return
        paint.shader = null
        when (style) {
            "glow" -> {
                paint.style = Paint.Style.FILL; paint.color = alpha(colour, 0.45f * left)
                c.drawRoundRect(r, rad, rad, paint)
            }
            "ripple" -> {
                path.reset(); path.addRoundRect(r, rad, rad, Path.Direction.CW)
                c.save(); c.clipPath(path)
                paint.style = Paint.Style.FILL; paint.color = alpha(colour, 0.55f * left)
                c.drawCircle(x, y, maxOf(r.width(), r.height()) * (1.3f - left), paint)
                c.restore()
            }
            "ring" -> {
                val grow = (1f - left) * 7f * d
                rf.set(r.left - grow, r.top - grow, r.right + grow, r.bottom + grow)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 2.5f * d; paint.color = alpha(colour, left)
                c.drawRoundRect(rf, rad + grow, rad + grow, paint)
            }
        }
        paint.style = Paint.Style.FILL; paint.color = -0x1000000
    }

    /** The larger copy of a key that shows above the finger; [size] is a percentage. */
    fun popup(key: RectF, size: Int, d: Float): RectF {
        val k = size / 100f
        val grow = key.width() * (0.18f * k + (k - 1f) * 0.5f)
        return RectF(key.left - grow, key.top - key.height() * 1.1f * k, key.right + grow, key.top - 2 * d)
    }

    /** Settings kept under "feel." in the keyboard's own preferences. */
    fun set(ctx: Context, name: String, value: String) = Custom.prefs(ctx).edit().putString("feel.$name", value).apply()

    fun reset(ctx: Context) {
        val p = Custom.prefs(ctx)
        val e = p.edit()
        p.all.keys.filter { it.startsWith("feel.") }.forEach { e.remove(it) }
        e.apply()
    }
}
