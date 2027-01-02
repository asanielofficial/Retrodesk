package dev.retrodesk.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import kotlin.math.abs
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/** Wallpaper plus the long-press menu for empty desktop space. */
@Composable
fun DesktopBackground(s: LauncherState) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Wallpaper(
        s.skin, s.wall,
        Modifier.fillMaxSize()
            .onGloballyPositioned {
                coords = it
                // Files dragged out of Explorer and dropped on empty desktop become shortcuts.
                s.dropTargets["desk"] = DropTarget(it.boundsInRoot(), -2) { fs -> s.dropFilesOnDesktop(fs, s.lastDropPos) }
            }
            .pointerInput(Unit) {
                // Swipes on empty desktop; what each does is set in Control Panel's Gestures tab.
                var dx = 0f; var dy = 0f
                detectDragGestures(
                    onDragStart = { dx = 0f; dy = 0f },
                    onDragEnd = {
                        val t = 64.dp.toPx()
                        if (abs(dx) > abs(dy)) { if (dx < -t) s.gesture("left") else if (dx > t) s.gesture("right") }
                        else { if (dy < -t) s.gesture("up") else if (dy > t) s.gesture("down") }
                    },
                    onDrag = { ch, d -> dx += d.x; dy += d.y; ch.consume() },
                )
            }
            .pointerInput(s.gestureAction("double")) {
                // Watching for a second tap slows the first, so only when something uses it.
                val double: ((Offset) -> Unit)? = if (s.gestureAction("double") == "none") null else { _ -> s.gesture("double") }
                detectTapGestures(
                    onDoubleTap = double,
                    onTap = { s.selected = null },
                    onLongPress = { off ->
                        val p = coords?.localToRoot(off) ?: off
                        s.menu = MenuSpec(p.x, p.y, listOf(
                            MenuItem("Arrange icons by name") { s.arrange() },
                            MenuItem("-"),
                            MenuItem("New Folder") { s.newFolder() },
                            MenuItem("Add a shortcut…") { s.allPrograms = true; s.startOpen = true },
                            MenuItem("Add a widget…") { s.open(Builtin.GADGETS) },
                            MenuItem("Search…") { s.open(Builtin.SEARCH) },
                            MenuItem("Pages and gestures…") { s.open(Builtin.DISPLAY, tab = 11) },
                            MenuItem("Wallpaper…") { s.open(Builtin.DISPLAY, tab = 1) },
                            MenuItem("Edit theme…") { s.open(Builtin.DISPLAY, tab = 8) },
                            MenuItem("Icons…") { IconStore.target = null; s.open(Builtin.DISPLAY, tab = 9) },
                            MenuItem("-"),
                            // Menu choices apply at once (THEMING.md section 5).
                            MenuItem("Theme", sub = Themes.all(Theme.dark).map { t ->
                                MenuItem(t.name, checked = t.id == Theme.themeId, radio = true) { s.setTheme(id = t.id) }
                            }),
                            MenuItem("Color", sub = Colours.all.map { c ->
                                MenuItem(c.name, checked = c.id == Theme.colourId, radio = true) { s.setTheme(colour = c.id) }
                            }),
                            MenuItem("Dark Mode", checked = Theme.dark) { s.setTheme(dark = !Theme.dark) },
                            MenuItem("-"),
                            MenuItem("Properties") { s.open(Builtin.DISPLAY, tab = 0) },
                        ))
                    },
                )
            },
    )
}

@Composable
fun DesktopIcons(s: LauncherState) {
    val density = LocalDensity.current
    val cellW = s.deskW / s.cols
    Box(Modifier.fillMaxSize()) {
        s.desk.filter { it.p == s.page }.forEach { item ->
            key(item.key) {
                DeskIcon(s, item, cellW, s.cellH, density.density)
            }
        }
    }
}

@Composable
private fun DeskIcon(s: LauncherState, item: DeskItem, cellW: Float, cellH: Float, dens: Float) {
    var drag by remember { mutableStateOf(Offset.Zero) }
    var dragging by remember { mutableStateOf(false) }
    var lastTap by remember { mutableLongStateOf(0L) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val sel = s.selected == item.key
    val k = s.skin
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    if (item.key == Builtin.BIN.key) androidx.compose.runtime.DisposableEffect(Unit) { onDispose { s.dropTargets.remove("desk-bin") } }

    Column(
        Modifier
            .offset { IntOffset(((item.c * cellW) * dens + drag.x).roundToInt(), ((item.r * cellH) * dens + drag.y).roundToInt()) }
            .width(cellW.dp)
            .zIndex(if (dragging) 1f else 0f)
            .alpha(if (dragging) 0.8f else 1f)
            .onGloballyPositioned {
                coords = it
                // Files dragged out of an Explorer window and dropped here go to the Recycle Bin.
                if (item.key == Builtin.BIN.key) s.dropTargets["desk-bin"] = DropTarget(it.boundsInRoot(), -1) { fs ->
                    scope.launch {
                        withContext(Dispatchers.IO) { fs.forEach { f -> BinStore.trash(f) }; BinStore.enforceCap(s.prefs.binCapMb * 1048576L) }
                        s.filesChanged()
                    }
                }
            }
            .pointerInput(item, s.tapDouble, cellW, cellH) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    s.selected = item.key
                    val slop = viewConfiguration.touchSlop
                    var total = Offset.Zero

                    // Phase 1: a tap launches; a swipe is left alone; holding picks the icon up.
                    val first: String? = withTimeoutOrNull(s.iconHoldMs.toLong()) {
                        var r: String? = null
                        while (r == null) {
                            val ch = awaitPointerEvent().changes.first()
                            if (!ch.pressed) r = "up"
                            else { total += ch.positionChange(); if (total.getDistance() > slop) r = "move" }
                        }
                        r
                    }

                    if (first == "up") {
                        val now = System.currentTimeMillis()
                        if (!s.tapDouble || now - lastTap < 450) { lastTap = 0; s.launch(item.key) } else lastTap = now
                        return@awaitEachGesture
                    }
                    if (first == "move") return@awaitEachGesture // moved before the hold finished: not a pick-up

                    // Held long enough: the icon lifts. Letting go without moving opens its menu.
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    dragging = true; total = Offset.Zero
                    var moving = false
                    var hoverKey: String? = null
                    var hoverSince = 0L
                    var armed = false

                    // Phase 2: follow the finger until release; hovering over another icon arms grouping.
                    while (true) {
                        val wait = if (moving && hoverKey != null && !armed) (s.groupHoldMs - (System.currentTimeMillis() - hoverSince)).coerceAtLeast(0L) else -1L
                        val ev = if (wait >= 0) withTimeoutOrNull(wait) { awaitPointerEvent() } else awaitPointerEvent()
                        if (ev == null) { // stayed over the same icon long enough
                            armed = true; s.armedKey = hoverKey
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            continue
                        }
                        val ch = ev.changes.first()
                        if (!ch.pressed) break
                        val d = ch.positionChange()
                        if (!moving) {
                            total += d
                            if (total.getDistance() > slop) { moving = true; s.menu = null; drag = total }
                        } else { drag += d; ch.consume() }
                        if (moving) {
                            val cc = ((item.c * cellW * dens + drag.x) / (cellW * dens)).roundToInt()
                            val rr = ((item.r * cellH * dens + drag.y) / (cellH * dens)).roundToInt()
                            val over = s.desk.firstOrNull { it.key != item.key && it.p == item.p && it.c == cc && it.r == rr }?.key
                            if (over != hoverKey) {
                                hoverKey = over; hoverSince = System.currentTimeMillis(); armed = false; s.armedKey = null
                                if (over != null && s.groupHoldMs <= 0) { armed = true; s.armedKey = over }
                            }
                        }
                    }
                    if (moving) {
                        val px = item.c * cellW * dens + drag.x
                        val py = item.r * cellH * dens + drag.y
                        // Pushed past the side of the screen, the icon goes to the next page that way.
                        val edge = cellW * dens * 0.3f
                        val turn = when {
                            px < -edge && s.page > 0 -> -1
                            px > (s.cols - 1) * cellW * dens + edge && s.page < s.deskPages - 1 -> 1
                            else -> 0
                        }
                        if (turn != 0) { val to = s.page + turn; s.moveToPage(item.key, to); s.goPage(to) }
                        else s.drop(item.key, (px / (cellW * dens)).roundToInt(), (py / (cellH * dens)).roundToInt(), group = armed && hoverKey != null)
                    } else {
                        val p = coords?.localToRoot(down.position) ?: down.position
                        s.menu = MenuSpec(p.x, p.y, iconMenu(s, item.key))
                    }
                    s.armedKey = null
                    drag = Offset.Zero; dragging = false
                }
            }
            .padding(top = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        val iconSize = if (s.iconLarge) 48.dp else 38.dp
        val armedHere = s.armedKey == item.key
        val iconBox = if (armedHere) Modifier.background(Pal.selection, RoundedCornerShape(4.dp)).border(2.dp, Pal.focusDots, RoundedCornerShape(4.dp)).padding(3.dp)
        else if (sel && k == SkinKind.AERO)
            Modifier.background(Pal.iconGlass, RoundedCornerShape(4.dp)).border(1.dp, Pal.iconGlassLine, RoundedCornerShape(4.dp)).padding(3.dp)
        else Modifier.padding(3.dp)
        // Classic and Luna shade a selected icon with the highlight colour, as Explorer did.
        val tint = if (sel && k != SkinKind.AERO) Pal.iconTint else null
        Box(iconBox) { EntryIcon(s, item.key, iconSize, tint = tint) }
        val labelBg = when {
            !sel -> Modifier
            k == SkinKind.CLASSIC -> Modifier.selectionFill().drawBehind {
                // Dotted focus rectangle.
                drawRect(
                    Pal.focusDots, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 1.dp.toPx()))),
                )
            }
            k == SkinKind.LUNA -> Modifier.background(Pal.selection, RoundedCornerShape(2.dp))
            else -> Modifier
        }
        T(
            s.label(item.key),
            labelBg.padding(horizontal = 4.dp, vertical = 1.dp),
            color = if (sel && k != SkinKind.AERO) Pal.selectionText else Pal.deskLabel, size = 12.sp, maxLines = 2, align = TextAlign.Center,
            shadow = if ((k == SkinKind.CLASSIC && (sel || s.wall != SYSTEM_WALL)) || (sel && k == SkinKind.LUNA)) null else Shadow(Pal.deskLabelShadow, Offset(2f, 2f), 4f),
        )
    }
}

private fun changeIcon(s: LauncherState, key: String) = MenuItem("Change icon…") {
    // A built-in program's icon is a glyph, so changing it changes it everywhere.
    IconStore.target = Builtin.of(key)?.let { "g:" + Glyphs.forBuiltin(it).name } ?: "k:$key"
    s.open(Builtin.DISPLAY, tab = 9)
}

fun iconMenu(s: LauncherState, key: String): List<MenuItem> = buildList {
    add(MenuItem("Open", bold = true) { s.launch(key) })
    add(changeIcon(s, key))
    val at = s.desk.firstOrNull { it.key == key }
    if (at != null && s.deskPages > 1) add(MenuItem("Move to page", sub = (0 until s.deskPages).map { i ->
        MenuItem("Page ${i + 1}", checked = i == at.p, radio = true) { s.moveToPage(key, i) }
    }))
    if (s.canOpenNew(key)) add(MenuItem("Open in new window") { s.launchNew(key) })
    if (s.folder(key) != null) {
        add(MenuItem("Rename…") { s.open(Builtin.RENAME, arg = key) })
        add(MenuItem("-"))
        add(MenuItem("Delete") { s.removeFromDesktop(key) })
        return@buildList
    }
    if (key.startsWith(FILE_KEY)) {
        val f = java.io.File(key.removePrefix(FILE_KEY))
        add(MenuItem("Show in Explorer") { s.openExplorer(if (f.isDirectory) f.path else f.parent) })
        add(MenuItem("-"))
        add(MenuItem("Remove from desktop") { s.removeFromDesktop(key) })
        return@buildList
    }
    add(MenuItem("-"))
    add(MenuItem("Remove from desktop", enabled = key != Builtin.BIN.key) { s.removeFromDesktop(key) })
    if (Builtin.of(key) == null) {
        add(MenuItem(if (key in s.pinned) "Unpin from Start" else "Pin to Start") { s.togglePin(key) })
        add(MenuItem(if (key in s.quick) "Remove from Quick Launch" else "Add to Quick Launch") { s.toggleQuick(key) })
        add(MenuItem("-"))
        add(MenuItem("Properties") { s.appProps(key) })
    }
}
