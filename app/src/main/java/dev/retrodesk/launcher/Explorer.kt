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

/** Shortcut rows on the drive list. */
private val PLACES = listOf(
    Environment.DIRECTORY_DOWNLOADS to "Downloads",
    Environment.DIRECTORY_DCIM to "Camera (DCIM)",
    Environment.DIRECTORY_PICTURES to "Pictures",
    Environment.DIRECTORY_DOCUMENTS to "Documents",
    Environment.DIRECTORY_MUSIC to "Music",
    Environment.DIRECTORY_MOVIES to "Movies",
)

@Composable
fun Explorer(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    /** Runs a file job off the main thread, shows its error (if any) in the status bar, then refreshes. */
    fun title() = w.path?.let { explorerName(it) } ?: "File Explorer"
    fun job(label: String, work: () -> String?) {
        busy = true; note = label
        scope.launch {
            val err = withContext(Dispatchers.IO) { runCatching { work() }.getOrElse { "Something went wrong" } }
            busy = false; note = null; w.selected.clear(); s.filesChanged()
            if (err != null) s.error(title(), err)
        }
    }

    fun go(path: String?) { if (path != w.path) { w.history.add(w.path); w.path = path; w.selected.clear(); note = null } }
    fun back() { if (w.history.isNotEmpty()) w.path = w.history.removeAt(w.history.lastIndex) }
    fun up() {
        val p = w.path ?: return
        val root = Environment.getExternalStorageDirectory().path
        go(if (p == root || File(p).parentFile?.path == "/storage") null else File(p).parent)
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

    fun isText(f: File) = Files.mime(f).startsWith("text/") || f.extension.lowercase() in setOf("txt", "md", "log", "csv", "json", "xml", "ini", "cfg", "conf", "yml", "yaml", "kt", "java", "py", "js", "sh")
    fun editInNotepad(f: File) { s.noteOpen(android.net.Uri.fromFile(f))?.let { s.error("Notepad", it) } }

    val entries by produceState<List<Entry>?>(null, w.path, w.hidden, w.sort, s.fsTick, s.filesAccess) {
        val p = w.path
        value = if (p == null) emptyList() else withContext(Dispatchers.IO) {
            (File(p).listFiles() ?: emptyArray())
                .filter { w.hidden || !it.name.startsWith(".") }
                .map { Entry(it, it.isDirectory, if (it.isDirectory) 0 else it.length(), it.lastModified()) }
                .sortedWith(
                    compareBy<Entry> { !it.dir }.then(
                        when (w.sort) {
                            1 -> compareByDescending<Entry> { it.size }
                            2 -> compareByDescending<Entry> { it.modified }
                            else -> compareBy<Entry> { it.file.name.lowercase() }
                        },
                    ),
                )
        }
    }

    /** Long-press menu. With several items ticked, Cut/Copy/Delete/Compress act on all of them. */
    fun itemMenu(e: Entry, x: Float, y: Float): List<MenuItem> {
        val picked = e.file.path in w.selected
        val targets = if (picked && w.selected.size > 1) w.selected.map(::File) else listOf(e.file)
        val many = targets.size > 1
        val dir = e.file.parentFile ?: File("/")
        val zip = !e.dir && e.file.extension.equals("zip", true)
        return buildList {
            if (!many) {
                add(MenuItem("Open", bold = true) { if (e.dir) go(e.file.path) else openFile(e.file) })
                if (!e.dir && isThemeFile(e.file)) add(MenuItem("Install theme") { installTheme(e.file) })
                if (!e.dir && isBackupFile(e.file)) add(MenuItem("Restore settings from this") { restoreFrom(e.file) })
                if (!e.dir && isText(e.file)) add(MenuItem("Edit in Notepad") { editInNotepad(e.file) })
                if (!e.dir && (isImage(e.file) || isAudio(e.file))) add(MenuItem("Open with…") { openWith(e.file) })
                if (!e.dir) add(MenuItem("Send to…") { share(e.file) })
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
            add(MenuItem("Delete…") {
                s.msgBox(DialogSpec(
                    if (many) "Confirm Multiple File Delete" else if (e.dir) "Confirm Folder Delete" else "Confirm File Delete",
                    MsgIcon.WARNING,
                    when {
                        many -> "Are you sure you want to permanently delete these ${targets.size} items?"
                        e.dir -> "Are you sure you want to permanently delete the folder \u201C${e.file.name}\u201D and everything in it?"
                        else -> "Are you sure you want to permanently delete \u201C${e.file.name}\u201D?"
                    },
                    listOf(
                        "Yes" to { job("Deleting…") { val bad = targets.count { !Files.delete(it) }; if (bad > 0) "$bad item(s) couldn't be deleted" else null } },
                        "No" to {},
                    ),
                ))
            })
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
                    MenuItem("Close") { s.close(w) },
                )
            }
            MenuBarItem(s, "Edit") {
                val all = entries.orEmpty()
                listOf(
                    MenuItem(if (s.fileClip?.cut == true) "Paste (move)" else "Paste", enabled = s.fileClip != null && w.path != null) { paste() },
                    MenuItem("-"),
                    MenuItem("Select All", enabled = all.isNotEmpty()) { w.selected.clear(); w.selected.addAll(all.map { it.file.path }) },
                    MenuItem("Clear selection", enabled = w.selected.isNotEmpty()) { w.selected.clear() },
                    MenuItem("Copy path", enabled = w.path != null) { s.copyText(w.path ?: "") },
                )
            }
            MenuBarItem(s, "View") {
                listOf(
                    MenuItem((if (w.sort == 0) "• " else "   ") + "Sort by name") { w.sort = 0 },
                    MenuItem((if (w.sort == 1) "• " else "   ") + "Sort by size") { w.sort = 1 },
                    MenuItem((if (w.sort == 2) "• " else "   ") + "Sort by date") { w.sort = 2 },
                    MenuItem("-"),
                    MenuItem((if (w.hidden) "✓ " else "   ") + "Hidden files") { w.hidden = !w.hidden },
                    MenuItem("Refresh") { s.filesChanged() },
                )
            }
        }
        // Toolbar: Back, Up, address bar.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ToolButton(s, Glyphs.back, "Back", enabled = w.history.isNotEmpty()) { back() }
            ToolButton(s, Glyphs.upFolder, "Up", enabled = w.path != null) { up() }
            Box(Modifier.weight(1f).height(32.dp).field(k).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                T(dosPath(w.path), size = 13.sp, maxLines = 1)
            }
        }

        if (w.selected.isNotEmpty()) Row(
            Modifier.fillMaxWidth().background(Pal.selection).padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            T("${w.selected.size} selected · long-press for actions", Modifier.weight(1f), color = Pal.selectionText, size = 13.sp, maxLines = 1)
            Pressable(onClick = { w.selected.clear() }) { Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { T("✕", color = Pal.selectionText) } }
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(4.dp).field(k)) {
            when {
                !s.filesAccess -> Column(
                    Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(Glyphs.lock, null, Modifier.size(40.dp))
                    T("File Explorer needs permission to see your files.", align = androidx.compose.ui.text.style.TextAlign.Center)
                    SkinButton(k, "Allow access") { s.requestFilesAccess() }
                }
                w.path == null -> DriveList(s) { go(it) }
                else -> {
                    val list = entries
                    if (list == null) T("Loading…", Modifier.padding(10.dp), color = Pal.muted)
                    else if (list.isEmpty()) T("This folder is empty.", Modifier.padding(10.dp), color = Pal.muted)
                    else LazyColumn(Modifier.fillMaxSize()) {
                        items(list, key = { it.file.path }) { e ->
                            val picked = e.file.path in w.selected
                            FileRow(
                                s, e, picked,
                                onOpen = {
                                    when {
                                        // In selection mode a tap ticks or unticks.
                                        w.selected.isNotEmpty() -> if (picked) w.selected.remove(e.file.path) else w.selected.add(e.file.path)
                                        e.dir -> go(e.file.path)
                                        else -> openFile(e.file)
                                    }
                                },
                                menu = { x, y -> s.menu = MenuSpec(x, y, itemMenu(e, x, y)) },
                            )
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
                "${l.size} object(s)" + if (bytes > 0) "  ·  ${Files.size(bytes)}" else ""
            } ?: ""
        }
        T(status, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), size = 12.sp, color = Pal.muted, maxLines = 1)
    }
}

/** "C:\Download\Music\" style address. */
private fun dosPath(path: String?): String {
    if (path == null) return "My Phone"
    val root = Environment.getExternalStorageDirectory().path
    return when {
        path.startsWith(root) -> "C:\\" + path.removePrefix(root).trim('/').replace('/', '\\')
        path.startsWith("/storage/") -> {
            val rest = path.removePrefix("/storage/").substringAfter('/', "")
            "D:\\" + rest.replace('/', '\\')
        }
        else -> path
    }
}

@Composable
private fun DriveList(s: LauncherState, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val root = Environment.getExternalStorageDirectory()
    val sd = remember { ctx.getExternalFilesDirs(null).drop(1).firstOrNull { it != null }?.path?.substringBefore("/Android/") }
    Column(Modifier.fillMaxSize().padding(4.dp)) {
        PlainRow(s, Glyphs.drive, "Internal storage (C:)", Files.size(root.freeSpace) + " free") { go(root.path) }
        if (sd != null) PlainRow(s, Glyphs.sd, "SD card (D:)", Files.size(File(sd).freeSpace) + " free") { go(sd) }
        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Pal.divider))
        PLACES.forEach { (dir, label) ->
            val f = File(root, dir)
            if (f.exists()) PlainRow(s, Glyphs.folder, label, null) { go(f.path) }
        }
    }
}

@Composable
private fun PlainRow(s: LauncherState, icon: ImageVector, name: String, detail: String?, onClick: () -> Unit) {
    Pressable(Modifier.fillMaxWidth(), onClick = onClick) { p ->
        Row(
            Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.selection) else Modifier).height(46.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Image(icon, null, Modifier.size(30.dp))
            T(name, Modifier.weight(1f), color = if (p) Pal.selectionText else Pal.text, maxLines = 1)
            detail?.let { T(it, color = if (p) Pal.selectionText else Pal.muted, size = 12.sp, maxLines = 1) }
        }
    }
}

@Composable
private fun FileRow(s: LauncherState, e: Entry, picked: Boolean, onOpen: () -> Unit, menu: (Float, Float) -> Unit) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val k = s.skin
    val cut = s.fileClip?.let { c -> c.cut && e.file in c.files } == true
    Pressable(
        Modifier.fillMaxWidth().onGloballyPositioned { coords = it },
        onLongClick = {
            val c = coords
            val p = c?.localToRoot(Offset(c.size.width * 0.4f, c.size.height / 2f)) ?: Offset(100f, 100f)
            menu(p.x, p.y)
        },
        onClick = onOpen,
    ) { p ->
        Row(
            Modifier.fillMaxWidth().then(if (p || picked) Modifier.background(Pal.selection) else Modifier).height(44.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Image(
                if (e.dir) Glyphs.folder else Glyphs.forFile(e.file.name), null,
                Modifier.size(26.dp), alpha = if (cut) 0.45f else 1f,
            )
            Column(Modifier.weight(1f)) {
                T(e.file.name, color = if (p || picked) Pal.selectionText else Pal.text, maxLines = 1, size = 14.sp)
                T(
                    (if (e.dir) "File folder" else Files.size(e.size)) + "  ·  " +
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(e.modified)),
                    color = if (p || picked) Pal.selectionMuted else Pal.muted, size = 11.sp, maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ToolButton(s: LauncherState, icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Pressable(enabled = enabled, onClick = onClick) { p ->
        Box(
            Modifier.size(36.dp, 32.dp).then(if (p) Modifier.skinButton(s.skin, true) else Modifier),
            contentAlignment = Alignment.Center,
        ) { Image(icon, label, Modifier.size(24.dp), alpha = if (enabled) 1f else 0.35f) }
    }
}

/** A small .json file shaped like themes.json. */
private fun isThemeFile(f: File) = f.extension.equals("json", true) && f.length() < 256 * 1024 &&
    runCatching { ThemeFile.looksLikeThemeFile(f.readText()) }.getOrDefault(false)

/** A small .json file holding a RetroDesk settings backup. */
private fun isBackupFile(f: File) = f.extension.equals("json", true) && f.length() < 4 * 1024 * 1024 &&
    runCatching { org.json.JSONObject(f.readText()).has("retrodesk") }.getOrDefault(false)
