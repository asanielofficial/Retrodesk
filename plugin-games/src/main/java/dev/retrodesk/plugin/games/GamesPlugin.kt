package dev.retrodesk.plugin.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import dev.retrodesk.sdk.Label
import dev.retrodesk.sdk.LocalHost
import dev.retrodesk.sdk.RetroPlugin

class GamesPlugin : RetroPlugin {
    override val name = "Games"
    @Composable override fun Content() = GamesWindow()
}

/** Games in progress live here, so minimising or closing the window doesn't lose them. */
internal object Table {
    var screen by mutableStateOf("")
    var level by mutableIntStateOf(0)
    var mines = Mines(9, 9, 10)
    var seconds by mutableIntStateOf(0)
    var flagging by mutableStateOf(false)
    var cards = Klondike()
    var picked by mutableStateOf<Pair<Int, Int>?>(null)
    var twos: Twos? = null
    var blocks: Blocks? = null
    var sudoku: Sudoku? = null
    var square by mutableIntStateOf(-1)
    var pencil by mutableStateOf(false)
    var reversi = Reversi()
    var skill by mutableIntStateOf(1)
    var snake = Snake()
    var running by mutableStateOf(false)
    /** Goes up after every move; the games themselves are plain objects. */
    var tick by mutableIntStateOf(0)
}

private val GAMES = listOf("blocks" to "Blocks", "cards" to "Solitaire", "mines" to "Minesweeper", "sudoku" to "Sudoku", "reversi" to "Reversi", "twos" to "2048", "snake" to "Snake")

@Composable
private fun GamesWindow() {
    Column(Modifier.fillMaxSize().padding(6.dp)) {
        when (Table.screen) {
            "mines" -> Minesweeper()
            "cards" -> Solitaire()
            "twos" -> Numbers()
            "blocks" -> BlocksGame()
            "sudoku" -> SudokuGame()
            "reversi" -> ReversiGame()
            "snake" -> SnakeGame()
            else -> Menu()
        }
    }
}

@Composable
private fun Menu() {
    val c = LocalHost.current.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GAMES.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (id, title) ->
                    Column(
                        Modifier.weight(1f).background(c.window).border(1.dp, c.border).clickable { Table.screen = id }.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Canvas(Modifier.size(64.dp)) { icon(id) }
                        Label(title, Modifier.padding(top = 6.dp), size = 14f, bold = true, maxLines = 1)
                    }
                }
                if (pair.size == 1) Column(Modifier.weight(1f)) {}
            }
        }
    }
}

/** A small picture of each game. */
private fun DrawScope.icon(id: String) {
    val s = size.width
    val u = s / 4f
    when (id) {
        "blocks" -> listOf(0 to 1, 0 to 2, 1 to 2, 2 to 2).forEach { (x, y) -> bevel(x * u + u / 2, y * u, u, PIECES[1]) }
            .also { bevel(1.5f * u, 0f, u, PIECES[3]); bevel(2.5f * u, 0f, u, PIECES[3]) }
        "cards" -> {
            round(u * 0.3f, u * 0.3f, u * 2.2f, u * 3.2f, u * 0.3f, Color(0xFF1C4E9A))
            round(u * 1.4f, u * 0.5f, u * 2.3f, u * 3.3f, u * 0.3f, Color.White)
            ring(u * 1.4f, u * 0.5f, u * 2.3f, u * 3.3f, u * 0.3f, Color(0xFF333333), 2f)
            text("♠", u * 2.55f, u * 2.15f, u * 1.8f, Color(0xFF111111))
        }
        "mines" -> {
            bevel(0f, 0f, s, Color(0xFFC0C0C0), edge = s * 0.08f)
            dot(s / 2, s / 2, s * 0.22f, Color(0xFF111111))
            box(s * 0.16f, s * 0.47f, s * 0.68f, s * 0.06f, Color(0xFF111111)); box(s * 0.47f, s * 0.16f, s * 0.06f, s * 0.68f, Color(0xFF111111))
            dot(s * 0.43f, s * 0.43f, s * 0.05f, Color.White)
        }
        "sudoku" -> {
            box(0f, 0f, s, s, Color.White)
            for (i in 0..3) { box(i * (s - 3f) / 3f, 0f, 3f, s, Color(0xFF333333)); box(0f, i * (s - 3f) / 3f, s, 3f, Color(0xFF333333)) }
            text("5", s / 6, s / 6, u, Color(0xFF111111)); text("3", s / 2, s / 2, u, Color(0xFF1E50D0)); text("7", s * 5 / 6, s * 5 / 6, u, Color(0xFF111111))
        }
        "reversi" -> {
            box(0f, 0f, s, s, FELT)
            for (y in 0..1) for (x in 0..1) dot(s * (0.3f + 0.4f * x), s * (0.3f + 0.4f * y), s * 0.17f, if (x == y) Color(0xFFF4F4F4) else Color(0xFF161616))
        }
        "twos" -> {
            round(0f, 0f, s, s, u * 0.4f, Color(0xFFBBADA0))
            listOf("2" to tileColour(2), "4" to tileColour(4), "8" to tileColour(8), "16" to tileColour(16)).forEachIndexed { i, (n, colour) ->
                val x = u * 0.25f + (i % 2) * u * 1.85f; val y = u * 0.25f + (i / 2) * u * 1.85f
                round(x, y, u * 1.65f, u * 1.65f, u * 0.25f, colour)
                text(n, x + u * 0.82f, y + u * 0.82f, u * 0.85f, if (i < 2) Color(0xFF555555) else Color.White)
            }
        }
        "snake" -> {
            round(0f, 0f, s, s, u * 0.3f, Color(0xFF12351E))
            listOf(0 to 2, 1 to 2, 1 to 1, 2 to 1).forEach { (x, y) -> round(x * u + u * 0.4f, y * u + u * 0.2f, u * 0.92f, u * 0.92f, u * 0.25f, Color(0xFF63D46A)) }
            dot(u * 3.2f, u * 2.9f, u * 0.4f, Color(0xFFE8453C))
        }
    }
}

internal val FELT = Color(0xFF007A2E)
