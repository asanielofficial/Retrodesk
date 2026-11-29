package dev.retrodesk.launcher

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

val TASKBAR_H = 48.dp

@Composable
fun Taskbar(s: LauncherState) {
    val k = s.skin
    val bg = when (k) {
        SkinKind.CLASSIC -> Modifier.background(Pal.face).drawBehind {
            drawRect(Pal.light, Offset.Zero, Size(size.width, 1.dp.toPx()))
            drawRect(Pal.hi, Offset(0f, 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        }
        SkinKind.LUNA -> Modifier.background(Brush.verticalGradient(
            0f to Color(0xFF1F2F86), 0.03f to Color(0xFF3165C4), 0.06f to Color(0xFF3682E5), 0.12f to Color(0xFF3883E5),
            0.2f to Color(0xFF235BD6), 0.5f to Color(0xFF2157D6), 0.86f to Color(0xFF2562DF), 0.95f to Color(0xFF1D4EC0), 1f to Color(0xFF1941A5),
        ))
        SkinKind.AERO -> Modifier.background(Brush.verticalGradient(
            0f to Color(0xFF3A4A60), 0.5f to Color(0xFF233247), 0.5f to Color(0xFF111C2B), 1f to Color(0xFF0B1420),
        )).drawBehind { drawRect(Color(0x59FFFFFF), Offset.Zero, Size(size.width, 1.dp.toPx())) }
    }
    Row(
        bg.fillMaxWidth().height(TASKBAR_H).padding(horizontal = if (k == SkinKind.CLASSIC) 4.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StartButton(s)
        QuickLaunch(s)
        Row(
            Modifier.weight(1f).fillMaxHeight()
                // Long-press empty taskbar space for its menu, as right-click on Windows.
                .pointerInput(Unit) {
                    detectTapGestures(onLongPress = { off ->
                        val r = s.startRect
                        val y = (r?.top ?: 0f)
                        s.menu = MenuSpec(off.x + (r?.right ?: 0f), y, listOf(
                            MenuItem("Task Manager", bold = true) { s.open(Builtin.TASKMGR) },
                            MenuItem("Notifications") { s.open(Builtin.NOTIFY) },
                            MenuItem("-"),
                            MenuItem("Show the Desktop") { s.showDesktop() },
                            MenuItem("Close all windows") { s.windows.toList().forEach { s.close(it) } },
                        ))
                    })
                }
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            s.windows.filter { !it.kind.dialog }.forEach { w -> key(w.id) { TaskButton(s, w) } }
        }
        Tray(s)
    }
}

/** Remembers where a control sits on screen so a tooltip or menu can appear next to it. */
@Composable
private fun rememberBounds(): Pair<() -> Rect?, Modifier> {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return Pair({ coords?.takeIf { it.isAttached }?.boundsInRoot() }, Modifier.onGloballyPositioned { coords = it })
}

private fun LauncherState.tipAbove(text: String, r: Rect?) {
    if (r != null) showTip(text, r.center.x, r.top)
}

@Composable
private fun StartButton(s: LauncherState) {
    val k = s.skin
    val open = s.startOpen
    Pressable(
        Modifier.onGloballyPositioned { s.startRect = it.boundsInRoot() },
        onLongClick = { s.startRect?.let { s.showTip("Click here to begin.", it.right, it.top) } },
        onClick = { s.allPrograms = false; s.startOpen = !s.startOpen },
    ) { p ->
        val down = p || open
        val m = when (k) {
            SkinKind.CLASSIC -> Modifier.size(48.dp, 38.dp).bevel(sunken = down)
            SkinKind.LUNA -> {
                val sh = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)
                Modifier.size(64.dp, TASKBAR_H).shadow(3.dp, sh)
                    .background(Brush.radialGradient(listOf(if (down) Color(0xFF5FAE52) else Color(0xFF7FD06F), Color(0xFF3C9A3C), Color(0xFF2B7A2B)), Offset(40f, 0f), 160f), sh)
                    .padding(end = 6.dp)
            }
            SkinKind.AERO -> Modifier.offset(x = 4.dp, y = (-3).dp).size(46.dp).shadow(if (down) 10.dp else 4.dp, CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFF6FDCFF), Color(0xFF1A6FC4), Color(0xFF0A2F63))), CircleShape)
                .border(1.dp, Color(0x66FFFFFF), CircleShape)
                .drawBehind {
                    drawOval(Brush.verticalGradient(listOf(Color(0xBFFFFFFF), Color(0x10FFFFFF))), Offset(size.width * 0.15f, size.height * 0.05f), Size(size.width * 0.7f, size.height * 0.45f))
                }
        }
        Box(m, contentAlignment = Alignment.Center) {
            Image(Glyphs.star(if (k == SkinKind.CLASSIC) Color(0xFFC0392B) else Color.White), "Start", Modifier.size(24.dp))
        }
    }
}

/** Quick Launch: Show Desktop plus up to two pinned apps, with the grip/separator each skin draws. */
@Composable
private fun QuickLaunch(s: LauncherState) {
    val k = s.skin
    val items = s.quick.filter { s.exists(it) }.take(2)
    Row(
        Modifier.fillMaxHeight().padding(start = if (k == SkinKind.AERO) 8.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        if (k == SkinKind.CLASSIC) Grip()
        QuickButton(s, "Show Desktop", { Image(Glyphs.showDesktop, null, Modifier.size(22.dp)) }, onLong = null) { s.showDesktop() }
        items.forEach { key ->
            QuickButton(s, s.label(key), { EntryIcon(s, key, 22.dp) }, onLong = { r ->
                s.menu = MenuSpec(r.left, r.top, listOf(
                    MenuItem("Open", bold = true) { s.launch(key) },
                    MenuItem("Remove from Quick Launch") { s.toggleQuick(key) },
                ))
            }) { s.launch(key) }
        }
        if (k == SkinKind.CLASSIC) Grip()
        else Box(Modifier.padding(horizontal = 3.dp).width(1.dp).height(30.dp).background(Color(0x40000000)))
    }
}

@Composable
private fun Grip() {
    // Classic toolbar grip: a raised one-pixel ridge.
    Box(Modifier.padding(horizontal = 2.dp).size(4.dp, 32.dp).bevel())
}

@Composable
private fun QuickButton(s: LauncherState, label: String, icon: @Composable () -> Unit, onLong: ((Rect) -> Unit)?, onClick: () -> Unit) {
    val (bounds, track) = rememberBounds()
    Pressable(
        track,
        onLongClick = { val r = bounds(); if (onLong != null && r != null) onLong(r) else s.tipAbove(label, r) },
        onClick = onClick,
    ) { p ->
        val m = when {
            !p -> Modifier
            s.skin == SkinKind.CLASSIC -> Modifier.bevel(sunken = true)
            else -> Modifier.background(Color(0x33FFFFFF), RoundedCornerShape(3.dp))
        }
        Box(m.size(32.dp, 36.dp), contentAlignment = Alignment.Center) { icon() }
    }
}

@Composable
private fun TaskButton(s: LauncherState, w: Win) {
    val k = s.skin
    val active = s.focused == w
    val (bounds, track) = rememberBounds()
    Pressable(
        Modifier.onGloballyPositioned { s.taskRects[w.id] = it.boundsInRoot() }.then(track),
        onLongClick = { s.tipAbove(s.title(w), bounds()) },
        onClick = { s.taskTap(w) },
    ) { p ->
        val down = p || active
        val sh = RoundedCornerShape(3.dp)
        val m = Modifier.size(42.dp, 38.dp).then(
            when (k) {
                SkinKind.CLASSIC -> Modifier.bevel(sunken = down, fill = if (active) Color(0xFFE0E0E0) else Pal.face)
                SkinKind.LUNA -> Modifier.background(if (down) Color(0xFF1E52B7) else Color(0xFF3B7FF1), sh).border(1.dp, Color(0x40000000), sh)
                SkinKind.AERO -> Modifier.background(
                    if (down) Brush.verticalGradient(listOf(Color(0x7AB4E1FF), Color(0x4D5AAAFF)))
                    else Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x14FFFFFF))), sh,
                ).border(1.dp, Color(0x99000000), sh)
            },
        )
        Box(m, contentAlignment = Alignment.Center) { Image(Glyphs.forBuiltin(w.kind), s.title(w), Modifier.size(24.dp)) }
    }
}

private enum class Net { WIFI, CELL, NONE }

@Composable
private fun Tray(s: LauncherState) {
    val k = s.skin
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var battery by remember { mutableIntStateOf(-1) }
    var charging by remember { mutableStateOf(false) }
    var net by remember { mutableStateOf(Net.NONE) }
    var muted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val am = ctx.getSystemService(AudioManager::class.java)
        while (true) {
            now = System.currentTimeMillis()
            ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { b ->
                val lvl = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val sc = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (lvl >= 0) battery = lvl * 100 / sc
                val st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            }
            val caps = runCatching { cm?.let { it.getNetworkCapabilities(it.activeNetwork) } }.getOrNull()
            net = when {
                caps == null -> Net.NONE
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Net.WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Net.CELL
                else -> Net.NONE
            }
            muted = runCatching { am?.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 }.getOrDefault(false)
            delay(1000 - now % 1000)
        }
    }
    val fg = if (k == SkinKind.CLASSIC) Color.Black else Color.White
    val bg = when (k) {
        SkinKind.CLASSIC -> Modifier.height(38.dp).bevel(sunken = true, fill = Pal.face)
        SkinKind.LUNA -> Modifier.fillMaxHeight().background(Brush.verticalGradient(listOf(Color(0xFF0C59B9), Color(0xFF18B5F2), Color(0xFF0D8DEA), Color(0xFF0D9FF1), Color(0xFF095BC9))))
            .drawBehind { drawRect(Color(0xFF1042AF), Offset.Zero, Size(1.dp.toPx(), size.height)) }
        SkinKind.AERO -> Modifier.fillMaxHeight()
    }
    Row(bg.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (s.trayIcons) {
            NotifHub.items.filter { !it.ongoing }.map { it.pkg }.distinct().take(2).forEach { pkg ->
                val app = s.repo.byPackage(pkg)
                Pressable(onClick = { s.balloon = NotifHub.items.firstOrNull { it.pkg == pkg } }, onLongClick = { s.open(Builtin.NOTIFY) }) {
                    if (app != null) Image(app.icon, app.label, Modifier.size(18.dp))
                    else Image(Glyphs.bell, null, Modifier.size(18.dp))
                }
            }
        }
        val netTip = when (net) { Net.WIFI -> "Wi-Fi: Connected"; Net.CELL -> "Mobile data: Connected"; Net.NONE -> "Not connected" }
        TrayIcon(s, netTip, onClick = { s.openIntent(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }) { NetGlyph(net, fg) }
        TrayIcon(s, if (muted) "Volume: Muted" else "Volume", onClick = { s.showVolume() }) { SpeakerGlyph(muted, fg) }
        if (battery >= 0) TrayIcon(s, "$battery%" + if (charging) " (charging)" else " remaining",
            onClick = { s.openIntent(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }) { BatteryGlyph(battery, charging, fg) }
        val (bounds, track) = rememberBounds()
        Pressable(
            track,
            onLongClick = { s.tipAbove(DateFormat.getDateInstance(DateFormat.FULL).format(Date(now)), bounds()) },
            onClick = { s.open(Builtin.CALENDAR) },
        ) {
            val fmt = DateFormat.getTimeInstance(if (s.seconds) DateFormat.MEDIUM else DateFormat.SHORT)
            T(fmt.format(Date(now)), Modifier.padding(start = 2.dp), color = fg, size = 13.sp, maxLines = 1)
        }
    }
}

@Composable
private fun TrayIcon(s: LauncherState, tip: String, onClick: () -> Unit, glyph: @Composable () -> Unit) {
    val (bounds, track) = rememberBounds()
    Pressable(track, onLongClick = { s.tipAbove(tip, bounds()) }, onClick = onClick) {
        Box(Modifier.size(24.dp, 36.dp), contentAlignment = Alignment.Center) { glyph() }
    }
}

@Composable
private fun NetGlyph(net: Net, color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val u = size.width / 18f
        when (net) {
            Net.WIFI -> {
                val c = Offset(9 * u, 15.5f * u)
                listOf(13f, 9f, 5f).forEach { r ->
                    drawArc(color, 225f, 90f, false, Offset(c.x - r * u, c.y - r * u), Size(2 * r * u, 2 * r * u), style = Stroke(1.8f * u))
                }
                drawCircle(color, 1.6f * u, c)
            }
            Net.CELL -> listOf(4f, 8f, 12f, 16f).forEachIndexed { i, h ->
                drawRect(color, Offset((1 + i * 4.3f) * u, (17 - h) * u), Size(3f * u, h * u))
            }
            Net.NONE -> {
                drawRect(color, Offset(2 * u, 3 * u), Size(14 * u, 9 * u), style = Stroke(1.5f * u))
                drawLine(Color(0xFFE53935), Offset(3 * u, 17 * u), Offset(15 * u, 5 * u), 2f * u)
            }
        }
    }
}

@Composable
private fun SpeakerGlyph(muted: Boolean, color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val u = size.width / 18f
        val body = Path().apply {
            moveTo(2 * u, 6.5f * u); lineTo(6 * u, 6.5f * u); lineTo(10.5f * u, 2.5f * u)
            lineTo(10.5f * u, 15.5f * u); lineTo(6 * u, 11.5f * u); lineTo(2 * u, 11.5f * u); close()
        }
        drawPath(body, color)
        if (muted) {
            drawLine(Color(0xFFE53935), Offset(12.5f * u, 6 * u), Offset(17 * u, 12 * u), 1.8f * u)
            drawLine(Color(0xFFE53935), Offset(17 * u, 6 * u), Offset(12.5f * u, 12 * u), 1.8f * u)
        } else {
            drawArc(color, -45f, 90f, false, Offset(8 * u, 5 * u), Size(8 * u, 8 * u), style = Stroke(1.6f * u))
        }
    }
}

@Composable
private fun BatteryGlyph(level: Int, charging: Boolean, color: Color) {
    Canvas(Modifier.width(22.dp).height(12.dp)) {
        val u = size.height / 12f
        drawRect(color, Offset(0f, 0f), Size(size.width - 3 * u, size.height), style = Stroke(1.6f * u))
        drawRect(color, Offset(size.width - 2.5f * u, 3.5f * u), Size(2.5f * u, 5 * u))
        val inner = (size.width - 7 * u) * (level / 100f)
        drawRect(if (level <= 15 && !charging) Color(0xFFE53935) else color, Offset(2 * u, 2 * u), Size(inner, size.height - 4 * u))
        if (charging) {
            val bolt = Path().apply {
                moveTo(10 * u, 1 * u); lineTo(6 * u, 6.5f * u); lineTo(9 * u, 6.5f * u)
                lineTo(8 * u, 11 * u); lineTo(12 * u, 5.5f * u); lineTo(9 * u, 5.5f * u); close()
            }
            drawPath(bolt, Color(0xFFFFD23F))
        }
    }
}
