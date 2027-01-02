package dev.retrodesk.plugin.games

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb

// Drawing shared by all the games, so they look like one set.

private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

/** Text centred on (x, y). */
internal fun DrawScope.text(s: String, x: Float, y: Float, size: Float, colour: Color, bold: Boolean = true) {
    ink.textSize = size; ink.color = colour.toArgb()
    ink.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    drawIntoCanvas { it.nativeCanvas.drawText(s, x, y - (ink.ascent() + ink.descent()) / 2f, ink) }
}

internal fun DrawScope.box(x: Float, y: Float, w: Float, h: Float, colour: Color) = drawRect(colour, Offset(x, y), Size(w, h))

internal fun DrawScope.round(x: Float, y: Float, w: Float, h: Float, r: Float, colour: Color) =
    drawRoundRect(colour, Offset(x, y), Size(w, h), CornerRadius(r, r))

internal fun DrawScope.ring(x: Float, y: Float, w: Float, h: Float, r: Float, colour: Color, width: Float) =
    drawRoundRect(colour, Offset(x, y), Size(w, h), CornerRadius(r, r), style = Stroke(width))

internal fun DrawScope.dot(x: Float, y: Float, r: Float, colour: Color) = drawCircle(colour, r, Offset(x, y))

private val GLOSS = Color(0x70FFFFFF)
private val SHADE = Color(0x55000000)

/** A square with a lit top and left edge; [sunk] swaps the light over. */
internal fun DrawScope.bevel(x: Float, y: Float, s: Float, fill: Color, sunk: Boolean = false, edge: Float = s * 0.12f) {
    box(x, y, s, s, fill)
    val top = if (sunk) SHADE else GLOSS
    val bottom = if (sunk) GLOSS else SHADE
    box(x, y, s, edge, top); box(x, y + edge, edge, s - edge, top)
    box(x + edge, y + s - edge, s - edge, edge, bottom); box(x + s - edge, y + edge, edge, s - 2 * edge, bottom)
}

/** A board's place in the space available: square cells, centred. */
internal class Fit(width: Float, height: Float, val cols: Int, val rows: Int, pad: Float = 0f) {
    val cell = minOf((width - 2 * pad) / cols, (height - 2 * pad) / rows)
    val left = (width - cell * cols) / 2f
    val top = (height - cell * rows) / 2f
    fun at(p: Offset): Int? {
        val x = ((p.x - left) / cell); val y = ((p.y - top) / cell)
        return if (x >= 0 && y >= 0 && x < cols && y < rows) y.toInt() * cols + x.toInt() else null
    }
}
