package dev.retrodesk.launcher

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Original 32x32 glyphs for the launcher's own windows. */
private class P(val d: String, val fill: Long? = null, val stroke: Long? = null, val sw: Float = 1f, val round: Boolean = false)

/** The same hue and brightness, further from grey. */
private fun vivid(c: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    // Near-greys stay grey, so metal and paper don't pick up a tint.
    if (hsv[1] > 0.12f) hsv[1] = minOf(1f, hsv[1] * 1.3f + 0.05f)
    return Color(android.graphics.Color.HSVToColor(hsv)).copy(alpha = c.alpha)
}

/** Lit from the top, in the 32 unit space the glyphs are drawn in. White and see-through parts stay flat. */
private fun shade(argb: Long): androidx.compose.ui.graphics.Brush {
    val c = vivid(Color(argb))
    if (argb == 0xFFFFFFFF || c.alpha < 1f) return SolidColor(c)
    return androidx.compose.ui.graphics.Brush.verticalGradient(0f to brighter(c, 0.55f), 0.45f to c, 1f to darker(c, 0.28f), startY = 2f, endY = 30f)
}

private fun vec(name: String, vararg ps: P): ImageVector =
    ImageVector.Builder(name, 32.dp, 32.dp, 32f, 32f).apply {
        ps.forEach { p ->
            addPath(
                pathData = PathParser().parsePathString(p.d).toNodes(),
                fill = p.fill?.let { shade(it) },
                stroke = p.stroke?.let { SolidColor(vivid(Color(it))) },
                strokeLineWidth = p.sw,
                strokeLineCap = if (p.round) StrokeCap.Round else StrokeCap.Butt,
            )
        }
    }.build()

private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 1 ${2 * r} 0a$r $r 0 1 1 ${-2 * r} 0z"

object Glyphs {
    val myPhone = vec("myphone",
        P("M11.5 2.5h9a2.5 2.5 0 0 1 2.5 2.5v22a2.5 2.5 0 0 1-2.5 2.5h-9A2.5 2.5 0 0 1 9 27V5a2.5 2.5 0 0 1 2.5-2.5z", 0xFF4A4F57, 0xFF1D2024),
        P("M10.8 5.5h10.4v18.5H10.8z", 0xFF3D86E0),
        P("M10.8 5.5h10.4L10.8 16z", 0x8C8FBDF3),
        P(circle(16f, 26.7f, 1.2f), 0xFFC9CED6))
    val bin = vec("bin",
        P("M8 9h16l-1.6 18a1.5 1.5 0 0 1-1.5 1.4H11.1a1.5 1.5 0 0 1-1.5-1.4z", 0xFFB9C8D6, 0xFF3F5366),
        P("M7.5 6h17a1 1 0 0 1 1 1v1a1 1 0 0 1-1 1h-17a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1z", 0xFFD6E0E9, 0xFF3F5366),
        P("M12.5 12v13M16 12v13M19.5 12v13", null, 0xFF6F8599))
    val notes = vec("notes",
        P("M6 4h20v25H6z", 0xFFFFFFFF, 0xFF555555),
        P("M6 4h20v4H6z", 0xFF4A7FD0),
        P("M9 12h14M9 15.5h14M9 19h14M9 22.5h10", null, 0xFF8FB0E0))
    val calc = vec("calc",
        P("M8 3h16a2 2 0 0 1 2 2v22a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z", 0xFFC9CCD1, 0xFF4A4F57),
        P("M8.5 5.5h15v6h-15z", 0xFFA9C9A4, 0xFF4A4F57, 0.8f),
        P("M8.5 14h4v3h-4zM14 14h4v3h-4zM8.5 18.5h4v3h-4zM14 18.5h4v3h-4zM8.5 23h4v3h-4zM14 23h4v3h-4z", 0xFF5A5F68),
        P("M19.5 14h4v3h-4zM19.5 18.5h4v3h-4zM19.5 23h4v3h-4z", 0xFFC0392B))
    val gear = vec("gear",
        P("M14 2h4v5h-4zM14 25h4v5h-4zM2 14h5v4H2zM25 14h5v4h-5z", 0xFF5F6D7C),
        P(circle(16f, 16f, 11f), 0xFF5F6D7C),
        P(circle(16f, 16f, 8.5f), 0xFF8C9AA8, 0xFF3D4650),
        P(circle(16f, 16f, 3.2f), 0xFFE6EAEE, 0xFF3D4650))
    val calendar = vec("calendar",
        P("M6 5h20a2 2 0 0 1 2 2v19a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", 0xFFFFFFFF, 0xFF555555),
        P("M6 5h20a2 2 0 0 1 2 2v5H4V7a2 2 0 0 1 2-2z", 0xFFD93025),
        P("M8 15h3v3H8zM14.5 15h3v3h-3zM21 15h3v3h-3zM8 21h3v3H8zM14.5 21h3v3h-3z", 0xFF888888))
    val bell = vec("bell",
        P("M16 4a2 2 0 0 1 2 2v1a7 7 0 0 1 5 6.7V20l3 3v1H6v-1l3-3v-6.3A7 7 0 0 1 14 7V6a2 2 0 0 1 2-2z", 0xFFF4B400, 0xFF8A6500),
        P("M13 26a3 3 0 0 0 6 0", 0xFFF4B400, 0xFF8A6500))
    val search = vec("search",
        P(circle(13f, 13f, 7.5f), 0xFFD8ECFF, 0xFF2A4A6E, 2.2f),
        P("M18.5 18.5l8 8", null, 0xFF2A4A6E, 3.5f, true))
    val folder = vec("folder",
        P("M3 8a1.5 1.5 0 0 1 1.5-1.5h7l2.5 2.5h13.5A1.5 1.5 0 0 1 29 10.5v15a1.5 1.5 0 0 1-1.5 1.5h-23A1.5 1.5 0 0 1 3 25.5z", 0xFFF2C144, 0xFF9A7313))
    val drive = vec("drive",
        P("M5 11h22a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2z", 0xFFC9CED6, 0xFF4A4F57),
        P("M6 15h10v2.5H6z", 0xFF7A818C),
        P(circle(24.5f, 16.5f, 1.4f), 0xFF2ECC40))
    val sd = vec("sd",
        P("M9 4h10l5 5v18a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 8 27V5.5A1.5 1.5 0 0 1 9 4z", 0xFF3B4250, 0xFF151A22),
        P("M12 5v5M15 5v5M18 5v5", null, 0xFFF2C94C, 1.6f))
    val lock = vec("lock",
        P("M7 3h18a4 4 0 0 1 4 4v18a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4V7a4 4 0 0 1 4-4z", 0xFFE8A33A, 0xFF8A5A10),
        P("M11.5 15h9a1.5 1.5 0 0 1 1.5 1.5v6a1.5 1.5 0 0 1-1.5 1.5h-9a1.5 1.5 0 0 1-1.5-1.5v-6a1.5 1.5 0 0 1 1.5-1.5z", 0xFFFFFFFF),
        P("M12 15v-3a4 4 0 0 1 8 0v3", null, 0xFFFFFFFF, 2.2f))
    val power = vec("power",
        P("M7 3h18a4 4 0 0 1 4 4v18a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4V7a4 4 0 0 1 4-4z", 0xFFD9472B, 0xFF7D1D0C),
        P("M11.5 11a7 7 0 1 0 9 0", null, 0xFFFFFFFF, 2.4f, true),
        P("M16 8v8", null, 0xFFFFFFFF, 2.4f, true))
    val binFull = vec("binfull",
        P("M10 4.5l5 1.5-1.5 4-5-1.5z", 0xFFFFFFFF, 0xFF666666, 0.6f),
        P("M16.5 3l5.5 0.8-0.8 4.4-5.5-0.8z", 0xFFFFF4C2, 0xFF666666, 0.6f),
        P("M8 9h16l-1.6 18a1.5 1.5 0 0 1-1.5 1.4H11.1a1.5 1.5 0 0 1-1.5-1.4z", 0xFFB9C8D6, 0xFF3F5366),
        P("M7.5 7h17a1 1 0 0 1 1 1v1a1 1 0 0 1-1 1h-17a1 1 0 0 1-1-1V8a1 1 0 0 1 1-1z", 0xFFD6E0E9, 0xFF3F5366),
        P("M12.5 13v12M16 13v12M19.5 13v12", null, 0xFF6F8599))
    val showDesktop = vec("showdesk",
        P("M3 6h26v17H3z", 0xFF2E86DE, 0xFF0E3D73),
        P("M6 9h12v9H6z", 0xFFFFFFFF, 0xFF555555, 0.8f),
        P("M6 9h12v2H6z", 0xFF0A3F9E),
        P("M10 26h12M16 23v3", null, 0xFF4A4F57, 2f))
    /** Two overlapping windows: the window switcher. */
    val switcher = vec("switcher",
        P("M3 5h18v13H3z", 0xFFD6E0E9, 0xFF3F5366),
        P("M3 5h18v3H3z", 0xFF2E86DE),
        P("M11 13h18v14H11z", 0xFFFFFFFF, 0xFF3F5366),
        P("M11 13h18v3H11z", 0xFF0A3F9E))
    /** A globe with meridians: Web Explorer. */
    val web = vec("web",
        P(circle(16f, 16f, 12.5f), 0xFF3C8FE0, 0xFF0E3D73, 1.2f),
        P("M16 3.5c-4 3.3-6 7.5-6 12.5s2 9.2 6 12.5c4-3.3 6-7.5 6-12.5s-2-9.2-6-12.5z", null, 0xFFCFE6FF, 1.1f),
        P("M3.5 16h25M5.5 9.5h21M5.5 22.5h21M16 3.5v25", null, 0xFFCFE6FF, 1.1f),
        P("M8 8.5c2.5 1.2 3 3.5 2 5.5s-3.5 1.6-4.4 4.2", 0xFF5DBB4A, null),
        P("M20 19c2-.6 4 .2 4.6 2.6-.8 2-2.4 3.6-4.4 4.6-1.4-1.8-1.8-4.6-.2-7.2z", 0xFF5DBB4A, null))
    val navBack = vec("navback",
        P(circle(16f, 16f, 12f), 0xFF3FA34D, 0xFF1F5E27, 1.2f),
        P("M18.5 9.5L12 16l6.5 6.5", null, 0xFFFFFFFF, 3f, round = true))
    val navForward = vec("navfwd",
        P(circle(16f, 16f, 12f), 0xFF3FA34D, 0xFF1F5E27, 1.2f),
        P("M13.5 9.5L20 16l-6.5 6.5", null, 0xFFFFFFFF, 3f, round = true))
    val navRefresh = vec("navrefresh",
        P("M24 11a9.5 9.5 0 1 0 1.5 7", null, 0xFF2E7D32, 3f, round = true),
        P("M25.5 5v7h-7z", 0xFF2E7D32, 0xFF2E7D32, 1f))
    val navStop = vec("navstop",
        P("M11 3h10l8 8v10l-8 8H11l-8-8V11z", 0xFFD9363E, 0xFF7A1418, 1.2f),
        P("M11.5 11.5l9 9M20.5 11.5l-9 9", null, 0xFFFFFFFF, 3f, round = true))
    val navHome = vec("navhome",
        P("M4 16L16 5l12 11", null, 0xFF7A3B12, 2.6f, round = true),
        P("M8 14v13h16V14L16 7z", 0xFFF2E3C2, 0xFF7A5A2A, 1f),
        P("M14 20h4v7h-4z", 0xFF9C5A23),
        P("M20 7h3v5l-3-3z", 0xFF9C5A23))
    val shield = vec("shield",
        P("M16 3l10 4v8c0 7-4.5 11.5-10 14C10.5 26.5 6 22 6 15V7z", 0xFFB23A2E, 0xFF5A1A12, 1.4f),
        P("M16 8v16M11 12h10", null, 0xFFFFE8E4, 2f, round = true))
    val cmd = vec("cmd",
        P("M3 6h26v20H3z", 0xFF111111, 0xFF8A8A8A, 1.5f),
        P("M7 12l5 4-5 4", null, 0xFFD0D0D0, 2f, round = true),
        P("M15 21h8", null, 0xFFD0D0D0, 2f, round = true))
    /** Clock: a round face with hands and two bells. */
    val clock = vec("clock",
        P(circle(8f, 6f, 4f), 0xFFE0A030, 0xFF16191D, 1.2f),
        P(circle(24f, 6f, 4f), 0xFFE0A030, 0xFF16191D, 1.2f),
        P(circle(16f, 18f, 11f), 0xFFF4F4F0, 0xFF16191D, 1.8f),
        P("M16 11v7l5 3", null, 0xFF16191D, 2f, round = true))

    /** Camera: a body with a lens and a flash. */
    val camera = vec("camera",
        P("M3 10h26v17H3z", 0xFF3A3F47, 0xFF16191D, 1.5f),
        P("M10 10l2-4h8l2 4", 0xFF3A3F47, 0xFF16191D, 1.5f),
        P(circle(16f, 18.5f, 6.5f), 0xFFC9D4DF, 0xFF16191D, 1.5f),
        P(circle(16f, 18.5f, 3.6f), 0xFF2B5C9E),
        P(circle(15f, 17.5f, 1.1f), 0xCCFFFFFF),
        P("M24 13h2.5", null, 0xFFFFD84D, 2f, round = true))
    val run = vec("run",
        P("M4 7h24v18H4z", 0xFFE8E8E8, 0xFF444444, 1.5f),
        P("M4 11h24", null, 0xFF444444, 1.5f),
        P("M9 19h10M16 15l4 4-4 4", null, 0xFF2A5FCF, 2f, round = true))
    val navStar = vec("navstar",
        P("M16 3l3.9 8.3 9.1 1.1-6.7 6.2 1.8 9L16 23.2 7.9 27.6l1.8-9L3 12.4l9.1-1.1z", 0xFFF6C342, 0xFF9A6A00, 1.2f))
    /** Padlock for secure pages (the existing lock glyph is a tile-style icon). */
    val padlock = vec("padlock",
        P("M10 14v-3a6 6 0 0 1 12 0v3", null, 0xFF6B5A2A, 2.6f),
        P("M7 14h18v13H7z", 0xFFF2C144, 0xFF8A6A12, 1.2f),
        P("M16 18.5v4", null, 0xFF6B5A2A, 2.4f, round = true))
    val explorer = vec("explorer",
        P("M3 8a1.5 1.5 0 0 1 1.5-1.5h7l2.5 2.5h13.5A1.5 1.5 0 0 1 29 10.5v15a1.5 1.5 0 0 1-1.5 1.5h-23A1.5 1.5 0 0 1 3 25.5z", 0xFFF2C144, 0xFF9A7313),
        P(circle(20f, 18f, 5f), 0xFFD8ECFF, 0xFF2A4A6E, 1.8f),
        P("M23.6 21.6l4.4 4.4", null, 0xFF2A4A6E, 2.6f, true))
    val gadget = vec("gadget",
        P("M4 5h11v10H4zM17 5h11v10H17zM4 17h24v10H4z", 0xFFE8F1FB, 0xFF3A5E8C),
        P("M6 12l3-4 3 3 2-2v4H6z", 0xFF4C9A2A),
        P(circle(22.5f, 10f, 3f), null, 0xFFD93025, 1.6f),
        P("M7 21h18M7 24h12", null, 0xFF6F8599, 1.4f))
    val upFolder = vec("upfolder",
        P("M3 8a1.5 1.5 0 0 1 1.5-1.5h7l2.5 2.5h13.5A1.5 1.5 0 0 1 29 10.5v15a1.5 1.5 0 0 1-1.5 1.5h-23A1.5 1.5 0 0 1 3 25.5z", 0xFFF2C144, 0xFF9A7313),
        P("M16 24V13M11 17.5l5-5 5 5", null, 0xFF1E5A1E, 2.6f, true))
    val back = vec("back",
        P(circle(16f, 16f, 12f), 0xFF3C9A3C, 0xFF1E5A1E),
        P("M21 16H11M15.5 11.5L11 16l4.5 4.5", null, 0xFFFFFFFF, 2.8f, true))
    private const val PAGE = "M8 3h11l6 6v19a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z"
    private const val FOLD = "M19 3v6h6"
    val file = vec("file", P(PAGE, 0xFFFFFFFF, 0xFF555555), P(FOLD, 0xFFDDDDDD, 0xFF555555))
    val fileText = vec("filetext", P(PAGE, 0xFFFFFFFF, 0xFF555555), P(FOLD, 0xFFDDDDDD, 0xFF555555),
        P("M10 14h12M10 17.5h12M10 21h12M10 24.5h8", null, 0xFF6F8599))
    val fileImage = vec("fileimage", P(PAGE, 0xFFFFFFFF, 0xFF555555), P(FOLD, 0xFFDDDDDD, 0xFF555555),
        P("M9.5 13h13v12h-13z", 0xFF8FC8F0), P("M9.5 25l4.5-6 3 3.5 2-2.5 3.5 5z", 0xFF4C9A2A), P(circle(19f, 16f, 1.6f), 0xFFF4D03F))
    val fileAudio = vec("fileaudio", P(PAGE, 0xFFFFFFFF, 0xFF555555), P(FOLD, 0xFFDDDDDD, 0xFF555555),
        P("M14 23V14l8-2v9", null, 0xFF2E5FA8, 1.6f), P(circle(12.5f, 23f, 2f), 0xFF2E5FA8), P(circle(20.5f, 21f, 2f), 0xFF2E5FA8))
    val fileVideo = vec("filevideo", P(PAGE, 0xFFFFFFFF, 0xFF555555), P(FOLD, 0xFFDDDDDD, 0xFF555555),
        P("M9.5 13h13v11h-13z", 0xFF333A44), P("M14 15.5v6l5-3z", 0xFFFFFFFF))
    val fileApk = vec("fileapk", P(PAGE, 0xFFFFFFFF, 0xFF555555), P(FOLD, 0xFFDDDDDD, 0xFF555555),
        P("M10.5 22a5.5 5.5 0 0 1 11 0z", 0xFF3DDC84), P("M12 15.5l1.5 2.5M20 15.5l-1.5 2.5", null, 0xFF3DDC84, 1.4f, true))
    val fileZip = vec("filezip", P(PAGE, 0xFFF6E7A8, 0xFF8A6D10), P(FOLD, 0xFFE3CF7C, 0xFF8A6D10),
        P("M15 5h2v2h-2zM17 7h2v2h-2zM15 9h2v2h-2zM17 11h2v2h-2zM15 13h2v2h-2z", 0xFF555555), P("M14.5 16h5v5h-5z", 0xFF888888, 0xFF444444))
    val filePdf = vec("filepdf", P(PAGE, 0xFFFFFFFF, 0xFF555555), P(FOLD, 0xFFDDDDDD, 0xFF555555),
        P("M9.5 16h13v7h-13z", 0xFFD93025))

    val msgInfo = vec("msginfo",
        P(circle(16f, 16f, 13f), 0xFF2F6FD6, 0xFF173F86),
        P("M14.5 13.5h3v10h-3z", 0xFFFFFFFF), P(circle(16f, 9.5f, 1.9f), 0xFFFFFFFF))
    val msgWarn = vec("msgwarn",
        P("M16 3l14 25H2z", 0xFFF4C430, 0xFF7A5A00),
        P("M14.6 11h2.8l-0.6 9h-1.6z", 0xFF000000), P(circle(16f, 23.5f, 1.6f), 0xFF000000))
    val msgError = vec("msgerror",
        P(circle(16f, 16f, 13f), 0xFFD9301F, 0xFF7D1209),
        P("M11 11l10 10M21 11L11 21", null, 0xFFFFFFFF, 3f, true))
    val msgQuestion = vec("msgquestion",
        P(circle(16f, 16f, 13f), 0xFF2F6FD6, 0xFF173F86),
        P("M12 12.5a4 4 0 1 1 5.5 3.7c-1 .5-1.5 1.2-1.5 2.3v1", null, 0xFFFFFFFF, 2.6f, true),
        P(circle(16f, 23.5f, 1.6f), 0xFFFFFFFF))
    val taskmgr = vec("taskmgr",
        P("M3 5h26v20H3z", 0xFF101810, 0xFF4A4F57),
        P("M5 20l4-6 4 3 4-8 4 5 4-7 3 4", null, 0xFF2ECC40, 1.8f),
        P("M10 28h12M16 25v3", null, 0xFF4A4F57, 2f))

    fun forMsg(i: MsgIcon) = when (i) { MsgIcon.INFO -> msgInfo; MsgIcon.WARNING -> msgWarn; MsgIcon.ERROR -> msgError; MsgIcon.QUESTION -> msgQuestion }

    val user = vec("user",
        P(circle(16f, 12.5f, 6f), 0xFFFFFFFF, 0xFF1D3A6B),
        P("M4.5 32c1.5-7.5 6-10.5 11.5-10.5S26 24.5 27.5 32z", 0xFFFFFFFF, 0xFF1D3A6B))

    fun star(color: Color) = ImageVector.Builder("star", 32.dp, 32.dp, 32f, 32f).apply {
        addPath(
            pathData = PathParser().parsePathString("M16 2.5l3.4 10.1L29.5 16l-10.1 3.4L16 29.5l-3.4-10.1L2.5 16l10.1-3.4z").toNodes(),
            fill = SolidColor(color),
            stroke = SolidColor(Pal.glyphOutline),
            strokeLineWidth = 1f,
        )
    }.build()

    /** Media Player: a disc with a play badge. */
    val media = vec("media",
        P(circle(14f, 15f, 11f), 0xFFDCE3EA, 0xFF4D5B69),
        P(circle(14f, 15f, 7.5f), 0xFF9FB4C8),
        P("M6.5 9.5a9 9 0 0 1 7-4.5", null, 0xCCFFFFFF, 1.5f, round = true),
        P(circle(14f, 15f, 2.5f), 0xFFFFFFFF, 0xFF4D5B69),
        P(circle(23f, 24f, 6.5f), 0xFF2F9E44, 0xFF1C6B2C),
        P("M21 20.6v6.8l5.4-3.4z", 0xFFFFFFFF))
    /** Image Viewer: a framed landscape picture. */
    val images = vec("images",
        P("M3.5 6.5h25v20h-25z", 0xFFFFFFFF, 0xFF4A4F57),
        P("M5.5 8.5h21v16h-21z", 0xFF8EC5F5),
        P(circle(21.5f, 12.5f, 2.2f), 0xFFFFE066),
        P("M5.5 24.5l7-9 5 6 3-3.5 6 6.5z", 0xFF3E9B4F),
        P("M5.5 24.5l7-9 2.5 3-5 6z", 0xFF2E7D3D))

    /** Every glyph with the name the Icons tab shows for it. */
    val ALL: List<Pair<String, ImageVector>> by lazy {
        listOf(
            "My Phone" to myPhone, "Folder" to folder, "Explorer" to explorer, "Bin" to bin, "Bin, full" to binFull,
            "Settings" to gear, "Start button" to star(Pal.startMark), "Search" to search, "Web" to web, "Notepad" to notes,
            "Calculator" to calc, "Calendar" to calendar, "Clock" to clock, "Camera" to camera, "Images" to images,
            "Media Player" to media, "Command" to cmd, "Run" to run, "Task Manager" to taskmgr, "Widgets" to gadget,
            "Notifications" to bell, "Switcher" to switcher, "Show Desktop" to showDesktop, "Power" to power,
            "Stand By" to lock, "Padlock" to padlock, "Shield" to shield, "User" to user, "Drive" to drive, "SD card" to sd,
            "Back" to navBack, "Forward" to navForward, "Refresh" to navRefresh, "Stop" to navStop, "Home" to navHome,
            "Favorite" to navStar, "Up" to upFolder, "Explorer back" to back,
            "File" to file, "Text file" to fileText, "Image file" to fileImage, "Audio file" to fileAudio,
            "Video file" to fileVideo, "APK file" to fileApk, "Zip file" to fileZip, "PDF file" to filePdf,
            "Info" to msgInfo, "Warning" to msgWarn, "Error" to msgError, "Question" to msgQuestion,
        )
    }

    fun byName(name: String): ImageVector? = ALL.firstOrNull { it.second.name == name }?.second

    fun forBuiltin(b: Builtin): ImageVector = when (b) {
        Builtin.MEDIA -> media
        Builtin.IMAGES -> images
        Builtin.MY_PHONE -> myPhone
        Builtin.BIN -> bin
        Builtin.NOTEPAD -> notes
        Builtin.CALC -> calc
        Builtin.DISPLAY -> gear
        Builtin.CALENDAR -> calendar
        Builtin.NOTIFY -> bell
        Builtin.SEARCH -> search
        Builtin.EXPLORER -> explorer
        Builtin.FOLDER -> folder
        Builtin.GADGETS -> gadget
        Builtin.RENAME -> notes
        Builtin.MSGBOX -> msgInfo
        Builtin.NOTIFDETAIL -> bell
        Builtin.APPPROPS -> gear
        Builtin.APPWIN -> gadget
        Builtin.TASKMGR -> taskmgr
        Builtin.SHUTDOWN -> power
        Builtin.SWITCHER -> switcher
        Builtin.WEB -> web
        Builtin.WEB_TOOL -> web
        Builtin.CMD -> cmd
        Builtin.CAMERA -> camera
        Builtin.CLOCK -> clock
        Builtin.RUN -> run
        Builtin.INSTALLER -> gadget
        Builtin.PLUGIN -> gadget
        Builtin.PROGRAM -> gadget
    }

    /** Icon for a file by extension. */
    fun forFile(name: String): ImageVector = when (name.substringAfterLast('.', "").lowercase()) {
        "txt", "md", "log", "csv", "json", "xml", "html", "htm", "ini", "doc", "docx", "rtf", "odt" -> fileText
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg" -> fileImage
        "mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "mid", "midi" -> fileAudio
        "mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v" -> fileVideo
        "apk", "apks", "xapk" -> fileApk
        "zip", "rar", "7z", "tar", "gz", "xz", "bz2" -> fileZip
        "pdf" -> filePdf
        else -> file
    }
}

/** Icon for any desktop/menu entry: a built-in glyph, a folder, or the real app icon. */
@Composable
fun EntryIcon(s: LauncherState, key: String, size: Dp, modifier: Modifier = Modifier, tint: Color? = null) {
    val b = Builtin.of(key)
    val isFolder = key.startsWith("f:")
    val file = if (key.startsWith(FILE_KEY)) java.io.File(key.removePrefix(FILE_KEY)) else null
    val app = if (b == null && !isFolder && file == null) s.repo.find(key) else null
    val plugin = if (key.startsWith(PLUG_KEY)) Plugins.find(key.removePrefix(PLUG_KEY))?.icon else null
    val picture = app?.icon ?: plugin
    val filter = tint?.let { ColorFilter.tint(it, BlendMode.SrcAtop) }
    // A change to this one entry wins over a change to the glyph it would normally show.
    val own = IconStore.picture("k:$key")
    if (own != null) {
        if (s.pixelIcons) PixelImage(remember(own) { pixelate(own.asAndroidBitmap()) }, size, modifier, filter)
        else Image(own, contentDescription = null, modifier = modifier.size(size), colorFilter = filter)
        return
    }
    val base = when {
        file != null -> if (file.isDirectory) Glyphs.folder else Glyphs.forFile(file.name)
        b == Builtin.BIN && (s.bin.isNotEmpty() || s.binHasFiles) -> Glyphs.binFull
        b != null -> Glyphs.forBuiltin(b)
        isFolder -> Glyphs.folder
        key.startsWith(PROG_KEY) || (key.startsWith(PLUG_KEY) && plugin == null) -> Glyphs.web
        else -> null
    }
    val swapped = IconStore.swap("k:$key")
    val replaced = if (base != null && swapped == null) IconStore.picture("g:" + base.name) else null
    if (replaced != null) {
        if (s.pixelIcons) PixelImage(remember(replaced) { pixelate(replaced.asAndroidBitmap()) }, size, modifier, filter)
        else Image(replaced, contentDescription = null, modifier = modifier.size(size), colorFilter = filter)
        return
    }
    val vector = swapped ?: base?.let { IconStore.swap("g:" + it.name) ?: it }
    when {
        vector != null && s.pixelIcons -> PixelImage(rasterize(vector), size, modifier, filter)
        vector != null -> Image(vector, contentDescription = null, modifier = modifier.size(size), colorFilter = filter)
        picture != null && s.pixelIcons -> PixelImage(remember(picture) { pixelate(picture.asAndroidBitmap()) }, size, modifier, filter)
        picture != null -> Image(picture, contentDescription = null, modifier = modifier.size(size), colorFilter = filter)
        else -> Box(modifier.size(size))
    }
}

@Composable
private fun PixelImage(bmp: ImageBitmap, size: Dp, modifier: Modifier, filter: ColorFilter?) {
    // Nearest-neighbour scaling keeps every pixel square, like a 32x32 icon on a CRT.
    Image(bmp, contentDescription = null, modifier = modifier.size(size), colorFilter = filter, filterQuality = FilterQuality.None)
}

/** Draws a vector glyph into a 32x32 bitmap, then applies the same pixel treatment as app icons. */
@Composable
private fun rasterize(v: ImageVector): ImageBitmap {
    val painter = rememberVectorPainter(v)
    return remember(v) {
        val img = ImageBitmap(ICON_PX, ICON_PX)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(img), Size(ICON_PX.toFloat(), ICON_PX.toFloat())) {
            with(painter) { draw(size) }
        }
        pixelate(img.asAndroidBitmap())
    }
}

private const val ICON_PX = 32

/** 32x32, hard-edged transparency and a 15-bit colour palette. */
private fun pixelate(src: Bitmap): ImageBitmap {
    val small = Bitmap.createScaledBitmap(src.copy(Bitmap.Config.ARGB_8888, false), ICON_PX, ICON_PX, true)
    val px = IntArray(ICON_PX * ICON_PX)
    small.getPixels(px, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX)
    for (i in px.indices) {
        val c = px[i]
        val a = c ushr 24
        px[i] = if (a < 110) 0 else {
            // getPixels returns unpremultiplied colour, so just drop the low bits of each channel.
            (0xFF shl 24) or (c and 0xF8F8F8)
        }
    }
    val out = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
    out.setPixels(px, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX)
    return out.asImageBitmap()
}
