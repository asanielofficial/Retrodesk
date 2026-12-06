package dev.retrodesk.launcher

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Widgets RetroDesk draws itself. Their ids are negative: -(copy * 1000 + ordinal + 1). */
enum class RdWidget(val label: String, val w: Float, val h: Float) {
    ANALOG("Analog clock", 150f, 168f),
    DIGITAL("Digital clock", 200f, 110f),
    MONTH("Calendar", 220f, 200f),
    BATTERY("Battery and storage", 200f, 130f),
    NOTE("Note", 200f, 150f),
}

fun rdKind(id: Int): RdWidget? = if (id < 0) RdWidget.entries.getOrNull((-id) % 1000 - 1) else null

/** Wall-clock time in milliseconds, ticking each second. */
@Composable
private fun nowMs(): State<Long> = produceState(System.currentTimeMillis()) {
    while (true) { value = System.currentTimeMillis(); delay(1000 - value % 1000) }
}

@Composable
fun RdWidgetBody(s: LauncherState, id: Int, kind: RdWidget) {
    Box(
        Modifier.fillMaxSize().background(Pal.window).padding(4.dp).then(
            // Clocks open the Clock app when tapped.
            if (kind == RdWidget.ANALOG || kind == RdWidget.DIGITAL) Modifier.pointerInput(Unit) { detectTapGestures(onTap = { s.open(Builtin.CLOCK) }) } else Modifier,
        ),
    ) {
        when (kind) {
            RdWidget.ANALOG -> AnalogClockFace()
            RdWidget.DIGITAL -> DigitalClock()
            RdWidget.MONTH -> MonthWidget(s)
            RdWidget.BATTERY -> BatteryWidget()
            RdWidget.NOTE -> NoteWidget(s, id)
        }
    }
}

@Composable
fun AnalogClockFace(modifier: Modifier = Modifier.fillMaxSize()) {
    val now by nowMs()
    val ring = Pal.text; val sec = Pal.alert; val tick = Pal.muted
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = minOf(size.width, size.height) / 2 - 4.dp.toPx()
        drawCircle(ring, r, c, style = Stroke(2.dp.toPx()))
        for (i in 0 until 12) {
            val a = i * PI / 6
            val l = if (i % 3 == 0) 8.dp.toPx() else 4.dp.toPx()
            drawLine(tick, c + Offset((sin(a) * (r - l)).toFloat(), (-cos(a) * (r - l)).toFloat()), c + Offset((sin(a) * r).toFloat(), (-cos(a) * r).toFloat()), 1.5f.dp.toPx())
        }
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val s = cal.get(Calendar.SECOND) + (now % 1000) / 1000.0
        val m = cal.get(Calendar.MINUTE) + s / 60
        val h = (cal.get(Calendar.HOUR) % 12) + m / 60
        fun hand(frac: Double, len: Float, w: Float, col: androidx.compose.ui.graphics.Color) {
            val a = frac * 2 * PI
            drawLine(col, c, c + Offset((sin(a) * len).toFloat(), (-cos(a) * len).toFloat()), w, androidx.compose.ui.graphics.StrokeCap.Round)
        }
        hand(h / 12, r * 0.5f, 4.dp.toPx(), ring)
        hand(m / 60, r * 0.75f, 3.dp.toPx(), ring)
        hand(s.toInt() / 60.0, r * 0.85f, 1.dp.toPx(), sec)
        drawCircle(ring, 3.dp.toPx(), c)
    }
}

@Composable
private fun DigitalClock() {
    val now by nowMs()
    val ctx = LocalContext.current
    val time = android.text.format.DateFormat.getTimeFormat(ctx).format(Date(now))
    val date = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(now))
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        T(time, size = 40.sp, bold = true, maxLines = 1)
        T(date, size = 13.sp, color = Pal.muted, maxLines = 1)
    }
}

@Composable
private fun MonthWidget(s: LauncherState) {
    val now by nowMs()
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val today = cal.get(Calendar.DAY_OF_MONTH)
    val title = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(now))
    val first = (cal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
    val dow = first.get(Calendar.DAY_OF_WEEK) // 1 = Sunday
    val lead = if (s.weekMon) (dow + 5) % 7 else dow - 1
    val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val rows = (lead + days + 6) / 7
    val heads = if (s.weekMon) listOf("M", "T", "W", "T", "F", "S", "S") else listOf("S", "M", "T", "W", "T", "F", "S")
    Column(Modifier.fillMaxSize()) {
        T(title, Modifier.fillMaxWidth(), size = 13.sp, bold = true, align = TextAlign.Center, maxLines = 1)
        Row(Modifier.fillMaxWidth()) {
            heads.forEach { T(it, Modifier.weight(1f), size = 10.sp, color = Pal.muted, align = TextAlign.Center, maxLines = 1) }
        }
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth().weight(1f)) {
                for (c in 0 until 7) {
                    val d = r * 7 + c - lead + 1
                    val isToday = d == today
                    Box(
                        Modifier.weight(1f).fillMaxHeight().then(if (isToday) Modifier.background(Pal.selection) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (d in 1..days) T("$d", size = 11.sp, color = if (isToday) Pal.selectionText else Pal.text, align = TextAlign.Center, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryWidget() {
    val ctx = LocalContext.current
    val tick by produceState(0) { while (true) { delay(30_000); value++ } }
    val b = remember(tick) { ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }
    val level = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val status = b?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
    val st = remember(tick) { runCatching { StatFs(Environment.getExternalStorageDirectory().path) }.getOrNull() }
    val total = st?.totalBytes ?: 0L
    val used = if (st != null) total - st.availableBytes else 0L
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
        Meter("Battery" + if (charging) " (charging)" else "", pct / 100f, "$pct%")
        Meter("Storage", if (total > 0) used.toFloat() / total else 0f, "${used / 1_000_000_000L} of ${total / 1_000_000_000L} GB")
    }
}

@Composable
private fun Meter(label: String, frac: Float, text: String) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            T(label, Modifier.weight(1f), size = 12.sp, maxLines = 1)
            T(text, size = 12.sp, color = Pal.muted, maxLines = 1)
        }
        Box(Modifier.fillMaxWidth().height(12.dp).background(Pal.face).border(1.dp, Pal.outline)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0f, 1f)).background(Pal.selection))
        }
    }
}

@Composable
private fun NoteWidget(s: LauncherState, id: Int) {
    var text by remember(id) { mutableStateOf(s.prefs.widgetNote(id)) }
    Box(Modifier.fillMaxSize()) {
        if (text.isEmpty()) T("Write a note", color = Pal.muted, size = 14.sp)
        BasicTextField(
            text, { text = it; s.prefs.setWidgetNote(id, it) }, Modifier.fillMaxSize(),
            textStyle = TextStyle(fontSize = 14.sp, color = Pal.text), cursorBrush = SolidColor(Pal.text),
        )
    }
}
