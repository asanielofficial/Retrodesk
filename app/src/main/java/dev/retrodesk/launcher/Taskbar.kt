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
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.widthIn
import android.os.Build
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

val TASKBAR_H: androidx.compose.ui.unit.Dp get() = Pal.rd("taskbarHeight").dp

@Composable
fun Taskbar(s: LauncherState) {
    val k = s.skin
    // Keep Android-app buttons in step with windows opening and closing.
    LaunchedEffect(Unit) { while (true) { s.refreshAndroidWins(); delay(2500) } }
    val bg = when (k) {
        SkinKind.CLASSIC -> Modifier.background(Pal.taskbar(), alpha = Pal.rd("taskbarAlpha")).drawBehind {
            drawRect(Pal.light, Offset.Zero, Size(size.width, 1.dp.toPx()))
            drawRect(Pal.edge, Offset(0f, 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        }
        SkinKind.LUNA -> Modifier.background(Pal.taskbar(), alpha = Pal.rd("taskbarAlpha"))
        SkinKind.AERO -> Modifier.background(Pal.taskbar(), alpha = Pal.rd("taskbarAlpha"))
            .drawBehind { drawRect(Pal.taskbarHighlight, Offset.Zero, Size(size.width, 1.dp.toPx())) }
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
                            MenuItem("Switch between windows") { s.switcher = true },
                            MenuItem("Show the Desktop") { s.showDesktop() },
                            MenuItem("Close all windows") { s.windows.toList().forEach { s.close(it) } },
                        ))
                    })
                }
                // Swipe up on the task area for the window switcher.
                .pointerInput(Unit) {
                    var dy = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dy = 0f },
                        onDragEnd = { if (dy < -40.dp.toPx()) { s.taskPreview = null; s.switcher = true } },
                        onVerticalDrag = { ch, d -> dy += d; ch.consume() },
                    )
                }
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            val shown = s.windows.filter { !it.kind.dialog }
            if (s.taskGroup) {
                shown.groupBy { it.kind.key + (if (it.kind == Builtin.APPWIN) "#" + it.arg else "") }.forEach { (gk, ws) ->
                    key(gk) { if (ws.size == 1) TaskButton(s, ws[0]) else TaskGroupButton(s, ws) }
                }
            } else shown.forEach { w -> key(w.id) { TaskButton(s, w) } }
            s.androidWins.forEach { w -> key("a:" + w.pkg) { AppTaskButton(s, w) } }
        }
        if (!s.topBar) Tray(s)
        // Aero's Show Desktop strip at the far right: tap to clear, hold to peek.
        if (k == SkinKind.AERO) {
            Pressable(
                Modifier.fillMaxHeight(),
                onLongClick = { s.peek = true },
                onClick = { s.showDesktop() },
            ) { p ->
                LaunchedEffect(p) { if (!p) s.peek = false }
                Box(
                    Modifier.fillMaxHeight().width(14.dp)
                        .background(if (p) Pal.taskbarHighlight else Color.Transparent)
                        .drawBehind { drawRect(Pal.taskbarDivider, Offset.Zero, Size(1.dp.toPx(), size.height)) },
                )
            }
        }
    }
}

/** Taskbar button for an Android app running in a freeform window. */
@Composable
private fun AppTaskButton(s: LauncherState, w: AndroidWin) {
    val k = s.skin
    val app = s.repo.find(w.key)
    val active = s.frontPkg == w.pkg
    val (bounds, track) = rememberBounds()
    Pressable(
        track,
        onLongClick = {
            val r = bounds() ?: return@Pressable
            s.menu = MenuSpec(r.left, r.top, listOf(
                MenuItem(app?.label ?: w.pkg, enabled = false),
                MenuItem("-"),
                MenuItem("Bring to front", bold = true) { app?.let { s.launchWindowed(it) } },
                MenuItem("Full screen") { s.appFullScreen(w) },
                MenuItem("App info") { s.appInfo(w.key) },
                MenuItem("Remove from taskbar") { s.androidWins.remove(w) },
            ))
        },
        onClick = { app?.let { s.launchWindowed(it) } },
    ) { p ->
        val down = p || active
        val sh = RoundedCornerShape(3.dp)
        val m = Modifier.size(42.dp, 38.dp).then(
            when (k) {
                SkinKind.CLASSIC -> Modifier.bevel(sunken = down, fill = if (active) Pal.light else Pal.face)
                else -> Modifier.background(Pal.taskButton(down), sh).border(1.dp, Pal.taskButtonLine, sh)
            },
        )
        Box(m, contentAlignment = Alignment.Center) {
            if (app != null) EntryIcon(s, app.key, 24.dp) else GIcon(Glyphs.gadget, null, Modifier.size(24.dp))
        }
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
        onClick = { s.toggleStart() },
    ) { p ->
        val down = p || open
        val m = when (k) {
            SkinKind.CLASSIC -> Modifier.size(48.dp, 38.dp).bevel(sunken = down)
            SkinKind.LUNA -> {
                val sh = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)
                Modifier.size(64.dp, TASKBAR_H).shadow(3.dp, sh)
                    .background(Pal.startButton(down), sh)
                    .padding(end = 6.dp)
            }
            SkinKind.AERO -> Modifier.offset(x = 4.dp, y = (-3).dp).size(46.dp).shadow(if (down) 10.dp else 4.dp, CircleShape)
                .background(Pal.startButton(down), CircleShape)
                .border(1.dp, Pal.taskbarHighlight, CircleShape)
                .drawBehind {
                    drawOval(Brush.verticalGradient(listOf(Pal.titleSheen, Color.Transparent)), Offset(size.width * 0.15f, size.height * 0.05f), Size(size.width * 0.7f, size.height * 0.45f))
                }
        }
        Box(m, contentAlignment = Alignment.Center) {
            GIcon(Glyphs.star(Pal.startMark), "Start", Modifier.size(24.dp))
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
        // Show Desktop: tap to clear the screen, hold to peek through every window.
        QuickButton(s, "Show Desktop", { GIcon(Glyphs.showDesktop, null, Modifier.size(22.dp)) }, onLong = { s.peek = true }) { s.showDesktop() }
        QuickButton(s, "Switch between windows", { GIcon(Glyphs.switcher, null, Modifier.size(22.dp)) }, onLong = null) { s.taskPreview = null; s.switcher = true }
        items.forEach { key ->
            QuickButton(s, s.label(key), { EntryIcon(s, key, 22.dp) }, onLong = { r ->
                s.menu = MenuSpec(r.left, r.top, listOf(
                    MenuItem("Open", bold = true) { s.launch(key) },
                    MenuItem("Remove from Quick Launch") { s.toggleQuick(key) },
                ))
            }) { s.launch(key) }
        }
        if (k == SkinKind.CLASSIC) Grip()
        else Box(Modifier.padding(horizontal = 3.dp).width(1.dp).height(30.dp).background(Pal.taskbarDivider))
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
        // Peek ends when the finger lifts.
        LaunchedEffect(p) { if (!p && s.peek) s.peek = false }
        val m = when {
            !p -> Modifier
            s.skin == SkinKind.CLASSIC -> Modifier.bevel(sunken = true)
            else -> Modifier.background(Pal.taskbarHighlight, RoundedCornerShape(3.dp))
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
        Modifier.onGloballyPositioned { s.taskRects[w.id] = it.boundsInRoot() }.then(track).popIn(s, "taskbar", fromBottom = true),
        // Hold for a preview of the window with its commands.
        onLongClick = { bounds()?.let { s.taskPreview = TaskPreview(w, it) } ?: s.tipAbove(s.title(w), null) },
        onClick = { s.taskTap(w) },
    ) { p ->
        val down = p || active
        val sh = RoundedCornerShape(3.dp)
        val m = Modifier.size(42.dp, 38.dp).then(
            when (k) {
                SkinKind.CLASSIC -> Modifier.bevel(sunken = down, fill = if (active) Pal.light else Pal.face)
                else -> Modifier.background(Pal.taskButton(down), sh).border(1.dp, Pal.taskButtonLine, sh)
            },
        )
        Box(m, contentAlignment = Alignment.Center) { WinIcon(s, w, 24.dp) }
    }
}

/** One button for several windows of the same program: a count badge, tap for a list, hold for a preview. */
@Composable
private fun TaskGroupButton(s: LauncherState, ws: List<Win>) {
    val k = s.skin
    val top = ws.maxByOrNull { it.z } ?: ws.first()
    val active = s.focused in ws
    val (bounds, track) = rememberBounds()
    Pressable(
        Modifier.onGloballyPositioned { r -> val b = r.boundsInRoot(); ws.forEach { s.taskRects[it.id] = b } }.then(track),
        onLongClick = { bounds()?.let { s.taskPreview = TaskPreview(top, it) } ?: s.tipAbove(s.title(top), null) },
        onClick = {
            val b = bounds()
            val items = buildList {
                ws.forEach { w -> add(MenuItem(s.title(w), bold = s.focused == w, checked = if (s.focused == w) true else null) { s.taskTap(w) }) }
                add(MenuItem("-"))
                if (top.kind.multi) add(MenuItem("New window") { s.open(top.kind, arg = top.arg, newWindow = true) })
                add(MenuItem("Close all (${ws.size})") { ws.toList().forEach { s.close(it) } })
            }
            s.menu = MenuSpec(b?.left ?: 100f, b?.top ?: 100f, items)
        },
    ) { p ->
        val down = p || active
        val sh = RoundedCornerShape(3.dp)
        val m = Modifier.size(42.dp, 38.dp).then(
            when (k) {
                SkinKind.CLASSIC -> Modifier.bevel(sunken = down, fill = if (active) Pal.light else Pal.face)
                else -> Modifier.background(Pal.taskButton(down), sh).border(1.dp, Pal.taskButtonLine, sh)
            },
        )
        Box(m, contentAlignment = Alignment.Center) {
            WinIcon(s, top, 24.dp)
            Box(Modifier.align(Alignment.BottomEnd).padding(2.dp).background(Pal.selection, CircleShape).padding(horizontal = 4.dp)) {
                T("${ws.size}", size = 10.sp, bold = true, color = Pal.selectionText)
            }
        }
    }
}

private enum class Net { WIFI, CELL, NONE }

/** Clock, battery, network and volume, polled once a second. */
private class SysStatus {
    var now by mutableLongStateOf(System.currentTimeMillis())
    var battery by mutableIntStateOf(-1)
    var charging by mutableStateOf(false)
    var net by mutableStateOf(Net.NONE)
    var muted by mutableStateOf(false)
}

@Composable
private fun rememberSysStatus(): SysStatus {
    val ctx = LocalContext.current
    val st = remember { SysStatus() }
    LaunchedEffect(Unit) {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val am = ctx.getSystemService(AudioManager::class.java)
        while (true) {
            st.now = System.currentTimeMillis()
            ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { b ->
                val lvl = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val sc = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (lvl >= 0) st.battery = lvl * 100 / sc
                val bs = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                st.charging = bs == BatteryManager.BATTERY_STATUS_CHARGING || bs == BatteryManager.BATTERY_STATUS_FULL
            }
            val caps = runCatching { cm?.let { it.getNetworkCapabilities(it.activeNetwork) } }.getOrNull()
            st.net = when {
                caps == null -> Net.NONE
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Net.WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Net.CELL
                else -> Net.NONE
            }
            st.muted = runCatching { am?.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 }.getOrDefault(false)
            delay(1000 - st.now % 1000)
        }
    }
    return st
}

/** Tooltip next to a tray control: above it on the taskbar, below it on the top bar. */
private fun LauncherState.trayTip(text: String, r: Rect?, top: Boolean) {
    if (r == null) return
    if (top) showTip(text, r.center.x, r.bottom, below = true) else showTip(text, r.center.x, r.top)
}

/** The notification bell at the tray's far left, with a divider after it. Opens Notifications. */
@Composable
private fun BellButton(s: LauncherState, top: Boolean) {
    val (bounds, track) = rememberBounds()
    val any = NotifHub.items.any { !it.ongoing && !it.media }
    Pressable(track, onLongClick = { s.trayTip("Notifications", bounds(), top) }, onClick = { s.flyout = null; s.open(Builtin.NOTIFY) }) {
        Box(Modifier.width(26.dp).then(if (top) Modifier.fillMaxHeight() else Modifier.height(36.dp)), contentAlignment = Alignment.Center) {
            GIcon(Glyphs.bell, "Notifications", Modifier.size(if (top) 16.dp else 18.dp))
            if (any) Box(Modifier.align(Alignment.TopEnd).padding(top = if (top) 4.dp else 6.dp).size(7.dp).background(Pal.alert, CircleShape))
        }
    }
    Box(Modifier.width(1.dp).height(if (top) 14.dp else 22.dp).background(Pal.taskbarDivider))
}

/** Apps with notifications, as small tray icons. */
@Composable
private fun NotifIcons(s: LauncherState, max: Int, size: androidx.compose.ui.unit.Dp) {
    val pkgs = NotifHub.items.filter { !it.ongoing && !it.media }.map { it.pkg }.distinct()
    pkgs.take(max).forEach { pkg ->
        val app = s.repo.byPackage(pkg)
        Pressable(onClick = { s.balloon = NotifHub.items.firstOrNull { it.pkg == pkg && !it.media } }, onLongClick = { s.open(Builtin.NOTIFY) }) {
            if (app != null) Image(app.icon, app.label, Modifier.size(size))
            else GIcon(Glyphs.bell, null, Modifier.size(size))
        }
    }
    if (pkgs.size > max) Pressable(onClick = { s.open(Builtin.NOTIFY) }) { T("+${pkgs.size - max}", size = 11.sp, color = Pal.onTaskbar, maxLines = 1) }
}

/** Music, network, volume, battery and clock. Shared by the taskbar tray and the top bar. */
@Composable
private fun TrayItems(s: LauncherState, st: SysStatus, fg: Color, top: Boolean) {
    if (Player.current != null || MediaHub.sessions.isNotEmpty()) {
        val playing = Player.playing || MediaHub.sessions.any { it.isPlaying() }
        TrayIcon(s, "Now playing", top, onClick = { s.mediaFlyout = !s.mediaFlyout }) {
            MediaGlyph(if (playing) MediaIcon.PAUSE else MediaIcon.PLAY, fg, 15.dp)
        }
    }
    val netTip = when (st.net) { Net.WIFI -> "Wi-Fi: Connected"; Net.CELL -> "Mobile data: Connected"; Net.NONE -> "Not connected" }
    TrayIcon(s, netTip, top, onClick = { s.mediaFlyout = false; s.flyout = if (s.flyout == "net") null else "net" }) { NetGlyph(st.net, fg) }
    TrayIcon(s, if (st.muted) "Volume: Muted" else "Volume", top, onClick = { s.mediaFlyout = false; s.flyout = if (s.flyout == "volume") null else "volume" }) { SpeakerGlyph(st.muted, fg) }
    if (st.battery >= 0) TrayIcon(s, "${st.battery}%" + if (st.charging) " (charging)" else " remaining", top,
        onClick = { s.mediaFlyout = false; s.flyout = if (s.flyout == "battery") null else "battery" }) { BatteryGlyph(st.battery, st.charging, fg) }
    if (SecureMode.on) TrayIcon(s, "Secure Mode", top, onClick = { s.secureToggle() }) { GIcon(Glyphs.padlock, "Secure Mode", Modifier.size(16.dp)) }
    // An alarm or timer is set: a small clock glyph with the next ring time.
    val nextRing = remember(st.now / 5000) { ClockStore.nextEvent(s.prefs) }
    if (nextRing != null) TrayIcon(s, "Next alarm: " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(nextRing)), top, onClick = { s.open(Builtin.CLOCK) }) {
        Canvas(Modifier.size(16.dp)) {
            val u = size.width / 16f
            drawCircle(fg, 6f * u, Offset(8 * u, 9 * u), style = Stroke(1.6f * u))
            drawLine(fg, Offset(8 * u, 9 * u), Offset(8 * u, 5.5f * u), 1.4f * u)
            drawLine(fg, Offset(8 * u, 9 * u), Offset(10.5f * u, 10.5f * u), 1.4f * u)
            drawCircle(fg, 2f * u, Offset(2.5f * u, 3.5f * u)); drawCircle(fg, 2f * u, Offset(13.5f * u, 3.5f * u))
        }
    }
    val (bounds, track) = rememberBounds()
    Pressable(
        track,
        onLongClick = { s.trayTip(DateFormat.getDateInstance(DateFormat.FULL).format(Date(st.now)), bounds(), top) },
        onClick = { s.open(Builtin.CALENDAR) },
    ) {
        val fmt = DateFormat.getTimeInstance(if (s.seconds) DateFormat.MEDIUM else DateFormat.SHORT)
        T(fmt.format(Date(st.now)), Modifier.padding(start = 2.dp), color = fg, size = if (top) 12.sp else 13.sp, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun Tray(s: LauncherState) {
    val k = s.skin
    val st = rememberSysStatus()
    val fg = Pal.onTaskbar
    val bg = when (k) {
        SkinKind.CLASSIC -> Modifier.height(38.dp).bevel(sunken = true, fill = Pal.face)
        SkinKind.LUNA -> Modifier.fillMaxHeight().background(Pal.tray())
            .drawBehind { drawRect(Pal.trayEdge, Offset.Zero, Size(1.dp.toPx(), size.height)) }
        SkinKind.AERO -> Modifier.fillMaxHeight()
    }
    Row(bg.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BellButton(s, top = false)
        if (s.trayIcons) NotifIcons(s, 2, 18.dp)
        TrayItems(s, st, fg, top = false)
    }
}


/**
 * A thin bar across the status-bar strip (the space beside the camera) holding notification icons
 * on the left and the tray and clock on the right, styled to match the taskbar.
 */
@Composable
fun TopBar(s: LauncherState, height: androidx.compose.ui.unit.Dp) {
    val k = s.skin
    val st = rememberSysStatus()
    val view = LocalView.current
    val dens = LocalDensity.current.density
    // Keep both icon groups clear of a camera hole or notch. The display width comes from the
    // metrics, not the view, because the view has no width yet on the first frame.
    val wPx = view.resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
    val hole = remember(wPx, height) {
        if (Build.VERSION.SDK_INT >= 28) runCatching {
            view.rootWindowInsets?.displayCutout?.boundingRects
                ?.firstOrNull { it.top < height.value * dens && it.left >= 0 && it.right <= wPx && it.width() > 0 }
        }.getOrNull() else null
    }
    val cx = hole?.centerX()?.toFloat() ?: 0f
    val startPad = (if (hole != null && cx < wPx / 3) (hole.right / dens).dp + 4.dp else 6.dp).coerceAtLeast(0.dp)
    val endPad = (if (hole != null && cx > wPx * 2 / 3) ((wPx - hole.left) / dens).dp + 4.dp else 0.dp).coerceAtLeast(0.dp)
    val leftMax = if (hole != null && cx >= wPx / 3 && cx <= wPx * 2 / 3) ((hole.left / dens).dp - startPad - 8.dp).coerceAtLeast(0.dp) else null

    val bg = when (k) {
        SkinKind.CLASSIC -> Modifier.background(Pal.topBar(), alpha = Pal.rd("topBarAlpha")).drawBehind {
            val p = 1.dp.toPx()
            drawRect(Pal.shadow, Offset(0f, size.height - 2 * p), Size(size.width, p))
            drawRect(Pal.dark, Offset(0f, size.height - p), Size(size.width, p))
        }
        SkinKind.LUNA -> Modifier.background(Pal.topBar(), alpha = Pal.rd("topBarAlpha"))
        SkinKind.AERO -> Modifier.background(Pal.topBar(), alpha = Pal.rd("topBarAlpha"))
            .drawBehind { drawRect(Pal.taskbarHighlight, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
    }
    val fg = Pal.onTaskbar
    Row(bg.fillMaxWidth().height(height).padding(start = startPad, end = endPad), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
            Row(
                (if (leftMax != null) Modifier.widthIn(max = leftMax) else Modifier).clipToBounds(),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) { BellButton(s, top = true); if (s.trayIcons) NotifIcons(s, 6, 16.dp) }
        }
        val tray = when (k) {
            SkinKind.CLASSIC -> Modifier.padding(vertical = 3.dp).fillMaxHeight().bevel(sunken = true, fill = Pal.face)
            SkinKind.LUNA -> Modifier.fillMaxHeight().background(Pal.tray())
                .drawBehind { drawRect(Pal.trayEdge, Offset.Zero, Size(1.dp.toPx(), size.height)) }
            SkinKind.AERO -> Modifier.fillMaxHeight()
        }
        Row(tray.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TrayItems(s, st, fg, top = true)
        }
    }
}

@Composable
private fun TrayIcon(s: LauncherState, tip: String, top: Boolean, onClick: () -> Unit, glyph: @Composable () -> Unit) {
    val (bounds, track) = rememberBounds()
    Pressable(track, onLongClick = { s.trayTip(tip, bounds(), top) }, onClick = onClick) {
        Box(if (top) Modifier.width(24.dp).fillMaxHeight() else Modifier.size(24.dp, 36.dp), contentAlignment = Alignment.Center) { glyph() }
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
                drawLine(Pal.alert, Offset(3 * u, 17 * u), Offset(15 * u, 5 * u), 2f * u)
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
            drawLine(Pal.alert, Offset(12.5f * u, 6 * u), Offset(17 * u, 12 * u), 1.8f * u)
            drawLine(Pal.alert, Offset(17 * u, 6 * u), Offset(12.5f * u, 12 * u), 1.8f * u)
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
        drawRect(if (level <= 15 && !charging) Pal.alert else color, Offset(2 * u, 2 * u), Size(inner, size.height - 4 * u))
        if (charging) {
            val bolt = Path().apply {
                moveTo(10 * u, 1 * u); lineTo(6 * u, 6.5f * u); lineTo(9 * u, 6.5f * u)
                lineTo(8 * u, 11 * u); lineTo(12 * u, 5.5f * u); lineTo(9 * u, 5.5f * u); close()
            }
            drawPath(bolt, Pal.charge)
        }
    }
}
