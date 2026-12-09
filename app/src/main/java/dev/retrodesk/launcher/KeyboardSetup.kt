package dev.retrodesk.launcher

import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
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

/** Control Panel > Keyboard: setting up and tuning the RetroDesk Keyboard app. */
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

    var height by remember { mutableStateOf(s.prefs.kbHeight) }
    var numbers by remember { mutableStateOf(s.prefs.kbNumbers) }
    var pc by remember { mutableStateOf(s.prefs.kbPc) }
    var suggest by remember { mutableStateOf(s.prefs.kbSuggest) }
    var haptic by remember { mutableStateOf(s.prefs.kbHaptic) }

    Group(k, "On-screen keyboard") {
        T(
            when {
                !installed -> "RetroDesk Keyboard is not installed. Install its APK from the same build."
                active -> "RetroDesk Keyboard is in use"
                enabled -> "Turned on, not selected"
                else -> "Installed, not turned on"
            },
            size = 13.sp, color = if (installed) Pal.muted else Pal.alert,
        )
        if (installed) {
            if (!enabled) SkinButton(k, "Turn on…") { ctx.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            else if (!active) SkinButton(k, "Switch to it…") { imm.showInputMethodPicker() }
        }
    }
    Group(k, "Size") {
        listOf("Small" to 85, "Normal" to 100, "Large" to 120).forEach { (n, v) ->
            Choice(k, n, height == v, radio = true) { height = v; s.prefs.kbHeight = v }
        }
    }
    Group(k, "Keys") {
        Choice(k, "PC key row (Esc, Ctrl, Alt, Win, arrows, F1 to F12)", pc, radio = false) { pc = !pc; s.prefs.kbPc = pc }
        Choice(k, "Number row", numbers, radio = false) { numbers = !numbers; s.prefs.kbNumbers = numbers }
        Choice(k, "Suggestions and auto-correct", suggest, radio = false) { suggest = !suggest; s.prefs.kbSuggest = suggest }
        Choice(k, "Vibrate on key press", haptic, radio = false) { haptic = !haptic; s.prefs.kbHaptic = haptic }
        T("The keyboard follows RetroDesk's theme. Changes show the next time it opens. In Secure Mode it learns nothing and keeps no clipboard history.", size = 12.sp, color = Pal.muted)
    }
}
