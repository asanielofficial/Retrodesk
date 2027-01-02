package dev.retrodesk.plugin.rchat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.Label
import dev.retrodesk.sdk.LocalHost
import dev.retrodesk.sdk.selectedRow
import org.json.JSONArray
import org.json.JSONObject

/** How RChat is drawn. A colour of 0 follows the theme. */
internal data class ChatLook(
    val text: Float = 14f,
    val round: Float = 10f,
    val mine: Int = 0,
    val theirs: Int = 0,
    val width: Float = 280f,
    val gap: Float = 3f,
    val avatars: Boolean = true,
    val times: Boolean = true,
    val reactions: List<String> = REACTIONS,
) {
    fun write(): String = JSONObject().put("text", text.toDouble()).put("round", round.toDouble()).put("mine", mine).put("theirs", theirs)
        .put("width", width.toDouble()).put("gap", gap.toDouble()).put("avatars", avatars).put("times", times).put("reactions", JSONArray(reactions)).toString()

    companion object {
        fun read(s: String?): ChatLook = runCatching {
            val o = JSONObject(s!!)
            val d = ChatLook()
            val r = o.optJSONArray("reactions")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
            ChatLook(
                o.optDouble("text", 14.0).toFloat().coerceIn(11f, 22f), o.optDouble("round", 10.0).toFloat().coerceIn(0f, 20f),
                o.optInt("mine"), o.optInt("theirs"), o.optDouble("width", 280.0).toFloat().coerceIn(180f, 340f),
                o.optDouble("gap", 3.0).toFloat().coerceIn(0f, 10f), o.optBoolean("avatars", true), o.optBoolean("times", true),
                if (r.size == d.reactions.size) r else d.reactions,
            )
        }.getOrDefault(ChatLook())
    }
}

internal val LocalLook = compositionLocalOf { ChatLook() }

/** Black or white, whichever can be read on [c]. */
internal fun readableOn(c: Color) = if (c.red * 0.299f + c.green * 0.587f + c.blue * 0.114f > 0.55f) Color.Black else Color.White

private val COLOURS = listOf(0xFF1565C0, 0xFF00897B, 0xFF2E7D32, 0xFF6A1B9A, 0xFFC2185B, 0xFFEF6C00, 0xFF424242, 0xFFE0E0E0, 0xFFFFF3C4).map { Color(it).toArgb() }

private val EMOJI = listOf("👍", "👎", "❤️", "😂", "😮", "😢", "😡", "🎉", "🔥", "👏", "🙏", "💯", "😍", "🤔", "😅", "👀", "✅", "❌", "🤝", "💀", "🥳", "😴", "🤯", "⭐")

/** A bar you drag; the fill shows the value. */
@Composable
private fun Slide(label: String, value: Float, min: Float, max: Float, onChange: (Float) -> Unit) {
    val c = LocalHost.current.colors
    val change by rememberUpdatedState(onChange)
    Label("$label  ${value.toInt()}", size = 12f)
    Box(
        Modifier.fillMaxWidth().height(30.dp).background(c.window).border(1.dp, c.border)
            .pointerInput(min, max) {
                awaitEachGesture {
                    fun send(x: Float) = change(min + (x / size.width).coerceIn(0f, 1f) * (max - min))
                    val down = awaitFirstDown()
                    send(down.position.x); down.consume()
                    while (true) {
                        val p = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!p.pressed) break
                        send(p.position.x); p.consume()
                    }
                }
            },
    ) { Box(Modifier.fillMaxHeight().fillMaxWidth(((value - min) / (max - min)).coerceIn(0f, 1f)).selectedRow()) }
}

@Composable
private fun Dots(label: String, chosen: Int, pick: (Int) -> Unit) {
    val c = LocalHost.current.colors
    Label(label, size = 12f)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Button("Theme" + if (chosen == 0) " ✓" else "") { pick(0) }
        COLOURS.forEach { argb ->
            Box(Modifier.size(32.dp).background(Color(argb)).border(if (chosen == argb) 4.dp else 1.dp, if (chosen == argb) c.selection else c.border).clickable { pick(argb) })
        }
    }
}

/** The appearance dialog: a sample conversation on top that changes as you do. */
@Composable
internal fun Appearance(start: ChatLook, onChange: (ChatLook) -> Unit) {
    val c = LocalHost.current.colors
    var look by remember { mutableStateOf(start) }
    var slot by remember { mutableIntStateOf(-1) }
    fun set(l: ChatLook) { look = l; onChange(l) }

    androidx.compose.runtime.CompositionLocalProvider(LocalLook provides look) {
        Column(Modifier.fillMaxWidth().background(c.window).border(1.dp, c.border).padding(6.dp)) {
            Bubble("Sam", "9:41", "Are we still on for tonight?", false) {}
            Bubble("", "9:42", "Yes. See you at 8.", true, reactions = listOf(look.reactions[0])) {}
        }
    }
    Slide("Text size", look.text, 11f, 22f) { set(look.copy(text = it)) }
    Slide("Corner roundness", look.round, 0f, 20f) { set(look.copy(round = it)) }
    Slide("Bubble width", look.width, 180f, 340f) { set(look.copy(width = it)) }
    Slide("Space between messages", look.gap, 0f, 10f) { set(look.copy(gap = it)) }
    Dots("Your bubbles", look.mine) { set(look.copy(mine = it)) }
    Dots("Their bubbles", look.theirs) { set(look.copy(theirs = it)) }
    MenuLine(if (look.avatars) "☑ Pictures by names" else "☐ Pictures by names") { set(look.copy(avatars = !look.avatars)) }
    MenuLine(if (look.times) "☑ Time under messages" else "☐ Time under messages") { set(look.copy(times = !look.times)) }
    Label("Reactions (tap one to swap it)", size = 12f)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        look.reactions.forEachIndexed { i, e ->
            Box(Modifier.size(42.dp).then(if (slot == i) Modifier.selectedRow() else Modifier.border(1.dp, c.border)).clickable { slot = if (slot == i) -1 else i }, contentAlignment = Alignment.Center) {
                Label(e, size = 19f)
            }
        }
    }
    if (slot >= 0) EMOJI.chunked(6).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            row.forEach { e ->
                Box(Modifier.size(40.dp).clickable { set(look.copy(reactions = look.reactions.toMutableList().also { it[slot] = e })); slot = -1 }, contentAlignment = Alignment.Center) {
                    Label(e, size = 20f)
                }
            }
        }
    }
    Button("Reset appearance") { set(ChatLook()); slot = -1 }
}
