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
    // While the open/restore outline animation runs, the window itself stays hidden.
    if (w.min || w.appearing) return
    val k = s.skin
    val focused = s.focused == w
    val dens = LocalDensity.current.density
    val (ww, hh) = s.winSize(w)

    val place = if (w.max) Modifier.fillMaxSize()
    else Modifier.offset { IntOffset((w.x * dens).roundToInt(), (w.y * dens).roundToInt()) }.size(ww.dp, hh.dp)

    val frameShape = when {
        w.max -> RectangleShape
        k == SkinKind.LUNA -> RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)
        k == SkinKind.AERO -> RoundedCornerShape(8.dp)
        else -> RectangleShape
    }
    val frame = when (k) {
        SkinKind.CLASSIC -> Modifier.bevel().padding(3.dp)
        SkinKind.LUNA -> Modifier.shadow(8.dp, frameShape).clip(frameShape)
            .background(Pal.frame(focused)).padding(start = 3.dp, end = 3.dp, bottom = 3.dp)
        SkinKind.AERO -> Modifier.shadow(14.dp, frameShape).clip(frameShape)
            .background(Pal.titleBrush(focused))
            .border(1.dp, Pal.dark, frameShape)
            .padding(start = 6.dp, end = 6.dp, bottom = 6.dp)
    }

    Column(
        place.zIndex(1f + w.z)
            .pointerInput(w) {
                awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); s.focus(w) }
            }
            .then(frame),
    ) {
        TitleBar(s, w, focused)
        val body = when (k) {
            SkinKind.CLASSIC -> Modifier.padding(top = 2.dp).background(Pal.face)
            SkinKind.LUNA -> Modifier.background(Pal.face)
            SkinKind.AERO -> Modifier.border(1.dp, Pal.outline).background(Pal.face)
        }
        Box(body.weight(1f).fillMaxWidth()) {
            WindowContent(s, w)
            if (!w.max && !w.kind.dialog) SizeGrip(s, w, Modifier.align(Alignment.BottomEnd))
        }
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
    // Title gradient: left to right in classic, top to bottom otherwise; aero adds a glass sheen.
    val bar = when (k) {
        SkinKind.CLASSIC -> Modifier.height(30.dp).background(Pal.titleBrush(focused)).padding(start = 6.dp, end = 3.dp)
        SkinKind.LUNA -> Modifier.height(34.dp).background(Pal.titleBrush(focused)).padding(start = 8.dp, end = 5.dp)
        SkinKind.AERO -> Modifier.height(32.dp).drawBehind {
            drawRect(Pal.titleSheen, Offset.Zero, androidx.compose.ui.geometry.Size(size.width, size.height / 2))
        }.padding(start = 2.dp)
    }
    val titleColor = if (focused) Pal.titleText else Pal.titleText.copy(alpha = 0.7f)
    val shadow = when (k) {
        SkinKind.LUNA -> if (focused) Shadow(darker(Pal.title2, 1f), Offset(2f, 2f), 0f) else null
        else -> null
    }
    Row(
        bar.fillMaxWidth()
            .pointerInput(w) { detectTapGestures(onDoubleTap = { s.toggleMax(w) }) }
            .pointerInput(w) { detectDragGestures { ch, amount -> ch.consume(); s.moveBy(w, amount.x / density, amount.y / density) } },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        WinIcon(s, w, 18.dp)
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
                                .background(Brush.verticalGradient(listOf(brighter(base, 0.25f), base)), sh)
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
    if (app != null) Image(app.icon, app.label, Modifier.size(size))
    else Image(Glyphs.forBuiltin(w.kind), null, Modifier.size(size))
}
