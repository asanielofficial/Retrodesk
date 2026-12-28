package dev.retrodesk.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipFile

// ======================================================================================
// Package Manager: installs Android APKs (silently through Shizuku when it is running, else with
// Android's own installer) and RetroDesk programs (.rdpkg, a zip holding app.json and a web app).
// Packages come from a file on the phone or from a catalog (a JSON list at a URL).
//
// app.json:  {"id": "my-app", "name": "My App", "version": "1.0", "description": "...", "entry": "index.html"}
// catalog:   {"name": "...", "packages": [{"id","name","version","description","url","type":"apk|rdpkg","sha256"}]}
// ======================================================================================

const val PROG_KEY = "prog:"

private fun LauncherState.post(f: () -> Unit) { android.os.Handler(android.os.Looper.getMainLooper()).post(f) }

class Program(val id: String, val name: String, val version: String, val description: String, val entry: String, val permissions: List<String> = emptyList())

object Programs {
    val items = mutableStateListOf<Program>()
    private var loaded = false

    fun dir(ctx: Context) = File(ctx.filesDir, "programs")

    fun reload(ctx: Context) {
        loaded = true
        val out = dir(ctx).listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.mapNotNull { read(it) }?.sortedBy { it.name.lowercase() } ?: emptyList()
        items.clear(); items.addAll(out)
    }

    fun ensure(ctx: Context) { if (!loaded) reload(ctx) }

    fun find(id: String) = items.firstOrNull { it.id == id }

    private fun read(d: File): Program? = runCatching {
        val o = JSONObject(File(d, "app.json").readText())
        Program(d.name, o.optString("name", d.name), o.optString("version", ""), o.optString("description", ""), o.optString("entry", "index.html"),
            o.optJSONArray("permissions")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it in PERMISSIONS } } ?: emptyList())
    }.getOrNull()

    /** Permissions a program may ask for in app.json. */
    val PERMISSIONS = listOf("sms")

    /** The page address, with the current theme (and the host bridge, when the program asked for it) as query parameters. */
    fun url(ctx: Context, p: Program): String {
        fun h(c: androidx.compose.ui.graphics.Color) = "%06x".format(c.toArgb() and 0xFFFFFF)
        val style = when (Pal.style) { SkinKind.CLASSIC -> "bevel"; SkinKind.LUNA -> "gel"; SkinKind.AERO -> "glass" }
        val q = "?style=$style&mode=${if (Pal.isDark) 1 else 0}&radius=${Pal.fx.radius}&face=${h(Pal.face)}&window=${h(Pal.window)}&text=${h(Pal.text)}" +
            "&light=${h(Pal.light)}&shadow=${h(Pal.shadow)}&darkc=${h(Pal.dark)}&edge=${h(Pal.edge)}&border=${h(Pal.border)}" +
            "&selection=${h(Pal.selection)}&selectionText=${h(Pal.selectionText)}&title1=${h(Pal.title1)}&title2=${h(Pal.title2)}"
        val bridge = if ("sms" in p.permissions) HostBridge.params(ctx) else ""
        return "file://" + File(File(dir(ctx), p.id), p.entry).path + q + bridge
    }

    fun remove(ctx: Context, id: String) { File(dir(ctx), id).deleteRecursively(); reload(ctx) }

    /** Reads app.json from a package, returning the manifest and the folder prefix it sits under. */
    fun manifest(f: File): Pair<JSONObject, String>? = runCatching {
        ZipFile(f).use { z ->
            val e = z.entries().asSequence().filter { !it.isDirectory && (it.name == "app.json" || (it.name.endsWith("/app.json") && it.name.count { c -> c == '/' } == 1)) }
                .minByOrNull { it.name.length } ?: return null
            JSONObject(z.getInputStream(e).bufferedReader().readText()) to e.name.removeSuffix("app.json")
        }
    }.getOrNull()

    private val ID = Regex("[a-z0-9][a-z0-9._-]{0,47}")

    /** Unpacks a .rdpkg into the programs folder, replacing an older version. Returns null on success or the problem. */
    fun install(ctx: Context, f: File): String? {
        val (m, prefix) = manifest(f) ?: return "This isn't a RetroDesk package: app.json is missing or unreadable."
        val id = m.optString("id")
        if (!ID.matches(id)) return "The package id must be lowercase letters, digits, dots, dashes or underscores."
        val entry = m.optString("entry", "index.html")
        if (entry.startsWith("/") || entry.contains("..")) return "The package's entry file is not allowed."
        val root = dir(ctx).apply { mkdirs() }
        val tmp = File(root, ".tmp-$id").apply { deleteRecursively(); mkdirs() }
        val tmpPath = tmp.canonicalPath + File.separator
        var total = 0L
        try {
            ZipFile(f).use { z ->
                for (e in z.entries()) {
                    if (!e.name.startsWith(prefix) || e.name == prefix) continue
                    val rel = e.name.removePrefix(prefix)
                    val out = File(tmp, rel)
                    if (!out.canonicalPath.startsWith(tmpPath)) return "The package contains an unsafe path (${e.name})."
                    if (e.isDirectory) { out.mkdirs(); continue }
                    out.parentFile?.mkdirs()
                    z.getInputStream(e).use { i -> out.outputStream().use { o -> total += i.copyTo(o) } }
                    if (total > 80L * 1024 * 1024) return "The package is larger than 80 MB."
                }
            }
            if (!File(tmp, entry).isFile) return "The entry file “$entry” isn't in the package."
            val dest = File(root, id)
            dest.deleteRecursively()
            if (!tmp.renameTo(dest)) return "Couldn't move the files into place."
        } catch (e: Exception) {
            return "Install failed: ${e.message}"
        } finally { tmp.deleteRecursively() }
        reload(ctx)
        return null
    }
}

/** What a package file is. */
sealed class Pkg(val file: File) {
    class Apk(file: File, val label: String, val pkg: String, val version: String, val plugin: Boolean = false, val code: Long = 0, val asks: List<String> = emptyList()) : Pkg(file)
    class Prog(file: File, val id: String, val name: String, val version: String, val description: String) : Pkg(file)
}

object Packages {
    fun peek(ctx: Context, f: File): Pkg? {
        if (!f.isFile) return null
        return when (f.extension.lowercase()) {
            "apk" -> runCatching {
                val pm = ctx.packageManager
                val info = pm.getPackageArchiveInfo(f.path, android.content.pm.PackageManager.GET_SERVICES or android.content.pm.PackageManager.GET_META_DATA or android.content.pm.PackageManager.GET_PERMISSIONS) ?: return null
                info.applicationInfo?.sourceDir = f.path; info.applicationInfo?.publicSourceDir = f.path
                val plug = info.services?.firstOrNull { it.metaData?.containsKey("dev.retrodesk.plugin.class") == true }
                // A plugin borrows RetroDesk's permissions, so what it says it uses matters more than its own list.
                val asks = if (plug != null) (plug.metaData.getString("dev.retrodesk.plugin.permissions") ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }
                else info.requestedPermissions?.filter { it.startsWith("android.permission.") }?.map { it.removePrefix("android.permission.").lowercase().replace('_', ' ') } ?: emptyList()
                @Suppress("DEPRECATION")
                val code = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
                Pkg.Apk(f, info.applicationInfo?.let { pm.getApplicationLabel(it).toString() } ?: info.packageName, info.packageName, info.versionName ?: "", plug != null, code, asks)
            }.getOrNull()
            "rdpkg", "zip" -> Programs.manifest(f)?.first?.let { m ->
                Pkg.Prog(f, m.optString("id"), m.optString("name", m.optString("id")), m.optString("version"), m.optString("description"))
            }
            else -> null
        }
    }

    fun downloads(ctx: Context): File = (ctx.getExternalFilesDir("packages") ?: File(ctx.cacheDir, "packages")).apply { mkdirs() }

    /** Copies a document the user picked into the packages folder. */
    fun copyIn(ctx: Context, uri: Uri): File? = runCatching {
        val name = ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: "package-${System.currentTimeMillis()}"
        val out = File(downloads(ctx), name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        ctx.contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { o -> i.copyTo(o) } } ?: return null
        out
    }.getOrNull()

    /** Downloads [url] to the packages folder. Returns the file or an error text. */
    fun download(ctx: Context, url: String, name: String, sha256: String?, progress: (Float) -> Unit): Pair<File?, String?> = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 30000; c.instanceFollowRedirects = true
        if (c.responseCode !in 200..299) { null to "The server answered ${c.responseCode}." }
        else {
            val len = c.contentLengthLong
            val out = File(downloads(ctx), name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
            val md = MessageDigest.getInstance("SHA-256")
            var got = 0L
            c.inputStream.use { i -> out.outputStream().use { o ->
                val buf = ByteArray(16384)
                while (true) {
                    val n = i.read(buf); if (n < 0) break
                    o.write(buf, 0, n); md.update(buf, 0, n); got += n
                    if (len > 0) progress((got.toFloat() / len).coerceIn(0f, 1f))
                }
            } }
            val hash = md.digest().joinToString("") { "%02x".format(it) }
            if (sha256 != null && !hash.equals(sha256.trim(), true)) { out.delete(); null to "The download doesn't match its checksum, so it was discarded." }
            else out to null
        }
    } catch (e: Exception) { null to "Download failed: ${e.message}" }

    /** Installs an APK. Returns null when it was handed to Android's installer or installed silently, else the problem. */
    fun installApk(s: LauncherState, f: File, silent: Boolean): String? {
        val ctx = s.ctx
        // Falls through to Android's installer if Shizuku isn't running or the silent install fails.
        if (silent && Suite.silent(f) == null) return null
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            s.openIntent(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)))
            return "Allow RetroDesk to install apps in the screen that just opened, then try again."
        }
        return runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
            s.openIntent(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            null
        }.getOrElse { "Couldn't open Android's installer: ${it.message}" }
    }
}

class CatalogItem(val id: String, val name: String, val version: String, val description: String, val url: String, val type: String, val sha256: String?)

private fun parseCatalog(text: String): Pair<List<CatalogItem>, String?> = try {
    val arr = JSONObject(text).getJSONArray("packages")
    val list = (0 until arr.length()).map { arr.getJSONObject(it) }.mapNotNull { o ->
        val url = o.optString("url"); if (url.isBlank()) return@mapNotNull null
        val type = o.optString("type").ifBlank { if (url.substringBefore('?').endsWith(".apk", true)) "apk" else "rdpkg" }
        CatalogItem(o.optString("id", url), o.optString("name", o.optString("id", url)), o.optString("version"), o.optString("description"), url, type, o.optString("sha256").ifBlank { null })
    }
    list to null
} catch (e: Exception) { emptyList<CatalogItem>() to "That isn't a package catalog: ${e.message}" }

/** One run through the wizard: welcome, installing, finished. */
private class Wizard(val pkg: Pkg) {
    var step by mutableStateOf(0)
    var result by mutableStateOf<String?>(null)
    var ok by mutableStateOf(false)
    var desktop by mutableStateOf(true)
}

@Composable
fun PackageManager(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    var wiz by remember { mutableStateOf<Wizard?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0f) }
    var note by remember { mutableStateOf<String?>(null) }
    var catalog by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var url by remember { mutableStateOf(s.prefs.catalogUrl) }
    val local = remember { mutableStateListOf<File>() }
    val bundled = remember { runCatching { ctx.assets.list("packages")?.filter { it.endsWith(".rdpkg") } }.getOrNull() ?: emptyList() }
    fun openFile(f: File) {
        note = null; Suite.note = null
        if (f.extension.equals("zip", true) && Programs.manifest(f) == null && zipHasApks(f)) { tab = 0; Suite.open(ctx, f) }
        else open(ctx, f, { wiz = it }) { note = it }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) Packages.copyIn(ctx, uri)?.let { f -> openFile(f) } ?: run { note = "Couldn't read that file." }
    }
    fun scan() {
        local.clear()
        val roots = listOf(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), Packages.downloads(ctx))
        val all = roots.flatMap { r -> r.listFiles()?.toList() ?: emptyList() }.filter { it.isFile }
        // Only zips with something installable in them; looking inside every one would be slow, so the newest few.
        val zips = all.filter { it.extension.equals("zip", true) }.sortedByDescending { it.lastModified() }.take(15).filter { zipHasApks(it) || Programs.manifest(it) != null }
        local.addAll((all.filter { it.extension.lowercase() in listOf("apk", "rdpkg") } + zips).sortedByDescending { it.lastModified() })
    }
    LaunchedEffect(Unit) {
        Programs.ensure(ctx); scan()
        w.arg?.let { p -> tab = 1; openFile(File(p)) }
    }

    fun fetchCatalog() {
        if (SecureMode.on) { note = "Secure Mode blocks downloads."; return }
        if (url.isBlank()) { note = "Enter the address of a catalog first."; return }
        s.prefs.catalogUrl = url.trim()
        busy = "Reading catalog"; note = null
        Thread {
            val text = runCatching {
                val c = URL(url.trim()).openConnection() as HttpURLConnection
                c.connectTimeout = 15000; c.readTimeout = 15000
                c.inputStream.bufferedReader().use { it.readText() }
            }.getOrElse { null }
            val (items, err) = if (text == null) emptyList<CatalogItem>() to "Couldn't reach the catalog." else parseCatalog(text)
            s.post { catalog = items; busy = null; note = err ?: if (items.isEmpty()) "The catalog is empty." else null }
        }.start()
    }

    fun getItem(it: CatalogItem) {
        if (SecureMode.on) { note = "Secure Mode blocks downloads."; return }
        busy = "Downloading ${it.name}"; progress = 0f; note = null
        Thread {
            val ext = if (it.type == "apk") "apk" else "rdpkg"
            val (f, err) = Packages.download(ctx, it.url, "${it.id}.$ext", it.sha256) { p -> s.post { progress = p } }
            s.post {
                busy = null
                if (f == null) note = err else open(ctx, f, { w2 -> wiz = w2 }) { e -> note = e }
            }
        }.start()
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val cur = wiz
        if (cur != null) {
            WizardView(s, cur, onClose = { wiz = null; scan() })
            return@Column
        }
        Tabs(k, listOf("Updates", "Files", "Catalog", "Installed"), tab) { tab = it }
        Column(Modifier.fillMaxWidth().panel(k).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (busy ?: Suite.busy)?.let { b ->
                T(b, size = 13.sp)
                UsageBar(k, if (busy != null) progress else Suite.progress)
            }
            (note ?: Suite.note)?.let { T(it, size = 13.sp, color = Pal.alert) }
            when (tab) {
                0 -> UpdatesTab(s)
                1 -> {
                    Group(k, "Install from a file") {
                        T("Apps (.apk), programs (.rdpkg), or a .zip of apps such as GitHub's build download.", size = 12.sp, color = Pal.muted)
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SkinButton(k, "Browse…") { pick.launch(arrayOf("*/*")) }
                            SkinButton(k, "Refresh") { scan() }
                        }
                    }
                    Group(k, "Included with RetroDesk") {
                        bundled.forEach { n ->
                            Pressable(Modifier.fillMaxWidth(), onClick = {
                                runCatching {
                                    val out = File(Packages.downloads(ctx), n)
                                    ctx.assets.open("packages/$n").use { i -> out.outputStream().use { o -> i.copyTo(o) } }
                                    open(ctx, out, { wiz = it }) { note = it }
                                }.onFailure { note = "Couldn't read the bundled package." }
                            }) { p ->
                                Row(Modifier.fillMaxWidth().then(if (p) Modifier.selectionFill() else Modifier).height(40.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    T(n.removeSuffix(".rdpkg"), Modifier.weight(1f), color = if (p) Pal.selectionText else Pal.text, maxLines = 1)
                                }
                            }
                        }
                    }
                    Group(k, "Found in Downloads") {
                        if (local.isEmpty()) T("No app, program or zip files here.", size = 12.sp, color = Pal.muted)
                        local.forEach { f ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Pressable(Modifier.weight(1f), onClick = { openFile(f) }) { p ->
                                    Row(Modifier.fillMaxWidth().then(if (p) Modifier.selectionFill() else Modifier).height(40.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        T(f.name, Modifier.weight(1f), color = if (p) Pal.selectionText else Pal.text, maxLines = 1)
                                        T(Files.size(f.length()), size = 11.sp, color = if (p) Pal.selectionMuted else Pal.muted)
                                    }
                                }
                                SmallButton(k, "✕") {
                                    s.msgBox(DialogSpec("Delete file", MsgIcon.WARNING, "Move ${f.name} to the Recycle Bin?", listOf(
                                        "Delete" to { if (BinStore.trash(f)) s.filesChanged() else f.delete(); scan() }, "Cancel" to {},
                                    )))
                                }
                            }
                        }
                    }
                }
                2 -> {
                    Group(k, "Catalog address") {
                        CatalogField(k, url) { url = it }
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) { SkinButton(k, "Load", enabled = busy == null) { fetchCatalog() } }
                    }
                    catalog.forEach { it ->
                        Pressable(Modifier.fillMaxWidth(), enabled = busy == null, onClick = { getItem(it) }) { p ->
                            Column(Modifier.fillMaxWidth().then(if (p) Modifier.selectionFill() else Modifier).padding(horizontal = 6.dp, vertical = 5.dp)) {
                                T(it.name + if (it.version.isNotBlank()) "  ${it.version}" else "", color = if (p) Pal.selectionText else Pal.text, maxLines = 1)
                                if (it.description.isNotBlank()) T(it.description, size = 11.sp, color = if (p) Pal.selectionMuted else Pal.muted, maxLines = 2)
                                T(if (it.type == "apk") "Android app" else "RetroDesk program", size = 11.sp, color = if (p) Pal.selectionMuted else Pal.muted)
                            }
                        }
                    }
                }
                else -> {
                    Group(k, "RetroDesk programs") {
                        if (Programs.items.isEmpty()) T("Nothing installed yet.", size = 12.sp, color = Pal.muted)
                        Programs.items.forEach { p ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                T(p.name + if (p.version.isNotBlank()) "  ${p.version}" else "", maxLines = 1)
                                if (p.description.isNotBlank()) T(p.description, size = 11.sp, color = Pal.muted, maxLines = 2)
                                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SmallButton(k, "Open") { s.launch(PROG_KEY + p.id) }
                                    SmallButton(k, "Desktop") { s.addToDesktop(PROG_KEY + p.id) }
                                    SmallButton(k, "Remove") {
                                        s.msgBox(DialogSpec("Remove program", MsgIcon.WARNING, "Remove ${p.name} and its files?", listOf(
                                            "Remove" to { s.removeFromDesktop(PROG_KEY + p.id); s.bin.remove(PROG_KEY + p.id); Programs.remove(ctx, p.id) }, "Cancel" to {},
                                        )))
                                    }
                                }
                            }
                        }
                    }
                    Group(k, "Plugins") {
                        if (Plugins.items.isEmpty()) T("No plugins installed.", size = 12.sp, color = Pal.muted)
                        Plugins.items.forEach { p ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                T(p.label + if (p.version.isNotBlank()) "  ${p.version}" else "", maxLines = 1)
                                if (!p.compatible) T("Built for another plugin version. Install an update.", size = 11.sp, color = Pal.alert)
                                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SmallButton(k, "Open") { s.launch(PLUG_KEY + p.pkg) }
                                    SmallButton(k, "Desktop") { s.addToDesktop(PLUG_KEY + p.pkg) }
                                    SmallButton(k, "Remove") { Plugins.forget(p.pkg); s.openIntent(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + p.pkg))) }
                                }
                            }
                        }
                    }
                    T("Android apps are removed from Control Panel > Apps.", size = 12.sp, color = Pal.muted)
                }
            }
        }
    }
}

private fun open(ctx: Context, f: File, set: (Wizard) -> Unit, error: (String) -> Unit) {
    val p = Packages.peek(ctx, f)
    if (p == null) error("${f.name} isn't an Android app or a RetroDesk package.") else set(Wizard(p))
}

@Composable
private fun CatalogField(k: SkinKind, value: String, onValue: (String) -> Unit) {
    BasicTextField(
        value, onValue, Modifier.fillMaxWidth().field(k).padding(horizontal = 8.dp, vertical = 8.dp), singleLine = true,
        textStyle = TextStyle(fontSize = 13.sp, color = Pal.text, fontFamily = UiFont), cursorBrush = SolidColor(Pal.text),
    )
}

@Composable
private fun WizardView(s: LauncherState, wz: Wizard, onClose: () -> Unit) {
    val k = s.skin
    val ctx = LocalContext.current
    val pkg = wz.pkg
    val isApk = pkg is Pkg.Apk
    val title = when (pkg) { is Pkg.Apk -> pkg.label; is Pkg.Prog -> pkg.name }
    val version = when (pkg) { is Pkg.Apk -> pkg.version; is Pkg.Prog -> pkg.version }
    Column(Modifier.fillMaxWidth().panel(k).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (wz.step) {
            0 -> {
                T(if (pkg is Pkg.Apk && pkg.plugin) "Install RetroDesk plugin" else if (isApk) "Install Android app" else "Install RetroDesk program", bold = true)
                T(title + if (version.isNotBlank()) "  $version" else "")
                when (pkg) {
                    is Pkg.Apk -> T(pkg.pkg, size = 12.sp, color = Pal.muted)
                    is Pkg.Prog -> if (pkg.description.isNotBlank()) T(pkg.description, size = 12.sp, color = Pal.muted)
                }
                T(Files.size(pkg.file.length()) + "  ·  " + pkg.file.name, size = 12.sp, color = Pal.muted)
                if (pkg is Pkg.Apk) {
                    val have = remember(pkg.pkg) { Suite.installedCode(ctx, pkg.pkg) }
                    when (fitOf(have, pkg.code)) {
                        Fit.NEW -> T("Not installed yet.", size = 12.sp)
                        Fit.UPDATE -> T("Updates version ${Suite.installedName(ctx, pkg.pkg)}.", size = 12.sp)
                        Fit.CURRENT -> T("This version is already installed.", size = 12.sp)
                        Fit.NEWER -> T("Older than the installed ${Suite.installedName(ctx, pkg.pkg)}. Android may refuse it.", size = 12.sp, color = Pal.alert)
                    }
                    if (pkg.asks.isNotEmpty()) T((if (pkg.plugin) "Uses through RetroDesk: " else "Asks for: ") + pkg.asks.take(12).joinToString(", ") + if (pkg.asks.size > 12) " and ${pkg.asks.size - 12} more" else "", size = 12.sp, color = Pal.muted)
                }
                T(
                    if (isApk) (if (ShizukuBridge.service != null) "Shizuku is running, so it installs without a prompt." else "Android will ask you to confirm.")
                    else "It runs inside RetroDesk and can't reach anything outside its own files.",
                    size = 12.sp, color = Pal.muted,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    SkinButton(k, "Cancel") { onClose() }
                    SkinButton(k, "Install >") {
                        wz.step = 1
                        Thread {
                            val err = if (pkg is Pkg.Apk) Packages.installApk(s, pkg.file, silent = true) else Programs.install(ctx, pkg.file)
                            s.post { wz.result = err; wz.ok = err == null; wz.step = 2 }
                        }.start()
                    }
                }
            }
            1 -> {
                T("Installing $title…")
                UsageBar(k, 0.5f)
            }
            else -> {
                T(if (wz.ok) "Finished" else "Not installed", bold = true)
                T(wz.result ?: if (isApk) "$title was installed, or Android's installer is waiting for you to confirm." else "$title is ready.", size = 13.sp)
                if (wz.ok && pkg is Pkg.Prog) Choice(k, "Add a shortcut to the desktop", wz.desktop, radio = false) { wz.desktop = !wz.desktop }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    if (wz.ok && pkg is Pkg.Prog) SkinButton(k, "Open") { if (wz.desktop) s.addToDesktop(PROG_KEY + pkg.id); s.launch(PROG_KEY + pkg.id); onClose() }
                    SkinButton(k, "Finish") { if (wz.ok && pkg is Pkg.Prog && wz.desktop) s.addToDesktop(PROG_KEY + pkg.id); onClose() }
                }
            }
        }
    }
}
