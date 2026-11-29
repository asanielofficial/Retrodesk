package dev.retrodesk.launcher

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val UiFont = FontFamily.SansSerif

@Composable
fun T(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Black,
    size: TextUnit = 14.sp,
    bold: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
    align: TextAlign = TextAlign.Start,
    shadow: Shadow? = null,
    family: FontFamily = UiFont,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color, fontSize = size, fontFamily = family, textAlign = align, shadow = shadow,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        ),
        maxLines = maxLines,
        softWrap = softWrap,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Clickable with no ripple; exposes pressed state so each skin can draw its own feedback. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Pressable(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    content: @Composable (pressed: Boolean) -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    Box(
        modifier.combinedClickable(
            interactionSource = src, indication = null, enabled = enabled,
            onLongClick = onLongClick, onClick = onClick,
        ),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,
    ) { content(pressed && enabled) }
}

fun Modifier.skinButton(k: SkinKind, pressed: Boolean): Modifier = when (k) {
    SkinKind.CLASSIC -> bevel(sunken = pressed)
    SkinKind.LUNA -> {
        val sh = RoundedCornerShape(3.dp)
        background(
            if (pressed) Brush.verticalGradient(listOf(Color(0xFFE5E4DE), Color(0xFFF2F1EE)))
            else Brush.verticalGradient(listOf(Color.White, Color(0xFFECEBE6), Color(0xFFD6D0C5))), sh,
        ).border(1.dp, Color(0xFF003C74), sh)
    }
    SkinKind.AERO -> {
        val sh = RoundedCornerShape(3.dp)
        background(
            if (pressed) Brush.verticalGradient(0f to Color(0xFFE5F4FC), 0.5f to Color(0xFFC4E5F6), 1f to Color(0xFF98D1EF))
            else Brush.verticalGradient(0f to Color(0xFFF2F2F2), 0.5f to Color(0xFFDDDDDD), 1f to Color(0xFFCFCFCF)), sh,
        ).border(1.dp, if (pressed) Color(0xFF2C628B) else Color(0xFF707070), sh)
    }
}

@Composable
fun SkinButton(k: SkinKind, text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Pressable(modifier.defaultMinSize(72.dp, 36.dp), enabled = enabled, onClick = onClick) { p ->
        Box(Modifier.skinButton(k, p).defaultMinSize(72.dp, 36.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            T(text, color = if (enabled) Color.Black else Color(0xFF8A8A8A), maxLines = 1, softWrap = false)
        }
    }
}

@Composable
fun SmallButton(k: SkinKind, text: String, onClick: () -> Unit) {
    // Grows to fit its label on one line; single symbols (✕, ◀) stay a 34dp square.
    Pressable(onClick = onClick) { p ->
        Box(
            Modifier.skinButton(k, p).defaultMinSize(34.dp, 34.dp).padding(horizontal = if (text.length > 2) 10.dp else 0.dp),
            contentAlignment = Alignment.Center,
        ) { T(text, size = 13.sp, maxLines = 1, softWrap = false) }
    }
}

/** Radio button and checkbox drawn per skin. */
@Composable
fun Choice(k: SkinKind, label: String, checked: Boolean, radio: Boolean, onClick: () -> Unit) {
    val mark = when (k) { SkinKind.CLASSIC -> Color.Black; SkinKind.LUNA -> Color(0xFF21A121); SkinKind.AERO -> Color(0xFF1C5FA8) }
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 40.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val box = Modifier.size(18.dp)
        val shaped = when {
            k == SkinKind.CLASSIC && !radio -> box.bevel(sunken = true, fill = Color.White)
            radio -> box.background(Color.White, CircleShape).border(1.dp, if (k == SkinKind.CLASSIC) Pal.shadow else Color(0xFF1C5180), CircleShape)
            else -> box.background(Color.White).border(1.dp, if (k == SkinKind.LUNA) Color(0xFF1C5180) else Color(0xFF8E8F8F))
        }
        Canvas(shaped) {
            if (!checked) return@Canvas
            if (radio) drawCircle(mark, size.minDimension * 0.2f)
            else {
                val s = size.width
                drawLine(mark, Offset(s * 0.22f, s * 0.52f), Offset(s * 0.42f, s * 0.72f), s * 0.14f, StrokeCap.Square)
                drawLine(mark, Offset(s * 0.42f, s * 0.72f), Offset(s * 0.8f, s * 0.3f), s * 0.14f, StrokeCap.Square)
            }
        }
        T(label)
    }
}

/** Fieldset with a legend sitting on the top edge. */
@Composable
fun Group(k: SkinKind, legend: String, content: @Composable ColumnScope.() -> Unit) {
    val bg = Pal.body(k).let { if (k == SkinKind.CLASSIC) it else Color(0xFFFCFCFE) }
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp)) {
        Column(
            Modifier.fillMaxWidth()
                .border(1.dp, if (k == SkinKind.CLASSIC) Pal.shadow else Color(0xFFD0D0BF), RoundedCornerShape(if (k == SkinKind.CLASSIC) 0.dp else 4.dp))
                .padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 6.dp),
            content = content,
        )
        T(
            legend,
            Modifier.offset(x = 8.dp, y = (-8).dp).background(bg).padding(horizontal = 4.dp),
            color = when (k) { SkinKind.CLASSIC -> Color.Black; SkinKind.LUNA -> Color(0xFF0046D5); SkinKind.AERO -> Color(0xFF1E3287) },
            size = 13.sp,
        )
    }
}

@Composable
fun Tabs(k: SkinKind, labels: List<String>, current: Int, onPick: (Int) -> Unit) {
    // Scrolls sideways if the tabs are wider than a narrow window.
    Row(
        Modifier.padding(start = 4.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom,
    ) {
        labels.forEachIndexed { i, l ->
            val on = i == current
            val sh = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
            val m = Modifier.offset(y = if (on) 1.dp else 0.dp).defaultMinSize(minHeight = if (on) 38.dp else 34.dp)
            val styled = when (k) {
                SkinKind.CLASSIC -> m.bevel()
                SkinKind.LUNA -> m.background(if (on) Color(0xFFFCFCFE) else Color(0xFFF0EEE6), sh).border(1.dp, Color(0xFF919B9C), sh)
                    .then(if (on) Modifier.drawTopLine(Color(0xFFE68B2C)) else Modifier)
                SkinKind.AERO -> m.background(if (on) Color.White else Color(0xFFE8E8E8), sh).border(1.dp, Color(0xFF898C95), sh)
            }
            Box(styled.clickable { onPick(i) }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { T(l, maxLines = 1) }
        }
    }
}

private fun Modifier.drawTopLine(c: Color) = drawWithContent {
    drawContent(); drawRect(c, Offset.Zero, Size(size.width, 3.dp.toPx()))
}

/** Caption button glyphs. */
enum class Cap { MIN, MAX, RESTORE, CLOSE }

@Composable
fun CapGlyph(cap: Cap, color: Color, size: Dp = 10.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width; val u = s / 10f
        when (cap) {
            Cap.MIN -> drawRect(color, Offset(u, 7 * u), Size(6 * u, 2 * u))
            Cap.MAX -> { drawRect(color, Offset.Zero, Size(s, 2.5f * u)); drawRect(color, Offset(u / 2, u / 2), Size(s - u, s - u), style = Stroke(u)) }
            Cap.RESTORE -> {
                drawRect(color, Offset(3 * u, 0f), Size(7 * u, 2 * u)); drawRect(color, Offset(3.5f * u, u / 2), Size(6 * u, 6 * u), style = Stroke(u))
                drawRect(color, Offset(0f, 3 * u), Size(7 * u, 2 * u)); drawRect(color, Offset(u / 2, 3.5f * u), Size(6 * u, 6 * u), style = Stroke(u))
            }
            Cap.CLOSE -> {
                drawLine(color, Offset(u, u), Offset(9 * u, 9 * u), 2 * u)
                drawLine(color, Offset(9 * u, u), Offset(u, 9 * u), 2 * u)
            }
        }
    }
}

/** Horizontal usage bar (storage). */
@Composable
fun UsageBar(k: SkinKind, fraction: Float, modifier: Modifier = Modifier) {
    val base = when (k) {
        SkinKind.CLASSIC -> modifier.bevel(true, Color.White).padding(2.dp)
        SkinKind.LUNA -> modifier.background(Color.White).border(1.dp, Color(0xFF7F9DB9)).padding(1.dp)
        SkinKind.AERO -> modifier.background(Color(0xFFE6E6E6), RoundedCornerShape(2.dp)).border(1.dp, Color(0xFFBCBCBC), RoundedCornerShape(2.dp)).padding(1.dp)
    }
    val fill = when (k) {
        SkinKind.CLASSIC -> Brush.horizontalGradient(listOf(Pal.navy, Pal.navy))
        SkinKind.LUNA -> Brush.verticalGradient(listOf(Color(0xFF6AA6F2), Color(0xFF2A6FD6)))
        SkinKind.AERO -> Brush.verticalGradient(listOf(Color(0xFF5FBDF0), Color(0xFF2681C5)))
    }
    Canvas(base.fillMaxWidth().height(14.dp)) {
        drawRect(fill, Offset.Zero, Size(size.width * fraction.coerceIn(0f, 1f), size.height))
    }
}
