package dev.retrodesk.launcher

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Things a hardware keyboard shortcut can do. [def] is the factory chord; "Meta" alone means the Windows key by itself. */
enum class KeyAct(val label: String, val def: String) {
    START("Start menu", "Meta"),
    RUN("Run", "Meta+R"),
    EXPLORER("File Explorer", "Meta+E"),
    DESKTOP("Show desktop", "Meta+D"),
    SEARCH("Search", "Meta+S"),
    LOCK("Stand by", "Meta+L"),
    SWITCH("Next window", "Alt+TAB"),
    CLOSE("Close window", "Alt+F4"),
    NEW_WINDOW("New window of this program", "Ctrl+N"),
    MINIMIZE("Minimize window", "Meta+DPAD_DOWN"),
    MAXIMIZE("Maximize or restore", "Meta+DPAD_UP"),
    FULLSCREEN("Full screen", "F11"),
    SNAP_LEFT("Snap window left", "Meta+DPAD_LEFT"),
    SNAP_RIGHT("Snap window right", "Meta+DPAD_RIGHT"),
    TASKMGR("Task Manager", "Ctrl+Shift+ESCAPE"),
    CMD("Command Prompt", "Ctrl+Alt+T"),
    WEB("Web Explorer", "Ctrl+Alt+W"),
}

/** Chords are written "Ctrl+Alt+Shift+Meta+KEY", with KEY the Android key name without KEYCODE_. */
object Chords {
    private val MODS = listOf("Ctrl", "Alt", "Shift", "Meta")

    fun isModifier(code: Int) = code in setOf(
        KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT, KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT,
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT, KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT,
    )

    fun isMeta(code: Int) = code == KeyEvent.KEYCODE_META_LEFT || code == KeyEvent.KEYCODE_META_RIGHT

    /** The chord for a key press, or null for a bare modifier. */
    fun of(ev: KeyEvent): String? {
        if (isModifier(ev.keyCode)) return null
        val mods = buildList {
            if (ev.isCtrlPressed) add("Ctrl")
            if (ev.isAltPressed) add("Alt")
            if (ev.isShiftPressed) add("Shift")
            if (ev.isMetaPressed) add("Meta")
        }
        return (mods + KeyEvent.keyCodeToString(ev.keyCode).removePrefix("KEYCODE_")).joinToString("+")
    }

    /** Reads nicely: "Ctrl+Shift+Esc", "Win+Left", "Win". */
    fun pretty(chord: String): String {
        if (chord.isBlank()) return "None"
        return chord.split("+").joinToString("+") { part ->
            when (part) {
                "Meta" -> "Win"
                "ESCAPE" -> "Esc"
                "DPAD_LEFT" -> "Left"; "DPAD_RIGHT" -> "Right"; "DPAD_UP" -> "Up"; "DPAD_DOWN" -> "Down"
                "TAB" -> "Tab"; "ENTER" -> "Enter"; "SPACE" -> "Space"; "DEL" -> "Backspace"; "FORWARD_DEL" -> "Delete"
                else -> if (part.length > 2 && part.all { it.isUpperCase() || it == '_' || it.isDigit() }) part.lowercase().replaceFirstChar { it.uppercase() } else part
            }
        }
    }

    /** Whether a chord has a modifier, so typing plain letters never triggers anything. */
    fun valid(chord: String) = chord == "Meta" || Regex("F\\d+").matches(chord) || MODS.any { chord.startsWith("$it+") } && !chord.endsWith("+")
}

/** Control Panel → Keyboard. */
@Composable
fun KeyboardTab(s: LauncherState) {
    val k = s.skin
    KeyboardSetup(s)
    Group(k, "Keyboard shortcuts") {
        Choice(k, "Use a hardware keyboard", s.kbOn, radio = false) { s.kbOn = !s.kbOn; s.saveKeys() }
        T(
            "Tap a shortcut, then press the new keys. Esc cancels. Android keeps a few for itself, such as Alt+Tab on some phones.",
            Modifier.padding(horizontal = 6.dp, vertical = 4.dp), size = 12.sp, color = Pal.muted,
        )
    }
    Group(k, "Shortcuts") {
        KeyAct.entries.forEach { a ->
            val listening = s.kbCapture == a
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                T(a.label, Modifier.weight(1f), size = 13.sp)
                SmallButton(k, if (listening) "Press keys…" else Chords.pretty(s.chordOf(a))) { s.kbCapture = if (listening) null else a }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallButton(k, "Clear selected") { s.kbCapture?.let { s.setChord(it, "") }; s.kbCapture = null }
        SmallButton(k, "Restore defaults") { s.kbCapture = null; s.resetChords() }
    }
}
