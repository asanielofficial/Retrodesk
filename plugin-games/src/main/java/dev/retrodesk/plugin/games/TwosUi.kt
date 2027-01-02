package dev.retrodesk.plugin.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerInput
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.LocalHost
import dev.retrodesk.sdk.PluginHost
import kotlin.math.abs

private val TILES = listOf(0xFFEEE4DA, 0xFFEDE0C8, 0xFFF2B179, 0xFFF59563, 0xFFF67C5F, 0xFFF65E3B, 0xFFEDCF72, 0xFFEDC850, 0xFFEDC22E, 0xFF5A8A3A, 0xFF2F6F5F).map { Color(it) }
internal fun tileColour(v: Int): Color = TILES[(Integer.numberOfTrailingZeros(v) - 1).coerceIn(0, TILES.size - 1)]

/** Waits out a swipe and gives its way (0 left, 1 right, 2 up, 3 down), or null for a tap. */
internal suspend fun AwaitPointerEventScope.swipe(far: Float = 40f): Int? {
    val down = awaitFirstDown()
    var last: Offset = down.position
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
        change.consume()
        last = change.position
        if (!change.pressed) break
    }
    val dx = last.x - down.position.x
    val dy = last.y - down.position.y
    if (maxOf(abs(dx), abs(dy)) <= far) return null
    return if (abs(dx) > abs(dy)) (if (dx < 0) 0 else 1) else (if (dy < 0) 2 else 3)
}

private fun kept(host: PluginHost) {
    val g = Table.twos ?: return
    host.setPref("twos", g.save())
    if (g.score > host.number("twos.best")) host.setPref("twos.best", g.score.toString())
    Table.tick++
}

@Composable
internal fun Numbers() {
    val host = LocalHost.current
    val tick = Table.tick
    // Picks up where you left off, even after RetroDesk restarts.
    val g = Table.twos ?: Twos().also { t -> host.getPref("twos")?.let { t.load(it) }; Table.twos = t }
    Bar {
        Button("New") { Table.twos = Twos().also { host.setPref("twos", it.save()) }; Table.tick++ }
        Button("Undo", enabled = g.canUndo) { g.undo(); kept(host) }
    }
    Status("Score ${g.score}   Best ${maxOf(host.number("twos.best"), g.score)}" + when { g.stuck -> "   No moves left"; g.best >= 2048 -> "   You made 2048"; else -> "" })
    Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitEachGesture {
            val way = swipe()
            if (way != null && Table.twos?.move(way) == true) kept(host)
        }
    }) {
        Table.tick
        val game = Table.twos ?: return@Canvas
        val f = Fit(size.width, size.height, 4, 4, 12f)
        val s = f.cell
        round(f.left - 8f, f.top - 8f, s * 4 + 16f, s * 4 + 16f, s * 0.12f, Color(0xFFBBADA0))
        for (i in 0 until 16) {
            val v = game.cells[i]
            val x = f.left + i % 4 * s + s * 0.04f; val y = f.top + i / 4 * s + s * 0.04f
            val w = s * 0.92f
            round(x, y, w, w, s * 0.09f, if (v == 0) Color(0xFFCDC1B4) else tileColour(v))
            if (v > 0) text("$v", x + w / 2, y + w / 2, w * (if (v < 100) 0.48f else if (v < 1000) 0.4f else 0.32f), if (v <= 4) Color(0xFF776E65) else Color.White)
        }
    }
}
