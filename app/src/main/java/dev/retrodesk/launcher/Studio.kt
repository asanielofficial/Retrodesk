package dev.retrodesk.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val ZONES = listOf("desktop" to "Desktop", "window" to "Windows", "menu" to "Menus", "start" to "Start menu", "taskbar" to "Taskbar", "text" to "Text")

private val SWATCHES = listOf(0xFF3A6EA5, 0xFF008080, 0xFF000080, 0xFF2E7D32, 0xFF8E24AA, 0xFFC62828, 0xFFEF6C00, 0xFF212121, 0xFF9E9E9E, 0xFFFFFFFF).map { Color(it) }

/** Customize by pointing: tap a part of the little screen, change it, watch it change. */
@Composable
fun Studio(s: LauncherState) {
    val k = s.skin
    var zone by remember { mutableStateOf("desktop") }
    var replay by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MockScreen(s, zone, replay) { zone = it; replay++ }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ZONES.forEach { (id, name) -> Chip(name, zone == id) { zone = id; replay++ } }
        }
        key(zone) {
            when (zone) {
                "desktop" -> {
                    Group(k, "Wallpaper") {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            WALLS.forEach { (id, label) ->
                                Pressable(onClick = { s.wall = id; s.saveSettings() }) {
                                    Box(Modifier.size(52.dp, 80.dp).border(if (s.wall == id) 3.dp else 1.dp, if (s.wall == id) Pal.selection else Pal.dark)) {
                                        Wallpaper(k, id, Modifier.fillMaxSize(), preview = true)
                                        if (id == SYSTEM_WALL) T("Phone", Modifier.align(Alignment.Center), size = 11.sp)
                                    }
                                }
                            }
                        }
                        Amount(s, "wallDim")
                        Colours(s, "desktopTint", "Tint", alpha = 0.35f)
                        Colours(s, "deskLabel", "Icon label colour")
                    }
                    Group(k, "Icons") {
                        Pick(listOf("Large" to true, "Small" to false), s.iconLarge) { s.iconLarge = it; s.saveSettings(); s.normalize(); if (s.widgetSnap) s.snapAllWidgets() }
                        Choice(k, "Snap widgets to the icon grid", s.widgetSnap, radio = false) { s.widgetSnap = !s.widgetSnap; s.saveSettings(); if (s.widgetSnap) s.snapAllWidgets() }
                    }
                }
                "window" -> {
                    Group(k, "Shape") { Amount(s, "titleHeight"); Amount(s, "frameWidth"); Amount(s, "shadow"); Amount(s, "windowAlpha") }
                    Arrivals(s, "window") { replay++ }
                }
                "menu" -> {
                    Group(k, "Menus") {
                        Pick(listOf("XS" to 0.7f, "S" to 0.85f, "M" to 1f, "L" to 1.25f, "XL" to 1.5f), s.menuScale) { s.menuScale = it; s.saveSettings() }
                        Colours(s, "menu", "Colour")
                    }
                    Arrivals(s, "menu") { replay++ }
                    Arrivals(s, "flyout") { replay++ }
                }
                "start" -> {
                    Group(k, "Start menu") {
                        T("Width")
                        Pick(listOf("Narrow" to 0.85f, "Normal" to 1f, "Wide" to 1.2f), s.startWidth) { s.startWidth = it; s.saveSettings() }
                        T("Rows")
                        Pick(listOf("Compact" to 0, "Normal" to 1, "Roomy" to 2), s.startRows) { s.startRows = it; s.saveSettings() }
                        Choice(k, "Show the name at the top", s.startHeader, radio = false) { s.startHeader = !s.startHeader; s.saveSettings() }
                        Colours(s, "bannerTop", "Banner top")
                        Colours(s, "bannerBottom", "Banner bottom")
                    }
                    Arrivals(s, "start") { replay++ }
                }
                "taskbar" -> {
                    Group(k, "Taskbar") {
                        Amount(s, "taskbarHeight"); Amount(s, "taskbarAlpha"); Colours(s, "taskbar", "Colour")
                        Choice(k, "Group windows of the same program", s.taskGroup, radio = false) { s.taskGroup = !s.taskGroup; s.saveSettings() }
                    }
                    Group(k, "Tray and clock") {
                        Choice(k, "In a top bar", s.topBar, radio = false) { s.topBar = !s.topBar; s.saveSettings() }
                        Choice(k, "Show seconds", s.seconds, radio = false) { s.seconds = !s.seconds; s.saveSettings() }
                        Choice(k, "Notification icons", s.trayIcons, radio = false) { s.trayIcons = !s.trayIcons; s.saveSettings() }
                        Amount(s, "topBarAlpha"); Colours(s, "topBar", "Top bar colour")
                    }
                    Arrivals(s, "taskbar") { replay++ }
                }
                "text" -> Group(k, "Text") { Amount(s, "fontScale") }
            }
        }
        Group(k, "Animation length") {
            ValueSlider(k, "All animations", s.animMs.toFloat(), 0f, 400f, "ms", 190f) { s.animMs = it.toInt(); s.saveSettings() }
        }
        SkinButton(k, "Put everything here back to the theme") { s.clearLooks(); replay++ }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Pressable(onClick = onClick) { p ->
        Box(Modifier.skinButton(Theme.current.style, p || on).then(if (on) Modifier.selectionFill() else Modifier).padding(horizontal = 12.dp, vertical = 9.dp)) {
            T(text, color = if (on) Pal.selectionText else Pal.text, maxLines = 1)
        }
    }
}

@Composable
private fun <V> Pick(options: List<Pair<String, V>>, current: V, onPick: (V) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (name, v) -> Chip(name, v == current) { onPick(v) } }
    }
}

/** A slider for one of the shape settings, laid over whatever theme is in use. */
@Composable
private fun Amount(s: LauncherState, name: String) {
    val n = Rd.num(name)
    ValueSlider(s.skin, n.label, Pal.rd(name), n.min, n.max, n.unit, Pal.themeRd(name)) { v ->
        s.setLook(name, Math.round(v * 100f) / 100f)
    }
}

/** Colour dots for one element; the first gives it back to the theme. */
@Composable
private fun Colours(s: LauncherState, name: String, label: String, alpha: Float = 1f) {
    T(label)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val mine = Looks.colours[name]
        Chip("Theme", mine == null) { s.setLookColour(name, null) }
        SWATCHES.forEach { c ->
            val shade = c.copy(alpha = alpha)
            Pressable(onClick = { s.setLookColour(name, shade) }) {
                Box(Modifier.size(34.dp).background(c).border(if (mine == shade) 4.dp else 1.dp, if (mine == shade) Pal.selection else Pal.dark))
            }
        }
    }
}

/** The arrival styles for one thing, each playing in its own little box. */
@Composable
private fun Arrivals(s: LauncherState, part: String, onPick: () -> Unit) {
    val title = Motion.PARTS.first { it.first == part }.second
    Group(s.skin, "$title arrive by") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Motion.STYLES.forEach { (id, name) ->
                val on = (s.motion[part] ?: "auto") == id
                val style = Motion.resolve(id, part, s.skin)
                val t = remember { Animatable(0f) }
                LaunchedEffect(style, s.animMs) {
                    while (true) {
                        t.snapTo(0f); delay(150)
                        t.animateTo(1f, tween(s.animMs.coerceAtLeast(1), easing = FastOutSlowInEasing))
                        delay(900)
                    }
                }
                Pressable(onClick = { s.setMotion(part, id); onPick() }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(64.dp).border(if (on) 3.dp else 1.dp, if (on) Pal.selection else Pal.dark).background(Pal.window).padding(8.dp).clipToBounds()) {
                            Column(Modifier.fillMaxSize().arrive(style, fromBottom = part != "menu" && part != "window", originX = 0.5f) { t.value }.background(Pal.face).border(1.dp, Pal.dark)) {
                                Box(Modifier.fillMaxWidth().height(10.dp).background(Pal.selection))
                            }
                        }
                        T(name, size = 12.sp)
                    }
                }
            }
        }
    }
}

/** A small working picture of the screen. Each part is drawn with the current theme and your changes. */
@Composable
private fun MockScreen(s: LauncherState, zone: String, replay: Int, onZone: (String) -> Unit) {
    val k = s.skin
    fun Modifier.zone(id: String) = if (zone == id) border(2.dp, Color(0xFFFF9800)) else this
    val bar = (Pal.rd("taskbarHeight") * 0.6f).dp
    Box(Modifier.fillMaxWidth().height(250.dp).border(2.dp, Pal.dark).clipToBounds()) {
        Wallpaper(k, s.wall, Modifier.fillMaxSize(), preview = true)
        Pressable(Modifier.fillMaxSize(), onClick = { onZone("desktop") }) { Box(Modifier.fillMaxSize().zone("desktop")) }
        // Desktop icons
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val icon = if (s.iconLarge) 30.dp else 22.dp
            listOf("Files" to Glyphs.folder, "Bin" to Glyphs.bin).forEach { (name, glyph) ->
                Pressable(onClick = { onZone("text") }) {
                    Column(Modifier.zone("text"), horizontalAlignment = Alignment.CenterHorizontally) {
                        GIcon(glyph, null, Modifier.size(icon))
                        T(name, color = Pal.rdc("deskLabel") ?: Color.White, size = 11.sp)
                    }
                }
            }
        }
        // A window
        key(replay, s.motion["window"]) {
            Pressable(Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 10.dp), onClick = { onZone("window") }) {
                Column(
                    Modifier.width(150.dp).windowAppear(s).zone("window").background(Pal.face)
                        .border(BorderStroke(((3f + Pal.rd("frameWidth")) / 2f).coerceAtLeast(1f).dp, Pal.titleBrush(true))),
                ) {
                    Box(Modifier.fillMaxWidth().height((22f + Pal.rd("titleHeight")).coerceAtLeast(12f).dp).background(Pal.titleBrush(true)).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                        T("Window", color = Pal.selectionText, size = 11.sp, bold = true)
                    }
                    Box(Modifier.fillMaxWidth().height(46.dp).padding(4.dp).background(Pal.window))
                }
            }
        }
        // A menu
        key(replay, s.motion["menu"]) {
            Pressable(Modifier.align(Alignment.CenterEnd).padding(end = 30.dp, top = 30.dp), onClick = { onZone("menu") }) {
                Column(
                    Modifier.width(96.dp * s.menuScale).popIn(s, "menu", fromBottom = false, originX = 0f).zone("menu")
                        .background(Pal.rdc("menu") ?: Pal.menu).border(1.dp, Pal.dark).padding(2.dp),
                ) {
                    listOf("Open", "Rename", "Delete").forEachIndexed { i, t ->
                        Box(Modifier.fillMaxWidth().then(if (i == 0) Modifier.selectionFill() else Modifier).padding(horizontal = 8.dp, vertical = 2.dp)) {
                            T(t, color = if (i == 0) Pal.selectionText else Pal.text, size = (11 * s.menuScale).sp)
                        }
                    }
                }
            }
        }
        // The Start menu, shown while it is the thing being changed
        if (zone == "start") key(replay, s.motion["start"]) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(bottom = bar).width(150.dp * s.startWidth)
                    .popIn(s, "start", fromBottom = true, originX = 0f).zone("start").background(Pal.window).border(1.dp, Pal.dark),
            ) {
                Box(Modifier.width(16.dp).height(((if (s.startRows == 0) 20 else if (s.startRows == 1) 26 else 32) * 4).dp).background(Pal.rdc("bannerTop") ?: Pal.selection))
                Column(Modifier.weight(1f)) {
                    if (s.startHeader) Box(Modifier.fillMaxWidth().background(Pal.titleBrush(true)).padding(4.dp)) { T(s.startUser, color = Pal.selectionText, size = 11.sp, bold = true) }
                    listOf("Programs", "Documents", "Settings").forEach { t ->
                        Box(Modifier.fillMaxWidth().height((if (s.startRows == 0) 20 else if (s.startRows == 1) 26 else 32).dp).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) { T(t, size = 11.sp) }
                    }
                }
            }
        }
        // Taskbar
        Pressable(Modifier.align(Alignment.BottomStart).fillMaxWidth(), onClick = { onZone("taskbar") }) {
            Row(
                Modifier.fillMaxWidth().height(bar).background((Pal.rdc("taskbar") ?: Pal.face).copy(alpha = Pal.rd("taskbarAlpha"))).zone("taskbar").padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Pressable(onClick = { onZone("start") }) { Box(Modifier.skinButton(k, false).padding(horizontal = 10.dp, vertical = 2.dp)) { T("Start", size = 11.sp, bold = true) } }
                key(replay, s.motion["taskbar"]) {
                    Box(Modifier.popIn(s, "taskbar", fromBottom = true).skinButton(k, true).padding(horizontal = 18.dp, vertical = 2.dp)) { T("▤", size = 11.sp) }
                }
            }
        }
    }
}
