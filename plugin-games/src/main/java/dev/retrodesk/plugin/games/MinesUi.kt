package dev.retrodesk.plugin.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.LocalHost
import dev.retrodesk.sdk.PluginHost
import kotlinx.coroutines.delay

private val LEVELS = listOf(Triple(9, 9, 10), Triple(9, 14, 22), Triple(10, 16, 35))
private val LEVEL_NAMES = listOf("Beginner", "Middle", "Expert")
private val NUMBERS = listOf(0xFF1E50D0, 0xFF1E8A2E, 0xFFD02020, 0xFF5A2A9A, 0xFF8A3A10, 0xFF108080, 0xFF303030, 0xFF707070).map { Color(it) }
private val STONE = Color(0xFFC0C0C0)
private val BLACK = Color(0xFF111111)

private fun newMines(level: Int) {
    val (w, h, n) = LEVELS[level]
    Table.level = level; Table.mines = Mines(w, h, n); Table.seconds = 0; Table.tick++
}

private fun act(host: PluginHost, i: Int, flag: Boolean) {
    val g = Table.mines
    val was = g.over
    if (flag) g.toggleFlag(i) else g.dig(i)
    if (!was && g.won) {
        val key = "best." + Table.level
        val best = host.getPref(key)?.toIntOrNull()
        if (best == null || Table.seconds < best) host.setPref(key, Table.seconds.toString())
        host.setPref("wins." + Table.level, (host.number("wins." + Table.level) + 1).toString())
    }
    Table.tick++
}

/** Which of the seven bars light up for each digit. */
private val BARS = listOf("abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abc", "abcdefg", "abcdfg")

/** A red three digit counter. */
private fun DrawScope.counter(value: Int, x: Float, y: Float, h: Float) {
    val w = h * 0.55f
    val t = h * 0.1f
    box(x, y, w * 3 + t * 4, h + t * 2, BLACK)
    val s = value.coerceIn(0, 999).toString().padStart(3, '0')
    for (k in 0 until 3) {
        val dx = x + t + k * (w + t); val dy = y + t
        val on = BARS[s[k] - '0']
        fun bar(c: Char, bx: Float, by: Float, bw: Float, bh: Float) = box(bx, by, bw, bh, if (c in on) Color(0xFFFF2A1A) else Color(0xFF3A0A08))
        bar('a', dx + t, dy, w - 2 * t, t); bar('g', dx + t, dy + h / 2 - t / 2, w - 2 * t, t); bar('d', dx + t, dy + h - t, w - 2 * t, t)
        bar('f', dx, dy + t / 2, t, h / 2 - t); bar('b', dx + w - t, dy + t / 2, t, h / 2 - t)
        bar('e', dx, dy + h / 2 + t / 2, t, h / 2 - t); bar('c', dx + w - t, dy + h / 2 + t / 2, t, h / 2 - t)
    }
}

/** The button in the middle: tap for a new board. */
private fun DrawScope.face(x: Float, y: Float, s: Float, won: Boolean, lost: Boolean) {
    bevel(x, y, s, STONE)
    val cx = x + s / 2; val cy = y + s / 2
    dot(cx, cy, s * 0.34f, Color(0xFFFFD83B))
    for (side in listOf(-1, 1)) {
        val ex = cx + side * s * 0.12f
        if (lost) {
            drawLine(BLACK, Offset(ex - s * 0.05f, cy - s * 0.14f), Offset(ex + s * 0.05f, cy - s * 0.04f), s * 0.035f)
            drawLine(BLACK, Offset(ex + s * 0.05f, cy - s * 0.14f), Offset(ex - s * 0.05f, cy - s * 0.04f), s * 0.035f)
        } else if (won) box(ex - s * 0.08f, cy - s * 0.13f, s * 0.16f, s * 0.08f, BLACK)
        else dot(ex, cy - s * 0.09f, s * 0.045f, BLACK)
    }
    val mouth = if (lost) cy + s * 0.18f else cy + s * 0.11f
    val corner = if (lost) cy + s * 0.22f else cy + s * 0.07f
    val low = if (lost) cy + s * 0.14f else mouth + s * 0.04f
    drawLine(BLACK, Offset(cx - s * 0.16f, corner), Offset(cx - s * 0.07f, low), s * 0.04f)
    drawLine(BLACK, Offset(cx - s * 0.07f, low), Offset(cx + s * 0.07f, low), s * 0.04f)
    drawLine(BLACK, Offset(cx + s * 0.07f, low), Offset(cx + s * 0.16f, corner), s * 0.04f)
}

@Composable
internal fun Minesweeper() {
    val host = LocalHost.current
    val tick = Table.tick
    val g = Table.mines
    // Keyed on the game's state, not every move, so quick tapping doesn't restart the second.
    LaunchedEffect(g, g.laid, g.over) {
        while (g.laid && !g.over) { delay(1000); if (host.foreground) Table.seconds++ }
    }
    Bar {
        Button(LEVEL_NAMES[Table.level]) { newMines((Table.level + 1) % LEVELS.size) }
        Button(if (Table.flagging) "⚑ Flagging" else "⛏ Digging") { Table.flagging = !Table.flagging }
    }
    val best = host.getPref("best." + Table.level)
    Status(when { g.won -> "You win!"; g.lost -> "Boom"; else -> "Hold a square to flag it" } + (best?.let { "   Best $it" } ?: "") + "   Won ${host.number("wins." + Table.level)}")
    Canvas(Modifier.fillMaxWidth().height(48.dp).pointerInput(Unit) {
        detectTapGestures(onTap = { p -> if (kotlin.math.abs(p.x - size.width / 2f) < size.height) newMines(Table.level) })
    }) {
        Table.tick
        val now = Table.mines
        val h = size.height
        box(0f, 0f, size.width, h, STONE)
        counter(now.count - now.flags, h * 0.15f, h * 0.12f, h * 0.62f)
        counter(Table.seconds, size.width - h * 0.15f - h * 0.62f * 0.55f * 3 - h * 0.25f, h * 0.12f, h * 0.62f)
        face(size.width / 2 - h * 0.44f, h * 0.06f, h * 0.88f, now.won, now.lost)
    }
    Canvas(Modifier.fillMaxSize().padding(top = 4.dp).pointerInput(Unit) {
        fun at(p: Offset): Int? { val m = Table.mines; return Fit(size.width.toFloat(), size.height.toFloat(), m.w, m.h).at(p) }
        detectTapGestures(
            onTap = { p -> at(p)?.let { act(host, it, Table.flagging && !Table.mines.open[it]) } },
            onLongPress = { p -> at(p)?.let { act(host, it, !Table.flagging) } },
        )
    }) {
        Table.tick
        val m = Table.mines
        val f = Fit(size.width, size.height, m.w, m.h)
        val s = f.cell
        for (i in 0 until m.w * m.h) {
            val x = f.left + i % m.w * s; val y = f.top + i / m.w * s
            val cx = x + s / 2; val cy = y + s / 2
            val open = m.open[i]
            val shown = m.lost && m.mine[i]
            if (open || shown) {
                box(x, y, s, s, Color(0xFF8A8A8A))
                box(x + 1, y + 1, s - 1, s - 1, if (open && m.mine[i]) Color(0xFFE8453C) else Color(0xFFD6D6D6))
            } else bevel(x, y, s, STONE, edge = s * 0.13f)
            when {
                shown || (open && m.mine[i]) -> {
                    dot(cx, cy, s * 0.24f, BLACK)
                    box(x + s * 0.18f, cy - s * 0.03f, s * 0.64f, s * 0.06f, BLACK); box(cx - s * 0.03f, y + s * 0.18f, s * 0.06f, s * 0.64f, BLACK)
                    dot(cx - s * 0.07f, cy - s * 0.07f, s * 0.05f, Color.White)
                }
                m.flag[i] -> {
                    box(cx, y + s * 0.2f, s * 0.07f, s * 0.55f, BLACK); box(x + s * 0.28f, y + s * 0.72f, s * 0.46f, s * 0.1f, BLACK)
                    for (k in 0 until 8) {
                        val len = s * 0.34f * (1f - kotlin.math.abs(k - 3.5f) / 4f)
                        box(cx - len, y + s * (0.18f + 0.045f * k), len, s * 0.05f, Color(0xFFD02020))
                    }
                }
                open -> { val n = m.near(i); if (n > 0) text("$n", cx, cy, s * 0.68f, NUMBERS[n - 1]) }
            }
        }
    }
}
