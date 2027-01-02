package dev.retrodesk.plugin.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.LocalHost

private val CLUES = listOf("Easy" to 40, "Medium" to 32, "Hard" to 26)

private fun fresh(level: Int) {
    Table.sudoku = Sudoku(clues = CLUES[level].second); Table.square = -1; Table.tick++
}

@Composable
internal fun ColumnScope.SudokuGame() {
    val host = LocalHost.current
    val tick = Table.tick
    val level = host.number("sudoku.level").coerceIn(0, 2)
    val g = Table.sudoku ?: Sudoku(clues = CLUES[level].second).also { Table.sudoku = it }
    val square = Table.square
    fun put(d: Int) {
        if (square < 0) { host.toast("Tap a square first"); return }
        val was = g.solved
        g.enter(square, d, Table.pencil)
        if (!was && g.solved) host.setPref("sudoku.won", (host.number("sudoku.won") + 1).toString())
        Table.tick++
    }
    Bar {
        Button("New") { fresh(level) }
        Button(CLUES[level].first) { val next = (level + 1) % 3; host.setPref("sudoku.level", next.toString()); fresh(next) }
        Button(if (Table.pencil) "✎ Notes on" else "✎ Notes off") { Table.pencil = !Table.pencil }
        Button("Undo", enabled = g.canUndo) { g.undo(); Table.tick++ }
        Button("Hint", enabled = square >= 0) { g.hint(square); Table.tick++ }
    }
    Status(if (g.solved) "Solved!   Won ${host.number("sudoku.won")}" else "${g.cells.count { it == 0 }} to go")
    Canvas(Modifier.fillMaxWidth().weight(1f).pointerInput(Unit) {
        detectTapGestures(onTap = { p -> Fit(size.width.toFloat(), size.height.toFloat(), 9, 9, 4f).at(p)?.let { Table.square = it; Table.tick++ } })
    }) {
        Table.tick
        val game = Table.sudoku ?: return@Canvas
        val f = Fit(size.width, size.height, 9, 9, 4f)
        val s = f.cell
        val pick = Table.square
        val same = if (pick >= 0) game.cells[pick] else 0
        box(f.left, f.top, s * 9, s * 9, Color(0xFFFDFCF7))
        for (i in 0 until 81) {
            val x = f.left + i % 9 * s; val y = f.top + i / 9 * s
            val sees = pick >= 0 && (i / 9 == pick / 9 || i % 9 == pick % 9 || (i / 27 == pick / 27 && i % 9 / 3 == pick % 9 / 3))
            val v = game.cells[i]
            if (i == pick) box(x, y, s, s, Color(0xFFFFD866))
            else if (same > 0 && v == same) box(x, y, s, s, Color(0xFFBFD8FF))
            else if (sees) box(x, y, s, s, Color(0xFFEDF2FB))
            if (v > 0) text("$v", x + s / 2, y + s / 2, s * 0.62f, if (game.clashes(i)) Color(0xFFD02020) else if (game.given[i]) Color(0xFF15151A) else Color(0xFF1E50D0), game.given[i])
            else for (d in 1..9) if (game.notes[i] and (1 shl d) != 0) text("$d", x + s * (0.2f + 0.3f * ((d - 1) % 3)), y + s * (0.2f + 0.3f * ((d - 1) / 3)), s * 0.26f, Color(0xFF666666), false)
        }
        for (k in 0..9) {
            val thick = if (k % 3 == 0) 4f else 1f
            val colour = if (k % 3 == 0) Color(0xFF222222) else Color(0xFFAAAAAA)
            box(f.left + k * s - thick / 2, f.top, thick, s * 9, colour)
            box(f.left, f.top + k * s - thick / 2, s * 9, thick, colour)
        }
    }
    listOf(1..5, 6..9).forEach { range ->
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (d in range) Button("$d", Modifier.weight(1f).height(40.dp)) { put(d) }
            if (range.last == 9) Button("⌫", Modifier.weight(1f).height(40.dp)) { put(0) }
        }
    }
}
