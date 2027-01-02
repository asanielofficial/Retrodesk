package dev.retrodesk.launcher

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.delay

/** One app that can be installed or updated, from the release list or from a zip of APKs. */
class Offer(val name: String, val pkg: String, val version: String, val code: Long, val url: String?, val sha256: String?, file: File?) {
    var file by mutableStateOf(file)
}

/** The list behind Package Manager's Updates tab. It lives outside the window so downloads carry on when minimised. */
object Suite {
    /** Written by the build workflow and attached to each GitHub release. */
    const val SOURCE = "https://github.com/asanielofficial/Retrodesk/releases/latest/download/catalog.json"

    val offers = mutableStateListOf<Offer>()
    var busy by mutableStateOf<String?>(null)
    var progress by mutableStateOf(0f)
    var note by mutableStateOf<String?>(null)
    var from by mutableStateOf("")
    /** Set when silent installing didn't work, so Android's own installer is offered instead. */
    var manual by mutableStateOf(false)
    var checked = false
    private val main = Handler(Looper.getMainLooper())

    fun installedCode(ctx: Context, pkg: String): Long? = runCatching {
        val i = ctx.packageManager.getPackageInfo(pkg, 0)
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 28) i.longVersionCode else i.versionCode.toLong()
    }.getOrNull()

    fun installedName(ctx: Context, pkg: String): String = runCatching { ctx.packageManager.getPackageInfo(pkg, 0).versionName ?: "" }.getOrDefault("")

    private fun parse(text: String): List<Offer> {
        val a = JSONObject(text).getJSONArray("packages")
        return (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { o ->
            val pkg = o.optString("pkg")
            val url = o.optString("url")
            if (pkg.isBlank() || !url.startsWith("https://")) null
            else Offer(o.optString("name", pkg), pkg, o.optString("version"), o.optLong("versionCode"), url, o.optString("sha256").ifBlank { null }, null)
        }
    }

    fun check() {
        if (busy != null) return
        if (SecureMode.on) { note = "Secure Mode blocks downloads."; return }
        busy = "Checking for updates"; note = null; progress = 0f
        Thread {
            var code = 0
            val list = runCatching {
                val c = URL(SOURCE).openConnection() as HttpURLConnection
                c.connectTimeout = 15000; c.readTimeout = 15000
                code = c.responseCode
                parse(c.inputStream.bufferedReader().use { it.readText() })
            }.getOrNull()
            main.post {
                busy = null
                if (list == null) note = if (code == 404) "No release has been published yet. The new build workflow makes one on each push to main." else "Couldn't reach GitHub."
                else { offers.clear(); offers.addAll(list); from = "Latest release on GitHub"; checked = true; manual = false }
            }
        }.start()
    }

    /** Fills the list from a zip of APKs, such as the one GitHub's build page gives. */
    fun open(ctx: Context, zip: File) {
        if (busy != null) return
        val app = ctx.applicationContext
        busy = "Unpacking ${zip.name}"; note = null; progress = 0f
        Thread {
            val pm = app.packageManager
            val list = unpackApks(zip, File(Packages.downloads(app), "bundle")).mapNotNull { f ->
                val info = pm.getPackageArchiveInfo(f.path, 0) ?: return@mapNotNull null
                info.applicationInfo?.sourceDir = f.path; info.applicationInfo?.publicSourceDir = f.path
                @Suppress("DEPRECATION")
                val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
                Offer(info.applicationInfo?.let { pm.getApplicationLabel(it).toString() } ?: info.packageName, info.packageName, info.versionName ?: "", code, null, null, f)
            }
            main.post {
                busy = null
                if (list.isEmpty()) note = "Couldn't read any apps in ${zip.name}."
                else { offers.clear(); offers.addAll(list); from = zip.name; checked = true; manual = false }
            }
        }.start()
    }

    /** Installs without a prompt through Shizuku. Null on success, else what the installer said. */
    fun silent(f: File): String? {
        val svc = ShizukuBridge.service ?: return "Shizuku isn't running."
        // Piped in, because Android's installer often can't open files in an app's folders by their path.
        val path = "'" + f.path.replace("'", "'\\''") + "'"
        val out = runCatching { svc.exec("cat $path | pm install -r -S ${f.length()}") }.getOrElse { "error: ${it.message}" }
        return if (out.contains("Success")) null else out.trim().takeLast(200)
    }

    /**
     * Downloads everything in [which] first, then installs. With Shizuku that happens without prompts;
     * without it the files wait for "Install next", one Android prompt at a time.
     */
    fun get(s: LauncherState, which: List<Offer>) {
        if (busy != null || which.isEmpty()) return
        val app = s.ctx.applicationContext
        val list = selfLast(which, app.packageName) { it.pkg }
        busy = "Getting ready"; note = null; progress = 0f
        Thread {
            var problem: String? = null
            for (o in list) {
                if (o.file?.isFile == true) continue
                if (SecureMode.on) { problem = "Secure Mode blocks downloads."; break }
                main.post { busy = "Downloading ${o.name}"; progress = 0f }
                val (f, err) = Packages.download(app, o.url ?: "", "${o.pkg}-${o.code}.apk", o.sha256) { p -> main.post { progress = p } }
                if (f == null) { problem = "${o.name}: $err"; break }
                o.file = f
            }
            if (problem == null && ShizukuBridge.service != null) for (o in list) {
                val f = o.file ?: continue
                main.post { busy = "Installing ${o.name}"; progress = 1f }
                val err = silent(f)
                if (err != null) { problem = "${o.name} wasn't installed silently. Use Install next. ($err)"; main.post { manual = true }; break }
                main.post { Plugins.forget(o.pkg); Plugins.reload(app) }
            }
            main.post { busy = null; note = problem }
        }.start()
    }
}

@Composable
fun UpdatesTab(s: LauncherState) {
    val k = s.skin
    val ctx = s.ctx
    /** Installed versions change outside this window, so look again every couple of seconds. */
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        if (!Suite.checked && !SecureMode.on) Suite.check()
        while (true) { delay(2000); tick++ }
    }
    val rows = remember(tick, Suite.offers.toList(), Suite.busy) { Suite.offers.map { it to fitOf(Suite.installedCode(ctx, it.pkg), it.code) } }
    val updates = rows.filter { it.second == Fit.UPDATE }.map { it.first }
    val fresh = rows.filter { it.second == Fit.NEW }.map { it.first }
    val waiting = selfLast(rows.filter { (o, fit) -> o.file != null && fit == Fit.UPDATE || o.file != null && fit == Fit.NEW }.map { it.first }, ctx.packageName) { it.pkg }
    val byHand = ShizukuBridge.service == null || Suite.manual

    fun install(o: Offer) {
        val f = o.file ?: return
        Plugins.forget(o.pkg)
        Suite.note = Packages.installApk(s, f, silent = false)
    }

    Group(k, "RetroDesk and its apps") {
        if (Suite.from.isNotEmpty()) T(Suite.from, size = 12.sp, color = Pal.muted, maxLines = 1)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkinButton(k, "Check", enabled = Suite.busy == null) { Suite.check() }
            if (updates.isNotEmpty()) SkinButton(k, "Update all (${updates.size})", enabled = Suite.busy == null) { Suite.get(s, updates) }
            if (fresh.isNotEmpty()) SkinButton(k, "Get all (${fresh.size})", enabled = Suite.busy == null) { Suite.get(s, fresh) }
        }
        if (byHand && waiting.isNotEmpty() && Suite.busy == null) {
            T("Android asks about each one. Come back here after each.", size = 12.sp, color = Pal.muted)
            SkinButton(k, "Install next: ${waiting.first().name} (${waiting.size} left)") { install(waiting.first()) }
        }
        if (rows.isNotEmpty() && updates.isEmpty() && fresh.isEmpty()) T("Everything is up to date.", size = 13.sp)
        rows.forEach { (o, fit) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.weight(1f)) {
                    T(o.name, maxLines = 1)
                    T(
                        when (fit) {
                            Fit.NEW -> "${o.version}, not installed"
                            Fit.UPDATE -> "${Suite.installedName(ctx, o.pkg)} → ${o.version}"
                            Fit.CURRENT -> "${o.version}, up to date"
                            Fit.NEWER -> "You have a newer version (${Suite.installedName(ctx, o.pkg)})"
                        },
                        size = 11.sp, color = Pal.muted, maxLines = 1,
                    )
                }
                if (fit == Fit.NEW || fit == Fit.UPDATE) {
                    if (o.file != null && byHand) SmallButton(k, "Install") { install(o) }
                    else SmallButton(k, if (fit == Fit.NEW) "Get" else "Update") { Suite.get(s, listOf(o)) }
                } else if (Plugins.find(o.pkg) != null) SmallButton(k, "Open") { s.launch(PLUG_KEY + o.pkg) }
            }
        }
    }
}
