package dev.retrodesk.launcher

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable

/** Palette shared by all three skins. */
object Pal {
    val face = Color(0xFFC0C0C0)
    val hi = Color.White
    val light = Color(0xFFDFDFDF)
    val shadow = Color(0xFF808080)
    val dark = Color(0xFF0A0A0A)
    val navy = Color(0xFF000080)
    val navy2 = Color(0xFF1084D0)
    val teal = Color(0xFF008080)
    val lunaBody = Color(0xFFECE9D8)
    val lunaBlue = Color(0xFF0058EE)
    val lunaSel = Color(0xFF316AC5)
    val aeroBody = Color(0xFFF0F0F0)
    val aeroSel = Color(0xFF3399FF)
    val tooltip = Color(0xFFFFFFE1)

    fun sel(k: SkinKind) = when (k) { SkinKind.CLASSIC -> navy; SkinKind.LUNA -> lunaSel; SkinKind.AERO -> aeroSel }
    fun body(k: SkinKind) = when (k) { SkinKind.CLASSIC -> face; SkinKind.LUNA -> lunaBody; SkinKind.AERO -> aeroBody }
    fun muted(k: SkinKind) = if (k == SkinKind.CLASSIC) Color(0xFF3A3A3A) else Color(0xFF555555)
    fun edge(k: SkinKind) = when (k) { SkinKind.CLASSIC -> shadow; SkinKind.LUNA -> Color(0xFF919B9C); SkinKind.AERO -> Color(0xFF898C95) }

    fun wallColor(w: String): Color? = when (w) {
        "teal" -> teal; "navy" -> Color(0xFF0A246A); "plum" -> Color(0xFF5B2C6F)
        "slate" -> Color(0xFF3B4A5A); "forest" -> Color(0xFF2D5A36); else -> null
    }
}

private fun DrawScope.edges(p: Float, inset: Float, tl: Color, br: Color) {
    val w = size.width; val h = size.height
    drawRect(tl, Offset(inset, inset), Size(w - 2 * inset, p))
    drawRect(tl, Offset(inset, inset), Size(p, h - 2 * inset))
    drawRect(br, Offset(inset, h - inset - p), Size(w - 2 * inset, p))
    drawRect(br, Offset(w - inset - p, inset), Size(p, h - 2 * inset))
}

/** Classic two-pixel bevel. Raised for buttons and frames, sunken for pressed buttons and fields. */
fun Modifier.bevel(sunken: Boolean = false, fill: Color = Pal.face) = drawBehind {
    val p = 1.dp.toPx()
    drawRect(fill)
    if (!sunken) { edges(p, 0f, Pal.hi, Pal.dark); edges(p, p, Pal.light, Pal.shadow) }
    else { edges(p, 0f, Pal.shadow, Pal.hi); edges(p, p, Pal.dark, Pal.light) }
}

/** Text field / list box surface for each skin. */
fun Modifier.field(k: SkinKind) = when (k) {
    SkinKind.CLASSIC -> bevel(sunken = true, fill = Color.White)
    SkinKind.LUNA -> background(Color.White).border(1.dp, Color(0xFF7F9DB9))
    SkinKind.AERO -> background(Color.White, RoundedCornerShape(2.dp)).border(1.dp, Color(0xFFABADB3), RoundedCornerShape(2.dp))
}

/** Panel with a thin edge, used for group boxes, list items and tab panels. */
fun Modifier.panel(k: SkinKind) = when (k) {
    SkinKind.CLASSIC -> bevel()
    SkinKind.LUNA -> background(Color(0xFFFCFCFE), RoundedCornerShape(3.dp)).border(1.dp, Pal.edge(k), RoundedCornerShape(3.dp))
    SkinKind.AERO -> background(Color.White, RoundedCornerShape(3.dp)).border(1.dp, Pal.edge(k), RoundedCornerShape(3.dp))
}

/** Draws a wallpaper clipped to its own bounds (the hills and light streaks overshoot on purpose). */
fun DrawScope.drawWallpaper(k: SkinKind, wall: String) = clipRect { drawWallpaperUnclipped(k, wall) }

private fun DrawScope.drawWallpaperUnclipped(k: SkinKind, wall: String) {
    val w = size.width; val h = size.height
    Pal.wallColor(wall)?.let { drawRect(it); return }
    when (k) {
        SkinKind.CLASSIC -> drawRect(Pal.teal)
        SkinKind.LUNA -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF2C6BD0), Color(0xFF5A98E5), Color(0xFFA8CFF2), Color(0xFFD4E9F6))))
            drawOval(Color(0x55FFFFFF), Offset(w * 0.12f, h * 0.48f), Size(w * 0.36f, h * 0.05f))
            drawOval(Color(0x44FFFFFF), Offset(w * 0.6f, h * 0.43f), Size(w * 0.26f, h * 0.035f))
            drawOval(Color(0xFF4B9A2B), Offset(w * 0.2f, h * 0.76f), Size(w * 1.4f, h * 0.55f))
            drawOval(Color(0xFF63B13C), Offset(-w * 0.6f, h * 0.72f), Size(w * 1.55f, h * 0.65f))
        }
        SkinKind.AERO -> {
            drawRect(Brush.linearGradient(listOf(Color(0xFF031D45), Color(0xFF0B4B8B), Color(0xFF08294F)), Offset.Zero, Offset(w, h)))
            drawRect(Brush.radialGradient(listOf(Color(0x8078CDFF), Color.Transparent), Offset(w * 0.72f, h * 0.28f), w * 0.8f))
            drawRect(Brush.radialGradient(listOf(Color(0xAA0B74BB), Color.Transparent), Offset(w * 0.4f, h * 1.15f), w))
            rotate(-28f) {
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0x55AAE1FF), Color.Transparent), h * 0.42f, h * 0.52f),
                    Offset(-w * 0.5f, h * 0.42f), Size(w * 2f, h * 0.1f),
                )
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0x4050AAFF), Color.Transparent), h * 0.56f, h * 0.64f),
                    Offset(-w * 0.5f, h * 0.56f), Size(w * 2f, h * 0.08f),
                )
            }
        }
    }
}

@Composable
fun Wallpaper(k: SkinKind, wall: String, modifier: Modifier = Modifier, preview: Boolean = false) {
    if (wall == SYSTEM_WALL) {
        // The window is transparent and Android draws the real wallpaper behind it.
        // A list preview gets a generic landscape, since reading the wallpaper image needs a permission.
        if (preview) Canvas(modifier.fillMaxSize()) {
            drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF5AA8E6), Color(0xFFBFE3F7))))
            val hill = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, size.height * 0.7f)
                quadraticTo(size.width * 0.35f, size.height * 0.35f, size.width, size.height * 0.65f)
                lineTo(size.width, size.height); lineTo(0f, size.height); close()
            }
            drawPath(hill, Color(0xFF4C9A2A))
        } else androidx.compose.foundation.layout.Box(modifier.fillMaxSize())
        return
    }
    Canvas(modifier.fillMaxSize().clipToBounds()) { drawWallpaper(k, wall) }
}
