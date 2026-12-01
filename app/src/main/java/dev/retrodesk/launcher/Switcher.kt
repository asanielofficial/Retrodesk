package dev.retrodesk.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min
import kotlin.math.roundToInt

/** A window's last drawn frame, scaled to fit; its icon when there is no frame yet. */
@Composable
fun WinThumb(s: LauncherState, w: Win, modifier: Modifier) {
    val shot = s.winShots[w.id]
    Box(modifier.background(Pal.shadow.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
        if (shot == null || shot.w <= 0f || shot.h <= 0f) WinIcon(s, w, 40.dp)
        else Canvas(Modifier.fillMaxSize()) {
            val sc = min(size.width / shot.w, size.height / shot.h)
            translate((size.width - shot.w * sc) / 2f, (size.height - shot.h * sc) / 2f) {
                scale(sc, sc, Offset.Zero) { drawLayer(shot.layer) }
            }
        }
    }
}

/** Panel look shared by the switcher and the taskbar preview. */
@Composable
private fun Modifier.flyout(k: SkinKind): Modifier = when (k) {
    SkinKind.CLASSIC -> this.bevel(fill = Pal.face).padding(4.dp)
    SkinKind.LUNA -> this.shadow(6.dp, RoundedCornerShape(6.dp)).background(Pal.window, RoundedCornerShape(6.dp))
        .border(1.dp, Pal.border, RoundedCornerShape(6.dp)).padding(6.dp)
    SkinKind.AERO -> this.shadow(10.dp, RoundedCornerShape(8.dp)).background(Pal.startGlass, RoundedCornerShape(8.dp))
        .border(1.dp, Pal.snapLine, RoundedCornerShape(8.dp)).padding(8.dp)
}

/** Text colour on the flyout: Aero's glass is dark, the others sit on face or window. */
private val flyoutText get() = if (Theme.current.style == SkinKind.AERO) Pal.onTaskbar else Pal.text

/** Every open window as a card; tap one to switch, ✕ to close. */
@Composable
fun BoxScope.TaskSwitcher(s: LauncherState) {
    val k = s.skin
    val list = s.windows.filter { !it.kind.dialog }.sortedByDescending { it.z }
    Box(Modifier.fillMaxSize().background(Pal.scrim).pointerTapToClose { s.switcher = false })
    Column(
        Modifier.align(Alignment.Center).padding(16.dp).widthIn(max = 460.dp).fillMaxWidth().flyout(k).swallowTaps(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("Switch between windows", Modifier.weight(1f), color = flyoutText, bold = true, maxLines = 1)
            SmallButton(k, "Show Desktop") { s.switcher = false; s.home() }
        }
        if (list.isEmpty()) T("No windows are open.", Modifier.padding(12.dp), color = flyoutText)
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            list.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { w -> SwitchCard(s, w, Modifier.weight(1f)) }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SwitchCard(s: LauncherState, w: Win, modifier: Modifier) {
    val k = s.skin
    val current = s.focused == w && !w.min
    Pressable(modifier, onClick = { s.switchTo(w) }) { p ->
        val sel = p || current
        val shape = RoundedCornerShape(if (k == SkinKind.CLASSIC) 0.dp else 4.dp)
        Column(
            Modifier.fillMaxWidth()
                .then(if (sel) Modifier.background(if (k == SkinKind.AERO) Pal.snapFill else Pal.selection.copy(alpha = 0.2f), shape).border(2.dp, Pal.selection, shape) else Modifier)
                .padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            WinThumb(s, w, Modifier.fillMaxWidth().height(120.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                WinIcon(s, w, 16.dp)
                T(s.title(w), Modifier.weight(1f), color = flyoutText, size = 12.sp, maxLines = 1)
                Pressable(onClick = { s.close(w) }) {
                    Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { T("✕", color = flyoutText, size = 12.sp) }
                }
            }
        }
    }
}

/** Held taskbar button: a live-looking preview with the window's commands under it. */
@Composable
fun TaskPreviewPopup(s: LauncherState, tp: TaskPreview, origin: Offset) {
    val k = s.skin
    val w = tp.w
    Box(Modifier.fillMaxSize().pointerTapToClose { s.taskPreview = null })
    Column(
        Modifier
            .layout { m, c ->
                val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
                val pad = 6.dp.roundToPx()
                layout(c.maxWidth, c.maxHeight) {
                    val x = ((tp.at.center.x - origin.x) - p.width / 2f).roundToInt().coerceIn(pad, (c.maxWidth - p.width - pad).coerceAtLeast(pad))
                    val y = ((tp.at.top - origin.y) - p.height - pad).roundToInt().coerceAtLeast(pad)
                    p.place(x, y)
                }
            }
            .width(220.dp).flyout(k).swallowTaps(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WinIcon(s, w, 16.dp)
            T(s.title(w), Modifier.weight(1f), color = flyoutText, size = 12.sp, bold = true, maxLines = 1)
            Pressable(onClick = { s.close(w) }) {
                Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { T("✕", color = flyoutText, size = 12.sp) }
            }
        }
        Pressable(Modifier.fillMaxWidth(), onClick = { s.switchTo(w) }) { p ->
            WinThumb(s, w, Modifier.fillMaxWidth().height(130.dp).then(if (p) Modifier.border(2.dp, Pal.selection) else Modifier))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (w.min) SmallButton(k, "Restore") { s.switchTo(w) } else SmallButton(k, "Minimize") { s.taskPreview = null; s.minimize(w) }
            SmallButton(k, "Menu") {
                s.taskPreview = null
                s.menu = MenuSpec(tp.at.left, tp.at.top, s.windowMenu(w))
            }
        }
    }
}

/** Taps on empty overlay space close it. */
private fun Modifier.pointerTapToClose(onClose: () -> Unit): Modifier =
    this.pointerInput(Unit) { detectTapGestures(onTap = { onClose() }) }

/** Taps on a panel's own background stay on the panel instead of closing it. */
private fun Modifier.swallowTaps(): Modifier = this.pointerInput(Unit) { detectTapGestures { } }
