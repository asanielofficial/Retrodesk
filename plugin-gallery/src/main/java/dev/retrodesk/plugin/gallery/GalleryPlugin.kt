package dev.retrodesk.plugin.gallery

import kotlin.math.hypot
import kotlin.math.abs
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.Label
import dev.retrodesk.sdk.LocalHost
import dev.retrodesk.sdk.Panel
import dev.retrodesk.sdk.PluginHost
import dev.retrodesk.sdk.RetroPlugin
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors

class GalleryPlugin : RetroPlugin {
    override val name = "Gallery"
    @Composable override fun Content() = GalleryWindow()
}

private class Photo(val file: File, val time: Long)

private object Library {
    var photos by mutableStateOf<List<Photo>?>(null)
    var album by mutableStateOf<String?>(null)
    var viewing by mutableStateOf<File?>(null)
    /** 0 newest, 1 oldest, 2 by name. */
    var order by mutableStateOf(0)
    /** Pictures marked by holding one down. */
    var marked by mutableStateOf<Set<File>>(emptySet())

    /** The open album in the chosen order: what the grid shows and what swiping steps through. */
    fun visible(): List<Photo> {
        val all = photos.orEmpty()
        val list = if (album == null) all else all.filter { it.file.parentFile?.name == album }
        return when (order) { 1 -> list.asReversed(); 2 -> list.sortedBy { it.file.name.lowercase() }; else -> list }
    }
    private var scannedIn: String? = null
    private var scanning = false
    private val types = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic")
    private val main = Handler(Looper.getMainLooper())
    private val decoder = Executors.newFixedThreadPool(2)
    private val thumbs = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun scan(host: PluginHost) {
        val roots = listOf(host.folder("DCIM"), host.folder("Pictures"), host.folder("Download"))
        val where = roots.joinToString { it.path }
        if (scanning) return
        // Entering Secure Mode points somewhere else: don't show the phone's pictures there, not even briefly.
        if (where != scannedIn) { photos = null; viewing = null; album = null; marked = emptySet(); thumbs.evictAll(); scannedIn = where }
        scanning = true
        Thread {
            val out = ArrayList<Photo>()
            runCatching {
                roots.forEach { root ->
                    root.walkTopDown().maxDepth(5).onEnter { !it.name.startsWith(".") }
                        .filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() in types }
                        .take(5000).forEach { out.add(Photo(it, it.lastModified())) }
                }
            }
            out.sortByDescending { it.time }
            main.post { photos = out; scanning = false }
        }.start()
    }

    fun removed(f: File) { photos = photos?.filter { it.file != f } }

    /** A copy no larger than about [edge] pixels, turned the right way up. */
    private fun read(f: File, edge: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= edge) sample *= 2
        val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val turn = when (runCatching { ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
        if (turn == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(turn) }, true)
    }.getOrNull()

    fun load(f: File, edge: Int, done: (Bitmap?) -> Unit) {
        val key = "$edge:${f.path}:${f.lastModified()}"
        thumbs.get(key)?.let { done(it); return }
        decoder.execute {
            val b = read(f, edge)
            if (b != null && edge <= 400) thumbs.put(key, b)
            main.post { done(b) }
        }
    }
}

@Composable
private fun GalleryWindow() {
    val host = LocalHost.current
    val usable = host.canUseFiles
    val secure = host.secure
    LaunchedEffect(usable, secure) { if (usable) Library.scan(host) }
    Column(Modifier.fillMaxSize().padding(4.dp)) {
        if (!usable) {
            Label("Gallery needs access to your files.", Modifier.padding(8.dp))
            Button("Allow access") { host.askFiles() }
            return@Column
        }
        val file = Library.viewing
        if (file != null) Viewer(file) else Albums()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Albums() {
    val host = LocalHost.current
    val c = host.colors
    val all = Library.photos
    if (all == null) { Label("Looking for pictures…", Modifier.padding(8.dp)); return }
    val albums = all.groupBy { it.file.parentFile?.name ?: "" }.entries.sortedByDescending { it.value.size }
    val album = Library.album
    val shown = Library.visible()
    val marked = Library.marked
    var sure by remember(marked) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Button("Refresh") { Library.scan(host) }
        Button(listOf("Newest", "Oldest", "Name")[Library.order]) { Library.order = (Library.order + 1) % 3 }
        Button(if (album == null) "• All (${all.size})" else "All (${all.size})") { Library.album = null; Library.marked = emptySet() }
        albums.forEach { (name, list) -> Button((if (album == name) "• " else "") + "$name (${list.size})") { Library.album = name; Library.marked = emptySet() } }
    }
    if (marked.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Label("${marked.size} marked", size = 12f)
        Button("All") { Library.marked = shown.map { it.file }.toSet() }
        Button("None") { Library.marked = emptySet() }
        Button(if (sure) "Tap again to bin ${marked.size}" else "Delete") {
            if (!sure) sure = true
            else {
                var failed = 0
                marked.forEach { if (host.trash(it)) Library.removed(it) else failed++ }
                Library.marked = emptySet()
                if (failed > 0) host.toast("$failed couldn't be deleted")
            }
        }
    }
    Panel(Modifier.fillMaxSize().padding(top = 4.dp)) {
        if (shown.isEmpty()) Label("No pictures here.", Modifier.padding(10.dp))
        else LazyVerticalGrid(GridCells.Adaptive(84.dp), Modifier.fillMaxSize().padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            items(shown.size) { i ->
                val f = shown[i].file
                var image by remember(f) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(f) { Library.load(f, 220) { image = it } }
                fun mark() { Library.marked = if (f in marked) marked - f else marked + f }
                Box(
                    Modifier.aspectRatio(1f).background(c.face).combinedClickable(onLongClick = { mark() }) { if (marked.isEmpty()) Library.viewing = f else mark() },
                    contentAlignment = Alignment.Center,
                ) {
                    val b = image
                    if (b != null) Image(b.asImageBitmap(), f.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Label("…", color = c.muted)
                    if (f in marked) Box(Modifier.fillMaxSize().background(c.selection), contentAlignment = Alignment.Center) { Label("✓", size = 24f, bold = true, color = c.selectionText) }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Viewer(file: File) {
    val host = LocalHost.current
    val c = host.colors
    var image by remember(file) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(file) { mutableStateOf(false) }
    var zoom by remember(file) { mutableStateOf(1f) }
    var pan by remember(file) { mutableStateOf(Offset.Zero) }
    var sure by remember(file) { mutableStateOf(false) }
    var info by remember(file) { mutableStateOf(false) }
    LaunchedEffect(file) { Library.load(file, 1400) { image = it; failed = it == null } }
    val list = Library.visible()
    val at = list.indexOfFirst { it.file == file }
    fun go(step: Int) { if (at >= 0 && list.isNotEmpty()) Library.viewing = list[(at + step + list.size) % list.size].file }

    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Button("Back") { Library.viewing = null }
        Button("‹") { go(-1) }
        Button("›") { go(1) }
        Button("Fit") { zoom = 1f; pan = Offset.Zero }
        Button("Share", enabled = !host.secure) { host.share(file, "image/*") }
        Button("Edit in Paint") { if (!host.openWith("dev.retrodesk.plugin.paint", file)) host.toast("Paint isn't installed") }
        Button("Info") { info = !info }
        Button(if (sure) "Tap again to bin" else "Delete") {
            if (!sure) sure = true
            else {
                val next = if (list.size > 1 && at >= 0) list[(at + 1) % list.size].file else null
                if (host.trash(file)) { Library.removed(file); Library.viewing = next } else host.toast("Couldn't delete it")
            }
        }
    }
    Box(
        Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp).background(c.shadow).clipToBounds().pointerInput(file, list) {
            // Two fingers zoom; one finger moves a zoomed picture, or swipes to the next one when it is fitted.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var last = down.position
                var spread = 0f
                var fingers = 1
                var most = 1
                while (true) {
                    val down2 = awaitPointerEvent().changes.filter { it.pressed }
                    if (down2.isEmpty()) break
                    val cx = down2.map { it.position.x }.average().toFloat()
                    val cy = down2.map { it.position.y }.average().toFloat()
                    val now = if (down2.size > 1) hypot(down2[0].position.x - down2[1].position.x, down2[0].position.y - down2[1].position.y) else 0f
                    // The midpoint jumps when a finger is added or lifted; don't count that as movement.
                    if (down2.size == fingers) {
                        if (spread > 0f && now > 0f) zoom = (zoom * now / spread).coerceIn(1f, 6f)
                        if (zoom > 1f) pan = Offset(pan.x + cx - last.x, pan.y + cy - last.y) else pan = Offset.Zero
                    }
                    fingers = down2.size; most = maxOf(most, fingers); spread = now; last = Offset(cx, cy)
                    down2.forEach { it.consume() }
                }
                if (most == 1 && zoom == 1f) {
                    val dx = last.x - down.position.x
                    if (abs(dx) > size.width / 5f && abs(dx) > abs(last.y - down.position.y) * 1.5f) go(if (dx < 0) 1 else -1)
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        val b = image
        if (b != null) Image(b.asImageBitmap(), file.name, Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y }, contentScale = ContentScale.Fit)
        else Label(if (failed) "Can't show this picture." else "Loading…")
    }
    Label(if (at >= 0) "${file.name}  (${at + 1} of ${list.size})" else file.name, size = 12f, maxLines = 1)
    if (info) Label("${file.parent}\n${file.length() / 1024} KB · ${DateFormat.getDateTimeInstance().format(Date(file.lastModified()))}", size = 11f, color = c.muted)
}
