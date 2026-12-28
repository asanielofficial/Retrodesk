package dev.retrodesk.plugin.games

import kotlin.math.abs
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.Label
import dev.retrodesk.sdk.LocalHost
import dev.retrodesk.sdk.RetroPlugin
import kotlinx.coroutines.delay

class GamesPlugin : RetroPlugin {
    override val name = "Games"
    @Composable override fun Content() = GamesWindow()
}

/** Games in progress live here, so minimising or closing the window doesn't lose them. */
private object Table {
    var screen by mutableStateOf("")
    var level by mutableIntStateOf(0)
    var mines = Mines(9, 9, 10)
    var seconds by mutableIntStateOf(0)
    var flagging by mutableStateOf(false)
    var cards = Klondike()
    var twos: Twos? = null
    var picked by mutableStateOf<Pair<Int, Int>?>(null)
    /** Goes up after every move; the games themselves are plain objects. */
    var tick by mutableIntStateOf(0)
}

private val LEVELS = listOf(Triple(9, 9, 10), Triple(9, 14, 22), Triple(10, 16, 35))
private val LEVEL_NAMES = listOf("Beginner", "Middle", "Expert")

private fun newMines(level: Int) {
    val (w, h, n) = LEVELS[level]
    Table.level = level; Table.mines = Mines(w, h, n); Table.seconds = 0; Table.tick++
}

@Composable
private fun GamesWindow() {
    Column(Modifier.fillMaxSize().padding(6.dp)) {
        when (Table.screen) {
            "mines" -> Minesweeper()
            "cards" -> Solitaire()
            "twos" -> Numbers()
            else -> {
                Label("Games", size = 16f, bold = true)
                Button("Minesweeper", Modifier.fillMaxWidth().padding(top = 10.dp)) { Table.screen = "mines" }
                Button("Solitaire", Modifier.fillMaxWidth().padding(top = 6.dp)) { Table.screen = "cards" }
                Button("2048", Modifier.fillMaxWidth().padding(top = 6.dp)) { Table.screen = "twos" }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Minesweeper() {
    val host = LocalHost.current
    val c = host.colors
    val tick = Table.tick
    val g = Table.mines
    // Keyed on the game's state, not every move, so quick tapping doesn't restart the second.
    LaunchedEffect(g, g.laid, g.over) {
        while (g.laid && !g.over) { delay(1000); if (host.foreground) Table.seconds++ }
    }
    fun act(i: Int, flag: Boolean) {
        val was = g.over
        if (flag) g.toggleFlag(i) else g.dig(i)
        if (!was && g.won) {
            val key = "best." + Table.level
            val best = host.getPref(key)?.toIntOrNull()
            if (best == null || Table.seconds < best) host.setPref(key, Table.seconds.toString())
            val wins = "wins." + Table.level
            host.setPref(wins, ((host.getPref(wins)?.toIntOrNull() ?: 0) + 1).toString())
        }
        Table.tick++
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Button("Games") { Table.screen = "" }
        Button(LEVEL_NAMES[Table.level]) { newMines((Table.level + 1) % LEVELS.size) }
        Button("New") { newMines(Table.level) }
        Button(if (Table.flagging) "⚑ Flagging" else "⛏ Digging") { Table.flagging = !Table.flagging }
    }
    val best = host.getPref("best." + Table.level)
    Label(
        "Mines ${g.count - g.flags}   Time ${Table.seconds}" + (best?.let { "   Best $it" } ?: "") + (host.getPref("wins." + Table.level)?.let { "   Won $it" } ?: "") + when { g.won -> "   You win"; g.lost -> "   Boom"; else -> "" },
        Modifier.padding(vertical = 6.dp), size = 14f, bold = true,
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cell = minOf(maxWidth / g.w, 40.dp)
        val scroll = rememberScrollState()
        key(Table.tick) { Column(Modifier.verticalScroll(scroll)) {
            for (y in 0 until g.h) Row {
                for (x in 0 until g.w) {
                    val i = y * g.w + x
                    val open = g.open[i]
                    val shown = g.lost && g.mine[i]
                    Box(
                        Modifier.size(cell).background(if (open && g.mine[i]) c.alert else if (open || shown) c.window else c.face)
                            .border(if (open) 1.dp else 2.dp, if (open) c.shadow else c.light)
                            .combinedClickable(onClick = { act(i, Table.flagging && !g.open[i]) }, onLongClick = { act(i, !Table.flagging) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        val n = if (open && !g.mine[i]) g.near(i) else 0
                        when {
                            shown || (open && g.mine[i]) -> Label("✱", size = 16f, bold = true, color = c.text)
                            g.flag[i] -> Label("⚑", size = 16f, color = c.alert)
                            n > 0 -> Label("$n", size = 16f, bold = true, color = NUMBERS[n - 1])
                        }
                    }
                }
            }
        } }
    }
}

private val NUMBERS = listOf(0xFF1E50D0, 0xFF1E8A2E, 0xFFD02020, 0xFF5A2A9A, 0xFF8A3A10, 0xFF108080, 0xFF303030, 0xFF707070).map { Color(it) }

@Composable
private fun Solitaire() {
    val tick = Table.tick
    val g = Table.cards
    val c = LocalHost.current.colors

    fun moved() { Table.picked = null; Table.tick++ }
    /** First tap picks a card up, a tap elsewhere puts it down, a second tap on it sends it where it can go. */
    fun tap(pile: Int, index: Int) {
        val held = Table.picked
        if (held != null) {
            if (held == pile to index) { g.auto(pile, index); moved(); return }
            if (g.move(held.first, held.second, pile)) { moved(); return }
        }
        Table.picked = if (g.movable(pile, index)) pile to index else null
        Table.tick++
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Button("Games") { Table.screen = "" }
        Button("Deal") { Table.cards = Klondike(g.draw); moved() }
        Button("Draw ${g.draw}") { Table.cards = Klondike(if (g.draw == 1) 3 else 1); moved() }
        Button("Undo", enabled = g.canUndo) { g.undo(); moved() }
        Button("Finish") { g.finish(); moved() }
    }
    Label(if (g.won) "You win!  Moves ${g.moves}" else "Moves ${g.moves}", Modifier.padding(vertical = 4.dp), size = 13f, bold = g.won)
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0B6B35))) {
        val gap = 2.dp
        val cw = minOf((maxWidth - gap * 8) / 7, 60.dp)
        val ch = cw * 1.45f
        val scroll = rememberScrollState()
        key(Table.tick) { Column(Modifier.verticalScroll(scroll).padding(gap)) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                Slot(cw, ch, { g.drawCards(); moved() }) { if (g.piles[0].isNotEmpty()) Back(cw, ch) else Label("↻", size = 20f, color = Color.White) }
                Slot(cw, ch, { if (g.piles[1].isNotEmpty()) tap(1, g.piles[1].size - 1) }) {
                    g.piles[1].lastOrNull()?.let { Face(it, cw, ch, Table.picked?.first == 1) }
                }
                Box(Modifier.width(cw))
                for (p in 2..5) Slot(cw, ch, { val n = g.piles[p].size; if (Table.picked != null || n > 0) tap(p, maxOf(0, n - 1)) }) {
                    val top = g.piles[p].lastOrNull()
                    if (top != null) Face(top, cw, ch, Table.picked?.first == p) else Label("A", size = 16f, color = Color.White)
                }
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (col in 0 until 7) {
                    val p = 6 + col
                    val pile = g.piles[p]
                    val hidden = g.down[col]
                    val step = ch * 0.34f
                    val stepDown = ch * 0.14f
                    fun top(i: Int): Dp = stepDown * minOf(i, hidden) + step * maxOf(0, i - hidden)
                    Box(Modifier.width(cw).height(top(maxOf(0, pile.size - 1)) + ch)) {
                        if (pile.isEmpty()) Slot(cw, ch, { tap(p, 0) }) { Label("K", size = 14f, color = Color.White) }
                        for (i in pile.indices) Box(Modifier.offset(y = top(i)).clickable { tap(p, i) }) {
                            if (i < hidden) Back(cw, ch) else Face(pile[i], cw, ch, Table.picked?.let { it.first == p && i >= it.second } == true)
                        }
                    }
                }
            }
        } }
    }
}

@Composable
private fun Slot(w: Dp, h: Dp, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.size(w, h).border(1.dp, Color(0x66FFFFFF)).clickable { onClick() }, contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun Back(w: Dp, h: Dp) {
    val c = LocalHost.current.colors
    Box(Modifier.size(w, h).background(c.titleStart).border(2.dp, Color.White))
}

@Composable
private fun Face(card: Int, w: Dp, h: Dp, picked: Boolean) {
    val ink = if (Cards.red(card)) Color(0xFFC01818) else Color(0xFF111111)
    Box(Modifier.size(w, h).background(if (picked) Color(0xFFFFF2A8) else Color.White).border(if (picked) 2.dp else 1.dp, Color(0xFF333333))) {
        Label(Cards.name(card), Modifier.padding(start = 3.dp, top = 1.dp), size = 13f, bold = true, color = ink, maxLines = 1)
        Label(Cards.SUITS[card / 13], Modifier.align(Alignment.BottomEnd).padding(end = 3.dp), size = 20f, color = ink)
    }
}

@Composable
private fun Numbers() {
    val host = LocalHost.current
    val c = host.colors
    val tick = Table.tick
    // Picks up where you left off, even after RetroDesk restarts.
    val g = Table.twos ?: Twos().also { t -> host.getPref("twos")?.let { t.load(it) }; Table.twos = t }
    val best = host.getPref("twos.best")?.toIntOrNull() ?: 0

    fun kept() {
        host.setPref("twos", g.save())
        if (g.score > best) host.setPref("twos.best", g.score.toString())
        Table.tick++
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Button("Games") { Table.screen = "" }
        Button("New") { Table.twos = Twos().also { host.setPref("twos", it.save()) }; Table.tick++ }
        Button("Undo", enabled = g.canUndo) { g.undo(); kept() }
    }
    Label("Score ${g.score}   Best ${maxOf(best, g.score)}" + when { g.stuck -> "   No moves left"; g.best >= 2048 -> "   You made 2048"; else -> "" },
        Modifier.padding(vertical = 6.dp), size = 14f, bold = true)
    BoxWithConstraints(
        Modifier.fillMaxSize().pointerInput(g) {
            awaitEachGesture {
                val down = awaitFirstDown()
                var last = down.position
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    last = change.position
                    if (!change.pressed) break
                }
                val dx = last.x - down.position.x
                val dy = last.y - down.position.y
                if (maxOf(abs(dx), abs(dy)) > 40f && g.move(if (abs(dx) > abs(dy)) (if (dx < 0) 0 else 1) else (if (dy < 0) 2 else 3))) kept()
            }
        },
    ) {
        val cell = minOf(minOf(maxWidth, maxHeight) / 4, 90.dp)
        key(Table.tick) { Column(Modifier.background(c.shadow).padding(3.dp)) {
            for (y in 0 until 4) Row {
                for (x in 0 until 4) {
                    val v = g.cells[y * 4 + x]
                    Box(Modifier.size(cell - 2.dp).padding(2.dp).background(if (v == 0) c.face else tileColour(v)), contentAlignment = Alignment.Center) {
                        if (v > 0) Label("$v", size = if (v < 1000) 22f else 16f, bold = true, color = if (v <= 4) Color(0xFF333333) else Color.White, maxLines = 1)
                    }
                }
            }
        } }
    }
}

private val TILES = listOf(0xFFEEE4DA, 0xFFEDE0C8, 0xFFF2B179, 0xFFF59563, 0xFFF67C5F, 0xFFF65E3B, 0xFFD9B24A, 0xFFC9A227, 0xFFB38F10, 0xFF5A8A3A, 0xFF2F6F5F).map { Color(it) }
private fun tileColour(v: Int): Color = TILES[(Integer.numberOfTrailingZeros(v) - 1).coerceIn(0, TILES.size - 1)]
