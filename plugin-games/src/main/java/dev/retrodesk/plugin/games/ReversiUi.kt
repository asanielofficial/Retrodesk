package dev.retrodesk.plugin.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.LocalHost
import kotlinx.coroutines.delay

private val SKILLS = listOf("Easy", "Medium", "Hard")

@Composable
internal fun ReversiGame() {
    val tick = Table.tick
    val g = Table.reversi
    val host = LocalHost.current
    // The phone answers after a short pause, so you can see what you did.
    LaunchedEffect(g, tick) {
        if (g.turn == 2 && !g.over) { delay(550); g.play(g.think(Table.skill)); Table.tick++ }
    }
    Bar {
        Button("New") { Table.reversi = Reversi(); Table.tick++ }
        Button(SKILLS[Table.skill]) { Table.skill = (Table.skill + 1) % 3 }
    }
    val you = g.count(1); val phone = g.count(2)
    Status("You ● $you   Phone ○ $phone   " + when {
        g.over -> if (you > phone) "You win!" else if (phone > you) "Phone wins" else "A draw"
        g.turn == 2 -> "Thinking…"
        g.passed -> "Phone has no move"
        else -> "Your move"
    })
    Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
        detectTapGestures(onTap = { p ->
            val game = Table.reversi
            val i = Fit(size.width.toFloat(), size.height.toFloat(), 8, 8, 8f).at(p)
            if (i != null && game.turn == 1 && game.play(i)) Table.tick++
        })
    }) {
        Table.tick
        val game = Table.reversi
        val f = Fit(size.width, size.height, 8, 8, 8f)
        val s = f.cell
        round(f.left - 8f, f.top - 8f, s * 8 + 16f, s * 8 + 16f, 10f, Color(0xFF5B3A1E))
        box(f.left, f.top, s * 8, s * 8, FELT)
        for (k in 0..8) { box(f.left + k * s - 1, f.top, 2f, s * 8, Color(0x66000000)); box(f.left, f.top + k * s - 1, s * 8, 2f, Color(0x66000000)) }
        val can = if (game.turn == 1 && !game.over) game.moves().toHashSet() else emptySet<Int>()
        for (i in 0 until 64) {
            val cx = f.left + (i % 8 + 0.5f) * s; val cy = f.top + (i / 8 + 0.5f) * s
            val v = game.cells[i]
            if (v > 0) {
                dot(cx + 2f, cy + 3f, s * 0.4f, Color(0x55000000))
                dot(cx, cy, s * 0.4f, if (v == 1) Color(0xFF151515) else Color(0xFFEDEDED))
                dot(cx - s * 0.1f, cy - s * 0.12f, s * 0.11f, if (v == 1) Color(0x40FFFFFF) else Color.White)
                if (i == game.last) dot(cx, cy, s * 0.08f, Color(0xFFE8453C))
            } else if (i in can) dot(cx, cy, s * 0.12f, Color(0x80FFFFFF))
        }
    }
}
