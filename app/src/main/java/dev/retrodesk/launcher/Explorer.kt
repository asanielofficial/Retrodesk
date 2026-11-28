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

    /** A free name in [dir], adding " - Copy", " - Copy (2)"… as Windows does. */
    private fun freeName(dir: File, name: String): File {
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

    fun go(path: String?) { if (path != w.path) { w.history.add(w.path); w.path = path } }
    fun back() { if (w.history.isNotEmpty()) w.path = w.history.removeAt(w.history.lastIndex) }
    fun up() {
        val p = w.path ?: return
        val root = Environment.getExternalStorageDirectory().path
        go(if (p == root || File(p).parentFile?.path == "/storage") null else File(p).parent)
    }
    fun openFile(f: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, Files.mime(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            s.openIntent(Intent.createChooser(view, f.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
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
        busy = true
        scope.launch {
            withContext(Dispatchers.IO) { Files.paste(clip, dir) }
            if (clip.cut) s.fileClip = null
            busy = false; s.filesChanged()
        }
    }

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

    Column(Modifier.fillMaxSize()) {
        // Menu bar.
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
            MenuBarItem(s, "File") {
                listOf(
                    MenuItem("New Folder", enabled = w.path != null) { s.open(Builtin.RENAME, arg = "n:" + w.path) },
                    MenuItem("-"),
                    MenuItem("Close") { s.close(w) },
                )
            }
            MenuBarItem(s, "Edit") {
                listOf(MenuItem(if (s.fileClip?.cut == true) "Paste (move)" else "Paste", enabled = s.fileClip != null && w.path != null) { paste() })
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
                    if (list == null) T("Loading…", Modifier.padding(10.dp), color = Pal.muted(k))
                    else if (list.isEmpty()) T("This folder is empty.", Modifier.padding(10.dp), color = Pal.muted(k))
                    else LazyColumn(Modifier.fillMaxSize()) {
                        items(list, key = { it.file.path }) { e ->
                            FileRow(s, e, onOpen = { if (e.dir) go(e.file.path) else openFile(e.file) }, menu = { x, y ->
                                s.menu = MenuSpec(x, y, buildList {
                                    add(MenuItem("Open", bold = true) { if (e.dir) go(e.file.path) else openFile(e.file) })
                                    if (!e.dir) add(MenuItem("Send to…") { share(e.file) })
                                    add(MenuItem("-"))
                                    add(MenuItem("Cut") { s.fileClip = FileClip(listOf(e.file), cut = true) })
                                    add(MenuItem("Copy") { s.fileClip = FileClip(listOf(e.file), cut = false) })
                                    if (e.dir && s.fileClip != null) add(MenuItem("Paste into folder") {
                                        val clip = s.fileClip!!
                                        scope.launch {
                                            withContext(Dispatchers.IO) { Files.paste(clip, e.file) }
                                            if (clip.cut) s.fileClip = null
                                            s.filesChanged()
                                        }
                                    })
                                    add(MenuItem("-"))
                                    add(MenuItem("Rename…") { s.open(Builtin.RENAME, arg = "p:" + e.file.path) })
                                    add(MenuItem("Delete…") {
                                        // Second menu as the confirmation, at the same spot.
                                        s.menu = MenuSpec(x, y, listOf(
                                            MenuItem("Delete \u201C${e.file.name}\u201D?", enabled = false),
                                            MenuItem("Yes, delete" + if (e.dir) " folder and contents" else "", bold = true) {
                                                scope.launch { withContext(Dispatchers.IO) { Files.delete(e.file) }; s.filesChanged() }
                                            },
                                            MenuItem("Cancel"),
                                        ))
                                    })
                                })
                            })
                        }
                    }
                }
            }
        }
        // Status bar.
        val status = when {
            busy -> "Working…"
            w.path == null -> ""
            else -> entries?.let { l ->
                val bytes = l.sumOf { it.size }
                "${l.size} object(s)" + if (bytes > 0) "  ·  ${Files.size(bytes)}" else ""
            } ?: ""
        }
        T(status, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), size = 12.sp, color = Pal.muted(k), maxLines = 1)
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
        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Color(0x22000000)))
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
            Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.sel(s.skin)) else Modifier).height(46.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Image(icon, null, Modifier.size(30.dp))
            T(name, Modifier.weight(1f), color = if (p) Color.White else Color.Black, maxLines = 1)
            detail?.let { T(it, color = if (p) Color.White else Pal.muted(s.skin), size = 12.sp, maxLines = 1) }
        }
    }
}

@Composable
private fun FileRow(s: LauncherState, e: Entry, onOpen: () -> Unit, menu: (Float, Float) -> Unit) {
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
            Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.sel(k)) else Modifier).height(44.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Image(
                if (e.dir) Glyphs.folder else Glyphs.forFile(e.file.name), null,
                Modifier.size(26.dp), alpha = if (cut) 0.45f else 1f,
            )
            Column(Modifier.weight(1f)) {
                T(e.file.name, color = if (p) Color.White else Color.Black, maxLines = 1, size = 14.sp)
                T(
                    (if (e.dir) "File folder" else Files.size(e.size)) + "  ·  " +
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(e.modified)),
                    color = if (p) Color(0xDDFFFFFF) else Pal.muted(k), size = 11.sp, maxLines = 1,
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
