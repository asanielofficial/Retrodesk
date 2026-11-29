package dev.retrodesk.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
        Modifier.fillMaxSize().background(if (s.wall == SYSTEM_WALL) Color.Transparent else Color.Black).windowInsetsPadding(insets)
            .onGloballyPositioned { origin = it.positionInRoot() },
    ) {
        val screenH = maxHeight
        Column(Modifier.fillMaxSize()) {
            if (s.topBar) TopBar(s, barH)
            Box(
                Modifier.weight(1f).fillMaxWidth().onSizeChanged {
                    s.deskW = it.width / dens; s.deskH = it.height / dens
                }.onGloballyPositioned { s.deskOrigin = it.positionInRoot() },
            ) {
                DesktopBackground(s)
                Box(Modifier.fillMaxSize().zIndex(0.5f)) { DesktopIcons(s) }
                Box(Modifier.fillMaxSize().zIndex(0.7f)) { WidgetLayer(s) }
                s.windows.toList().forEach { w -> key(w.id) { WindowFrame(s, w) } }
            }
            Taskbar(s)
        }

        if (s.startOpen) {
            Scrim { s.startOpen = false }
            Box(Modifier.align(Alignment.BottomStart).padding(bottom = TASKBAR_H)) {
                StartMenu(s, screenH - TASKBAR_H - barH - 8.dp)
            }
        }

        s.balloon?.let { n ->
            val at = if (s.topBar) Modifier.align(Alignment.TopEnd).padding(top = barH + 6.dp, end = 8.dp)
            else Modifier.align(Alignment.BottomEnd).padding(bottom = TASKBAR_H + 10.dp, end = 8.dp)
            Balloon(s, n, at)
        }

        if (s.mediaFlyout) {
            Scrim { s.mediaFlyout = false }
            val at = if (s.topBar) Modifier.align(Alignment.TopEnd).padding(top = barH + 4.dp, end = 6.dp)
            else Modifier.align(Alignment.BottomEnd).padding(bottom = TASKBAR_H + 4.dp, end = 6.dp)
            MediaFlyout(s, at)
        }

        s.menu?.let { m ->
            Scrim { s.menu = null }
            ContextMenu(s, m, origin)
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
    val k = s.skin
    val look = when (k) {
        SkinKind.CLASSIC -> Modifier.bevel().padding(3.dp)
        SkinKind.LUNA -> Modifier.shadow(4.dp).background(Color.White).border(1.dp, Color(0xFFACA899)).padding(2.dp)
        SkinKind.AERO -> Modifier.shadow(5.dp).background(Color(0xFFF0F0F0)).border(1.dp, Color(0xFF979797)).padding(2.dp)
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
            .widthIn(min = 200.dp)
            .then(look),
    ) {
        m.items.forEach { item ->
            if (item.label == "-") {
                Box(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(1.dp).background(if (k == SkinKind.CLASSIC) Pal.shadow else Color(0xFFD8D8D8)))
            } else {
                Pressable(Modifier.fillMaxWidth(), enabled = item.enabled, onClick = { s.menu = null; item.action() }) { p ->
                    val hl = when {
                        !p -> Modifier
                        k == SkinKind.CLASSIC -> Modifier.background(Pal.navy)
                        k == SkinKind.LUNA -> Modifier.background(Pal.lunaSel)
                        else -> Modifier.background(Brush.verticalGradient(listOf(Color(0xFFF2F9FD), Color(0xFFD6ECFA))), RoundedCornerShape(3.dp))
                    }
                    Box(hl.fillMaxWidth().height(42.dp).padding(start = 26.dp, end = 16.dp), contentAlignment = Alignment.CenterStart) {
                        T(
                            item.label, bold = item.bold, maxLines = 1,
                            color = when { !item.enabled -> Color(0xFF8A8A8A); p && k != SkinKind.AERO -> Color.White; else -> Color.Black },
                        )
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
    val look = when (k) {
        SkinKind.CLASSIC -> Modifier.background(Pal.tooltip).border(1.dp, Color.Black)
        SkinKind.LUNA -> Modifier.background(Pal.tooltip, RoundedCornerShape(8.dp)).border(1.dp, Color.Black, RoundedCornerShape(8.dp))
        SkinKind.AERO -> Modifier.shadow(6.dp, RoundedCornerShape(4.dp))
            .background(Brush.verticalGradient(listOf(Color.White, Color(0xFFE4E5F0))), RoundedCornerShape(4.dp))
            .border(1.dp, Color(0xFF767676), RoundedCornerShape(4.dp))
    }
    val app = s.repo.byPackage(n.pkg)
    Pressable(modifier.widthIn(max = 290.dp), onClick = { s.balloon = null; s.open(Builtin.NOTIFDETAIL, arg = n.key) }) {
        Row(look.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (app != null) Image(app.icon, null, Modifier.size(26.dp)) else Image(Glyphs.bell, null, Modifier.size(26.dp))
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
    val bg = when (s.skin) {
        SkinKind.CLASSIC -> Modifier.background(Color.Black)
        SkinKind.LUNA -> Modifier.background(Brush.verticalGradient(listOf(Color(0xFF00309C), Color(0xFF5A7EDC), Color(0xFF00309C))))
        SkinKind.AERO -> Modifier.background(Brush.linearGradient(listOf(Color(0xFF031D45), Color(0xFF0B4B8B), Color(0xFF08294F))))
    }
    Box(
        bg.fillMaxSize().pointerInput(Unit) { detectTapGestures { s.standby = false } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (s.skin == SkinKind.CLASSIC) {
                T("It's now safe to turn off\nyour phone.", color = Color(0xFFFF8C1A), size = 22.sp, align = TextAlign.Center)
            } else {
                T(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(now)), color = Color.White, size = 60.sp)
                T(DateFormat.getDateInstance(DateFormat.FULL).format(Date(now)), color = Color(0xCCFFFFFF), size = 16.sp)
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
        try { t.animateTo(1f, tween(240, easing = LinearEasing)) }
        finally { z.onDone(); if (s.zoom === z) s.zoom = null }
    }
    val color = if (s.skin == SkinKind.CLASSIC) Color(0xFF808080) else Color(0xCCFFFFFF)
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
    val look = when (k) {
        SkinKind.CLASSIC -> Modifier.background(Pal.tooltip).border(1.dp, Color.Black)
        SkinKind.LUNA -> Modifier.shadow(2.dp).background(Pal.tooltip).border(1.dp, Color.Black)
        SkinKind.AERO -> Modifier.shadow(3.dp, RoundedCornerShape(2.dp))
            .background(Brush.verticalGradient(listOf(Color.White, Color(0xFFE4E5F0))), RoundedCornerShape(2.dp))
            .border(1.dp, Color(0xFF767676), RoundedCornerShape(2.dp))
    }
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
    ) { T(tip.text, size = 12.sp, color = if (k == SkinKind.AERO) Color(0xFF575757) else Color.Black) }
}
