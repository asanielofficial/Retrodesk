package dev.retrodesk.plugin.paint

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

enum class Tool(val label: String) { PENCIL("✎ Pencil"), BRUSH("🖌 Brush"), ERASER("▭ Eraser"), FILL("▼ Fill"), PICK("⊙ Pick"), LINE("╱ Line"), RECT("□ Box"), OVAL("○ Oval") }

/**
 * The picture being worked on. It lives outside the window, so minimising or closing Paint keeps it
 * until RetroDesk itself restarts.
 */
object Doc {
    var bmp: Bitmap = blank(900, 1200)
        private set
    /** Goes up whenever pixels change, so the screen redraws. */
    var version by mutableIntStateOf(0)
    /** How far the view is magnified and moved; 1 and 0 fit the whole picture. */
    var zoom by mutableStateOf(1f)
    var panX by mutableStateOf(0f)
    var panY by mutableStateOf(0f)
    /** True once the draft from last time has been looked for. */
    var restored = false
    fun fit() { zoom = 1f; panX = 0f; panY = 0f }

    /** Takes back a stroke that turned out to be the start of a pinch. */
    fun cancelStroke(wasDirty: Boolean) {
        if (undo.isEmpty()) return
        bmp = undo.removeAt(undo.size - 1); counts(); dirty = wasDirty; version++
    }

    fun restore(b: Bitmap) { replace(b, null); dirty = true }
    var dirty by mutableStateOf(false)
    var file: File? = null
    var tool by mutableStateOf(Tool.PENCIL)
    var colour by mutableIntStateOf(0xFF000000.toInt())
    var size by mutableIntStateOf(8)
    var filled by mutableStateOf(false)
    var undoCount by mutableIntStateOf(0)
        private set
    var redoCount by mutableIntStateOf(0)
        private set
    private val undo = ArrayList<Bitmap>()
    private val redo = ArrayList<Bitmap>()
    private const val STEPS = 8

    private fun blank(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.eraseColor(0xFFFFFFFF.toInt()) }

    private fun copy(b: Bitmap): Bitmap = b.copy(Bitmap.Config.ARGB_8888, true)

    private fun counts() { undoCount = undo.size; redoCount = redo.size }

    /** Call before changing pixels. */
    fun remember() {
        undo.add(copy(bmp))
        if (undo.size > STEPS) undo.removeAt(0)
        redo.clear(); counts()
    }

    fun changed() { dirty = true; version++ }

    fun undo() {
        if (undo.isEmpty()) return
        redo.add(bmp); bmp = undo.removeAt(undo.size - 1); counts(); changed()
    }

    fun redo() {
        if (redo.isEmpty()) return
        undo.add(bmp); bmp = redo.removeAt(redo.size - 1); counts(); changed()
    }

    private fun replace(b: Bitmap, from: File?) {
        bmp = b; file = from; undo.clear(); redo.clear(); counts(); fit(); version++; dirty = false
    }

    fun newPicture() = replace(blank(900, 1200), null)

    private fun pen(erase: Boolean = false) = Paint(if (tool == Tool.PENCIL) 0 else Paint.ANTI_ALIAS_FLAG).apply {
        color = if (erase) 0xFFFFFFFF.toInt() else colour
        strokeWidth = when (tool) { Tool.PENCIL -> size / 2f; Tool.BRUSH -> size * 2f; Tool.ERASER -> size * 4f; else -> size.toFloat() }.coerceAtLeast(1f)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** One piece of a freehand stroke, in picture pixels. */
    fun stroke(x0: Float, y0: Float, x1: Float, y1: Float) {
        val p = pen(tool == Tool.ERASER)
        val c = Canvas(bmp)
        if (x0 == x1 && y0 == y1) { p.style = Paint.Style.FILL; c.drawCircle(x0, y0, p.strokeWidth / 2f, p) }
        else c.drawLine(x0, y0, x1, y1, p)
        changed()
    }

    fun shape(x0: Float, y0: Float, x1: Float, y1: Float) {
        remember()
        val p = pen()
        if (filled && tool != Tool.LINE) p.style = Paint.Style.FILL
        val c = Canvas(bmp)
        val r = RectF(minOf(x0, x1), minOf(y0, y1), maxOf(x0, x1), maxOf(y0, y1))
        when (tool) {
            Tool.RECT -> c.drawRect(r, p)
            Tool.OVAL -> c.drawOval(r, p)
            else -> c.drawLine(x0, y0, x1, y1, p)
        }
        changed()
    }

    fun fill(x: Int, y: Int) {
        val w = bmp.width; val h = bmp.height
        if (x !in 0 until w || y !in 0 until h) return
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        remember()
        if (floodFill(px, w, h, x, y, colour)) { bmp.setPixels(px, 0, w, 0, 0, w, h); changed() }
    }

    fun pick(x: Int, y: Int) {
        if (x in 0 until bmp.width && y in 0 until bmp.height) colour = bmp.getPixel(x, y)
    }

    /** Reads a picture, turned the right way up and no larger than 1600 pixels on a side. Null if unreadable. */
    fun read(f: File): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / sample > 1600) sample *= 2
        val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val turn = when (runCatching { ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
        // Drawn onto white, so see-through pictures don't turn black when filled or erased.
        val upright = if (turn == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(turn) }, true)
        val out = blank(upright.width, upright.height)
        Canvas(out).drawBitmap(upright, 0f, 0f, null)
        out
    }.getOrNull()

    fun show(b: Bitmap, from: File) = replace(b, from)

    fun snapshot(): Bitmap = copy(bmp)
}
