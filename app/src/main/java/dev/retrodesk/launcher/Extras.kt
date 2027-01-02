package dev.retrodesk.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** Passes phone events on to the automation rules. */
class AutomationReceiver(private val s: LauncherState) : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_POWER_CONNECTED -> s.fire("power+")
            Intent.ACTION_POWER_DISCONNECTED -> s.fire("power-")
            Intent.ACTION_BATTERY_LOW -> s.fire("batlow")
            // The first broadcast only reports how things already were.
            Intent.ACTION_HEADSET_PLUG -> if (!isInitialStickyBroadcast) s.fire(if (intent.getIntExtra("state", 0) == 1) "head+" else "head-")
            Intent.ACTION_TIME_TICK -> s.runTimeRules()
        }
    }

    companion object {
        fun filter() = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(Intent.ACTION_TIME_TICK)
        }
    }
}

/** One dot for each desktop page, above the taskbar. */
@Composable
fun PageDots(s: LauncherState, modifier: Modifier = Modifier) {
    Row(modifier) {
        repeat(s.deskPages) { i ->
            Pressable(onClick = { s.goPage(i) }) {
                Box(Modifier.size(28.dp, 22.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(if (i == s.page) 11.dp else 8.dp)
                            .background(if (i == s.page) Color.White else Color.White.copy(alpha = 0.5f), CircleShape)
                            .border(1.dp, Color.Black.copy(alpha = 0.6f), CircleShape),
                    )
                }
            }
        }
    }
}

private val SLOTS = listOf("up" to "Swipe up", "down" to "Swipe down", "left" to "Swipe left", "right" to "Swipe right", "double" to "Double tap")
private val ACTIONS = listOf(
    "none" to "Nothing", "start" to "Start menu", "apps" to "All Programs", "search" to "Search", "shade" to "Phone notification shade",
    "notify" to "Notifications window", "next" to "Next page", "prev" to "Previous page", "desktop" to "Show desktop",
    "standby" to "Stand By", "dark" to "Dark mode on/off",
)
private val TRIGGERS = listOf(
    "time" to "At a time of day", "power+" to "Charger plugged in", "power-" to "Charger unplugged", "batlow" to "Battery low",
    "head+" to "Wired headphones in", "head-" to "Wired headphones out",
)
private val DOES = listOf(
    "dark1" to "Dark mode on", "dark0" to "Dark mode off", "theme" to "Change theme", "wall" to "Change wallpaper",
    "quiet1" to "Quiet mode on", "quiet0" to "Quiet mode off", "standby" to "Stand By", "open" to "Open an app",
)

private fun actionName(s: LauncherState, a: String) =
    if (a.startsWith("app:")) "Open " + s.label(a.removePrefix("app:")) else ACTIONS.firstOrNull { it.first == a }?.second ?: "Nothing"

private fun ruleName(s: LauncherState, rule: String): String {
    val t = rule.substringBefore('>')
    val a = rule.substringAfter('>')
    val kind = a.substringBefore(':')
    val value = a.substringAfter(':', "")
    val whenText = if (t.startsWith("t")) "At " + t.substring(1) else TRIGGERS.firstOrNull { it.first == t }?.second ?: t
    val doText = when (kind) {
        "theme" -> "theme " + (Themes.all(Theme.dark).firstOrNull { it.id == value }?.name ?: value)
        "wall" -> "wallpaper " + (WALLS.firstOrNull { it.first == value }?.second ?: value)
        "open" -> "open " + s.label(value)
        else -> DOES.firstOrNull { it.first == kind }?.second ?: a
    }
    return "$whenText: $doText"
}

/** A filter box over every app and program; picking one reports its key. */
@Composable
private fun AppPicker(s: LauncherState, onPick: (String) -> Unit) {
    val k = s.skin
    var q by remember { mutableStateOf("") }
    Box(Modifier.fillMaxWidth().height(38.dp).field(k).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
        if (q.isEmpty()) T("Type to find an app", color = Pal.muted)
        BasicTextField(
            value = q, onValueChange = { q = it }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), textStyle = TextStyle(fontSize = 15.sp, color = Pal.text),
        )
    }
    s.allEntries().filter { s.label(it).contains(q.trim(), ignoreCase = true) }.take(8).forEach { key ->
        Choice(k, s.label(key), false, radio = true) { onPick(key) }
    }
}

/** Control Panel: desktop pages, gestures and automation. */
@Composable
fun GesturesTab(s: LauncherState) {
    val k = s.skin
    var slot by remember { mutableStateOf("") }
    var pickApp by remember { mutableStateOf(false) }
    Group(k, "Desktop pages") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SmallButton(k, "−") { s.changePages(s.deskPages - 1) }
            T(if (s.deskPages == 1) "1 page" else "${s.deskPages} pages")
            SmallButton(k, "+") { s.changePages(s.deskPages + 1) }
        }
        T("Drag an icon past the side of the screen to move it to the next page.", size = 12.sp, color = Pal.muted)
    }
    Group(k, "Gestures on empty desktop") {
        SLOTS.forEach { (id, name) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                T(name, Modifier.width(100.dp))
                SkinButton(k, actionName(s, s.gestureAction(id)), Modifier.weight(1f)) { slot = if (slot == id) "" else id; pickApp = false }
            }
            if (slot == id) {
                ACTIONS.forEach { (a, label) ->
                    Choice(k, label, s.gestureAction(id) == a, radio = true) { s.setGesture(id, a); slot = "" }
                }
                Choice(k, "Open an app…", s.gestureAction(id).startsWith("app:"), radio = true) { pickApp = !pickApp }
                if (pickApp) AppPicker(s) { key -> s.setGesture(id, "app:$key"); slot = ""; pickApp = false }
            }
        }
    }
    Automation(s)
}

@Composable
private fun Automation(s: LauncherState) {
    val k = s.skin
    var adding by remember { mutableStateOf(false) }
    var trigger by remember { mutableStateOf("") }
    var does by remember { mutableStateOf("") }
    var hour by remember { mutableStateOf(22) }
    var minute by remember { mutableStateOf(0) }
    fun add(action: String) {
        val t = if (trigger == "time") "t%02d:%02d".format(hour, minute) else trigger
        s.changeRules(s.rules + "$t>$action")
        adding = false; trigger = ""; does = ""
    }
    Group(k, "Automation") {
        if (s.rules.isEmpty() && !adding) T("No rules yet.", color = Pal.muted)
        s.rules.forEachIndexed { i, rule ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                T(ruleName(s, rule), Modifier.weight(1f), size = 13.sp)
                SmallButton(k, "✕") { s.changeRules(s.rules.filterIndexed { j, _ -> j != i }) }
            }
        }
        if (!adding) SkinButton(k, "Add a rule") { adding = true; trigger = ""; does = "" }
        else {
            T("When", bold = true)
            TRIGGERS.forEach { (id, name) -> Choice(k, name, trigger == id, radio = true) { trigger = id } }
            if (trigger == "time") Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallButton(k, "−") { hour = (hour + 23) % 24 }
                T("%02d h".format(hour))
                SmallButton(k, "+") { hour = (hour + 1) % 24 }
                SmallButton(k, "−") { minute = (minute + 55) % 60 }
                T("%02d min".format(minute))
                SmallButton(k, "+") { minute = (minute + 5) % 60 }
            }
            if (trigger.isNotEmpty()) {
                T("Do", bold = true)
                DOES.forEach { (id, name) ->
                    Choice(k, name, does == id, radio = true) { if (id == "theme" || id == "wall" || id == "open") does = id else add(id) }
                }
                when (does) {
                    "theme" -> Themes.all(Theme.dark).forEach { t -> Choice(k, "  " + t.name, false, radio = true) { add("theme:" + t.id) } }
                    "wall" -> WALLS.forEach { (id, label) -> Choice(k, "  $label", false, radio = true) { add("wall:$id") } }
                    "open" -> AppPicker(s) { key -> add("open:$key") }
                }
            }
            SkinButton(k, "Cancel") { adding = false }
        }
        T("Charger, battery and headphone rules need RetroDesk running. Opening an app works only while RetroDesk is on screen.", size = 12.sp, color = Pal.muted)
    }
}

// ---------- Search ----------

/** Works out + − × ÷ with brackets; null for anything else. */
fun calculate(text: String): Double? {
    val src = text.replace('×', '*').replace('÷', '/').replace(" ", "")
    if (src.length > 60 || src.none { it in "+-*/" } || src.any { it !in "0123456789.+-*/()" }) return null
    var at = 0
    var depth = 0
    fun sum(): Double {
        fun factor(): Double {
            if (++depth > 30) throw IllegalArgumentException()
            val c = src[at]
            val v = when {
                c == '-' -> { at++; -factor() }
                c == '+' -> { at++; factor() }
                c == '(' -> { at++; val inner = sum(); require(src[at] == ')'); at++; inner }
                else -> {
                    val from = at
                    while (at < src.length && (src[at].isDigit() || src[at] == '.')) at++
                    src.substring(from, at).toDouble()
                }
            }
            depth--
            return v
        }
        fun product(): Double {
            var v = factor()
            while (at < src.length && (src[at] == '*' || src[at] == '/')) {
                val op = src[at++]
                v = if (op == '*') v * factor() else v / factor()
            }
            return v
        }
        var v = product()
        while (at < src.length && (src[at] == '+' || src[at] == '-')) {
            val op = src[at++]
            v = if (op == '+') v + product() else v - product()
        }
        return v
    }
    return runCatching { val v = sum(); require(at == src.length); v }.getOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }
}

private val SETTING_PAGES = listOf(
    "Wi-Fi settings" to Settings.ACTION_WIFI_SETTINGS,
    "Bluetooth settings" to Settings.ACTION_BLUETOOTH_SETTINGS,
    "Display settings" to Settings.ACTION_DISPLAY_SETTINGS,
    "Sound settings" to Settings.ACTION_SOUND_SETTINGS,
    "Battery saver settings" to Settings.ACTION_BATTERY_SAVER_SETTINGS,
    "App settings" to Settings.ACTION_APPLICATION_SETTINGS,
    "Storage settings" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
    "Location settings" to Settings.ACTION_LOCATION_SOURCE_SETTINGS,
    "Security settings" to Settings.ACTION_SECURITY_SETTINGS,
    "Date and time settings" to Settings.ACTION_DATE_SETTINGS,
)

@Composable
fun SearchExtrasTop(q: String) {
    val v = calculate(q.trim()) ?: return
    val shown = if (v == Math.floor(v) && Math.abs(v) < 1e15) v.toLong().toString() else v.toString()
    T("= $shown", Modifier.padding(horizontal = 8.dp, vertical = 10.dp), size = 20.sp, bold = true)
}

@Composable
private fun ResultRow(title: String, detail: String, onClick: () -> Unit) {
    Pressable(Modifier.fillMaxWidth(), onClick = onClick) { p ->
        Column(Modifier.fillMaxWidth().then(if (p) Modifier.selectionFill() else Modifier).padding(horizontal = 8.dp, vertical = 5.dp)) {
            T(title, color = if (p) Pal.selectionText else Pal.text, maxLines = 1)
            if (detail.isNotEmpty()) T(detail, color = if (p) Pal.selectionText else Pal.muted, size = 11.sp, maxLines = 1)
        }
    }
}

/** Settings pages and files whose names match, listed under the apps. */
@Composable
fun SearchExtras(s: LauncherState, q: String, onFile: (File) -> Unit, onSetting: (String) -> Unit) {
    val word = q.trim()
    if (word.length < 2) return
    SETTING_PAGES.filter { it.first.contains(word, ignoreCase = true) }.forEach { (name, action) ->
        ResultRow(name, "Phone settings") { onSetting(action) }
    }
    val files by produceState(emptyList<File>(), word, s.filesAccess) {
        value = emptyList()
        if (!s.filesAccess) return@produceState
        // Wait for a pause in typing before reading the folders.
        delay(250)
        value = withContext(Dispatchers.IO) {
            val found = ArrayList<File>()
            listOf(
                Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_DOCUMENTS, Environment.DIRECTORY_PICTURES,
                Environment.DIRECTORY_DCIM, Environment.DIRECTORY_MUSIC, Environment.DIRECTORY_MOVIES,
            ).forEach { dir ->
                if (found.size < 30) runCatching {
                    phoneDir(dir).walkTopDown().maxDepth(4).onEnter { !it.name.startsWith(".") }
                        .filter { it.isFile && !it.name.startsWith(".") && it.name.contains(word, ignoreCase = true) }
                        .take(30 - found.size).forEach { found.add(it) }
                }
            }
            found
        }
    }
    files.forEach { f -> ResultRow(f.name, f.parentFile?.name.orEmpty()) { onFile(f) } }
}
