package dev.retrodesk.launcher

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private class CalEv(val id: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean)

private fun dayKey(c: Calendar) = c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)

/** Events from the phone's calendars for the month starting at [monthStart], grouped by day (yyyymmdd). */
private fun loadEvents(ctx: Context, monthStart: Calendar): Map<Int, List<CalEv>> = runCatching {
    val start = monthStart.timeInMillis
    val end = (monthStart.clone() as Calendar).apply { add(Calendar.MONTH, 1) }.timeInMillis
    val out = HashMap<Int, MutableList<CalEv>>()
    val proj = arrayOf(
        CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY,
    )
    CalendarContract.Instances.query(ctx.contentResolver, proj, start, end)?.use { c ->
        while (c.moveToNext()) {
            val ev = CalEv(c.getLong(0), c.getString(1)?.takeIf { it.isNotBlank() } ?: "(No title)", c.getLong(2), c.getLong(3), c.getInt(4) == 1)
            // All-day events are stored as UTC dates, so read their days in UTC.
            val tz = if (ev.allDay) TimeZone.getTimeZone("UTC") else TimeZone.getDefault()
            val d = Calendar.getInstance(tz).apply { timeInMillis = ev.begin }
            val last = Calendar.getInstance(tz).apply { timeInMillis = if (ev.end > ev.begin) ev.end - 1 else ev.begin }
            var n = 0
            while (n < 62 && dayKey(d) <= dayKey(last)) {
                out.getOrPut(dayKey(d)) { mutableListOf() }.add(ev)
                d.add(Calendar.DAY_OF_MONTH, 1); n++
            }
        }
    }
    out.mapValues { (_, v) -> v.sortedWith(compareBy({ !it.allDay }, { it.begin })) }
}.getOrDefault(emptyMap())

/** Control Panel's Date and Time: month grid with events, a day agenda, and the clock. */
@Composable
fun DateTime(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000 - now % 1000) } }
    val todayKey = dayKey(Calendar.getInstance())
    val cal = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.MONTH, w.month)
    }
    val title = SimpleDateFormat("LLLL yyyy", Locale.getDefault()).format(cal.time)
    val startDow = if (s.weekMon) 1 else 0
    val first = (cal.get(Calendar.DAY_OF_WEEK) - 1 - startDow + 7) % 7
    val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val ym = cal.get(Calendar.YEAR) * 10000 + (cal.get(Calendar.MONTH) + 1) * 100
    val sel = w.selDay ?: todayKey
    val events by produceState(emptyMap<Int, List<CalEv>>(), w.month, s.calOk, now / 60000) {
        value = if (s.calOk) withContext(Dispatchers.IO) { loadEvents(ctx, cal) } else emptyMap()
    }
    val names = listOf("S", "M", "T", "W", "T", "F", "S").let { l -> l.drop(startDow) + l.take(startDow) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SmallButton(k, "«") { w.month -= 12 }
            SmallButton(k, "◀") { w.month-- }
            T(title, Modifier.weight(1f), bold = true, align = TextAlign.Center)
            SmallButton(k, "▶") { w.month++ }
            SmallButton(k, "»") { w.month += 12 }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallButton(k, "Today") { w.month = 0; w.selDay = null }
            Box(Modifier.weight(1f)) { Choice(k, "Week starts Monday", s.weekMon, radio = false) { s.weekMon = !s.weekMon; s.saveSettings() } }
        }
        Column(Modifier.fillMaxWidth().field(k).padding(6.dp)) {
            val cells: List<Int?> = List(first) { null } + (1..days).toList()
            Row(Modifier.fillMaxWidth()) { names.forEach { n -> Box(Modifier.weight(1f).height(26.dp), contentAlignment = Alignment.Center) { T(n, color = Pal.muted, bold = true) } } }
            cells.chunked(7).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { d ->
                        if (d == null) { Spacer(Modifier.weight(1f)); return@forEach }
                        val key = ym + d
                        val isToday = key == todayKey
                        val isSel = key == sel
                        val has = events[key]?.isNotEmpty() == true
                        Pressable(Modifier.weight(1f).height(40.dp), onClick = { w.selDay = key }) { _ ->
                            val bg = when {
                                isToday -> Modifier.background(Pal.selection)
                                isSel -> Modifier.border(2.dp, Pal.selection)
                                else -> Modifier
                            }
                            Box(Modifier.fillMaxSize().then(bg), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    T(d.toString(), color = if (isToday) Pal.selectionText else Pal.text, bold = isSel)
                                    if (has) Box(Modifier.size(5.dp).background(if (isToday) Pal.selectionText else Pal.mark, CircleShape)) else Spacer(Modifier.size(5.dp))
                                }
                            }
                        }
                    }
                    repeat(7 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        // The picked day's agenda.
        val selCal = Calendar.getInstance().apply { set(sel / 10000, (sel / 100) % 100 - 1, sel % 100, 9, 0, 0) }
        Column(Modifier.fillMaxWidth().field(k).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            T(SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(selCal.time), bold = true)
            if (!s.calOk) {
                T("Show your calendar's events here.", color = Pal.muted, size = 13.sp)
                SmallButton(k, "Allow") { s.requestCalendarAccess() }
            } else {
                val list = events[sel].orEmpty()
                if (list.isEmpty()) T("No events", color = Pal.muted, size = 13.sp)
                val tf = DateFormat.getTimeInstance(DateFormat.SHORT)
                list.forEach { e ->
                    Pressable(Modifier.fillMaxWidth(), onClick = {
                        s.openIntent(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
                            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end))
                    }) { _ ->
                        Column(Modifier.padding(vertical = 3.dp)) {
                            T(e.title, maxLines = 1)
                            T(if (e.allDay) "All day" else tf.format(Date(e.begin)) + " – " + tf.format(Date(e.end)), color = Pal.muted, size = 12.sp)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallButton(k, "New event") {
                    s.openIntent(Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, selCal.timeInMillis)
                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, selCal.timeInMillis + 3600_000L))
                }
                SmallButton(k, "Open Calendar") {
                    s.openIntent(Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(selCal.timeInMillis.toString()).build()))
                }
            }
        }

        T(DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(now)), Modifier.fillMaxWidth().padding(top = 4.dp), size = 30.sp, align = TextAlign.Center)
        T(DateFormat.getDateInstance(DateFormat.FULL).format(Date(now)), Modifier.fillMaxWidth(), color = Pal.muted, size = 13.sp, align = TextAlign.Center)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            SmallButton(k, "Date & time settings") { s.openIntent(Intent(Settings.ACTION_DATE_SETTINGS)) }
        }
    }
}
