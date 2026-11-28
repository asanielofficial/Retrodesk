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
            .background(if (focused) Pal.lunaBlue else Color(0xFF7A96DF)).padding(start = 3.dp, end = 3.dp, bottom = 3.dp)
        SkinKind.AERO -> Modifier.shadow(14.dp, frameShape).clip(frameShape)
            .background(Brush.verticalGradient(
                if (focused) listOf(Color(0xE6A9C8E8), Color(0xD98CB4DC)) else listOf(Color(0xD9D3DEE9), Color(0xCCC2D0DE)),
            ))
            .border(1.dp, Color(0x99000000), frameShape)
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
            SkinKind.LUNA -> Modifier.background(Pal.lunaBody)
            SkinKind.AERO -> Modifier.border(1.dp, Color(0x80000000)).background(Pal.aeroBody)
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
    val dark = if (s.skin == SkinKind.CLASSIC) Pal.shadow else Color(0xFF9AA4B0)
    val light = Color.White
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
    val bar = when (k) {
        SkinKind.CLASSIC -> Modifier.height(30.dp).background(
            if (focused) Brush.horizontalGradient(listOf(Pal.navy, Pal.navy2))
            else Brush.horizontalGradient(listOf(Pal.shadow, Color(0xFFB5B5B5))),
        ).padding(start = 6.dp, end = 3.dp)
        SkinKind.LUNA -> Modifier.height(34.dp).padding(horizontal = 0.dp).background(
            if (focused) Brush.verticalGradient(
                0f to Color(0xFF0997FF), 0.08f to Color(0xFF0053EE), 0.4f to Color(0xFF0050EE),
                0.88f to Color(0xFF0066FF), 0.95f to Color(0xFF005BFF), 1f to Color(0xFF003DD7),
            ) else Brush.verticalGradient(listOf(Color(0xFFA8C0F0), Color(0xFF7A96DF), Color(0xFF9DB3EC))),
        ).padding(start = 8.dp, end = 5.dp)
        SkinKind.AERO -> Modifier.height(32.dp).padding(start = 2.dp)
    }
    val titleColor = when (k) {
        SkinKind.CLASSIC -> if (focused) Color.White else Color(0xFFD4D0C8)
        SkinKind.LUNA -> if (focused) Color.White else Color(0xFFD8E4F8)
        SkinKind.AERO -> Color.Black
    }
    val shadow = when (k) {
        SkinKind.LUNA -> if (focused) Shadow(Color(0xFF0F1089), Offset(2f, 2f), 0f) else null
        SkinKind.AERO -> Shadow(Color.White, Offset.Zero, 14f)
        else -> null
    }
    Row(
        bar.fillMaxWidth()
            .pointerInput(w) { detectTapGestures(onDoubleTap = { s.toggleMax(w) }) }
            .pointerInput(w) { detectDragGestures { ch, amount -> ch.consume(); s.moveBy(w, amount.x / density, amount.y / density) } },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Image(Glyphs.forBuiltin(w.kind), null, Modifier.size(18.dp))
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
        caps.forEachIndexed { i, cap ->
            val act = { when (cap) { Cap.MIN -> s.minimize(w); Cap.CLOSE -> s.close(w); else -> s.toggleMax(w) } }
            Pressable(onClick = act) { p ->
                when (k) {
                    SkinKind.CLASSIC -> Box(
                        Modifier.padding(start = if (cap == Cap.CLOSE) 2.dp else 0.dp).size(28.dp, 24.dp).bevel(sunken = p),
                        contentAlignment = Alignment.Center,
                    ) { CapGlyph(cap, Color.Black) }
                    SkinKind.LUNA -> {
                        val sh = RoundedCornerShape(3.dp)
                        val fill = if (cap == Cap.CLOSE) listOf(Color(0xFFF0987A), Color(0xFFE0522F), Color(0xFFC43A17))
                        else listOf(Color(0xFF4C9AF7), Color(0xFF1D5FE0), Color(0xFF0E47C8))
                        Box(
                            Modifier.size(26.dp).background(Brush.linearGradient(fill), sh).border(1.dp, Color.White, sh)
                                .then(if (p) Modifier.background(Color(0x33000000), sh) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) { CapGlyph(cap, Color.White, 11.dp) }
                    }
                    SkinKind.AERO -> {
                        val last = i == caps.lastIndex; val first = i == 0
                        val sh = RoundedCornerShape(bottomStart = if (first) 5.dp else 0.dp, bottomEnd = if (last) 5.dp else 0.dp)
                        val fill = if (cap == Cap.CLOSE) Brush.verticalGradient(0f to Color(0xFFEAA595), 0.5f to Color(0xFFD6705A), 0.5f to Color(0xFFC2351A), 1f to Color(0xFFD9724F))
                        else Brush.verticalGradient(0f to Color(0xA6FFFFFF), 0.5f to Color(0x33FFFFFF), 0.5f to Color(0x14000000), 1f to Color(0x59FFFFFF))
                        Box(
                            Modifier.size(if (cap == Cap.CLOSE) 46.dp else 30.dp, 22.dp).background(fill, sh).border(1.dp, Color(0x8C000000), sh)
                                .then(if (p) Modifier.background(Color(0x33000000), sh) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) { CapGlyph(cap, Color.White) }
                    }
                }
            }
        }
    }
}
