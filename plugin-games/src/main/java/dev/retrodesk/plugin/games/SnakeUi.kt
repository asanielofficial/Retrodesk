package dev.retrodesk.plugin.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.LocalHost
import kotlinx.coroutines.delay

private fun start() {
    if (Table.snake.dead) Table.snake = Snake()
    Table.running = true
    Table.tick++
}

@Composable
internal fun SnakeGame() {
    val host = LocalHost.current
    val tick = Table.tick
    val g = Table.snake
    val running = Table.running
    LaunchedEffect(g, running) {
        // Coming back to a game in progress waits for a tap rather than carrying straight on.
        while (Table.running && !g.dead) {
            delay(g.pace)
            if (!host.foreground) { Table.running = false; break }
            g.step()
            if (g.score > host.number("snake.best")) host.setPref("snake.best", g.score.toString())
            if (g.dead) Table.running = false
            Table.tick++
        }
    }
    DisposableEffect(Unit) { onDispose { Table.running = false } }
    Bar {
        Button(if (running) "Pause" else "Play") { if (running) Table.running = false else start() }
        Button("New") { Table.snake = Snake(); Table.running = false; Table.tick++ }
    }
    Status("Score ${g.score}   Best ${host.number("snake.best")}" + when { g.dead -> "   Crashed. Tap to play again"; !running -> "   Tap to start, swipe to turn"; else -> "" })
    Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitEachGesture {
            val way = swipe(24f)
            if (way != null) { Table.snake.turn(way); if (!Table.running && !Table.snake.dead) start() }
            else if (!Table.running) start()
        }
    }) {
        Table.tick
        val game = Table.snake
        val f = Fit(size.width, size.height, game.w, game.h, 6f)
        val s = f.cell
        round(f.left - 6f, f.top - 6f, s * game.w + 12f, s * game.h + 12f, 10f, Color(0xFF12351E))
        for (y in 0 until game.h) for (x in 0 until game.w) if ((x + y) % 2 == 0) box(f.left + x * s, f.top + y * s, s, s, Color(0x10FFFFFF))
        if (game.food >= 0) {
            val cx = f.left + (game.food % game.w + 0.5f) * s; val cy = f.top + (game.food / game.w + 0.5f) * s
            dot(cx, cy + s * 0.04f, s * 0.38f, Color(0xFFE8453C))
            box(cx - s * 0.04f, cy - s * 0.5f, s * 0.08f, s * 0.2f, Color(0xFF8BD05A))
        }
        game.body.forEachIndexed { k, i ->
            val x = f.left + i % game.w * s; val y = f.top + i / game.w * s
            round(x + 1f, y + 1f, s - 2f, s - 2f, s * 0.3f, if (k == 0) Color(0xFFA6F07A) else if (k % 2 == 0) Color(0xFF63D46A) else Color(0xFF4FBF58))
            if (k == 0) {
                val cx = x + s / 2; val cy = y + s / 2
                val (ax, ay) = when (game.way) { 0 -> -1 to 0; 1 -> 1 to 0; 2 -> 0 to -1; else -> 0 to 1 }
                for (side in listOf(-1, 1)) dot(cx + ax * s * 0.18f + ay * side * s * 0.2f, cy + ay * s * 0.18f + ax * side * s * 0.2f, s * 0.09f, Color(0xFF10240F))
            }
        }
    }
}
