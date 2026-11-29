package dev.retrodesk.launcher

import android.app.WallpaperManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

private class Picture(val bmp: ImageBitmap, val w: Int, val h: Int)

/** Decodes a picture no larger than ~2048px on its long side, upright per its EXIF tag. */
private fun decode(f: File): Picture? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.path, o)
    var w = o.outWidth; var h = o.outHeight
    val raw: Bitmap? = if (w > 0) {
        var sample = 1
        while (maxOf(w, h) / (sample * 2) >= 2048) sample *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    } else if (Build.VERSION.SDK_INT >= 28) {
        // HEIC and friends that BitmapFactory can't read.
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, info, _ ->
            val m = maxOf(info.size.width, info.size.height)
            if (m > 2048) d.setTargetSampleSize(m / 2048 + 1)
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }.also { w = it.width; h = it.height }
    } else null
    raw ?: return@runCatching null
    val deg = runCatching {
        when (ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)
    val up = if (deg != 0f) Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(deg) }, true) else raw
    if (deg == 90f || deg == 270f) { val t = w; w = h; h = t }
    Picture(up.asImageBitmap(), w, h)
}.getOrNull()

@Composable
fun ImageViewer(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val path = w.path
    if (path == null) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T("Open a picture from File Explorer.", color = Pal.muted(k))
            SkinButton(k, "Pictures…") { s.openExplorer(android.os.Environment.getExternalStorageDirectory().path + "/" + android.os.Environment.DIRECTORY_PICTURES) }
        }
        return
    }
    val file = File(path)
    // Every picture in the same folder, for previous/next.
    val siblings by produceState(listOf(file), path, s.fsTick) {
        value = withContext(Dispatchers.IO) {
            (file.parentFile?.listFiles() ?: arrayOf(file)).filter { it.isFile && isImage(it) && !it.name.startsWith(".") }
                .sortedBy { it.name.lowercase() }.ifEmpty { listOf(file) }
        }
    }
    // first = finished loading, second = the picture (null if it couldn't be read).
    val res by produceState<Pair<Boolean, Picture?>>(false to null, path, s.fsTick) {
        value = false to null; value = true to withContext(Dispatchers.IO) { decode(file) }
    }
    val pic = res.second
    var scale by remember(path) { mutableFloatStateOf(1f) }
    var offset by remember(path) { mutableStateOf(Offset.Zero) }
    var turn by remember(path) { mutableIntStateOf(0) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val idx = siblings.indexOfFirst { it.path == path }

    fun show(d: Int) {
        if (siblings.size < 2) return
        val i = ((if (idx < 0) 0 else idx) + d + siblings.size) % siblings.size
        w.path = siblings[i].path
    }
    fun clamp(o: Offset): Offset {
        val mx = box.width * (scale - 1) / 2; val my = box.height * (scale - 1) / 2
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }
    fun zoom(z: Float) { scale = (scale * z).coerceIn(1f, 8f); offset = clamp(offset) }
    fun uri() = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().weight(1f).background(if (k == SkinKind.CLASSIC) Color(0xFF808080) else Color(0xFF2B2F36)).clipToBounds()
                .onSizeChanged { box = it }
                .pointerInput(path) { detectTapGestures(onDoubleTap = { if (scale > 1.01f) { scale = 1f; offset = Offset.Zero } else { scale = 2.5f } }) }
                .pointerInput(path) {
                    // Pinch to zoom, drag to pan; at normal size a sideways swipe goes to the next picture.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var swipe = 0f
                        do {
                            val ev = awaitPointerEvent()
                            val z = ev.calculateZoom(); val pan = ev.calculatePan()
                            if (z != 1f || scale > 1.01f) { scale = (scale * z).coerceIn(1f, 8f); offset = clamp(offset + pan) }
                            else swipe += pan.x
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        } while (ev.changes.any { it.pressed })
                        if (scale <= 1.01f && abs(swipe) > 70.dp.toPx()) show(if (swipe < 0) 1 else -1)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val p = pic
            when {
                p != null -> {
                    Image(p.bmp, file.name, Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y; rotationZ = turn * 90f
                    }, contentScale = ContentScale.Fit)
                }
                else -> T(if (res.first) "Can't show this picture." else "Loading…", color = Color.White)
            }
        }
        // Toolbar, Picture-and-Fax-Viewer style.
        Row(
            Modifier.fillMaxWidth().background(Pal.body(k)).horizontalScroll(rememberScrollState()).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            SmallButton(k, "◀") { show(-1) }
            SmallButton(k, "▶") { show(1) }
            SmallButton(k, "+") { zoom(1.5f) }
            SmallButton(k, "−") { zoom(1 / 1.5f) }
            SmallButton(k, "Fit") { scale = 1f; offset = Offset.Zero }
            SmallButton(k, "↺") { turn = (turn + 3) % 4 }
            SmallButton(k, "↻") { turn = (turn + 1) % 4 }
            SmallButton(k, "Share") {
                runCatching {
                    val send = Intent(Intent.ACTION_SEND).setType(Files.mime(file)).putExtra(Intent.EXTRA_STREAM, uri()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    s.openIntent(Intent.createChooser(send, "Send ${file.name}").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            }
            SmallButton(k, "Open with…") {
                runCatching {
                    val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri(), Files.mime(file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    s.openIntent(Intent.createChooser(view, file.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            }
            SmallButton(k, "Wallpaper") {
                s.confirm("Set as Wallpaper", "Use \"${file.name}\" as the phone's wallpaper and show it on the desktop?", "Set") {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching { file.inputStream().use { WallpaperManager.getInstance(ctx).setStream(it) } }.isSuccess
                        }
                        if (ok) { s.wall = SYSTEM_WALL; s.saveSettings() } else s.error("Image Viewer", "The wallpaper couldn't be set.")
                    }
                }
            }
            SmallButton(k, "Delete") {
                s.confirm("Delete File", "Permanently delete \"${file.name}\"?", "Delete") {
                    val next = siblings.getOrNull(idx + 1) ?: siblings.getOrNull(idx - 1)
                    if (Files.delete(file)) {
                        s.filesChanged()
                        if (next != null && next.path != path) w.path = next.path else s.close(w)
                    } else s.error("Image Viewer", "\"${file.name}\" couldn't be deleted.")
                }
            }
        }
        // Status bar.
        val p = pic
        T(
            listOfNotNull(
                if (idx >= 0) "${idx + 1} of ${siblings.size}" else null,
                p?.let { "${it.w} × ${it.h}" },
                Files.size(file.length()),
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(file.lastModified())),
                if (scale > 1.01f) "${(scale * 100).toInt()}%" else null,
            ).joinToString("  ·  "),
            Modifier.fillMaxWidth().background(Pal.body(k)).padding(horizontal = 8.dp, vertical = 4.dp),
            size = 11.sp, color = Pal.muted(k), maxLines = 1,
        )
    }
}
