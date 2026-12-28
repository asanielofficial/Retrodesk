package dev.retrodesk.plugin.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.LocalHost
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal val PIECES = listOf(0xFFE8453C, 0xFFF59A23, 0xFFF2CF2E, 0xFF45B55A, 0xFF2E8BE6, 0xFF9B59D0).map { Color(it) }

/** Board above, three waiting pieces below. */
private class Trays(width: Float, height: Float) {
    val cell = minOf(width / 8.4f, height / 11.6f)
    val left = (width - cell * 8) / 2f
    val top = cell * 0.2f
    val trayTop = top + cell * 8 + cell * 0.4f
    val slot = width / 3f
    val small = cell * 0.55f
    fun slotAt(p: Offset): Int? = if (p.y >= trayTop) (p.x / slot).toInt().coerceIn(0, 2) else null

    /** The board square a dragged piece would land on. It rides above the finger so it can be seen. */
    fun target(p: Piece, finger: Offset): Pair<Int, Int> {
        val corner = lifted(p, finger)
        return ((corner.x - left) / cell).roundToInt() to ((corner.y - top) / cell).roundToInt()
    }
    fun lifted(p: Piece, finger: Offset) = Offset(finger.x - p.w * cell / 2f, finger.y - p.h * cell - cell * 1.2f)
}

private fun DrawScope.piece(p: Piece, x: Float, y: Float, s: Float, colour: Color) {
    for ((dx, dy) in p.cells) bevel(x + dx * s + 1f, y + dy * s + 1f, s - 2f, colour, edge = s * 0.14f)
}

@Composable
internal fun BlocksGame() {
    val host = LocalHost.current
    val tick = Table.tick
    val g = Table.blocks ?: Blocks().also { b -> host.getPref("blocks")?.let { b.load(it) }; Table.blocks = b }
    /** The tray slot being dragged and where the finger is. */
    var drag by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    var gone by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var fade by remember { mutableStateOf(0f) }
    LaunchedEffect(gone) {
        fade = 1f
        while (fade > 0f) { delay(30); fade -= 0.1f }
    }
    Bar {
        Button("New") { Table.blocks = Blocks().also { host.setPref("blocks", it.save()) }; gone = emptySet(); Table.tick++ }
    }
    Status("Score ${g.score}   Best ${maxOf(host.number("blocks.best"), g.score)}" + when { g.over -> "   No room left"; g.combo > 1 -> "   Combo ×${g.combo}"; else -> "" })
    Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val game = Table.blocks ?: return@awaitEachGesture
            val l = Trays(size.width.toFloat(), size.height.toFloat())
            val slot = l.slotAt(down.position) ?: return@awaitEachGesture
            val p = game.tray[slot] ?: return@awaitEachGesture
            down.consume()
            drag = slot to down.position
            var last = down.position
            var lifted = false
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                change.consume()
                if (!change.pressed) { lifted = true; break }
                last = change.position
                drag = slot to last
            }
            drag = null
            if (lifted && Table.blocks === game) {
                val (x, y) = l.target(p, last)
                val cleared = game.place(slot, x, y) ?: return@awaitEachGesture
                gone = cleared
                host.setPref("blocks", game.save())
                if (game.score > host.number("blocks.best")) host.setPref("blocks.best", game.score.toString())
                Table.tick++
            }
        }
    }) {
        Table.tick
        val game = Table.blocks ?: return@Canvas
        val l = Trays(size.width, size.height)
        val s = l.cell
        round(l.left - 6f, l.top - 6f, s * 8 + 12f, s * 8 + 12f, s * 0.2f, Color(0xFF1B2440))
        val d = drag
        val held = d?.let { game.tray[it.first] }
        val spot = if (d != null && held != null) l.target(held, d.second).takeIf { game.fits(held, it.first, it.second) } else null
        val lines = if (spot != null && held != null) game.wouldClear(held, spot.first, spot.second) else emptySet()
        for (i in 0 until 64) {
            val x = l.left + i % 8 * s; val y = l.top + i / 8 * s
            val v = game.cells[i]
            round(x + 1.5f, y + 1.5f, s - 3f, s - 3f, s * 0.12f, Color(0xFF2A365C))
            if (v > 0) bevel(x + 1f, y + 1f, s - 2f, if (i in lines) PIECES[held!!.colour] else PIECES[v - 1], edge = s * 0.14f)
        }
        // Where it will land, and the lines that will go.
        if (spot != null && held != null) piece(held, l.left + spot.first * s, l.top + spot.second * s, s, PIECES[held.colour].copy(alpha = 0.45f))
        for (i in lines) round(l.left + i % 8 * s, l.top + i / 8 * s, s, s, s * 0.12f, Color(0x40FFFFFF))
        if (fade > 0f) for (i in gone) {
            val grow = (1f - fade) * s * 0.35f
            round(l.left + i % 8 * s + grow, l.top + i / 8 * s + grow, s - 2 * grow, s - 2 * grow, s * 0.2f, Color.White.copy(alpha = fade.coerceIn(0f, 1f)))
        }
        for (k in 0..2) {
            val p = game.tray[k] ?: continue
            if (d?.first == k) continue
            val x = l.slot * k + (l.slot - p.w * l.small) / 2f
            val y = l.trayTop + maxOf(0f, (l.small * 5 - p.h * l.small) / 2f)
            piece(p, x, y, l.small, if (game.fitsSomewhere(p)) PIECES[p.colour] else Color(0xFF9A9A9A))
        }
        if (d != null && held != null) {
            val corner = l.lifted(held, d.second)
            piece(held, corner.x, corner.y, s, PIECES[held.colour])
        }
    }
}
