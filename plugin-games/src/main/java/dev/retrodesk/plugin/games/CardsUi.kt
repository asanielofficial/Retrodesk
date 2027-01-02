package dev.retrodesk.plugin.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.LocalHost

/** Where everything sits, worked out the same way for drawing and for taps. */
private class Layout(val width: Float, val height: Float, val g: Klondike) {
    val gap = width * 0.012f
    val w = (width - gap * 8) / 7f
    val h = minOf(w * 1.45f, height / 4.2f)
    fun x(col: Int) = gap + col * (w + gap)
    val row = gap + h + gap * 3

    /** How far each card in a column sits below the one before, squeezed if the column is long. */
    fun tops(col: Int): List<Float> {
        val n = g.piles[6 + col].size
        if (n == 0) return emptyList()
        val hidden = minOf(g.down[col], n - 1)
        val shown = n - 1 - hidden
        var down = h * 0.14f
        var up = h * 0.34f
        val room = height - row - h - gap
        val need = hidden * down + shown * up
        if (need > room && need > 0) { down *= room / need; up *= room / need }
        return (0 until n).map { row + minOf(it, hidden) * down + maxOf(0, it - hidden) * up }
    }

    /** The pile and card under a finger. */
    fun at(p: Offset): Pair<Int, Int>? {
        val col = (0 until 7).firstOrNull { p.x >= x(it) - gap / 2 && p.x < x(it) + w + gap / 2 } ?: return null
        if (p.y < gap + h) {
            val pile = when (col) { 0 -> 0; 1 -> 1; in 3..6 -> col - 1; else -> return null }
            return pile to maxOf(0, g.piles[pile].size - 1)
        }
        val tops = tops(col)
        if (tops.isEmpty()) return if (p.y in row..row + h) 6 + col to 0 else null
        if (p.y < row || p.y > tops.last() + h) return null
        return 6 + col to tops.indexOfLast { it <= p.y }.coerceAtLeast(0)
    }
}

/** First tap picks a card up, a tap elsewhere puts it down, a second tap on it sends it where it can go. */
private fun tap(pile: Int, index: Int) {
    val g = Table.cards
    if (pile == 0) { g.drawCards(); Table.picked = null; Table.tick++; return }
    val held = Table.picked
    if (held != null) {
        if (held == pile to index) { g.auto(pile, index); Table.picked = null; Table.tick++; return }
        if (g.move(held.first, held.second, pile)) { Table.picked = null; Table.tick++; return }
    }
    Table.picked = if (g.movable(pile, index)) pile to index else null
    Table.tick++
}

private fun DrawScope.slot(x: Float, y: Float, w: Float, h: Float, mark: String) {
    ring(x, y, w, h, w * 0.1f, Color(0x55FFFFFF), 3f)
    text(mark, x + w / 2, y + h / 2, w * 0.45f, Color(0x88FFFFFF))
}

private fun DrawScope.shadow(x: Float, y: Float, w: Float, h: Float) = round(x + 2f, y + 3f, w, h, w * 0.1f, Color(0x40000000))

private fun DrawScope.back(x: Float, y: Float, w: Float, h: Float) {
    shadow(x, y, w, h)
    round(x, y, w, h, w * 0.1f, Color.White)
    val m = w * 0.07f
    round(x + m, y + m, w - 2 * m, h - 2 * m, w * 0.07f, Color(0xFF1C4E9A))
    // A lattice of small diamonds.
    val step = (w - 2 * m) / 5f
    var row = 0
    var cy = y + m + step / 2
    while (cy < y + h - m - step / 3) {
        var cx = x + m + step / 2 + if (row % 2 == 1) step / 2 else 0f
        while (cx < x + w - m - step / 3) { dot(cx, cy, step * 0.18f, Color(0xFF6E9BE0)); cx += step }
        cy += step * 0.8f; row++
    }
}

private fun DrawScope.front(card: Int, x: Float, y: Float, w: Float, h: Float, picked: Boolean) {
    shadow(x, y, w, h)
    round(x, y, w, h, w * 0.1f, if (picked) Color(0xFFFFF2A8) else Color(0xFFFCFCF8))
    ring(x, y, w, h, w * 0.1f, if (picked) Color(0xFFE0A000) else Color(0xFF555555), if (picked) 4f else 1.5f)
    val colour = if (Cards.red(card)) Color(0xFFC8161D) else Color(0xFF15151A)
    val rank = Cards.RANKS[Cards.rank(card)]
    val suit = Cards.SUITS[card / 13]
    text(rank, x + w * (if (rank.length > 1) 0.3f else 0.22f), y + h * 0.13f, w * 0.34f, colour)
    text(suit, x + w * 0.77f, y + h * 0.13f, w * 0.34f, colour)
    if (Cards.rank(card) >= 10) {
        round(x + w * 0.18f, y + h * 0.32f, w * 0.64f, h * 0.56f, w * 0.06f, if (Cards.red(card)) Color(0xFFF8DADA) else Color(0xFFDCE2F2))
        text(rank, x + w / 2, y + h * 0.5f, w * 0.42f, colour)
        text(suit, x + w / 2, y + h * 0.73f, w * 0.34f, colour)
    } else text(suit, x + w / 2, y + h * 0.62f, w * (if (Cards.rank(card) == 0) 0.78f else 0.6f), colour)
}

@Composable
internal fun Solitaire() {
    val host = LocalHost.current
    val tick = Table.tick
    val g = Table.cards
    fun deal(draw: Int) { Table.cards = Klondike(draw); Table.picked = null; Table.tick++ }
    Bar {
        Button("Deal") { deal(g.draw) }
        Button("Draw ${g.draw}") { deal(if (g.draw == 1) 3 else 1) }
        Button("Undo", enabled = g.canUndo) { g.undo(); Table.picked = null; Table.tick++ }
        Button("Finish") { g.finish(); Table.picked = null; Table.tick++ }
    }
    Status(if (g.won) "You win!  Moves ${g.moves}" else "Moves ${g.moves}")
    Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
        detectTapGestures(onTap = { p -> Layout(size.width.toFloat(), size.height.toFloat(), Table.cards).at(p)?.let { (pile, i) -> tap(pile, i) } })
    }) {
        Table.tick
        val game = Table.cards
        val l = Layout(size.width, size.height, game)
        val held = Table.picked
        box(0f, 0f, size.width, size.height, FELT)
        if (game.piles[0].isEmpty()) slot(l.x(0), l.gap, l.w, l.h, "↻") else back(l.x(0), l.gap, l.w, l.h)
        val waste = game.piles[1].lastOrNull()
        if (waste == null) slot(l.x(1), l.gap, l.w, l.h, "") else front(waste, l.x(1), l.gap, l.w, l.h, held?.first == 1)
        for (p in 2..5) {
            val top = game.piles[p].lastOrNull()
            if (top == null) slot(l.x(p + 1), l.gap, l.w, l.h, "A") else front(top, l.x(p + 1), l.gap, l.w, l.h, held?.first == p)
        }
        for (col in 0 until 7) {
            val pile = game.piles[6 + col]
            if (pile.isEmpty()) slot(l.x(col), l.row, l.w, l.h, "K")
            l.tops(col).forEachIndexed { i, y ->
                if (i < game.down[col]) back(l.x(col), y, l.w, l.h)
                else front(pile[i], l.x(col), y, l.w, l.h, held != null && held.first == 6 + col && i >= held.second)
            }
        }
    }
}
