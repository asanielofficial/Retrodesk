package dev.retrodesk.plugin.paint

import kotlinx.coroutines.delay
import kotlin.math.hypot
import androidx.compose.ui.platform.LocalContext
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.Label
import dev.retrodesk.sdk.LocalHost
import dev.retrodesk.sdk.Panel
import dev.retrodesk.sdk.PluginHost
import dev.retrodesk.sdk.RetroPlugin
import dev.retrodesk.sdk.selectedRow
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The classic colour box. */
private val COLOURS = listOf(
    0xFF000000, 0xFF808080, 0xFF800000, 0xFF808000, 0xFF008000, 0xFF008080, 0xFF000080, 0xFF800080, 0xFF804000, 0xFF004040,
    0xFFFFFFFF, 0xFFC0C0C0, 0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF8040, 0xFFFFC0CB,
).map { it.toInt() }

class PaintPlugin : RetroPlugin {
    override val name = "Paint"
    @Composable override fun Content() = PaintWindow()
}

/** Writes the picture as PNG. A photo opened from elsewhere is never overwritten: it saves as a new file. */
private fun save(host: PluginHost, done: (File?) -> Unit) {
    val folder = File(host.folder("Pictures"), "Paint")
    val old = Doc.file
    val target = if (old != null && old.parentFile == folder && old.name.endsWith(".png")) old
    else File(folder, "Painting " + SimpleDateFormat("yyyy-MM-dd HHmmss", Locale.US).format(Date()) + ".png")
    val picture = Doc.snapshot()
    val at = Doc.version
    Thread {
        val ok = runCatching {
            folder.mkdirs()
            val part = File(folder, target.name + ".part")
            FileOutputStream(part).use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            part.renameTo(target)
        }.getOrDefault(false)
        Handler(Looper.getMainLooper()).post {
            if (ok) { Doc.file = target; if (Doc.version == at) Doc.dirty = false; host.filesChanged() }
            done(if (ok) target else null)
        }
    }.start()
}

private fun recent(host: PluginHost): List<File> = listOf(File(host.folder("Pictures"), "Paint"), host.folder("Pictures"), File(host.folder("DCIM"), "Camera"), host.folder("Download"))
    .flatMap { d -> d.listFiles()?.filter { it.isFile && it.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp", "bmp") }.orEmpty() }
    .sortedByDescending { it.lastModified() }.take(60)

@Composable
private fun PaintWindow() {
    val host = LocalHost.current
    val c = host.colors
    var choosing by remember { mutableStateOf<List<File>?>(null) }
    /** Something that would throw away unsaved work, waiting for a yes. */
    var pending by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var status by remember { mutableStateOf("") }

    fun unlessDirty(what: String, act: () -> Unit) { if (Doc.dirty) pending = what to act else act() }

    fun open(f: File) = unlessDirty("Open ${f.name}") {
        status = "Opening…"
        Thread {
            val b = Doc.read(f)
            Handler(Looper.getMainLooper()).post {
                if (b != null) { Doc.show(b, f); status = f.name } else status = "Couldn't read ${f.name}"
            }
        }.start()
    }

    // Unsaved work is kept in RetroDesk's own storage a moment after each change. Not in Secure Mode.
    val ctx = LocalContext.current
    val draft = remember { File(ctx.filesDir, "paint-draft.png") }
    val secure = host.secure
    LaunchedEffect(secure) {
        if (!Doc.restored && !secure) {
            Doc.restored = true
            if (Doc.version == 0 && draft.isFile) Doc.read(draft)?.let { Doc.restore(it); status = "Unsaved picture from last time" }
        }
    }
    LaunchedEffect(Doc.version, Doc.dirty, secure) {
        if (secure || Doc.version == 0) return@LaunchedEffect
        if (!Doc.dirty) { draft.delete(); return@LaunchedEffect }
        delay(1500)
        val picture = Doc.snapshot()
        Thread {
            runCatching {
                val part = File(draft.path + ".part")
                FileOutputStream(part).use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
                part.renameTo(draft)
            }
        }.start()
    }

    val incoming = host.incoming
    LaunchedEffect(incoming) { if (incoming != null) { host.takeIncoming(); open(incoming) } }

    Column(Modifier.fillMaxSize().padding(4.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Button("New") { unlessDirty("Start a new picture") { Doc.newPicture(); status = "" } }
            Button("Open") {
                if (!host.canUseFiles) host.askFiles() else choosing = if (choosing == null) recent(host) else null
            }
            Button("Save") {
                if (!host.canUseFiles) host.askFiles()
                else save(host) { f -> status = if (f != null) "Saved to Pictures/Paint" else "Couldn't save" }
            }
            Button("Share", enabled = !host.secure) {
                if (!host.canUseFiles) host.askFiles()
                else save(host) { f -> if (f != null) host.share(f, "image/png") else status = "Couldn't save" }
            }
            Button("Undo", enabled = Doc.undoCount > 0) { Doc.undo() }
            Button("Redo", enabled = Doc.redoCount > 0) { Doc.redo() }
            if (Doc.zoom != 1f) Button("Fit") { Doc.fit() }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Tool.values().forEach { t ->
                Box(
                    Modifier.then(if (Doc.tool == t) Modifier.selectedRow() else Modifier.border(1.dp, c.border))
                        .clickable { Doc.tool = t }.padding(horizontal = 8.dp, vertical = 7.dp),
                ) { Label(t.label, size = 13f, color = if (Doc.tool == t) c.selectionText else c.text) }
            }
        }
        val ask = pending
        if (ask != null) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("Unsaved changes.", size = 12f)
            Button("Discard them") { pending = null; Doc.dirty = false; ask.second() }
            Button("Keep") { pending = null }
        }
        val list = choosing
        if (list != null) Panel(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp)) {
            if (list.isEmpty()) Label("No pictures found.", Modifier.padding(10.dp))
            else LazyColumn(Modifier.fillMaxSize()) {
                items(list.size) { i ->
                    val f = list[i]
                    Box(Modifier.fillMaxWidth().clickable { choosing = null; open(f) }.padding(10.dp)) { Label("${f.name}  ·  ${f.parentFile?.name}", size = 13f, maxLines = 1) }
                }
            }
        } else Easel(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.size(34.dp).background(Color(Doc.colour)).border(2.dp, c.text))
            COLOURS.forEach { v -> Box(Modifier.size(34.dp).background(Color(v)).border(1.dp, c.border).clickable { Doc.colour = v }) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Button("−", enabled = Doc.size > 2) { Doc.size = (Doc.size - 2).coerceAtLeast(2) }
            Label("Size ${Doc.size}", size = 12f)
            Button("+", enabled = Doc.size < 40) { Doc.size = (Doc.size + 2).coerceAtMost(40) }
            Button(if (Doc.filled) "Solid shapes" else "Outline shapes") { Doc.filled = !Doc.filled }
        }
        Label(status + (if (Doc.dirty) "  (not saved)" else ""), size = 11f, color = c.muted, maxLines = 1)
    }
}

/** The picture, fitted to the space, and everything you do to it with a finger. */
@Composable
private fun Easel(modifier: Modifier) {
    val c = LocalHost.current.colors
    /** The line, box or oval being dragged out, in picture pixels. */
    var rubber by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    Box(modifier.background(c.shadow).clipToBounds()) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    fun at(p: Offset): Offset {
                        val b = Doc.bmp
                        val s = minOf(size.width.toFloat() / b.width, size.height.toFloat() / b.height) * Doc.zoom
                        return Offset((p.x - (size.width - b.width * s) / 2f - Doc.panX) / s, (p.y - (size.height - b.height * s) / 2f - Doc.panY) / s)
                    }
                    val start = at(down.position)
                    var last = start
                    val tool = Doc.tool
                    val freehand = tool == Tool.PENCIL || tool == Tool.BRUSH || tool == Tool.ERASER
                    val wasDirty = Doc.dirty
                    var pinched = false
                    var spread = 0f
                    var midX = 0f
                    var midY = 0f
                    if (freehand) { Doc.remember(); Doc.stroke(start.x, start.y, start.x, start.y) }
                    var lifted = false
                    while (true) {
                        val changes = awaitPointerEvent().changes
                        val held = changes.filter { it.pressed }
                        if (held.size > 1) {
                            // Two fingers move and magnify the view instead of drawing.
                            if (!pinched) { pinched = true; rubber = null; if (freehand) Doc.cancelStroke(wasDirty) }
                            val x = (held[0].position.x + held[1].position.x) / 2f
                            val y = (held[0].position.y + held[1].position.y) / 2f
                            val d = hypot(held[0].position.x - held[1].position.x, held[0].position.y - held[1].position.y)
                            if (spread > 0f && d > 0f) {
                                val z = (Doc.zoom * d / spread).coerceIn(1f, 8f)
                                val k = z / Doc.zoom
                                // Keeps the spot between the fingers under them.
                                Doc.panX = x - size.width / 2f - (midX - size.width / 2f - Doc.panX) * k
                                Doc.panY = y - size.height / 2f - (midY - size.height / 2f - Doc.panY) * k
                                Doc.zoom = z
                                if (z == 1f) Doc.fit()
                            }
                            spread = d; midX = x; midY = y
                            held.forEach { it.consume() }
                            continue
                        }
                        spread = 0f
                        if (pinched) { if (held.isEmpty()) break else continue }
                        val change = changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) { lifted = true; break }
                        change.consume()
                        val now = at(change.position)
                        if (freehand) Doc.stroke(last.x, last.y, now.x, now.y)
                        else if (tool == Tool.LINE || tool == Tool.RECT || tool == Tool.OVAL) rubber = start to now
                        last = now
                    }
                    rubber = null
                    if (lifted) when (tool) {
                        Tool.FILL -> Doc.fill(last.x.toInt(), last.y.toInt())
                        Tool.PICK -> Doc.pick(last.x.toInt(), last.y.toInt())
                        Tool.LINE, Tool.RECT, Tool.OVAL -> Doc.shape(start.x, start.y, last.x, last.y)
                        else -> {}
                    }
                }
            },
        ) {
            Doc.version // read so that new pixels redraw
            val b = Doc.bmp
            val s = minOf(size.width / b.width, size.height / b.height) * Doc.zoom
            val left = (size.width - b.width * s) / 2f + Doc.panX
            val top = (size.height - b.height * s) / 2f + Doc.panY
            drawImage(b.asImageBitmap(), dstOffset = IntOffset(left.toInt(), top.toInt()), dstSize = IntSize((b.width * s).toInt(), (b.height * s).toInt()))
            rubber?.let { (a, z) ->
                val p = Offset(left + a.x * s, top + a.y * s)
                val q = Offset(left + z.x * s, top + z.y * s)
                val ink = Color(Doc.colour)
                val at = Offset(minOf(p.x, q.x), minOf(p.y, q.y))
                val box = Size(kotlin.math.abs(q.x - p.x), kotlin.math.abs(q.y - p.y))
                when (Doc.tool) {
                    Tool.RECT -> drawRect(ink, at, box, style = Stroke(Doc.size * s))
                    Tool.OVAL -> drawOval(ink, at, box, style = Stroke(Doc.size * s))
                    else -> drawLine(ink, p, q, Doc.size * s)
                }
            }
        }
    }
}
