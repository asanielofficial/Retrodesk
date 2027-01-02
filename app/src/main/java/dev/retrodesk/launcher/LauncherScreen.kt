package dev.retrodesk.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun LauncherScreen(s: LauncherState) {
    val dens = LocalDensity.current.density

    // Re-fit icons whenever the grid changes size or the app list changes.
    LaunchedEffect(s.deskW, s.deskH, s.iconLarge, s.repo.apps) { s.normalize() }
    LaunchedEffect(s.deskW, s.deskH) { s.fitWindows() }
    // Apps Secure Mode disabled and couldn't restore (Shizuku was down at exit or the app was closed): bring them back as soon as Shizuku is ready.
    LaunchedEffect(ShizukuBridge.status, s.appsPending, SecureMode.on) {
        if (!SecureMode.on && s.appsPending > 0 && shizukuReady()) s.reenableNow()
    }
    // Tor follows the Control Panel setting; Web Explorer's proxy follows Tor's state (closed port until it is confirmed).
    LaunchedEffect(s.torWeb, TorNet.state, TorNet.socksPort) {
        if (s.torWeb && TorNet.state == "off") TorNet.start(s.ctx)
        if (!s.torWeb && TorNet.state != "off") TorNet.stop(s.ctx)
        Gecko.applyTor(s)
    }

    // Pop a balloon for notifications that arrive while the launcher is showing.
    var seen by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(NotifHub.items) {
        val fresh = NotifHub.items.firstOrNull { it.time > seen && !it.ongoing && !it.media }
        if (fresh != null) { seen = fresh.time; if (s.trayIcons && !s.quiet) s.balloon = fresh }
    }

    // Root-pixel origin of this screen (non-zero when a display cutout pads it), so overlays can
    // convert root coordinates reported by controls into local ones.
    var origin by remember { mutableStateOf(Offset.Zero) }
    s.density = dens

    // With the top bar on, the screen extends into the status-bar strip and the bar fills it.
    val cutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val barH = if (s.topBar) max(cutTop.value, 26f).dp else 0.dp
    val insets = if (s.topBar) WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom) else WindowInsets.displayCutout
    BoxWithConstraints(
        Modifier.fillMaxSize().background(if (s.wall == SYSTEM_WALL) Color.Transparent else Pal.appScreen).windowInsetsPadding(insets)
            .onGloballyPositioned { origin = it.positionInRoot() },
    ) {
        val screenH = maxHeight
        Column(Modifier.fillMaxSize()) {
            val immersive = s.immersive
            if (s.topBar) { if (immersive) Box(Modifier.fillMaxWidth().height(barH).background(Pal.dark)) else TopBar(s, barH) }
            Box(
                Modifier.weight(1f).fillMaxWidth().onSizeChanged {
                    s.deskW = it.width / dens; s.deskH = it.height / dens
                }.onGloballyPositioned { s.deskOrigin = it.positionInRoot() },
            ) {
                DesktopBackground(s)
                Box(Modifier.fillMaxSize().zIndex(0.5f)) { DesktopIcons(s) }
                Box(Modifier.fillMaxSize().zIndex(0.7f)) { WidgetLayer(s) }
                if (s.deskPages > 1) PageDots(s, Modifier.align(Alignment.BottomCenter).zIndex(0.8f))
                s.windows.toList().forEach { w -> key(w.id) { WindowFrame(s, w) } }
                // Under the dragged window, above every other.
                s.snapPreview?.let { (w, r) -> SnapPreview(s, r, Modifier.zIndex(0.5f + w.z)) }
            }
            if (!immersive) Taskbar(s)
        }

        if (s.startOpen) {
            Scrim { s.startOpen = false }
            Box(Modifier.align(Alignment.BottomStart).padding(bottom = TASKBAR_H).popIn(s, "start", fromBottom = true, originX = 0f)) {
                StartMenu(s, screenH - TASKBAR_H - barH - 8.dp)
            }
        }

        s.balloon?.let { n ->
            val at = if (s.topBar) Modifier.align(Alignment.TopEnd).padding(top = barH + 6.dp, end = 8.dp)
            else Modifier.align(Alignment.BottomEnd).padding(bottom = TASKBAR_H + 10.dp, end = 8.dp)
            key(n.key) { Balloon(s, n, at.popIn(s, "flyout", fromBottom = !s.topBar, originX = 1f)) }
        }

        if (s.mediaFlyout) {
            Scrim { s.mediaFlyout = false }
            val at = if (s.topBar) Modifier.align(Alignment.TopEnd).padding(top = barH + 4.dp, end = 6.dp)
            else Modifier.align(Alignment.BottomEnd).padding(bottom = TASKBAR_H + 4.dp, end = 6.dp)
            MediaFlyout(s, at.popIn(s, "flyout", fromBottom = !s.topBar, originX = 1f))
        }

        s.flyout?.let { f ->
            Scrim { s.flyout = null }
            val at = if (s.topBar) Modifier.align(Alignment.TopEnd).padding(top = barH + 4.dp, end = 6.dp)
            else Modifier.align(Alignment.BottomEnd).padding(bottom = TASKBAR_H + 4.dp, end = 6.dp)
            key(f) { TrayFlyout(s, f, at.popIn(s, "flyout", fromBottom = !s.topBar, originX = 1f)) }
        }

        s.fileDrag?.let { d -> if (d.moved) DragChip(s, d, origin) }
        if (s.switcher) Box(Modifier.fillMaxSize().popIn(s, "flyout", fromBottom = true)) { TaskSwitcher(s) }
        s.taskPreview?.let { tp -> TaskPreviewPopup(s, tp, origin) }

        s.menu?.let { m ->
            Scrim { s.menu = null }
            key(m) { ContextMenu(s, m, origin) }
        }

        s.zoom?.let { z -> key(z.id) { ZoomOutline(s, z, origin) } }
        s.tip?.let { t -> key(t.id) { Tooltip(s, t, origin) } }

        if (s.standby) StandBy(s)
    }
}

/** Full-screen catcher that closes a menu when tapping outside it. */
@Composable
private fun Scrim(onTap: () -> Unit) {
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onTap() } })
}

@Composable
private fun ContextMenu(s: LauncherState, m: MenuSpec, origin: Offset) {
    // A submenu opens beside its row; the parent stays visible underneath it.
    var sub by remember(m) { mutableStateOf<MenuSpec?>(null) }
    MenuPanel(s, m, origin, onSub = { sub = it })
    sub?.let { MenuPanel(s, it, origin, onSub = { }) }
}

@Composable
private fun MenuPanel(s: LauncherState, m: MenuSpec, origin: Offset, onSub: (MenuSpec) -> Unit) {
    val k = s.skin
    val sc = s.menuScale
    val gutter = 30.dp * sc
    val look = when (k) {
        SkinKind.CLASSIC -> Modifier.bevel(fill = Pal.menu).padding(3.dp)
        SkinKind.LUNA -> Modifier.shadow(4.dp).background(Pal.menu).topShade().border(1.dp, Pal.outline).padding(2.dp)
        SkinKind.AERO -> Modifier.shadow(6.dp, RoundedCornerShape(4.dp)).background(Pal.menu, RoundedCornerShape(4.dp)).topShade()
            .border(1.dp, Pal.outline, RoundedCornerShape(4.dp))
            .drawBehind {
                // Icon gutter: a pale strip with a hairline, as in Windows 7.
                val g = (gutter + 2.dp).toPx()
                drawRect(Pal.face.copy(alpha = 0.6f), Offset(2.dp.toPx(), 2.dp.toPx()), Size(g - 2.dp.toPx(), size.height - 4.dp.toPx()))
                drawLine(Pal.groupLine, Offset(g, 2.dp.toPx()), Offset(g, size.height - 2.dp.toPx()), 1.dp.toPx())
                drawLine(Pal.light, Offset(g + 1.dp.toPx(), 2.dp.toPx()), Offset(g + 1.dp.toPx(), size.height - 2.dp.toPx()), 1.dp.toPx())
            }
            .padding(2.dp)
    }
    Column(
        Modifier
            .layout { measurable, c ->
                val p = measurable.measure(c.copy(minWidth = 0, minHeight = 0))
                val pad = 8.dp.roundToPx()
                layout(c.maxWidth, c.maxHeight) {
                    val x = min((m.x - origin.x).roundToInt(), c.maxWidth - p.width - pad).coerceAtLeast(pad)
                    val y0 = (m.y - origin.y).roundToInt()
                    val y = (if (y0 + p.height > c.maxHeight - pad) y0 - p.height else y0).coerceAtLeast(pad)
                    p.place(x, y)
                }
            }
            .widthIn(min = 200.dp * sc)
            .popIn(s, "menu", fromBottom = false, originX = 0f)
            .then(look),
    ) {
        m.items.forEach { item ->
            if (item.label == "-") {
                // Classic etches the line (shadow over edge); the others start it after the gutter.
                val start = if (k == SkinKind.AERO) gutter + 4.dp else if (k == SkinKind.LUNA) 4.dp else 0.dp
                Column(Modifier.fillMaxWidth().padding(start = start, top = 3.dp, bottom = 3.dp)) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(if (k == SkinKind.AERO) Pal.groupLine else Pal.shadow))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(if (k == SkinKind.LUNA) Pal.menu else Pal.edge))
                }
            } else {
                var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                Pressable(
                    Modifier.fillMaxWidth().onGloballyPositioned { coords = it },
                    enabled = item.enabled,
                    onClick = {
                        val subItems = item.sub
                        if (subItems != null) {
                            val c = coords
                            val at = c?.localToRoot(Offset(c.size.width.toFloat() - 12f, 0f)) ?: Offset(m.x, m.y)
                            onSub(MenuSpec(at.x, at.y, subItems))
                        } else { s.menu = null; item.action() }
                    },
                ) { p ->
                    val hl = when {
                        !p -> Modifier
                        k == SkinKind.AERO -> Modifier
                            .background(Brush.verticalGradient(listOf(Pal.hoverTop, Pal.hoverBottom)), RoundedCornerShape(3.dp))
                            .border(1.dp, Pal.hover, RoundedCornerShape(3.dp))
                        else -> Modifier.selectionFill()
                    }
                    // Aero's glass hover is light, so its text stays in the text colour.
                    val fg = when { !item.enabled -> Pal.disabled; p && k != SkinKind.AERO -> Pal.selectionText; else -> Pal.text }
                    Row(hl.fillMaxWidth().height(42.dp * sc).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(gutter), contentAlignment = Alignment.Center) {
                            if (item.checked == true) {
                                if (item.radio) Box(Modifier.size(7.dp).background(fg, androidx.compose.foundation.shape.CircleShape))
                                else T("✓", color = fg, bold = true, size = (14 * sc).sp)
                            }
                        }
                        T(item.label, Modifier.weight(1f).padding(start = 4.dp), bold = item.bold, maxLines = 1, color = fg, size = (14 * sc).sp)
                        if (item.sub != null) T("▸", color = fg, size = (12 * sc).sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Balloon(s: LauncherState, n: TrayNotif, modifier: Modifier) {
    val k = s.skin
    LaunchedEffect(n.key) { delay(7000); if (s.balloon?.key == n.key) s.balloon = null }
    // Tooltip recipe: pale yellow with a black outline in light modes, window with a border in dark.
    val sh = RoundedCornerShape(if (k == SkinKind.CLASSIC) 0.dp else if (k == SkinKind.LUNA) 8.dp else 4.dp)
    val look = Modifier.shadow(if (k == SkinKind.CLASSIC) 0.dp else 4.dp, sh).background(Pal.tooltip, sh).border(1.dp, Pal.tooltipBorder, sh)
    val app = s.repo.byPackage(n.pkg)
    Pressable(modifier.widthIn(max = 290.dp), onClick = { s.openNotifApp(n) }) {
        Row(look.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (app != null) Image(app.icon, null, Modifier.size(26.dp)) else GIcon(Glyphs.bell, null, Modifier.size(26.dp))
            Column(Modifier.weight(1f, fill = false)) {
                T(n.title.ifBlank { app?.label ?: "" }, bold = true, maxLines = 1)
                if (n.text.isNotBlank()) T(n.text, maxLines = 3, size = 13.sp)
            }
            Pressable(onClick = { s.balloon = null }) { T("✕", Modifier.padding(4.dp), size = 12.sp) }
        }
    }
}

@Composable
private fun StandBy(s: LauncherState) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000 - now % 1000) } }
    val bg = Modifier.background(Pal.standby())
    Box(
        bg.fillMaxSize().pointerInput(Unit) { detectTapGestures { s.standby = false } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (s.skin == SkinKind.CLASSIC) {
                T("It's now safe to turn off\nyour phone.", color = Pal.standbyClassicText, size = 22.sp, align = TextAlign.Center)
            } else {
                T(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(now)), color = Pal.standbyText, size = 60.sp)
                T(DateFormat.getDateInstance(DateFormat.FULL).format(Date(now)), color = Pal.standbyText.copy(alpha = 0.8f), size = 16.sp)
            }
        }
    }
}

/**
 * The classic "exploding window" effect: a few outline rectangles sweep from where a window
 * came from (Start button or its taskbar button) to where it lands, or back when minimizing.
 */
@Composable
private fun ZoomOutline(s: LauncherState, z: ZoomSpec, origin: Offset) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        try { t.animateTo(1f, tween((s.animMs * 5 / 4).coerceAtLeast(1), easing = LinearEasing)) }
        finally { z.onDone(); if (s.zoom === z) s.zoom = null }
    }
    val color = Pal.zoomOutline
    Canvas(Modifier.fillMaxSize()) {
        val stroke = Stroke(2.dp.toPx())
        // Draw a short trail of frames behind the leading one.
        for (i in 0..2) {
            val f = (t.value - i * 0.12f).coerceIn(0f, 1f)
            if (t.value - i * 0.12f < 0f) continue
            val r = lerpRect(z.from, z.to, f).translate(-origin.x, -origin.y)
            drawRect(color.copy(alpha = color.alpha * (1f - i * 0.3f)), r.topLeft, r.size, style = stroke)
        }
    }
}

private fun lerpRect(a: Rect, b: Rect, f: Float) = Rect(
    a.left + (b.left - a.left) * f, a.top + (b.top - a.top) * f,
    a.right + (b.right - a.right) * f, a.bottom + (b.bottom - a.bottom) * f,
)

/** Yellow tooltip shown by long-pressing taskbar items; sits above the anchor point. */
@Composable
private fun Tooltip(s: LauncherState, tip: Tip, origin: Offset) {
    LaunchedEffect(Unit) { delay(2500); if (s.tip === tip) s.tip = null }
    val k = s.skin
    val sh = RoundedCornerShape(if (k == SkinKind.AERO) 2.dp else 0.dp)
    val look = Modifier.shadow(if (k == SkinKind.CLASSIC) 0.dp else 2.dp, sh).background(Pal.tooltip, sh).border(1.dp, Pal.tooltipBorder, sh)
    Box(
        Modifier.layout { measurable, c ->
            val p = measurable.measure(c.copy(minWidth = 0, minHeight = 0))
            val pad = 4.dp.roundToPx()
            layout(c.maxWidth, c.maxHeight) {
                val x = ((tip.x - origin.x) - p.width / 2f).roundToInt().coerceIn(pad, max(pad, c.maxWidth - p.width - pad))
                val y = (if (tip.below) (tip.y - origin.y) + 6.dp.toPx() else (tip.y - origin.y) - p.height - 6.dp.toPx())
                    .roundToInt().coerceIn(pad, max(pad, c.maxHeight - p.height - pad))
                p.place(x, y)
            }
        }.widthIn(max = 260.dp).then(look).padding(horizontal = 6.dp, vertical = 3.dp),
    ) { T(tip.text, size = 12.sp, color = Pal.tooltipText) }
}

/** The small label that follows a finger while files are dragged between windows. */
@Composable
private fun DragChip(s: LauncherState, d: FileDrag, origin: Offset) {
    Row(
        Modifier.zIndex(100f)
            .offset { IntOffset((d.pos.x - origin.x).roundToInt() + 8, (d.pos.y - origin.y).roundToInt() - 40) }
            .selectionFill().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GIcon(if (d.files[0].isDirectory) Glyphs.folder else Glyphs.forFile(d.files[0].name), null, Modifier.size(20.dp))
        T(if (d.files.size > 1) "${d.files.size} items" else d.files[0].name, color = Pal.selectionText, size = 12.sp, maxLines = 1)
    }
}
