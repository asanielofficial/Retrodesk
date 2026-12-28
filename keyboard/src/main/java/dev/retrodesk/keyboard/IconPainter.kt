package dev.retrodesk.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import java.io.File

/** Draws the keyboard's line icons, or your own picture or characters where you have set them. */
class IconPainter(private val ctx: Context) {
    private val d = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val rf = RectF()
    private val dst = RectF()
    private var own: Map<String, String> = IconChoices.all(ctx)
    private val pictures = HashMap<String, Bitmap?>()

    fun reload() { own = IconChoices.all(ctx); pictures.clear() }

    /** Draws your replacement for [id] and returns true, or returns false if there is none. */
    fun own(c: Canvas, id: String, cx: Float, cy: Float, s: Float, col: Int): Boolean {
        val v = own[id] ?: return false
        if (v.startsWith("t:")) {
            val t = v.substring(2)
            text.color = col
            text.textSize = s * 2.1f
            val wide = text.measureText(t)
            if (wide > s * 3f) text.textSize *= s * 3f / wide
            c.drawText(t, cx, cy - (text.ascent() + text.descent()) / 2f, text)
            return true
        }
        val bmp = pictures.getOrPut(id) { BitmapFactory.decodeFile(IconChoices.file(ctx, id).path) } ?: return false
        dst.set(cx - s * 1.3f, cy - s * 1.3f, cx + s * 1.3f, cy + s * 1.3f)
        paint.color = 0xFF000000.toInt(); paint.style = Paint.Style.FILL; paint.shader = null
        c.drawBitmap(bmp, null, dst, paint)
        return true
    }

    fun draw(c: Canvas, kind: String, cx: Float, cy: Float, s: Float, col: Int, filled: Boolean, solid: Boolean) {
        if (own(c, kind, cx, cy, s, col)) return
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
            "palette" -> {
                paint.style = Paint.Style.STROKE
                c.drawCircle(cx, cy, h, paint)
                paint.style = Paint.Style.FILL
                c.drawCircle(cx - h * 0.45f, cy - h * 0.2f, h * 0.18f, paint); c.drawCircle(cx, cy - h * 0.5f, h * 0.18f, paint)
                c.drawCircle(cx + h * 0.45f, cy - h * 0.2f, h * 0.18f, paint); c.drawCircle(cx + h * 0.25f, cy + h * 0.45f, h * 0.26f, paint)
            }
            "mic" -> {
                paint.style = Paint.Style.STROKE
                c.drawLine(cx, cy - h * 0.7f, cx, cy, paint); c.drawLine(cx - h * 0.25f, cy - h * 0.7f, cx + h * 0.25f, cy - h * 0.7f, paint)
                c.drawLine(cx - h * 0.25f, cy - h * 0.7f, cx - h * 0.25f, cy, paint); c.drawLine(cx + h * 0.25f, cy - h * 0.7f, cx + h * 0.25f, cy, paint)
                c.drawLine(cx - h * 0.25f, cy, cx + h * 0.25f, cy, paint)
                c.drawLine(cx - h * 0.65f, cy - h * 0.1f, cx - h * 0.65f, cy + h * 0.35f, paint); c.drawLine(cx + h * 0.65f, cy - h * 0.1f, cx + h * 0.65f, cy + h * 0.35f, paint)
                c.drawLine(cx - h * 0.65f, cy + h * 0.35f, cx + h * 0.65f, cy + h * 0.35f, paint)
                c.drawLine(cx, cy + h * 0.35f, cx, cy + h, paint)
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
}

/** Which icons you have replaced: "t:characters" or "img". */
object IconChoices {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("icons", Context.MODE_PRIVATE)

    fun all(ctx: Context): Map<String, String> =
        prefs(ctx).all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    fun file(ctx: Context, id: String): File = File(ctx.filesDir, "icons").apply { mkdirs() }.resolve("$id.png")

    fun useText(ctx: Context, id: String, t: String) {
        file(ctx, id).delete()
        prefs(ctx).edit().putString(id, "t:$t").apply()
    }

    fun usePicture(ctx: Context, id: String, uri: Uri): Boolean = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 144 || bounds.outHeight / (sample * 2) >= 144) sample *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })!! }
        val scale = 96f / maxOf(bmp.width, bmp.height)
        val w = (bmp.width * scale).toInt().coerceAtLeast(1); val h = (bmp.height * scale).toInt().coerceAtLeast(1)
        val square = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Canvas(square).drawBitmap(Bitmap.createScaledBitmap(bmp, w, h, true), (96 - w) / 2f, (96 - h) / 2f, null)
        file(ctx, id).outputStream().use { square.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // A new value each time, so an open keyboard notices a changed picture.
        prefs(ctx).edit().putString(id, "img:${System.currentTimeMillis()}").apply()
        true
    }.getOrDefault(false)

    fun reset(ctx: Context, id: String) {
        file(ctx, id).delete()
        prefs(ctx).edit().remove(id).apply()
    }

    fun resetAll(ctx: Context) = all(ctx).keys.forEach { reset(ctx, it) }

    fun watch(ctx: Context, l: android.content.SharedPreferences.OnSharedPreferenceChangeListener, on: Boolean) =
        if (on) prefs(ctx).registerOnSharedPreferenceChangeListener(l) else prefs(ctx).unregisterOnSharedPreferenceChangeListener(l)
}
