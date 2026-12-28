package dev.retrodesk.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** The things that animate, and the ways they can arrive. */
object Motion {
    val PARTS = listOf("start" to "Start menu", "menu" to "Menus", "flyout" to "Flyouts", "window" to "Windows", "taskbar" to "Taskbar buttons")
    val STYLES = listOf("auto" to "Theme", "unroll" to "Unroll", "fade" to "Fade", "slide" to "Slide", "zoom" to "Zoom", "bounce" to "Bounce", "none" to "None")

    /** What "Theme" means: after the Windows each skin follows. */
    fun resolve(style: String, part: String, skin: SkinKind): String = if (style != "auto") style else when {
        part == "window" -> if (skin == SkinKind.CLASSIC) "none" else "zoom"
        skin == SkinKind.CLASSIC -> "unroll"
        skin == SkinKind.LUNA -> "slide"
        else -> "zoom"
    }

    fun parse(text: String): Map<String, String> = text.split(',').mapNotNull { val p = it.split('='); if (p.size == 2) p[0] to p[1] else null }.toMap()
    fun write(m: Map<String, String>) = m.entries.joinToString(",") { "${it.key}=${it.value}" }
}

/** One arrival, [t] running 0 to 1. The editor uses this too, so what it shows is what you get. */
fun Modifier.arrive(style: String, fromBottom: Boolean, originX: Float, t: () -> Float): Modifier = when (style) {
    "none" -> this
    "unroll" -> drawWithContent {
        val v = t()
        if (v >= 1f) drawContent()
        else clipRect(top = if (fromBottom) size.height * (1f - v) else 0f, bottom = if (fromBottom) size.height else size.height * v) {
            this@drawWithContent.drawContent()
        }
    }
    else -> graphicsLayer {
        val v = t()
        if (v >= 1f) return@graphicsLayer
        alpha = if (style == "bounce") (v * 2f).coerceAtMost(1f) else v
        transformOrigin = TransformOrigin(originX, if (fromBottom) 1f else 0f)
        when (style) {
            "slide" -> translationY = (1f - v) * 28.dp.toPx() * (if (fromBottom) 1f else -1f)
            "zoom" -> { scaleX = 0.88f + 0.12f * v; scaleY = scaleX }
            "bounce" -> { scaleX = 0.75f + 0.25f * v + 0.11f * kotlin.math.sin(v * Math.PI).toFloat(); scaleY = scaleX }
        }
    }
}

@Composable
private fun motion(s: LauncherState, part: String, fromBottom: Boolean, originX: Float, modifier: Modifier): Modifier {
    val style = Motion.resolve(s.motion[part] ?: "auto", part, s.skin)
    val ms = if (style == "none") 0 else s.animMs
    val t = remember { Animatable(if (ms == 0) 1f else 0f) }
    LaunchedEffect(Unit) { if (ms > 0) t.animateTo(1f, tween(ms, easing = FastOutSlowInEasing)) }
    return modifier.arrive(style, fromBottom, originX) { t.value }
}

/** How a menu or flyout arrives. [originX] is the side it comes from, 0 to 1. */
@Composable
fun Modifier.popIn(s: LauncherState, part: String, fromBottom: Boolean, originX: Float = 0.5f): Modifier = motion(s, part, fromBottom, originX, this)

/** A window settling into place when opened or restored. */
@Composable
fun Modifier.windowAppear(s: LauncherState): Modifier = motion(s, "window", false, 0.5f, this)
