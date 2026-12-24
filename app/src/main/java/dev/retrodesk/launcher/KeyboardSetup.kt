package dev.retrodesk.launcher

import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private const val KB_PKG = "dev.retrodesk.keyboard"

/** Control Panel > Keyboard: setting up and tuning the HyperBoard app. */
@Composable
fun KeyboardSetup(s: LauncherState) {
    val k = s.skin
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1500); tick++ } }
    @Suppress("UNUSED_EXPRESSION") tick
    val installed = runCatching { ctx.packageManager.getPackageInfo(KB_PKG, 0); true }.getOrDefault(false)
    // Android 14+ hides the enabled-keyboards setting from apps, so ask the input method manager instead.
    val imm = ctx.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager
    val enabled = runCatching { imm.enabledInputMethodList.any { it.packageName == KB_PKG } }.getOrDefault(false)
    val active = runCatching {
        (Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: "").startsWith("$KB_PKG/")
    }.getOrDefault(false)

    val pr = s.prefs
    var height by remember { mutableStateOf(pr.kbHeight) }
    var hand by remember { mutableStateOf(pr.kbOneHand) }
    var margin by remember { mutableStateOf(pr.kbMargin) }
    var gap by remember { mutableStateOf(pr.kbGap) }
    var textSize by remember { mutableStateOf(pr.kbText) }
    var numbers by remember { mutableStateOf(pr.kbNumbers) }
    var pc by remember { mutableStateOf(pr.kbPc) }
    var haptic by remember { mutableStateOf(pr.kbHaptic) }
    var click by remember { mutableStateOf(pr.kbClick) }
    var suggest by remember { mutableStateOf(pr.kbSuggest) }
    var autoFix by remember { mutableStateOf(pr.kbAutoFix) }
    var autoCap by remember { mutableStateOf(pr.kbAutoCap) }
    var swipe by remember { mutableStateOf(pr.kbSwipe) }
    var words by remember { mutableStateOf(pr.kbWords) }
    var symbols by remember { mutableStateOf(pr.kbSymbols) }
    var altsText by remember { mutableStateOf(pr.kbAlts) }
    var dbl by remember { mutableStateOf(pr.kbDouble) }
    var sample by remember { mutableStateOf("") }

    Group(k, "HyperBoard") {
        T(
            when {
                !installed -> "HyperBoard is not installed. Install its APK from the same build."
                active -> "HyperBoard is in use"
                enabled -> "Turned on, not selected"
                else -> "Installed, not turned on"
            },
            size = 13.sp, color = if (installed) Pal.muted else Pal.alert,
        )
        if (installed) {
            if (!enabled) SkinButton(k, "Turn on…") { ctx.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            else if (!active) SkinButton(k, "Switch to it…") { imm.showInputMethodPicker() }
        }
        BasicTextField(
            value = sample, onValueChange = { sample = it },
            modifier = Modifier.fillMaxWidth().field(k).padding(6.dp),
            textStyle = TextStyle(color = Pal.text, fontSize = 14.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Pal.text),
        )
    }
    Group(k, "Size") {
        SkinSlider(k, (height - 70) / 70f, Modifier.fillMaxWidth(), true) { f -> height = 70 + (f.coerceIn(0f, 1f) * 70).toInt(); pr.kbHeight = height }
        T("$height%", size = 12.sp, color = Pal.muted)
        listOf("Small" to 85, "Normal" to 100, "Large" to 120, "Extra large" to 140).forEach { (n, v) ->
            Choice(k, n, height == v, radio = true) { height = v; pr.kbHeight = v }
        }
    }
    Group(k, "One-handed") {
        listOf("Off" to "off", "Left" to "left", "Right" to "right").forEach { (n, v) ->
            Choice(k, n, hand == v, radio = true) { hand = v; pr.kbOneHand = v }
        }
    }
    Group(k, "Bottom margin") {
        listOf(0, 8, 16, 24, 32, 48, 64).forEach { v ->
            Choice(k, if (v == 0) "None" else "$v dp", margin == v, radio = true) { margin = v; pr.kbMargin = v }
        }
        T("Raise this if the bottom row is cut off or too close to the gesture bar.", size = 12.sp, color = Pal.muted)
    }
    Group(k, "Key spacing") {
        listOf("Tight" to 2, "Normal" to 3, "Wide" to 5).forEach { (n, v) ->
            Choice(k, n, gap == v, radio = true) { gap = v; pr.kbGap = v }
        }
    }
    Group(k, "Key text") {
        listOf("Small" to 85, "Normal" to 100, "Large" to 120).forEach { (n, v) ->
            Choice(k, n, textSize == v, radio = true) { textSize = v; pr.kbText = v }
        }
    }
    KbPick(s, "Layout", "layout", listOf("QWERTY" to "qwerty", "QWERTZ" to "qwertz", "AZERTY" to "azerty", "Dvorak" to "dvorak", "Colemak" to "colemak", "Custom" to "custom"))
    if (installed) SkinButton(k, "Themes and layouts…") {
        runCatching { ctx.startActivity(Intent().setClassName(KB_PKG, "$KB_PKG.CustomizeActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    KbPick(s, "Corners (Gel and Glass)", "corner", listOf("Theme" to "-1", "Square" to "0", "Soft" to "6", "Round" to "12", "Pill" to "22"))
    KbPick(s, "Key font", "font", listOf("Sans" to "sans", "Serif" to "serif", "Mono" to "mono"))
    Group(k, "Key feel") {
        KbFlag(s, "Bold letters", "bold")
        KbFlag(s, "Popup above pressed key", "popup")
        KbFlag(s, "Long-press hints on keys", "hints")
        KbFlag(s, "Emoji key on bottom row", "emojikey")
        KbFlag(s, "Clipboard key on bottom row", "clipkey")
        KbFlag(s, "Key borders", "borders")
        KbFlag(s, "Swipe left from delete to remove words", "swipedel")
        KbFlag(s, "Answer sums typed with =", "calc")
    }
    KbPick(s, "Long-press delay", "longms", listOf("Short" to "250", "Normal" to "380", "Long" to "550"))
    KbPick(s, "Vibration", "vibe", listOf("System" to "0", "Light" to "10", "Medium" to "25", "Strong" to "45"))
    KbPick(s, "Space bar cursor speed", "cursor", listOf("Slow" to "22", "Normal" to "14", "Fast" to "8"))
    KbPick(s, "Delete repeat speed", "repeat", listOf("Slow" to "80", "Normal" to "45", "Fast" to "28"))
    KbPick(s, "Number row height", "numh", listOf("Full" to "100", "Short" to "80", "Shortest" to "65"))
    KbPick(s, "Top strip height", "striph", listOf("Small" to "85", "Normal" to "100", "Large" to "125"))
    KbPick(s, "Space bar width", "spacew", listOf("Narrow" to "3", "Normal" to "4", "Wide" to "6"))
    KbPick(s, "Key left of the space bar", "leftkey", listOf("Automatic" to "auto", "Apostrophe" to "'", "Hyphen" to "-", "Exclamation" to "!", "Question" to "?"))
    KbToolbar(s)
    Group(k, "GIFs, stickers and images") {
        KbFlag(s, "Safe search", "safe")
        KbKeyField(s, "KLIPY API key", "klipykey")
        KbKeyField(s, "GIPHY API key", "giphykey")
        KbFlag(s, "Show saved packs on the sticker page", "packs")
        if (installed) SkinButton(k, "Sticker packs…") {
            runCatching { ctx.startActivity(Intent().setClassName(KB_PKG, "$KB_PKG.StickerActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        T("Online GIFs and stickers need a KLIPY or GIPHY key. Images need no key. Google and Yahoo open as a small web page: tap to look, hold a picture to send it. Online search is off in Secure Mode.", size = 12.sp, color = Pal.muted)
    }
    KbPick(s, "GIF and sticker source", "gifsrc", listOf("KLIPY" to "klipy", "GIPHY" to "giphy"))
    KbPick(s, "Image source", "imgsrc", listOf("Openverse" to "openverse", "Wikimedia Commons" to "wikimedia", "Google" to "google", "Yahoo" to "yahoo"))
    Group(k, "Keys") {
        Choice(k, "PC key row (Esc, Ctrl, Alt, Win, arrows, F1 to F12)", pc, radio = false) { pc = !pc; pr.kbPc = pc }
        Choice(k, "Number row", numbers, radio = false) { numbers = !numbers; pr.kbNumbers = numbers }
        Choice(k, "Vibrate on key press", haptic, radio = false) { haptic = !haptic; pr.kbHaptic = haptic }
        Choice(k, "Click sound", click, radio = false) { click = !click; pr.kbClick = click }
    }
    Group(k, "Typing") {
        Choice(k, "Swipe typing", swipe, radio = false) { swipe = !swipe; pr.kbSwipe = swipe }
        Choice(k, "Suggestions", suggest, radio = false) { suggest = !suggest; pr.kbSuggest = suggest }
        Choice(k, "Auto-correct", autoFix, radio = false) { autoFix = !autoFix; pr.kbAutoFix = autoFix }
        Choice(k, "Capital at the start of a sentence", autoCap, radio = false) { autoCap = !autoCap; pr.kbAutoCap = autoCap }
        Choice(k, "Two spaces make a full stop", dbl, radio = false) { dbl = !dbl; pr.kbDouble = dbl }
        T("It learns which words follow which, from what you type (never in Secure Mode or password fields). The keyboard follows RetroDesk's theme. Changes show the next time it opens. Swipe over letters to type a word; swipe along the space bar to move the cursor. In Secure Mode it learns nothing and keeps no clipboard history.", size = 12.sp, color = Pal.muted)
    }
    Group(k, "My words") {
        T("One per line. A shortcut expands as you type: omw = on my way", size = 12.sp, color = Pal.muted)
        BasicTextField(
            value = words, onValueChange = { words = it; pr.kbWords = it },
            modifier = Modifier.fillMaxWidth().field(k).padding(6.dp),
            textStyle = TextStyle(color = Pal.text, fontSize = 14.sp), minLines = 4,
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Pal.text),
        )
    }
    Group(k, "My symbols") {
        T("One row per line, up to four. Put spaces between longer items, such as emoji or snippets. Reach it with the star key on the symbol pages.", size = 12.sp, color = Pal.muted)
        BasicTextField(
            value = symbols, onValueChange = { symbols = it; pr.kbSymbols = it },
            modifier = Modifier.fillMaxWidth().field(k).padding(6.dp),
            textStyle = TextStyle(color = Pal.text, fontSize = 14.sp), minLines = 4,
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Pal.text),
        )
        val presets = listOf(
            "Currency" to "€ £ ¥ ¢ ₹ ₩ ₿ ₽ ₺ ฿",
            "Math" to "± × ÷ ≠ ≈ ≤ ≥ ∞ √ ∑ π °",
            "Arrows" to "← → ↑ ↓ ↔ ↕ ⇐ ⇒ ↩ ↪",
            "Greek" to "α β γ δ ε θ λ μ π σ φ ω",
            "Marks" to "© ® ™ § ¶ † ‡ • … ‰ №",
            "Faces" to "¯\\_(ツ)_/¯ (╯°□°)╯ ಠ_ಠ ʕ•ᴥ•ʔ",
        )
        presets.chunked(3).forEach { chunk ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                chunk.forEach { (n, v) ->
                    SmallButton(k, n) {
                        val lines = symbols.lines().filter { it.isNotBlank() }
                        if (lines.size < 4) { symbols = (lines + v).joinToString("\n"); pr.kbSymbols = symbols }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallButton(k, "Clear") { symbols = ""; pr.kbSymbols = "" }
        }
    }
    Group(k, "Long-press letters") {
        T("Extra items shown when a key is held, one key per line: a = àáâ", size = 12.sp, color = Pal.muted)
        BasicTextField(
            value = altsText, onValueChange = { altsText = it; pr.kbAlts = it },
            modifier = Modifier.fillMaxWidth().field(k).padding(6.dp),
            textStyle = TextStyle(color = Pal.text, fontSize = 14.sp), minLines = 3,
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Pal.text),
        )
    }
}

@Composable
private fun KbPick(s: LauncherState, title: String, key: String, options: List<Pair<String, String>>) {
    var cur by remember { mutableStateOf(s.prefs.kbx(key)) }
    Group(s.skin, title) {
        options.forEach { (name, v) -> Choice(s.skin, name, cur == v, radio = true) { cur = v; s.prefs.setKbx(key, v) } }
    }
}

@Composable
private fun KbFlag(s: LauncherState, title: String, key: String) {
    var on by remember { mutableStateOf(s.prefs.kbx(key) == "1") }
    Choice(s.skin, title, on, radio = false) { on = !on; s.prefs.setKbx(key, if (on) "1" else "0") }
}

@Composable
private fun KbToolbar(s: LauncherState) {
    var on by remember { mutableStateOf(s.prefs.kbx("toolbar").split(',').filter { it.isNotBlank() }) }
    Group(s.skin, "Toolbar") {
        KbFlag(s, "Show the toolbar above the keys", "tools")
        listOf(
            "Quick settings" to "settings", "GIFs" to "gif", "Stickers" to "sticker",
            "Image search" to "image", "Emoji" to "emoji", "Clipboard" to "clip",
            "Text editing" to "edit", "Incognito" to "incognito", "Tools" to "kit",
        ).forEach { (name, id) ->
            Choice(s.skin, name, id in on, radio = false) {
                on = if (id in on) on - id else on + id
                s.prefs.setKbx("toolbar", on.joinToString(","))
            }
        }
        T("Buttons appear in the order you turn them on.", size = 12.sp, color = Pal.muted)
    }
}

@Composable
private fun KbKeyField(s: LauncherState, title: String, key: String) {
    var value by remember { mutableStateOf(s.prefs.kbx(key)) }
    T(title, size = 13.sp)
    BasicTextField(
        value = value, onValueChange = { value = it.trim(); s.prefs.setKbx(key, value) }, singleLine = true,
        modifier = Modifier.fillMaxWidth().field(s.skin).padding(6.dp),
        textStyle = TextStyle(color = Pal.text, fontSize = 14.sp),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(Pal.text),
    )
}
