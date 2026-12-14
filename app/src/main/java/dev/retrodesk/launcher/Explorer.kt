package dev.retrodesk.launcher

import android.content.Intent
import android.os.Environment
import android.webkit.MimeTypeMap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** File operations. Each returns an error message, or null on success. */
object Files {
    fun rename(f: File, name: String): String? {
        val to = File(f.parentFile, name)
        return when {
            to.exists() -> "A file with that name already exists"
            f.renameTo(to) -> null
            else -> "Couldn't rename"
        }
    }

    fun mkdir(parent: File, name: String): String? {
        val d = File(parent, name)
        return when {
            d.exists() -> "That name is already taken"
            d.mkdirs() -> null
            else -> "Couldn't create the folder"
        }
    }

    fun delete(f: File): Boolean = f.deleteRecursively()

    /** Packs files and folders into [dest]. Returns an error or null. */
    fun zip(sources: List<File>, dest: File): String? = runCatching {
        java.util.zip.ZipOutputStream(dest.outputStream().buffered()).use { out ->
            fun add(f: File, name: String) {
                if (f == dest) return
                if (f.isDirectory) {
                    out.putNextEntry(java.util.zip.ZipEntry("$name/")); out.closeEntry()
                    f.listFiles()?.forEach { add(it, "$name/${it.name}") }
                } else {
                    out.putNextEntry(java.util.zip.ZipEntry(name).apply { time = f.lastModified() })
                    f.inputStream().buffered().use { it.copyTo(out) }
                    out.closeEntry()
                }
            }
            sources.forEach { add(it, it.name) }
        }
        null
    }.getOrElse { dest.delete(); "Couldn't create the archive" }

    /** Unpacks [zip] into [dir], refusing entries that would land outside it. Returns an error or null. */
    fun unzip(zip: File, dir: File): String? = runCatching {
        dir.mkdirs()
        val root = dir.canonicalPath + File.separator
        java.util.zip.ZipInputStream(zip.inputStream().buffered()).use { ins ->
            while (true) {
                val e = ins.nextEntry ?: break
                val out = File(dir, e.name)
                if (!out.canonicalPath.startsWith(root)) continue
                if (e.isDirectory) out.mkdirs()
                else {
                    out.parentFile?.mkdirs()
                    out.outputStream().buffered().use { ins.copyTo(it) }
                    if (e.time > 0) out.setLastModified(e.time)
                }
            }
        }
        null
    }.getOrElse { "Couldn't extract (not a ZIP, or it's damaged)" }

    /** Total size and counts for Properties. */
    fun measure(f: File): Triple<Long, Int, Int> {
        var bytes = 0L; var files = 0; var dirs = 0
        f.walkTopDown().forEach { if (it.isDirectory) { if (it != f) dirs++ } else { files++; bytes += it.length() } }
        return Triple(bytes, files, dirs)
    }

    fun newTextFile(dir: File): File? = freeName(dir, "New Text Document.txt").takeIf { runCatching { it.createNewFile() }.getOrDefault(false) }

    fun zipName(dir: File, sources: List<File>): File =
        freeName(dir, (if (sources.size == 1) sources[0].nameWithoutExtension.ifEmpty { sources[0].name } else "Archive") + ".zip")

    fun extractDir(zip: File): File = freeName(zip.parentFile!!, zip.nameWithoutExtension)

    /** A free name in [dir], adding " - Copy", " - Copy (2)"… as Windows does. */
    fun freeName(dir: File, name: String): File {
        var f = File(dir, name); if (!f.exists()) return f
        val base = name.substringBeforeLast('.'); val ext = if ('.' in name && !name.startsWith('.')) "." + name.substringAfterLast('.') else ""
        val stem = if (ext.isEmpty()) name else base
        f = File(dir, "$stem - Copy$ext"); var n = 2
        while (f.exists()) { f = File(dir, "$stem - Copy ($n)$ext"); n++ }
        return f
    }

    /** Paste: copies (or moves, for cut) every file into [dir]. Returns how many failed. */
    fun paste(clip: FileClip, dir: File): Int = clip.files.count { src ->
        runCatching {
            if (clip.cut && src.parentFile == dir) return@runCatching true
            val dest = freeName(dir, src.name)
            if (dest.path.startsWith(src.path + "/")) return@runCatching false // folder into itself
            if (clip.cut && src.renameTo(dest)) true
            else {
                val ok = src.copyRecursively(dest, overwrite = false)
                if (ok && clip.cut) src.deleteRecursively()
                ok
            }
        }.getOrDefault(false).not()
    }

    fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes bytes"
        bytes < 1024 * 1024 -> "%.0f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / 1048576.0)
        else -> "%.2f GB".format(bytes / 1073741824.0)
    }

    fun mime(f: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
}

private class Entry(val file: File, val dir: Boolean, val size: Long, val modified: Long)

private val VIDEO_EXT = setOf("mp4", "mkv", "webm", "3gp", "avi", "mov", "m4v")
private val DOC_EXT = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "rtf", "odt", "ods", "csv", "epub")
private val ZIP_EXT = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")
private fun isVideo(f: File) = f.extension.lowercase() in VIDEO_EXT

/** 1 pictures, 2 video, 3 audio, 4 documents, 5 archives, 0 anything else. */
private fun kindOf(f: File): Int = when {
    isImage(f) -> 1
    isVideo(f) -> 2
    isAudio(f) -> 3
    f.extension.lowercase() in DOC_EXT -> 4
    f.extension.lowercase() in ZIP_EXT -> 5
    else -> 0
}

private val FILTERS = listOf("All files", "Pictures", "Video", "Music", "Documents", "Archives")

/** Shortcut rows on the drive list. */
private val PLACES = listOf(
    Environment.DIRECTORY_DOWNLOADS to "Downloads",
    Environment.DIRECTORY_DCIM to "Camera (DCIM)",
    Environment.DIRECTORY_PICTURES to "Pictures",
    Environment.DIRECTORY_DOCUMENTS to "Documents",
    Environment.DIRECTORY_MUSIC to "Music",
    Environment.DIRECTORY_MOVIES to "Movies",
)

private fun sdRoot(ctx: android.content.Context): String? =
    ctx.getExternalFilesDirs(null).drop(1).firstOrNull { it != null }?.path?.substringBefore("/Android/")

/** Quick Access: the usual folders that exist, then the ones the user pinned. */
private fun quickItems(s: LauncherState): List<Pair<String, String>> {
    val root = phoneRoot()
    val places = PLACES.map { (dir, label) -> label to File(root, dir).path }.filter { File(it.second).exists() }
    return places + s.quickFolders.filter { File(it).isDirectory }.map { File(it).name to it }
}

/** Address-bar segments for [path]: label and the folder each one opens. */
private fun crumbs(path: String?): List<Pair<String, String?>> {
    val out = mutableListOf<Pair<String, String?>>("My Phone" to null)
    if (path == null) return out
    val root = phoneRoot().path
    val (label, base) = when {
        path == root || path.startsWith("$root/") -> "C:" to root
        path.startsWith("/storage/") -> "D:" to "/storage/" + path.removePrefix("/storage/").substringBefore('/')
        else -> "/" to "/"
    }
    out.add(label to base)
    var cur = base
    path.removePrefix(base).split('/').filter { it.isNotEmpty() }.forEach { cur = if (cur == "/") "/$it" else "$cur/$it"; out.add(it to cur) }
    return out
}

/** Reads a typed address: "C:\DCIM", "D:\", "/sdcard/Download" or blank for My Phone. Null means no such folder. */
private fun resolveAddress(ctx: android.content.Context, text: String): Result<String?> {
    val t = text.trim()
    val root = phoneRoot().path
    if (t.isEmpty() || t.equals("My Phone", true)) return Result.success(null)
    val f = when {
        t.length >= 2 && t[1] == ':' && t[0].equals('c', true) -> File(root, t.drop(2).trim('\\', '/').replace('\\', '/'))
        t.length >= 2 && t[1] == ':' && t[0].equals('d', true) -> File(sdRoot(ctx) ?: return Result.failure(Exception("No SD card")), t.drop(2).trim('\\', '/').replace('\\', '/'))
        else -> File(t.replace('\\', '/'))
    }
    return if (f.isDirectory) Result.success(f.path) else Result.failure(Exception("Can't find \u201C$t\u201D"))
}

/** Thumbnails for pictures and video, kept in memory so scrolling back is instant. */
private object Thumbs {
    private val cache = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(160)
    private fun key(f: File, px: Int) = "${f.path}|${f.lastModified()}|$px"
    fun peek(f: File, px: Int) = cache.get(key(f, px))

    fun load(f: File, px: Int): androidx.compose.ui.graphics.ImageBitmap? {
        cache.get(key(f, px))?.let { return it }
        val bmp = runCatching { if (isVideo(f)) video(f, px) else image(f, px) }.getOrNull() ?: return null
        val ib = bmp.asImageBitmap(); cache.put(key(f, px), ib); return ib
    }

    private fun image(f: File, px: Int): android.graphics.Bitmap? {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0) return null
        var sample = 1
        while (o.outWidth / (sample * 2) >= px && o.outHeight / (sample * 2) >= px) sample *= 2
        val bmp = android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val turn = when (runCatching { android.media.ExifInterface(f.path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
            6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
        }
        if (turn == 0f) return bmp
        return android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(turn) }, true)
    }

    private fun video(f: File, px: Int): android.graphics.Bitmap? {
        val r = android.media.MediaMetadataRetriever()
        return try {
            r.setDataSource(f.path)
            r.getFrameAtTime(0)?.let { b ->
                val sc = px.toFloat() / minOf(b.width, b.height)
                if (sc < 1f) android.graphics.Bitmap.createScaledBitmap(b, (b.width * sc).toInt().coerceAtLeast(1), (b.height * sc).toInt().coerceAtLeast(1), true) else b
            }
        } finally { runCatching { r.release() } }
    }
}

/** A file's icon, or its thumbnail when it is a picture or video. */
@Composable
private fun FileIcon(e: Entry, size: Dp, alpha: Float = 1f) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val media = !e.dir && kindOf(e.file).let { it == 1 || it == 2 }
    val thumb by produceState(if (media) Thumbs.peek(e.file, px) else null, e.file.path, e.modified, px) {
        if (media && value == null) value = withContext(Dispatchers.IO) { Thumbs.load(e.file, px) }
    }
    val t = thumb
    if (t != null) Image(t, null, Modifier.size(size), contentScale = ContentScale.Crop, alpha = alpha)
    else Image(if (e.dir) Glyphs.folder else Glyphs.forFile(e.file.name), null, Modifier.size(size), alpha = alpha)
}

/** Tap, or hold then either let go (menu) or drag (move the files into another window or the Recycle Bin). */
@Composable
private fun Modifier.fileGestures(s: LauncherState, targets: () -> List<File>, onTap: () -> Unit, onMenu: (Float, Float) -> Unit): Modifier {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val tap by rememberUpdatedState(onTap)
    val menu by rememberUpdatedState(onMenu)
    val files by rememberUpdatedState(targets)
    return this
        .onGloballyPositioned { coords = it }
        .pointerInput(Unit) { detectTapGestures(onTap = { tap() }) }
        .pointerInput(Unit) {
            var drag: FileDrag? = null
            var dist = 0f
            detectDragGesturesAfterLongPress(
                onDragStart = { off ->
                    val d = FileDrag(files(), coords?.localToRoot(off) ?: Offset.Zero)
                    drag = d; dist = 0f; s.fileDrag = d
                },
                onDrag = { ch, amt ->
                    ch.consume()
                    drag?.let { it.pos += amt; dist += amt.getDistance(); if (dist > 28f) it.moved = true }
                },
                onDragEnd = {
                    val d = drag; drag = null; s.fileDrag = null
                    if (d != null) {
                        if (d.moved) s.dropAt(d)
                        else coords?.let { c -> val p = c.localToRoot(Offset(c.size.width * 0.4f, c.size.height / 2f)); menu(p.x, p.y) }
                    }
                },
                onDragCancel = { drag = null; s.fileDrag = null },
            )
        }
}

@Composable
fun Explorer(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var addr by remember { mutableStateOf(TextFieldValue("")) }

    fun title() = w.path?.let { explorerName(it) } ?: "File Explorer"
    /** Runs a file job off the main thread, shows its error (if any) in the status bar, then refreshes. */
    fun job(label: String, work: () -> String?) {
        busy = true; note = label
        scope.launch {
            val err = withContext(Dispatchers.IO) { runCatching { work() }.getOrElse { "Something went wrong" } }
            busy = false; note = null; w.selected.clear(); s.filesChanged()
            if (err != null) s.error(title(), err)
        }
    }

    fun go(path: String?) {
        if (path != w.path) { w.history.add(w.path); w.forward.clear(); w.path = path; w.selected.clear(); note = null; w.query = null }
        editing = false
    }
    fun back() { if (w.history.isNotEmpty()) { w.forward.add(w.path); w.path = w.history.removeAt(w.history.lastIndex); w.query = null } }
    fun forward() { if (w.forward.isNotEmpty()) { w.history.add(w.path); w.path = w.forward.removeAt(w.forward.lastIndex); w.query = null } }
    LaunchedEffect(SecureMode.on, w.path) {
        // Secure Mode: File Explorer only ever shows the sandbox.
        if (SecureMode.on && !SecureMode.inside(w.path)) { w.path = phoneRoot().path; w.query = null }
    }
    fun up() {
        val p = w.path ?: return
        if (SecureMode.on && p == phoneRoot().path) return
        val root = phoneRoot().path
        go(if (p == root || File(p).parentFile?.path == "/storage") null else File(p).parent)
    }
    fun commitAddress() {
        resolveAddress(ctx, addr.text).fold({ go(it) }, { s.error("File Explorer", it.message ?: "Can't open that address") })
        focus.clearFocus(); editing = false
    }
    fun openWith(f: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, Files.mime(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            s.openIntent(Intent.createChooser(view, f.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }
    /** RetroDesk backups restore after a confirm box. */
    fun restoreFrom(f: File) {
        val text = runCatching { f.readText() }.getOrNull()
        if (text == null || !s.confirmRestore(text)) s.error("Restore settings", "${f.name} isn't a RetroDesk backup.")
    }
    /** Theme files (THEMING.md section 7): validated as a whole, then added to Control Panel → Theme. */
    fun installTheme(f: File) {
        val text = runCatching { f.readText() }.getOrNull()
        val err = if (text == null) "Can't read ${f.name}." else s.installThemeFile(text)
        s.msgBox(
            if (err == null) DialogSpec(
                "Theme installed", MsgIcon.INFO, "Themes from ${f.name} are now in Control Panel → Theme.",
                listOf("Open Control Panel" to { s.open(Builtin.DISPLAY, tab = 0) }, "OK" to {}),
            )
            else DialogSpec("Theme file", MsgIcon.ERROR, "${f.name} wasn't installed. Nothing changed.\n\n$err"),
        )
    }
    /** Pictures and music open in RetroDesk's own viewers; everything else goes to Android. */
    fun openFile(f: File) {
        when {
            isImage(f) -> s.viewImage(f.path)
            isAudio(f) -> s.playFile(f)
            f.extension.lowercase() in listOf("apk", "rdpkg") -> s.open(Builtin.INSTALLER, arg = f.path)
            isThemeFile(f) -> installTheme(f)
            isBackupFile(f) -> restoreFrom(f)
            f.extension.lowercase() in listOf("html", "htm", "xhtml") -> s.openUrl(android.net.Uri.fromFile(f).toString())
            else -> openWith(f)
        }
    }
    fun share(f: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
            val send = Intent(Intent.ACTION_SEND).setType(Files.mime(f)).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            s.openIntent(Intent.createChooser(send, "Send ${f.name}").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }
    fun paste() {
        val clip = s.fileClip ?: return; val dir = w.path?.let(::File) ?: return
        if (clip.cut) s.fileClip = null
        job("Pasting…") { Files.paste(clip, dir).let { n -> if (n > 0) "$n item(s) couldn't be pasted" else null } }
    }
    /** Delete moves to RetroDesk's bin (restorable); permanent delete asks first. */
    fun deleteItems(targets: List<File>, toBin: Boolean) {
        if (toBin) job("Moving to Recycle Bin…") {
            val bad = targets.count { !BinStore.trash(it) }
            BinStore.enforceCap(s.prefs.binCapMb * 1048576L)
            if (bad > 0) "$bad item(s) couldn't be moved to the Recycle Bin" else null
        } else s.msgBox(DialogSpec(
            "Confirm Delete", MsgIcon.WARNING,
            if (targets.size > 1) "Permanently delete these ${targets.size} items? This can't be undone."
            else "Permanently delete \u201C${targets[0].name}\u201D? This can't be undone.",
            listOf(
                "Yes" to { job("Deleting…") { val bad = targets.count { !Files.delete(it) }; if (bad > 0) "$bad item(s) couldn't be deleted" else null } },
                "No" to {},
            ),
        ))
    }
    fun isText(f: File) = Files.mime(f).startsWith("text/") || f.extension.lowercase() in setOf("txt", "md", "log", "csv", "json", "xml", "ini", "cfg", "conf", "yml", "yaml", "kt", "java", "py", "js", "sh")
    fun editInNotepad(f: File) { s.noteOpen(android.net.Uri.fromFile(f))?.let { s.error("Notepad", it) } }
    fun setSort(key: Int) { if (w.sort == key) w.sortDesc = !w.sortDesc else { w.sort = key; w.sortDesc = key == 1 || key == 2 } }

    val entries by produceState<List<Entry>?>(
        null, w.path, w.hidden, w.sort, w.sortDesc, w.foldersFirst, w.filter, w.query, s.fsTick, (s.filesAccess || SecureMode.on),
    ) {
        val p = w.path
        val q = w.query?.trim().orEmpty()
        if (p == null) { value = emptyList(); return@produceState }
        if (q.isNotEmpty()) kotlinx.coroutines.delay(250) // typing restarts this, so it only searches once you pause
        value = withContext(Dispatchers.IO) {
            val src: Sequence<File> =
                if (q.isEmpty()) (File(p).listFiles() ?: emptyArray()).asSequence()
                else File(p).walkTopDown().onEnter { w.hidden || !it.name.startsWith(".") }.drop(1).filter { it.name.contains(q, true) }.take(3000)
            val c: Comparator<Entry> = when (w.sort) {
                1 -> compareBy<Entry> { it.size }
                2 -> compareBy<Entry> { it.modified }
                3 -> compareBy<Entry> { it.file.extension.lowercase() }.thenBy { it.file.name.lowercase() }
                else -> compareBy<Entry> { it.file.name.lowercase() }
            }.let { if (w.sortDesc) it.reversed() else it }
            src.filter { w.hidden || !it.name.startsWith(".") }
                .filter { w.filter == 0 || (it.isDirectory && q.isEmpty()) || (it.isFile && kindOf(it) == w.filter) }
                .map { Entry(it, it.isDirectory, if (it.isDirectory) 0 else it.length(), it.lastModified()) }
                .toList()
                .sortedWith(if (w.foldersFirst) compareBy<Entry> { !it.dir }.then(c) else c)
        }
    }

    /** Long-press menu. With several items ticked, Cut/Copy/Delete/Compress act on all of them. */
    fun itemMenu(e: Entry): List<MenuItem> {
        val picked = e.file.path in w.selected
        val targets = if (picked && w.selected.size > 1) w.selected.map(::File) else listOf(e.file)
        val many = targets.size > 1
        val dir = e.file.parentFile ?: File("/")
        val zip = !e.dir && e.file.extension.equals("zip", true)
        return buildList {
            if (!many) {
                add(MenuItem("Open", bold = true) { if (e.dir) go(e.file.path) else openFile(e.file) })
                if (e.dir) add(MenuItem("Open in new window") { s.openExplorer(e.file.path, newWindow = true) })
                if (w.query != null) add(MenuItem("Open containing folder") { go(dir.path) })
                if (!e.dir && e.file.extension.lowercase() in listOf("apk", "rdpkg")) add(MenuItem("Install") { s.open(Builtin.INSTALLER, arg = e.file.path) })
                if (!e.dir && isThemeFile(e.file)) add(MenuItem("Install theme") { installTheme(e.file) })
                if (!e.dir && isBackupFile(e.file)) add(MenuItem("Restore settings from this") { restoreFrom(e.file) })
                if (!e.dir && isText(e.file)) add(MenuItem("Edit in Notepad") { editInNotepad(e.file) })
                if (!e.dir && (isImage(e.file) || isAudio(e.file))) add(MenuItem("Open with…") { openWith(e.file) })
                if (!e.dir) add(MenuItem("Send to…") { share(e.file) })
                if (e.dir) add(MenuItem(if (e.file.path in s.quickFolders) "Unpin from Quick Access" else "Pin to Quick Access") { s.togglePinnedFolder(e.file.path) })
                add(MenuItem(if (picked) "Unselect" else "Select") { if (picked) w.selected.remove(e.file.path) else w.selected.add(e.file.path) })
            } else add(MenuItem("${targets.size} items selected", enabled = false))
            add(MenuItem("-"))
            if (zip && !many) {
                add(MenuItem("Extract here") { job("Extracting…") { Files.unzip(e.file, dir) } })
                add(MenuItem("Extract to \u201C${e.file.nameWithoutExtension}\\\u201D") { job("Extracting…") { Files.unzip(e.file, Files.extractDir(e.file)) } })
            }
            add(MenuItem("Compress to ZIP") { job("Compressing…") { Files.zip(targets, Files.zipName(dir, targets)) } })
            add(MenuItem("-"))
            add(MenuItem("Cut") { s.fileClip = FileClip(targets, cut = true); w.selected.clear() })
            add(MenuItem("Copy") { s.fileClip = FileClip(targets, cut = false); w.selected.clear() })
            if (e.dir && !many && s.fileClip != null) add(MenuItem("Paste into folder") {
                val clip = s.fileClip!!
                if (clip.cut) s.fileClip = null
                job("Pasting…") { Files.paste(clip, e.file).let { n -> if (n > 0) "$n item(s) couldn't be pasted" else null } }
            })
            add(MenuItem("-"))
            if (!many) add(MenuItem("Rename…") { s.open(Builtin.RENAME, arg = "p:" + e.file.path) })
            add(MenuItem("Duplicate") { job("Duplicating…") { Files.paste(FileClip(targets, false), dir).let { n -> if (n > 0) "$n item(s) couldn't be copied" else null } } })
            if (!many) add(MenuItem("Copy path") { s.copyText(e.file.path) })
            if (!many && e.dir) add(MenuItem("Command Prompt here") { s.cmdHere(e.file.path) })
            add(MenuItem("Delete") { deleteItems(targets, toBin = true) })
            add(MenuItem("Delete permanently…") { deleteItems(targets, toBin = false) })
            if (!many) add(MenuItem("Properties") {
                scope.launch {
                    val (bytes, files, dirs) = withContext(Dispatchers.IO) { Files.measure(e.file) }
                    val df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    s.msgBox(DialogSpec(
                        e.file.name + " Properties", MsgIcon.INFO, "", height = 330f,
                        buttons = listOf("OK" to {}, "Copy path" to { s.copyText(e.file.path) }),
                        content = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Image(if (e.dir) Glyphs.folder else Glyphs.forFile(e.file.name), null, Modifier.size(32.dp))
                                    T(e.file.name, bold = true, maxLines = 2)
                                }
                                PropLine("Type", if (e.dir) "File folder" else Files.mime(e.file))
                                PropLine("Location", dosPath(dir.path))
                                PropLine("Size", "${Files.size(bytes)} (%,d bytes)".format(bytes))
                                if (e.dir) PropLine("Contains", "$files files, $dirs folders")
                                PropLine("Modified", df.format(Date(e.modified)))
                                PropLine("Attributes", listOfNotNull(
                                    if (!e.file.canWrite()) "Read-only" else null,
                                    if (e.file.isHidden) "Hidden" else null,
                                ).ifEmpty { listOf("Normal") }.joinToString(", "))
                            }
                        },
                    ))
                }
            })
        }
    }

    /** One tap: tick in selection mode, else open. */
    fun tapped(e: Entry) {
        when {
            w.selected.isNotEmpty() -> if (e.file.path in w.selected) w.selected.remove(e.file.path) else w.selected.add(e.file.path)
            e.dir -> go(e.file.path)
            else -> openFile(e.file)
        }
    }
    fun dragTargets(e: Entry): List<File> = if (e.file.path in w.selected && w.selected.size > 1) w.selected.map(::File) else listOf(e.file)

    DisposableEffect(w.id) { onDispose { s.dropTargets.remove("x:" + w.id) } }

    val isTyping = editing || w.query != null
    LaunchedEffect(isTyping) { w.typing = isTyping }
    // Hardware keyboard commands routed in from LauncherState.onKey.
    LaunchedEffect(w.keyCmd) {
        val c = w.keyCmd ?: return@LaunchedEffect
        w.keyCmd = null
        val dir = w.path?.let(::File)
        val sel = w.selected.map(::File)
        when (c) {
            "all" -> { w.selected.clear(); w.selected.addAll(entries.orEmpty().map { it.file.path }) }
            "copy" -> if (sel.isNotEmpty()) { s.fileClip = FileClip(sel, false); w.selected.clear() }
            "cut" -> if (sel.isNotEmpty()) { s.fileClip = FileClip(sel, true); w.selected.clear() }
            "paste" -> if (s.fileClip != null && dir != null) paste()
            "delete" -> if (sel.isNotEmpty()) deleteItems(sel, toBin = true)
            "rename" -> sel.singleOrNull()?.let { s.open(Builtin.RENAME, arg = "p:" + it.path) }
            "refresh" -> s.filesChanged()
            "back" -> back()
            "forward" -> forward()
            "up" -> up()
            "newfolder" -> if (dir != null) s.open(Builtin.RENAME, arg = "n:" + w.path)
            "duplicate" -> if (sel.isNotEmpty() && dir != null) job("Duplicating…") { Files.paste(FileClip(sel, false), dir).let { n -> if (n > 0) "$n item(s) couldn't be copied" else null } }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Menu bar.
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
            MenuBarItem(s, "File") {
                val dir = w.path?.let(::File)
                listOf(
                    MenuItem("New Folder", enabled = dir != null) { s.open(Builtin.RENAME, arg = "n:" + w.path) },
                    MenuItem("New Text Document", enabled = dir != null) {
                        dir?.let { d -> Files.newTextFile(d)?.let { s.filesChanged(); s.open(Builtin.RENAME, arg = "p:" + it.path) } }
                    },
                    MenuItem("-"),
                    MenuItem("Command Prompt here", enabled = dir != null) { dir?.let { s.cmdHere(it.path) } },
                    MenuItem("Open in new window") { s.openExplorer(w.path, newWindow = true) },
                    MenuItem("-"),
                    MenuItem("Close") { s.close(w) },
                )
            }
            MenuBarItem(s, "Edit") {
                val all = entries.orEmpty()
                listOf(
                    MenuItem(if (s.fileClip?.cut == true) "Paste (move)" else "Paste", enabled = s.fileClip != null && w.path != null) { paste() },
                    MenuItem("-"),
                    MenuItem("Select All", enabled = all.isNotEmpty()) { w.selected.clear(); w.selected.addAll(all.map { it.file.path }) },
                    MenuItem("Invert selection", enabled = all.isNotEmpty()) {
                        val now = all.map { it.file.path }.filter { it !in w.selected }
                        w.selected.clear(); w.selected.addAll(now)
                    },
                    MenuItem("Clear selection", enabled = w.selected.isNotEmpty()) { w.selected.clear() },
                    MenuItem("Copy path", enabled = w.path != null) { s.copyText(w.path ?: "") },
                )
            }
            MenuBarItem(s, "View") {
                listOf(
                    MenuItem("Large icons", checked = w.view == 2, radio = true) { w.view = 2 },
                    MenuItem("List", checked = w.view == 0, radio = true) { w.view = 0 },
                    MenuItem("Details", checked = w.view == 1, radio = true) { w.view = 1 },
                    MenuItem("-"),
                    MenuItem("Sort by", sub = listOf(
                        MenuItem("Name", checked = w.sort == 0, radio = true) { setSort(0) },
                        MenuItem("Size", checked = w.sort == 1, radio = true) { setSort(1) },
                        MenuItem("Date", checked = w.sort == 2, radio = true) { setSort(2) },
                        MenuItem("Type", checked = w.sort == 3, radio = true) { setSort(3) },
                        MenuItem("-"),
                        MenuItem("Descending", checked = w.sortDesc) { w.sortDesc = !w.sortDesc },
                    )) {},
                    MenuItem("Show only", sub = FILTERS.mapIndexed { i, n -> MenuItem(n, checked = w.filter == i, radio = true) { w.filter = i } }) {},
                    MenuItem("Folders first", checked = w.foldersFirst) { w.foldersFirst = !w.foldersFirst },
                    MenuItem("Hidden files", checked = w.hidden) { w.hidden = !w.hidden },
                    MenuItem("-"),
                    MenuItem("Refresh") { s.filesChanged() },
                )
            }
            MenuBarItem(s, "Go") {
                buildList {
                    add(MenuItem("My Phone") { go(null) })
                    quickItems(s).forEach { (label, path) -> add(MenuItem(label) { go(path) }) }
                    val here = w.path
                    if (here != null) {
                        add(MenuItem("-"))
                        add(MenuItem(if (here in s.quickFolders) "Unpin this folder" else "Pin this folder to Quick Access") { s.togglePinnedFolder(here) })
                    }
                }
            }
        }
        // Toolbar: Back, Forward, Up, address bar, search.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ToolButton(s, Glyphs.back, "Back", enabled = w.history.isNotEmpty()) { back() }
            ToolButton(s, Glyphs.navForward, "Forward", enabled = w.forward.isNotEmpty()) { forward() }
            ToolButton(s, Glyphs.upFolder, "Up", enabled = w.path != null) { up() }
            Box(Modifier.weight(1f).height(32.dp).field(k).padding(horizontal = 4.dp), contentAlignment = Alignment.CenterStart) {
                if (editing) {
                    val req = remember { FocusRequester() }
                    LaunchedEffect(Unit) { req.requestFocus() }
                    BasicTextField(
                        addr, { addr = it }, Modifier.fillMaxWidth().focusRequester(req),
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 13.sp, color = Pal.text),
                        cursorBrush = SolidColor(Pal.text),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { commitAddress() }),
                    )
                } else {
                    // Breadcrumbs: tap a part to jump there, tap the empty end to type an address.
                    val parts = crumbs(w.path)
                    val scroll = rememberScrollState()
                    LaunchedEffect(w.path) { scroll.scrollTo(scroll.maxValue) }
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f, fill = false).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
                            parts.forEachIndexed { i, (label, path) ->
                                if (i > 0) T("\u203A", color = Pal.muted, size = 13.sp)
                                Pressable(onClick = { go(path) }) { p ->
                                    T(label, Modifier.padding(horizontal = 4.dp, vertical = 6.dp).then(if (p) Modifier.selectionFill() else Modifier),
                                        color = if (p) Pal.selectionText else Pal.text, size = 13.sp, maxLines = 1)
                                }
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxHeight().pointerInput(Unit) {
                            detectTapGestures { addr = TextFieldValue(dosPath(w.path), TextRange(dosPath(w.path).length)); editing = true }
                        })
                    }
                }
            }
            ToolButton(s, Glyphs.search, "Search", enabled = w.path != null) { w.query = if (w.query == null) "" else null }
        }
        if (w.query != null) Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp).height(30.dp).field(k).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Image(Glyphs.search, null, Modifier.size(18.dp))
            val req = remember { FocusRequester() }
            LaunchedEffect(Unit) { req.requestFocus() }
            BasicTextField(
                w.query ?: "", { w.query = it }, Modifier.weight(1f).focusRequester(req),
                singleLine = true,
                textStyle = TextStyle(fontSize = 14.sp, color = Pal.text), cursorBrush = SolidColor(Pal.text),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            )
            Pressable(onClick = { w.query = null }) { Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { T("\u2715", size = 12.sp) } }
        }

        if (w.selected.isNotEmpty()) Row(
            Modifier.fillMaxWidth().selectionFill().padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            T("${w.selected.size} selected" + w.selected.sumOf { File(it).let { f -> if (f.isFile) f.length() else 0L } }.let { if (it > 0) " · ${Files.size(it)}" else "" } + " · hold for actions", Modifier.weight(1f), color = Pal.selectionText, size = 13.sp, maxLines = 1)
            Pressable(onClick = { w.selected.clear() }) { Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { T("\u2715", color = Pal.selectionText) } }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val boxW = maxWidth
            val wide = boxW >= 520.dp
            Row(Modifier.fillMaxSize()) {
                if (wide) Box(Modifier.width(150.dp).fillMaxHeight().padding(start = 4.dp, top = 4.dp, bottom = 4.dp).field(k)) {
                    QuickPanel(s, w.path) { go(it) }
                }
                Box(
                    Modifier.weight(1f).fillMaxHeight().padding(4.dp).field(k).onGloballyPositioned {
                        s.dropTargets["x:" + w.id] = DropTarget(it.boundsInRoot(), w.z) { fs ->
                            val dir = w.path?.let(::File)
                            if (dir != null) job("Moving…") { Files.paste(FileClip(fs, cut = true), dir).let { n -> if (n > 0) "$n item(s) couldn't be moved" else null } }
                        }
                    },
                ) {
                    when {
                        !(s.filesAccess || SecureMode.on) -> Column(
                            Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(Glyphs.lock, null, Modifier.size(40.dp))
                            T("File Explorer needs permission to see your files.", align = androidx.compose.ui.text.style.TextAlign.Center)
                            SkinButton(k, "Allow access") { s.requestFilesAccess() }
                        }
                        w.path == null -> DriveList(s, wide) { go(it) }
                        else -> {
                            val list = entries
                            val searching = !w.query.isNullOrBlank()
                            if (list == null) T("Loading…", Modifier.padding(10.dp), color = Pal.muted)
                            else if (list.isEmpty()) T(if (searching) "Nothing found." else "This folder is empty.", Modifier.padding(10.dp), color = Pal.muted)
                            else when (w.view) {
                                2 -> LazyVerticalGrid(GridCells.Adaptive(88.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(2.dp)) {
                                    items(list, key = { it.file.path }) { e ->
                                        val picked = e.file.path in w.selected
                                        val cut = s.fileClip?.let { c -> c.cut && e.file in c.files } == true
                                        Column(
                                            Modifier.fillMaxWidth().padding(2.dp).then(if (picked) Modifier.selectionFill() else Modifier)
                                                .fileGestures(s, { dragTargets(e) }, { tapped(e) }, { x, y -> s.menu = MenuSpec(x, y, itemMenu(e)) })
                                                .padding(4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            FileIcon(e, 64.dp, if (cut) 0.45f else 1f)
                                            T(e.file.name, color = if (picked) Pal.selectionText else Pal.text, size = 11.sp, maxLines = 2,
                                                align = androidx.compose.ui.text.style.TextAlign.Center)
                                        }
                                    }
                                }
                                else -> Column(Modifier.fillMaxSize()) {
                                    val roomy = boxW >= 420.dp
                                    if (w.view == 1) Row(
                                        Modifier.fillMaxWidth().background(Pal.face).padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        fun head(label: String, key: Int, mod: Modifier) = @Composable {
                                            Pressable(mod, onClick = { setSort(key) }) {
                                                T(label + if (w.sort == key) (if (w.sortDesc) " \u25BE" else " \u25B4") else "", size = 12.sp, bold = w.sort == key, maxLines = 1, color = Pal.text)
                                            }
                                        }
                                        Spacer(Modifier.width(32.dp))
                                        head("Name", 0, Modifier.weight(1f))()
                                        if (roomy) head("Type", 3, Modifier.width(52.dp))()
                                        head("Size", 1, Modifier.width(66.dp))()
                                        head("Modified", 2, Modifier.width(88.dp))()
                                    }
                                    LazyColumn(Modifier.fillMaxSize()) {
                                        items(list, key = { it.file.path }) { e ->
                                            val picked = e.file.path in w.selected
                                            FileRow(
                                                s, e, picked, details = w.view == 1, roomy = roomy, showPlace = searching,
                                                Modifier.fileGestures(s, { dragTargets(e) }, { tapped(e) }, { x, y -> s.menu = MenuSpec(x, y, itemMenu(e)) }),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // Status bar.
        val status = when {
            busy -> note ?: "Working…"
            note != null -> note!!
            w.path == null -> ""
            else -> entries?.let { l ->
                val bytes = l.sumOf { it.size }
                val free = runCatching { File(w.path!!).freeSpace }.getOrDefault(0L)
                "${l.size} object(s)" + (if (bytes > 0) "  ·  ${Files.size(bytes)}" else "") + (if (free > 0) "  ·  ${Files.size(free)} free" else "") +
                    (if (w.filter != 0) "  ·  ${FILTERS[w.filter]}" else "")
            } ?: ""
        }
        T(status, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), size = 12.sp, color = Pal.muted, maxLines = 1)
    }
}

/** "C:\Download\Music\" style address. */
internal fun dosPath(path: String?): String {
    if (path == null) return "My Phone"
    val root = phoneRoot().path
    return when {
        path.startsWith(root) -> "C:\\" + path.removePrefix(root).trim('/').replace('/', '\\')
        path.startsWith("/storage/") -> {
            val rest = path.removePrefix("/storage/").substringAfter('/', "")
            "D:\\" + rest.replace('/', '\\')
        }
        else -> path
    }
}

/** Used-space bar under a drive. */
@Composable
private fun UsageBar(used: Float) {
    Box(Modifier.fillMaxWidth().height(6.dp).background(Pal.shadow.copy(alpha = 0.35f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(used.coerceIn(0f, 1f)).background(if (used > 0.9f) Color(0xFFCC2222) else Pal.selection))
    }
}

@Composable
private fun DriveList(s: LauncherState, wide: Boolean, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val root = phoneRoot()
    val sd = remember { sdRoot(ctx) }
    fun frac(f: File) = f.totalSpace.takeIf { it > 0 }?.let { 1f - f.freeSpace.toFloat() / it } ?: 0f
    Column(Modifier.fillMaxSize().padding(4.dp).verticalScroll(rememberScrollState())) {
        PlainRow(s, Glyphs.drive, "Internal storage (C:)", Files.size(root.freeSpace) + " free of " + Files.size(root.totalSpace), frac(root)) { go(root.path) }
        if (sd != null) PlainRow(s, Glyphs.sd, "SD card (D:)", Files.size(File(sd).freeSpace) + " free of " + Files.size(File(sd).totalSpace), frac(File(sd))) { go(sd) }
        if (!wide) {
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Pal.divider))
            quickItems(s).forEach { (label, path) -> PlainRow(s, Glyphs.folder, label, null, null) { go(path) } }
        }
    }
}

/** Quick Access side panel, shown when the window is wide enough. */
@Composable
private fun QuickPanel(s: LauncherState, current: String?, go: (String?) -> Unit) {
    Column(Modifier.fillMaxSize().padding(2.dp).verticalScroll(rememberScrollState())) {
        listOf<Pair<String, String?>>("My Phone" to null).plus(quickItems(s)).forEach { (label, path) ->
            val on = path == current
            Pressable(Modifier.fillMaxWidth(), onClick = { go(path) }) { p ->
                Row(
                    Modifier.fillMaxWidth().then(if (p || on) Modifier.selectionFill() else Modifier).height(34.dp).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Image(if (path == null) Glyphs.myPhone else Glyphs.folder, null, Modifier.size(20.dp))
                    T(label, Modifier.weight(1f), color = if (p || on) Pal.selectionText else Pal.text, size = 13.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PlainRow(s: LauncherState, icon: ImageVector, name: String, detail: String?, used: Float?, onClick: () -> Unit) {
    Pressable(Modifier.fillMaxWidth(), onClick = onClick) { p ->
        Row(
            Modifier.fillMaxWidth().then(if (p) Modifier.selectionFill() else Modifier).heightIn(min = 46.dp).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Image(icon, null, Modifier.size(30.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                T(name, color = if (p) Pal.selectionText else Pal.text, maxLines = 1)
                if (used != null) UsageBar(used)
                detail?.let { T(it, color = if (p) Pal.selectionMuted else Pal.muted, size = 11.sp, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun FileRow(s: LauncherState, e: Entry, picked: Boolean, details: Boolean, roomy: Boolean, showPlace: Boolean, gestures: Modifier) {
    val cut = s.fileClip?.let { c -> c.cut && e.file in c.files } == true
    val fg = if (picked) Pal.selectionText else Pal.text
    val dim = if (picked) Pal.selectionMuted else Pal.muted
    val df = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val dd = remember { DateFormat.getDateInstance(DateFormat.SHORT) }
    Row(
        Modifier.fillMaxWidth().then(if (picked) Modifier.selectionFill() else Modifier).then(gestures)
            .height(if (details) 36.dp else 44.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FileIcon(e, if (details) 24.dp else 30.dp, if (cut) 0.45f else 1f)
        if (details) {
            T(e.file.name, Modifier.weight(1f), color = fg, maxLines = 1, size = 13.sp)
            if (roomy) T(if (e.dir) "Folder" else e.file.extension.uppercase(), Modifier.width(52.dp), color = dim, size = 11.sp, maxLines = 1)
            T(if (e.dir) "" else Files.size(e.size), Modifier.width(66.dp), color = dim, size = 11.sp, maxLines = 1)
            T(dd.format(Date(e.modified)), Modifier.width(88.dp), color = dim, size = 11.sp, maxLines = 1)
        } else Column(Modifier.weight(1f)) {
            T(e.file.name, color = fg, maxLines = 1, size = 14.sp)
            T(
                if (showPlace) dosPath(e.file.parent) else (if (e.dir) "File folder" else Files.size(e.size)) + "  ·  " + df.format(Date(e.modified)),
                color = dim, size = 11.sp, maxLines = 1,
            )
        }
    }
}

@Composable
private fun ToolButton(s: LauncherState, icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Pressable(enabled = enabled, onClick = onClick) { p ->
        Box(
            Modifier.size(34.dp, 32.dp).then(if (p) Modifier.skinButton(s.skin, true) else Modifier),
            contentAlignment = Alignment.Center,
        ) { Image(icon, label, Modifier.size(22.dp), alpha = if (enabled) 1f else 0.35f) }
    }
}

/** A small .json file shaped like themes.json. */
private fun isThemeFile(f: File) = f.extension.equals("json", true) && f.length() < 256 * 1024 &&
    runCatching { ThemeFile.looksLikeThemeFile(f.readText()) }.getOrDefault(false)

/** A small .json file holding a RetroDesk settings backup. */
private fun isBackupFile(f: File) = f.extension.equals("json", true) && f.length() < 4 * 1024 * 1024 &&
    runCatching { org.json.JSONObject(f.readText()).has("retrodesk") }.getOrDefault(false)
