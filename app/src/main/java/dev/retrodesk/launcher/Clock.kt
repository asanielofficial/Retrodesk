package dev.retrodesk.launcher

import android.content.Intent
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

private val DAY_NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

/** Process-wide stopwatch, so it keeps running while the window is closed. */
object Stopwatch {
    var running by mutableStateOf(false)
    private var base by mutableLongStateOf(0L)
    private var acc by mutableLongStateOf(0L)
    val laps = mutableStateListOf<Long>()
    fun elapsed(): Long = acc + if (running) SystemClock.elapsedRealtime() - base else 0L
    fun toggle() {
        if (running) { acc = elapsed(); running = false } else { base = SystemClock.elapsedRealtime(); running = true }
    }
    fun lap() { if (running) laps.add(elapsed()) }
    fun reset() { running = false; acc = 0L; laps.clear() }
}

private fun hms(ms: Long): String {
    val t = ms / 1000
    return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, (t / 60) % 60, t % 60) else "%02d:%02d".format(t / 60, t % 60)
}

private fun timeText(ctx: android.content.Context, h: Int, m: Int): String {
    val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }
    return android.text.format.DateFormat.getTimeFormat(ctx).format(c.time)
}

private fun daysText(d: Int): String = when (d) {
    0 -> "Once"
    127 -> "Every day"
    31 -> "Weekdays"
    96 -> "Weekends"
    else -> DAY_NAMES.filterIndexed { i, _ -> d and (1 shl i) != 0 }.joinToString(" ")
}

@Composable
fun ClockApp(s: LauncherState, w: Win) {
    val k = s.skin
    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Tabs(k, listOf("Alarms", "Timer", "Stopwatch", "World"), w.tab) { w.tab = it }
        Column(Modifier.fillMaxWidth().weight(1f).panel(k).padding(8.dp)) {
            when (w.tab) {
                0 -> AlarmsTab(s)
                1 -> TimerTab(s)
                2 -> StopwatchTab(s)
                else -> WorldTab(s)
            }
        }
    }
}

// ---------- alarms ----------
@Composable
private fun ColumnScope.AlarmsTab(s: LauncherState) {
    val k = s.skin
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(ClockStore.alarms(s.prefs)) }
    var edit by remember { mutableStateOf<AlarmItem?>(null) }
    var fresh by remember { mutableStateOf(false) }
    // Alarms that ring once switch themselves off in the background; pick that up.
    LaunchedEffect(Unit) { while (true) { delay(1000); val n = ClockStore.alarms(s.prefs); if (n != list) list = n } }
    fun commit(n: List<AlarmItem>) { list = n; ClockStore.saveAlarms(s.prefs, n) }

    val e = edit
    if (e != null) {
        AlarmEditor(s, e, fresh, onSave = { a ->
            commit(if (list.any { it.id == a.id }) list.map { if (it.id == a.id) a else it } else list + a)
            ClockStore.sync(ctx, a)
            if (a.on) s.requestNotifyPermission()
            edit = null
        }, onDelete = {
            ClockStore.cancel(ctx, "a", e.id)
            e.soundFile.takeIf { it.isNotEmpty() }?.let { File(ctx.filesDir, it).delete() }
            commit(list.filter { it.id != e.id }); edit = null
        }, onCancel = { edit = null })
        return
    }

    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { AnalogClockFace(Modifier.size(112.dp)) }
    val next = remember(list) { ClockStore.nextEvent(s.prefs) }
    T(
        if (next != null) "Next: " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(Date(next)) else "No alarms set",
        Modifier.fillMaxWidth().padding(bottom = 6.dp), color = Pal.muted, size = 13.sp, align = TextAlign.Center, maxLines = 1,
    )
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        list.sortedWith(compareBy({ it.hour }, { it.minute })).forEach { a ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Pressable(Modifier.weight(1f), onClick = { fresh = false; edit = a }) { _ ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        T(timeText(ctx, a.hour, a.minute), size = 26.sp, bold = true, color = if (a.on) Pal.text else Pal.muted, maxLines = 1)
                        T(daysText(a.days) + if (a.label.isNotBlank()) " · " + a.label else "", size = 12.sp, color = Pal.muted, maxLines = 1)
                    }
                }
                SmallButton(k, if (a.on) "On" else "Off") {
                    val n = a.copy(on = !a.on)
                    commit(list.map { if (it.id == a.id) n else it }); ClockStore.sync(ctx, n)
                    if (n.on) s.requestNotifyPermission()
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
        SkinButton(k, "Add alarm") {
            val c = Calendar.getInstance()
            fresh = true
            edit = AlarmItem(ClockStore.newId(list.map { it.id }), c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), 0, "", true, "")
        }
    }
}

@Composable
private fun AlarmEditor(s: LauncherState, a: AlarmItem, fresh: Boolean, onSave: (AlarmItem) -> Unit, onDelete: () -> Unit, onCancel: () -> Unit) {
    val k = s.skin
    val ctx = LocalContext.current
    var h by remember { mutableIntStateOf(a.hour) }
    var m by remember { mutableIntStateOf(a.minute) }
    var days by remember { mutableIntStateOf(a.days) }
    var label by remember { mutableStateOf(a.label) }
    var sound by remember { mutableStateOf(a.sound) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            SmallButton(k, "−") { h = (h + 23) % 24 }
            T("%02d".format(h), Modifier.width(60.dp), size = 38.sp, bold = true, align = TextAlign.Center, maxLines = 1)
            SmallButton(k, "+") { h = (h + 1) % 24 }
            T(":", Modifier.padding(horizontal = 6.dp), size = 38.sp, bold = true, maxLines = 1)
            SmallButton(k, "−") { m = (m + 59) % 60 }
            T("%02d".format(m), Modifier.width(60.dp), size = 38.sp, bold = true, align = TextAlign.Center, maxLines = 1)
            SmallButton(k, "+") { m = (m + 1) % 60 }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            SmallButton(k, "−5 min") { m = (m + 55) % 60 }
            SmallButton(k, "+5 min") { m = (m + 5) % 60 }
            SmallButton(k, "−1 h") { h = (h + 23) % 24 }
            SmallButton(k, "+1 h") { h = (h + 1) % 24 }
        }
        T(daysText(days), Modifier.fillMaxWidth(), color = Pal.muted, size = 13.sp, align = TextAlign.Center, maxLines = 1)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            DAY_NAMES.forEachIndexed { i, d ->
                val on = days and (1 shl i) != 0
                Pressable(Modifier.weight(1f), onClick = { days = days xor (1 shl i) }) { p ->
                    Box(
                        Modifier.fillMaxWidth().height(36.dp)
                            .background(if (on) Pal.selection else Pal.face).border(1.dp, Pal.outline),
                        contentAlignment = Alignment.Center,
                    ) { T(d.take(2), size = 12.sp, color = if (on) Pal.selectionText else if (p) Pal.muted else Pal.text, maxLines = 1) }
                }
            }
        }
        BasicTextField(
            label, { label = it.take(40) }, Modifier.fillMaxWidth().height(36.dp).field(k).padding(horizontal = 8.dp, vertical = 8.dp), singleLine = true,
            textStyle = TextStyle(fontSize = 15.sp, color = Pal.text), cursorBrush = SolidColor(Pal.text),
            decorationBox = { inner -> Box { if (label.isEmpty()) T("Label", color = Pal.muted, size = 15.sp); inner() } },
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T("Sound: " + if (sound.isEmpty()) "Default" else sound.substringAfter('|'), Modifier.weight(1f), size = 13.sp, maxLines = 1)
            SmallButton(k, "Choose…") {
                val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
                s.requestDocument(pick) { uri ->
                    if (uri != null) runCatching {
                        val name = s.displayName(uri)
                        val fn = "alarm_sound_${a.id}_${System.currentTimeMillis()}.dat"
                        ctx.contentResolver.openInputStream(uri)!!.use { i -> File(ctx.filesDir, fn).outputStream().use { o -> i.copyTo(o) } }
                        sound.substringBefore('|').takeIf { it.isNotEmpty() && it != a.soundFile }?.let { File(ctx.filesDir, it).delete() }
                        sound = "$fn|$name"
                    }.onFailure { s.error("Clock", "That sound couldn't be used.") }
                }
            }
            if (sound.isNotEmpty()) SmallButton(k, "Default") { sound = "" }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            SkinButton(k, "Save") { onSave(a.copy(hour = h, minute = m, days = days, label = label.trim(), on = true, sound = sound)) }
            if (!fresh) SkinButton(k, "Delete") { onDelete() }
            SkinButton(k, "Cancel") { onCancel() }
        }
    }
}

// ---------- timer ----------
@Composable
private fun ColumnScope.TimerTab(s: LauncherState) {
    val k = s.skin
    val ctx = LocalContext.current
    var timers by remember { mutableStateOf(ClockStore.timers(s.prefs)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var set by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            val n = ClockStore.timers(s.prefs); if (n != timers) timers = n
            delay(250)
        }
    }
    fun commit(n: List<TimerItem>) { timers = n; ClockStore.saveTimers(s.prefs, n) }
    fun start(ms: Long) {
        if (ms <= 0L) return
        val t = TimerItem(ClockStore.newId(timers.map { it.id }), ms, System.currentTimeMillis() + ms, ms)
        commit(timers + t); ClockStore.schedule(ctx, "t", t.id, t.endAt)
        s.requestNotifyPermission()
    }

    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T(hms(set), Modifier.fillMaxWidth(), size = 40.sp, bold = true, align = TextAlign.Center, maxLines = 1)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            SmallButton(k, "+1 h") { set += 3_600_000L }
            SmallButton(k, "+10 m") { set += 600_000L }
            SmallButton(k, "+1 m") { set += 60_000L }
            SmallButton(k, "+10 s") { set += 10_000L }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            SkinButton(k, "Start", enabled = set > 0L) { start(set); set = 0L }
            SkinButton(k, "Clear", enabled = set > 0L) { set = 0L }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            listOf("1 min" to 60_000L, "5 min" to 300_000L, "10 min" to 600_000L, "30 min" to 1_800_000L).forEach { (l, ms) -> SmallButton(k, l) { start(ms) } }
        }
        timers.forEach { t ->
            val left = t.remaining(now)
            Column(Modifier.fillMaxWidth().border(1.dp, Pal.outline).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    T(hms(left + 999), Modifier.weight(1f), size = 28.sp, bold = true, color = if (t.running) Pal.text else Pal.muted, maxLines = 1)
                    SmallButton(k, if (t.running) "Pause" else "Resume") {
                        val n = if (t.running) { ClockStore.cancel(ctx, "t", t.id); t.copy(endAt = 0L, leftMs = left) }
                        else { val e = System.currentTimeMillis() + t.leftMs; ClockStore.schedule(ctx, "t", t.id, e); t.copy(endAt = e) }
                        commit(timers.map { if (it.id == t.id) n else it })
                    }
                    SmallButton(k, "✕") { ClockStore.cancel(ctx, "t", t.id); commit(timers.filter { it.id != t.id }) }
                }
                Box(Modifier.fillMaxWidth().height(8.dp).background(Pal.face).border(1.dp, Pal.outline)) {
                    val frac = if (t.totalMs > 0) 1f - left.toFloat() / t.totalMs else 1f
                    Box(Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0f, 1f)).background(Pal.selection))
                }
            }
        }
    }
}

// ---------- stopwatch ----------
@Composable
private fun ColumnScope.StopwatchTab(s: LauncherState) {
    val k = s.skin
    var t by remember { mutableLongStateOf(Stopwatch.elapsed()) }
    LaunchedEffect(Stopwatch.running) {
        t = Stopwatch.elapsed()
        while (Stopwatch.running) { t = Stopwatch.elapsed(); delay(33) }
        t = Stopwatch.elapsed()
    }
    fun fmt(ms: Long) = "%s.%02d".format(hms(ms), (ms / 10) % 100)
    T(fmt(t), Modifier.fillMaxWidth().padding(vertical = 10.dp), size = 40.sp, bold = true, align = TextAlign.Center, maxLines = 1)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        SkinButton(k, if (Stopwatch.running) "Stop" else "Start") { Stopwatch.toggle() }
        SkinButton(k, "Lap", enabled = Stopwatch.running) { Stopwatch.lap() }
        SkinButton(k, "Reset", enabled = !Stopwatch.running && (t > 0L || Stopwatch.laps.isNotEmpty())) { Stopwatch.reset(); t = 0L }
    }
    Column(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp).verticalScroll(rememberScrollState())) {
        val laps = Stopwatch.laps.toList()
        laps.indices.reversed().forEach { i ->
            val split = laps[i] - (if (i > 0) laps[i - 1] else 0L)
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                T("Lap ${i + 1}", Modifier.weight(1f), color = Pal.muted, size = 14.sp, maxLines = 1)
                T(fmt(split), Modifier.weight(1.2f), size = 14.sp, maxLines = 1)
                T(fmt(laps[i]), color = Pal.muted, size = 14.sp, maxLines = 1)
            }
        }
    }
}

// ---------- world clocks ----------
@Composable
private fun ColumnScope.WorldTab(s: LauncherState) {
    val k = s.skin
    val ctx = LocalContext.current
    var zones by remember { mutableStateOf(s.prefs.zones) }
    var adding by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000 - now % 1000) } }
    fun commit(n: List<String>) { zones = n; s.prefs.zones = n }
    fun city(id: String) = id.substringAfterLast('/').replace('_', ' ')

    if (adding) {
        val all = remember { TimeZone.getAvailableIDs().filter { it.contains('/') && !it.startsWith("Etc/") && !it.startsWith("SystemV") && !it.startsWith("US/") }.sorted() }
        val shown = remember(q) { val t = q.trim(); if (t.isEmpty()) all else all.filter { city(it).contains(t, true) || it.contains(t, true) } }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicTextField(
                q, { q = it }, Modifier.weight(1f).height(36.dp).field(k).padding(horizontal = 8.dp, vertical = 8.dp), singleLine = true,
                textStyle = TextStyle(fontSize = 15.sp, color = Pal.text), cursorBrush = SolidColor(Pal.text),
                decorationBox = { inner -> Box { if (q.isEmpty()) T("Search cities", color = Pal.muted, size = 15.sp); inner() } },
            )
            SmallButton(k, "✕") { adding = false; q = "" }
        }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp)) {
            items(shown, key = { it }) { id ->
                Pressable(Modifier.fillMaxWidth(), onClick = { if (id !in zones) commit(zones + id); adding = false; q = "" }) { p ->
                    Row(Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.selection) else Modifier).padding(horizontal = 6.dp, vertical = 8.dp)) {
                        T(city(id), Modifier.weight(1f), color = if (p) Pal.selectionText else Pal.text, maxLines = 1)
                        T(id.substringBefore('/'), color = if (p) Pal.selectionMuted else Pal.muted, size = 12.sp, maxLines = 1)
                    }
                }
            }
        }
        return
    }

    val here = TimeZone.getDefault()
    @Composable fun row(id: String?, tz: TimeZone, name: String, region: String) {
        val c = Calendar.getInstance(tz).apply { timeInMillis = now }
        val l = Calendar.getInstance().apply { timeInMillis = now }
        val dd = (c.get(Calendar.YEAR) * 400 + c.get(Calendar.DAY_OF_YEAR)) - (l.get(Calendar.YEAR) * 400 + l.get(Calendar.DAY_OF_YEAR))
        val day = when { dd == 0 -> "Today"; dd > 0 -> "Tomorrow"; else -> "Yesterday" }
        val off = (tz.getOffset(now) - here.getOffset(now)) / 60000
        val offText = if (off == 0) "same time" else (if (off > 0) "+" else "−") + (kotlin.math.abs(off) / 60) + "h" + (if (kotlin.math.abs(off) % 60 != 0) " ${kotlin.math.abs(off) % 60}m" else "")
        val fmt = android.text.format.DateFormat.getTimeFormat(ctx).apply { timeZone = tz }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f)) {
                T(name, size = 16.sp, bold = true, maxLines = 1)
                T("$region · $day, $offText", size = 12.sp, color = Pal.muted, maxLines = 1)
            }
            T(fmt.format(Date(now)), size = 24.sp, bold = true, maxLines = 1)
            if (id != null) SmallButton(k, "✕") { commit(zones.filter { it != id }) }
        }
    }
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
        row(null, here, "Here", city(here.id))
        zones.forEach { id -> row(id, TimeZone.getTimeZone(id), city(id), id.substringBefore('/')) }
    }
    Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) { SkinButton(k, "Add city") { adding = true } }
}
