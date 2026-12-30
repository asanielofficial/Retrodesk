package dev.retrodesk.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

@Composable
fun WindowFrame(s: LauncherState, w: Win) {
    androidx.compose.runtime.CompositionLocalProvider(LocalActive provides (s.focused == w)) { WindowFrameBody(s, w) }
}

@Composable
private fun WindowFrameBody(s: LauncherState, w: Win) {
    // Each window records its frame into a layer the switcher and taskbar previews redraw.
    // Created before the early return so a minimised window keeps its last picture.
    val layer = rememberGraphicsLayer()
    val shot = remember(layer) { WinShot(layer) }
    DisposableEffect(w.id, shot) { s.winShots[w.id] = shot; onDispose { if (s.winShots[w.id] === shot) s.winShots.remove(w.id) } }
    // While the open/restore outline animation runs, the window itself stays hidden.
    if (w.min || w.appearing) return
    val k = s.skin
    val focused = s.focused == w
    val dens = LocalDensity.current.density
    val (ww, hh) = s.winSize(w)

    val full = w.full && !w.kind.dialog
    val place = if (w.max || full) Modifier.fillMaxSize()
    else Modifier.offset { IntOffset((w.x * dens).roundToInt(), (w.y * dens).roundToInt()) }.size(ww.dp, hh.dp)

    val frameShape = when {
        w.max || full -> RectangleShape
        k == SkinKind.LUNA -> RoundedCornerShape(topStart = Pal.fx.titleRadius.dp, topEnd = Pal.fx.titleRadius.dp)
        k == SkinKind.AERO -> RoundedCornerShape(Pal.fx.titleRadius.dp)
        else -> RectangleShape
    }
    val fw = Pal.rd("frameWidth"); val sh = Pal.rd("shadow")
    val frame = if (full) Modifier.background(Pal.face) else when (k) {
        SkinKind.CLASSIC -> Modifier.bevel().padding((3f + fw).coerceAtLeast(0f).dp)
        SkinKind.LUNA -> Modifier.shadow((8f * sh).dp, frameShape).clip(frameShape)
            .background(Pal.frame(focused)).padding(start = (3f + fw).coerceAtLeast(0f).dp, end = (3f + fw).coerceAtLeast(0f).dp, bottom = (3f + fw).coerceAtLeast(0f).dp)
        SkinKind.AERO -> Modifier.shadow((14f * sh).dp, frameShape).clip(frameShape)
            .background(Pal.titleBrush(focused))
            .border(1.dp, Pal.dark, frameShape)
            .padding(start = (6f + fw).coerceAtLeast(0f).dp, end = (6f + fw).coerceAtLeast(0f).dp, bottom = (6f + fw).coerceAtLeast(0f).dp)
    }

    Column(
        place.zIndex(1f + w.z)
            .windowAppear(s)
            // Show Desktop held: windows fade to outlines so the desktop shows through.
            .alpha(if (s.peek) 0.08f else Pal.rd("windowAlpha"))
            .drawWithContent {
                if (size.width >= 1f && size.height >= 1f) {
                    layer.record(this, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
                        this@drawWithContent.drawContent()
                    }
                    shot.w = size.width; shot.h = size.height
                    drawLayer(layer)
                } else drawContent()
            }
            .pointerInput(w) {
                awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); s.focus(w) }
            }
            .then(frame),
    ) {
        if (!full) TitleBar(s, w, focused)
        val body = if (full) Modifier else when (k) {
            SkinKind.CLASSIC -> Modifier.padding(top = 2.dp).background(Pal.face)
            SkinKind.LUNA -> Modifier.windowFace()
            SkinKind.AERO -> Modifier.border(1.dp, Pal.outline).windowFace()
        }
        Box(body.weight(1f).fillMaxWidth()) {
            WindowContent(s, w)
            if (full) FullPill(s, w, Modifier.align(Alignment.TopEnd))
            else if (!w.max && !w.kind.dialog) SizeGrip(s, w, Modifier.align(Alignment.BottomEnd))
        }
    }
}

/** Pseudo-fullscreen's way out: a faded dot in the corner that opens exit, Start and close buttons. */
@Composable
private fun FullPill(s: LauncherState, w: Win, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.padding(6.dp).alpha(if (open) 1f else 0.4f).background(Pal.face, shape).border(1.dp, Pal.outline, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (open) {
            listOf<Pair<String, () -> Unit>>(
                "⤡" to { s.setFull(w, false) },
                "☰" to { s.toggleStart() },
                "✕" to { s.close(w) },
            ).forEach { (g, act) -> Pressable(onClick = { open = false; act() }) { Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { T(g) } } }
        }
        Pressable(onClick = { open = !open }) { Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { T(if (open) "‹" else "⋮") } }
    }
}

/** The diagonal ridged grip in a window's bottom-right corner; drag it to resize. */
@Composable
private fun SizeGrip(s: LauncherState, w: Win, modifier: Modifier) {
    val dark = Pal.shadow
    val light = Pal.edge
    Canvas(
        modifier.size(26.dp).pointerInput(w) {
            detectDragGestures { ch, amount -> ch.consume(); s.resizeBy(w, amount.x / density, amount.y / density) }
        },
    ) {
        val u = 3.dp.toPx(); val e = size.width - 2.dp.toPx()
        for (i in 1..3) {
            val d = i * u + 2.dp.toPx()
            drawLine(light, Offset(e - d, e), Offset(e, e - d), 1.dp.toPx())
            drawLine(dark, Offset(e - d + 1.dp.toPx(), e), Offset(e, e - d + 1.dp.toPx()), 1.dp.toPx())
        }
    }
}

@Composable
private fun TitleBar(s: LauncherState, w: Win, focused: Boolean) {
    val k = s.skin
    val th = Pal.rd("titleHeight")
    // Title gradient: left to right in classic, top to bottom otherwise; aero adds a glass sheen.
    val bar = when (k) {
        SkinKind.CLASSIC -> Modifier.height((30f + th).dp).background(Pal.titleBrush(focused)).padding(start = 6.dp, end = 3.dp)
        SkinKind.LUNA -> Modifier.height((34f + th).dp).background(Pal.titleBrush(focused)).drawBehind { drawTitleEffects(SkinKind.LUNA) }.padding(start = 8.dp, end = 5.dp)
        SkinKind.AERO -> Modifier.height((32f + th).dp).drawBehind { drawTitleEffects(SkinKind.AERO) }.padding(start = 2.dp)
    }
    val titleColor = if (focused) Pal.titleText else Pal.titleText.copy(alpha = 0.7f)
    val shadow = when (k) {
        SkinKind.LUNA -> if (focused) Shadow(darker(Pal.title2, 1f), Offset(2f, 2f), 0f) else null
        else -> null
    }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Finger position in desktop dp, for snap zones.
    fun desk(local: Offset): Offset {
        val c = coords ?: return Offset.Zero
        val r = c.localToRoot(local) - s.deskOrigin
        return Offset(r.x / s.density, r.y / s.density)
    }
    fun menuAt(local: Offset) {
        val c = coords ?: return
        val p = c.localToRoot(local)
        s.menu = MenuSpec(p.x, p.y, s.windowMenu(w))
    }
    Row(
        bar.fillMaxWidth()
            .onGloballyPositioned { coords = it }
            .pointerInput(w) { detectTapGestures(onDoubleTap = { s.toggleMax(w) }, onLongPress = { menuAt(it) }) }
            .pointerInput(w) {
                // Drag to move; drag to an edge to snap (sides: halves, top: maximise, top corners and bottom: halves).
                detectDragGestures(
                    onDragStart = { off -> val d = desk(off); s.dragStart(w, d.x, d.y) },
                    onDragEnd = { s.dragEnd(w) },
                    onDragCancel = { s.snapPreview = null },
                    onDrag = { ch, amount ->
                        ch.consume()
                        val d = desk(ch.position)
                        s.dragMove(w, amount.x / density, amount.y / density, d.x, d.y)
                    },
                )
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Tapping the icon opens the window menu, as on Windows.
        Pressable(onClick = { menuAt(Offset(0f, coords?.size?.height?.toFloat() ?: 0f)) }) { WinIcon(s, w, 18.dp) }
        T(
            s.title(w), Modifier.weight(1f), color = titleColor, bold = k != SkinKind.AERO,
            size = if (k == SkinKind.LUNA) 15.sp else 14.sp, maxLines = 1, shadow = shadow,
        )
        CaptionButtons(s, w)
    }
}

@Composable
private fun RowScope.CaptionButtons(s: LauncherState, w: Win) {
    val k = s.skin
    val caps = if (w.kind.dialog) listOf(Cap.CLOSE) else listOf(Cap.MIN, if (w.max) Cap.RESTORE else Cap.MAX, Cap.CLOSE)
    Row(
        Modifier.then(if (k == SkinKind.AERO) Modifier.align(Alignment.Top) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(if (k == SkinKind.AERO) 0.dp else 2.dp),
    ) {
        caps.forEach { cap ->
            val act = { when (cap) { Cap.MIN -> s.minimize(w); Cap.CLOSE -> s.close(w); else -> s.toggleMax(w) } }
            Pressable(onClick = act) { p ->
                val close = cap == Cap.CLOSE
                when (k) {
                    SkinKind.CLASSIC -> Box(
                        Modifier.padding(start = if (close) 2.dp else 0.dp).size(28.dp, 24.dp).bevel(sunken = p),
                        contentAlignment = Alignment.Center,
                    ) { CapGlyph(cap, Pal.capGlyph(close)) }
                    else -> {
                        // Radius 3, brighter(base, 0.25) to base, white outline at 80%.
                        val sh = RoundedCornerShape(3.dp)
                        val base = Pal.capBase(close).let { if (p) darker(it, 0.2f) else it }
                        val wide = k == SkinKind.AERO && close
                        Box(
                            Modifier.size(if (wide) 40.dp else 26.dp, if (k == SkinKind.AERO) 22.dp else 26.dp)
                                .background(
                                    if (k == SkinKind.AERO) Brush.verticalGradient(0f to brighter(base, 0.6f), 0.48f to brighter(base, 0.15f), 0.52f to darker(base, 0.12f), 1f to brighter(base, 0.2f))
                                    else Brush.verticalGradient(0f to brighter(base, 0.7f), 0.3f to brighter(base, 0.15f), 0.65f to base, 1f to darker(base, 0.3f)),
                                    sh,
                                )
                                .border(1.dp, Pal.capOutline, sh),
                            contentAlignment = Alignment.Center,
                        ) { CapGlyph(cap, Pal.capGlyph(close), if (k == SkinKind.LUNA) 11.dp else 10.dp) }
                    }
                }
            }
        }
    }
}

/** A window's icon: the app's own icon for Android app windows, else the program glyph. */
@Composable
fun WinIcon(s: LauncherState, w: Win, size: androidx.compose.ui.unit.Dp) {
    val app = if (w.kind == Builtin.APPWIN) s.repo.find(w.arg ?: "") else null
    if (app != null) EntryIcon(s, app.key, size)
    else GIcon(Glyphs.forBuiltin(w.kind), null, Modifier.size(size))
}

/** Where a dragged window will land, drawn under it. */
@Composable
fun SnapPreview(s: LauncherState, r: androidx.compose.ui.geometry.Rect, modifier: Modifier) {
    val k = s.skin
    val shape = if (k == SkinKind.CLASSIC) RectangleShape else RoundedCornerShape(8.dp)
    val inset = 6.dp
    Box(
        modifier.offset(r.left.dp, r.top.dp).size(r.width.dp, r.height.dp).padding(inset)
            .then(
                when (k) {
                    // Classic: the thick grey drag outline. Others: a translucent pane.
                    SkinKind.CLASSIC -> Modifier.border(4.dp, Pal.zoomOutline)
                    else -> Modifier.shadow(6.dp, shape).background(Pal.snapFill, shape).border(1.dp, Pal.snapLine, shape)
                },
            ),
    )
}
