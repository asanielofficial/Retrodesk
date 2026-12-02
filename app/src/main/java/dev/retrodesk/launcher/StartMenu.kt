package dev.retrodesk.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.toArgb

internal val RIGHT = listOf(Builtin.MY_PHONE, Builtin.DISPLAY, Builtin.NOTIFY, Builtin.SEARCH, Builtin.BIN).map { it.key }

@Composable
fun StartMenu(s: LauncherState, maxHeight: Dp) {
    val k = s.skin
    val pinned = s.pinned.filter { s.exists(it) }
    val outer = when (k) {
        SkinKind.CLASSIC -> Modifier.width(250.dp).bevel().padding(3.dp)
        SkinKind.LUNA -> Modifier.width(310.dp).shadow(8.dp, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)).background(Pal.window)
            .border(1.dp, Pal.title2, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
        SkinKind.AERO -> Modifier.padding(start = 4.dp, bottom = 4.dp).width(310.dp).shadow(10.dp, RoundedCornerShape(8.dp))
            .background(Pal.startGlass, RoundedCornerShape(8.dp)).border(1.dp, Pal.taskButtonLine, RoundedCornerShape(8.dp)).padding(8.dp)
    }
    Row(outer.heightIn(max = maxHeight)) {
        Column(if (k == SkinKind.CLASSIC) Modifier.classicBanner() else Modifier) {
            if (k != SkinKind.CLASSIC && s.startHeader) UserHeader(k)
            Box(Modifier.weight(1f, fill = false)) {
                if (s.rdPrograms) RetroPrograms(s)
                else if (s.allPrograms) AllPrograms(s)
                else if (k == SkinKind.CLASSIC) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (s.startRetro) MenuRow(s, null, "RetroDesk Programs", arrow = true, iconOverride = { Image(Glyphs.folder, null, Modifier.size(28.dp)) }) { s.rdPrograms = true }
                        MenuRow(s, null, "Programs", arrow = true, iconOverride = { Image(Glyphs.folder, null, Modifier.size(28.dp)) }) { s.allPrograms = true }
                        RIGHT.filter { it !in s.startHidden }.forEach { MenuRow(s, it) }
                    }
                } else {
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        val leftBg = if (k == SkinKind.LUNA) Modifier.background(Pal.window).padding(vertical = 6.dp)
                        else Modifier.background(Pal.window, RoundedCornerShape(4.dp)).border(1.dp, Pal.outline, RoundedCornerShape(4.dp)).padding(4.dp)
                        Column(leftBg.weight(1.15f).fillMaxHeight()) {
                            pinned.take(s.startPinned).forEach { MenuRow(s, it, bold = true) }
                            val freq = s.frequent(s.startFrequent).filter { it !in pinned }
                            if (freq.isNotEmpty()) {
                                Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).height(1.dp).background(Pal.groupLine))
                                freq.forEach { MenuRow(s, it) }
                            }
                            Spacer(Modifier.weight(1f))
                            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).height(1.dp).background(Pal.groupLine))
                            if (s.startRetro) MenuRow(s, null, "RetroDesk Programs", arrow = true, center = k == SkinKind.LUNA) { s.rdPrograms = true }
                            MenuRow(s, null, "All Programs", arrow = true, center = k == SkinKind.LUNA) { s.allPrograms = true }
                        }
                        val rightBg = if (k == SkinKind.LUNA) Modifier.background(Pal.startSide).drawBehind {
                            drawRect(Pal.border, Offset.Zero, Size(1.dp.toPx(), size.height))
                        }.padding(vertical = 6.dp) else Modifier.padding(start = 6.dp)
                        Column(rightBg.weight(1f).fillMaxHeight()) { RIGHT.filter { it !in s.startHidden }.forEach { MenuRow(s, it, light = k == SkinKind.AERO) } }
                    }
                }
            }
            Footer(s)
        }
    }
}

/** Classic's vertical "Retrodesk" strip, drawn behind the menu's left edge. */
private fun Modifier.classicBanner() = drawBehind {
    val w = 30.dp.toPx()
    drawRect(Pal.startBanner(), Offset.Zero, Size(w, size.height))
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true; color = Pal.titleText.toArgb(); textSize = 18.sp.toPx()
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    val x = w / 2f; val y = size.height - 10.dp.toPx()
    rotate(-90f, Offset(x, y)) {
        drawContext.canvas.nativeCanvas.drawText("Retrodesk", x, y + paint.textSize / 3f, paint)
    }
}.padding(start = 30.dp)

@Composable
private fun UserHeader(k: SkinKind) {
    val m = if (k == SkinKind.LUNA) Modifier.fillMaxWidth().height(60.dp)
        .background(Pal.startBanner())
        .drawBehind { drawRect(Pal.hover, Offset(0f, size.height - 2.dp.toPx()), Size(size.width, 2.dp.toPx())) }
        .padding(horizontal = 10.dp)
    else Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 8.dp)
    Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(4.dp)).background(if (k == SkinKind.LUNA) Pal.hover else Pal.light).border(2.dp, Pal.capOutline, RoundedCornerShape(4.dp)).padding(4.dp)) {
            Image(Glyphs.user, null)
        }
        T("Owner", color = if (k == SkinKind.LUNA) Pal.titleText else Pal.onTaskbar, size = 15.sp, bold = true, shadow = Shadow(Pal.taskbarDivider, Offset(1f, 1f), 2f))
    }
}

@Composable
private fun RetroPrograms(s: LauncherState) {
    val k = s.skin
    val bg = when (k) {
        SkinKind.CLASSIC -> Modifier
        SkinKind.LUNA -> Modifier.background(Pal.window).padding(vertical = 6.dp)
        SkinKind.AERO -> Modifier.background(Pal.window, RoundedCornerShape(4.dp)).border(1.dp, Pal.outline, RoundedCornerShape(4.dp)).padding(4.dp)
    }
    Column(bg.fillMaxWidth().verticalScroll(rememberScrollState())) {
        MenuRow(s, null, "Back", iconOverride = { T("◀", size = 12.sp) }) { s.rdPrograms = false }
        s.retroPrograms().forEach { MenuRow(s, it) }
    }
}

@Composable
private fun AllPrograms(s: LauncherState) {
    val k = s.skin
    val bg = when (k) {
        SkinKind.CLASSIC -> Modifier
        SkinKind.LUNA -> Modifier.background(Pal.window).padding(vertical = 6.dp)
        SkinKind.AERO -> Modifier.background(Pal.window, RoundedCornerShape(4.dp)).border(1.dp, Pal.outline, RoundedCornerShape(4.dp)).padding(4.dp)
    }
    Column(bg.fillMaxWidth().verticalScroll(rememberScrollState())) {
        MenuRow(s, null, "Back", iconOverride = { T("◀", size = 12.sp) }) { s.allPrograms = false }
        s.allEntries().forEach { MenuRow(s, it) }
    }
}

@Composable
private fun Footer(s: LauncherState) {
    val k = s.skin
    val m = when (k) {
        SkinKind.CLASSIC -> Modifier.fillMaxWidth().drawBehind {
            drawRect(Pal.shadow, Offset.Zero, Size(size.width, 1.dp.toPx()))
            drawRect(Pal.edge, Offset(0f, 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        }.padding(top = 3.dp)
        SkinKind.LUNA -> Modifier.fillMaxWidth().background(Pal.startBanner()).padding(6.dp)
        SkinKind.AERO -> Modifier.fillMaxWidth().padding(top = 8.dp)
    }
    if (k == SkinKind.CLASSIC) {
        Column(m) {
            if (s.startRun) MenuRow(s, null, "Run…", iconOverride = { Image(Glyphs.run, null, Modifier.size(28.dp)) }) { s.startOpen = false; s.open(Builtin.RUN) }
            if (s.startStandby) MenuRow(s, null, "Stand By", iconOverride = { Image(Glyphs.lock, null, Modifier.size(28.dp)) }) { s.startOpen = false; s.standby = true }
            MenuRow(s, null, "Shut Down…", iconOverride = { Image(Glyphs.power, null, Modifier.size(28.dp)) }) { s.open(Builtin.SHUTDOWN) }
        }
    } else {
        Row(m, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            if (s.startRun) FootButton(k, Glyphs.run, "Run") { s.startOpen = false; s.open(Builtin.RUN) }
            if (s.startStandby) FootButton(k, Glyphs.lock, "Stand By") { s.startOpen = false; s.standby = true }
            FootButton(k, Glyphs.power, "Shut Down", red = true) { s.open(Builtin.SHUTDOWN) }
        }
    }
}

@Composable
private fun FootButton(k: SkinKind, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, red: Boolean = false, onClick: () -> Unit) {
    Pressable(onClick = onClick) { p ->
        val sh = RoundedCornerShape(3.dp)
        val m = if (k == SkinKind.AERO) Modifier.background(
            if (red) Brush.verticalGradient(listOf(brighter(Pal.capBase(true), 0.25f), Pal.capBase(true)))
            else Pal.taskButton(false), sh,
        ).border(1.dp, Pal.taskButtonLine, sh) else Modifier
        Row(
            m.defaultMinSize(minHeight = 38.dp).padding(horizontal = 8.dp).then(if (p) Modifier.background(Pal.taskbarHighlight) else Modifier),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (k == SkinKind.LUNA) Image(icon, null, Modifier.size(26.dp))
            T(label, color = Pal.onTaskbar, size = 13.sp, maxLines = 1)
        }
    }
}

/** One row of the Start menu. Long-press an app row for Add to desktop / Pin / App info. */
@Composable
fun MenuRow(
    s: LauncherState,
    key: String?,
    text: String? = null,
    arrow: Boolean = false,
    center: Boolean = false,
    light: Boolean = false,
    bold: Boolean = false,
    iconOverride: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val k = s.skin
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val longPress: (() -> Unit)? = key?.let { kk ->
        {
            val c = coords
            val p = c?.localToRoot(Offset(c.size.width * 0.5f, c.size.height * 0.5f)) ?: Offset(100f, 100f)
            s.menu = MenuSpec(p.x, p.y, buildList {
                add(MenuItem("Open", bold = true) { s.launch(kk) })
                val onDesk = s.desk.any { d -> d.key == kk }
                add(MenuItem(if (onDesk) "On desktop" else "Add to desktop", enabled = !onDesk) { s.addToDesktop(kk); s.startOpen = false })
                if (Builtin.of(kk) == null) {
                    add(MenuItem(if (kk in s.pinned) "Unpin from Start" else "Pin to Start") { s.togglePin(kk) })
                    add(MenuItem(if (kk in s.quick) "Remove from Quick Launch" else "Add to Quick Launch") { s.toggleQuick(kk) })
                    add(MenuItem("Properties") { s.startOpen = false; s.appProps(kk) })
                }
            })
        }
    }
    Pressable(
        Modifier.fillMaxWidth().onGloballyPositioned { coords = it },
        onLongClick = longPress,
        onClick = onClick ?: { if (key != null) s.launch(key) },
    ) { p ->
        val hl = when {
            !p -> Modifier
            light -> Modifier.background(Pal.taskbarHighlight, RoundedCornerShape(3.dp))
            k == SkinKind.CLASSIC -> Modifier.background(Pal.selection)
            else -> Modifier.background(Pal.selection, RoundedCornerShape(if (k == SkinKind.AERO) 3.dp else 0.dp))
        }
        val fg = when {
            light -> Pal.onTaskbar
            p -> Pal.selectionText
            else -> Pal.text
        }
        Row(
            hl.fillMaxWidth().defaultMinSize(minHeight = 44.dp).padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (center) Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(10.dp),
        ) {
            when {
                iconOverride != null -> Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { iconOverride() }
                key != null -> EntryIcon(s, key, 28.dp)
            }
            T(
                text ?: s.label(key ?: ""), modifier = if (center) Modifier else Modifier.weight(1f), color = fg, maxLines = 1,
                bold = center || bold, shadow = if (light) Shadow(Pal.taskbarDivider, Offset(0f, 0f), 4f) else null,
            )
            if (arrow) T("▶", color = fg, size = 11.sp)
        }
    }
}
