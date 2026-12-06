package dev.retrodesk.launcher

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File
import java.text.DateFormat
import java.util.Date

// ---------- Message box ----------
@Composable
fun MsgBox(s: LauncherState, w: Win) {
    val k = s.skin
    val d = s.dialogs[w.arg]
    if (d == null) { LaunchedEffect(Unit) { s.close(w) }; return }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(Glyphs.forMsg(d.icon), null, Modifier.size(34.dp))
                if (d.text.isNotEmpty()) T(d.text, Modifier.weight(1f).padding(top = 6.dp))
            }
            d.content?.invoke()
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            d.buttons.forEachIndexed { i, (label, action) ->
                SkinButton(k, label, Modifier.widthIn(min = if (d.buttons.size > 2) 84.dp else 96.dp)) { s.close(w); action() }
            }
        }
    }
}

/** Two-column property line used inside message boxes and property sheets. */
@Composable
fun PropLine(key: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        T(key, Modifier.weight(0.36f), color = Pal.muted, size = 13.sp)
        T(value, Modifier.weight(0.64f), size = 13.sp)
    }
}

// ---------- App Properties ----------
private class AppDetails(
    val pkg: String, val version: String, val installed: Long, val updated: Long, val apkBytes: Long,
    val target: Int, val min: Int, val installer: String?, val system: Boolean, val enabled: Boolean,
    val perms: List<Pair<String, Boolean>>,
)

@Suppress("DEPRECATION")
private fun readDetails(ctx: Context, pkg: String): AppDetails? = runCatching {
    val pm = ctx.packageManager
    val pi: PackageInfo = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
    val ai = pi.applicationInfo!!
    val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    val apk = (listOf(ai.sourceDir) + (ai.splitSourceDirs?.toList() ?: emptyList())).sumOf { p -> runCatching { File(p).length() }.getOrDefault(0L) }
    val installer = runCatching {
        if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName else pm.getInstallerPackageName(pkg)
    }.getOrNull()
    val names = pi.requestedPermissions.orEmpty()
    val flags = pi.requestedPermissionsFlags ?: IntArray(names.size)
    val perms = names.mapIndexed { i, n -> n to ((flags.getOrElse(i) { 0 } and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) }
        .sortedWith(compareBy<Pair<String, Boolean>>({ !it.second }, { it.first.substringAfterLast('.') }))
    AppDetails(
        pkg, "${pi.versionName ?: "?"} ($code)", pi.firstInstallTime, pi.lastUpdateTime, apk,
        ai.targetSdkVersion, if (Build.VERSION.SDK_INT >= 24) ai.minSdkVersion else 0,
        installer, (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0, ai.enabled, perms,
    )
}.getOrNull()

@Composable
fun AppProps(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    val app = s.repo.find(w.arg ?: "")
    if (app == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T("App not found", color = Pal.muted) }; return }
    val pkg = app.component.packageName
    val d = remember(pkg) { readDetails(ctx, pkg) }
    val df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Tabs(k, listOf("General", "Permissions"), w.tab) { w.tab = it }
        Column(Modifier.fillMaxWidth().weight(1f).panel(k).padding(10.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (d == null) { T("Details aren't available for this app.", color = Pal.muted); return@Column }
            if (w.tab == 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(app.icon, null, Modifier.size(44.dp))
                    Column {
                        T(app.label, bold = true, maxLines = 2)
                        T(pkg, color = Pal.muted, size = 12.sp, maxLines = 2)
                    }
                }
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Pal.outline))
                PropLine("Version", d.version)
                PropLine("Size", Files.size(d.apkBytes) + " (app files)")
                PropLine("Installed", df.format(Date(d.installed)))
                PropLine("Updated", df.format(Date(d.updated)))
                PropLine("Made for", "Android API ${d.target}" + if (d.min > 0) " (needs ${d.min}+)" else "")
                PropLine("Installed by", d.installer?.let { s.repo.byPackage(it)?.label ?: it } ?: "Unknown / sideloaded")
                PropLine("Type", (if (d.system) "System app" else "User app") + if (!d.enabled) ", disabled" else "")
                PropLine("Permissions", "${d.perms.count { it.second }} of ${d.perms.size} granted")
            } else {
                if (d.perms.isEmpty()) T("This app asks for no permissions.", color = Pal.muted)
                d.perms.forEach { (name, granted) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(if (granted) "✓" else "–", color = if (granted) Pal.ok else Pal.muted, bold = true)
                        Column(Modifier.weight(1f)) {
                            T(name.substringAfterLast('.').replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }, size = 13.sp, maxLines = 1)
                            T(name.substringBeforeLast('.', ""), color = Pal.muted, size = 10.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
            SkinButton(k, "Open") { s.launch(app.key) }
            SkinButton(k, "App info") { s.appInfo(app.key) }
            if (d != null && !d.system) SkinButton(k, "Uninstall") {
                s.openIntent(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
            }
        }
    }
}

// ---------- Task Manager ----------
private class RecentApp(val pkg: String, val label: String, val lastUsed: Long, val app: AppInfo?)

@Suppress("DEPRECATION")
fun hasUsageAccess(ctx: Context): Boolean = runCatching {
    val ops = ctx.getSystemService(AppOpsManager::class.java)!!
    val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
    else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
    mode == AppOpsManager.MODE_ALLOWED
}.getOrDefault(false)

private fun recentApps(ctx: Context, s: LauncherState): List<RecentApp> = runCatching {
    val usm = ctx.getSystemService(UsageStatsManager::class.java)!!
    val now = System.currentTimeMillis()
    usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 6 * 3600_000L, now)
        .filter { it.lastTimeUsed > now - 6 * 3600_000L && it.packageName != ctx.packageName }
        .groupBy { it.packageName }.map { (pkg, list) -> pkg to list.maxOf { it.lastTimeUsed } }
        .mapNotNull { (pkg, t) -> s.repo.byPackage(pkg)?.let { RecentApp(pkg, it.label, t, it) } }
        .sortedByDescending { it.lastUsed }
        .take(15)
}.getOrDefault(emptyList())

/** Average current CPU speed as a fraction of each core's maximum, from sysfs (where readable). */
private fun cpuLoad(): Float? = runCatching {
    val n = Runtime.getRuntime().availableProcessors()
    var sum = 0f; var count = 0
    for (i in 0 until n) {
        val base = "/sys/devices/system/cpu/cpu$i/cpufreq/"
        val cur = runCatching { File(base + "scaling_cur_freq").readText().trim().toFloat() }.getOrNull() ?: continue
        val max = runCatching { File(base + "cpuinfo_max_freq").readText().trim().toFloat() }.getOrNull() ?: continue
        if (max > 0) { sum += cur / max; count++ }
    }
    if (count == 0) null else sum / count
}.getOrNull()

private fun ago(t: Long): String {
    val m = (System.currentTimeMillis() - t) / 60000
    return when { m < 1 -> "just now"; m < 60 -> "$m min ago"; else -> "${m / 60} h ago" }
}

@Composable
fun TaskManager(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val cpu = remember { mutableStateListOf<Float>() }
    val mem = remember { mutableStateListOf<Float>() }
    val am = remember { ctx.getSystemService(ActivityManager::class.java) }
    var memInfo by remember { mutableStateOf(ActivityManager.MemoryInfo()) }
    LaunchedEffect(Unit) {
        while (true) {
            val mi = ActivityManager.MemoryInfo().also { runCatching { am?.getMemoryInfo(it) } }
            memInfo = mi
            if (mi.totalMem > 0) mem.add((mi.totalMem - mi.availMem).toFloat() / mi.totalMem)
            cpuLoad()?.let { cpu.add(it) }
            while (mem.size > 60) mem.removeAt(0)
            while (cpu.size > 60) cpu.removeAt(0)
            tick++
            delay(1000)
        }
    }
    val usage = remember(tick / 5) { hasUsageAccess(ctx) }
    val recent = remember(tick / 5, usage) { if (usage) recentApps(ctx, s) else emptyList() }

    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Tabs(k, listOf("Applications", "Processes", "Performance"), w.tab) { w.tab = it }
        Column(Modifier.fillMaxWidth().weight(1f).panel(k).padding(8.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (w.tab == 0) {
                T("RetroDesk windows", bold = true, size = 13.sp)
                val wins = s.windows.filter { it !== w && !it.kind.dialog }
                if (wins.isEmpty()) T("None open", color = Pal.muted, size = 13.sp)
                wins.forEach { win ->
                    TaskRow(s, Glyphs.forBuiltin(win.kind), null, s.title(win), if (win.min) "Minimized" else "Running",
                        onSwitch = { s.restore(win) }, onEnd = { s.close(win) })
                }
                SkinButton(k, "New task…") { s.open(Builtin.RUN) }
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Pal.outline))
                T("Recently used apps", bold = true, size = 13.sp)
                if (!usage) {
                    T("Task Manager needs Usage access to list recent apps.", color = Pal.muted, size = 13.sp)
                    SkinButton(k, "Allow usage access") { s.openIntent(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                } else if (recent.isEmpty()) T("No apps used in the last 6 hours", color = Pal.muted, size = 13.sp)
                recent.forEach { r ->
                    TaskRow(s, null, r.app, r.label, ago(r.lastUsed),
                        onSwitch = { r.app?.let { s.launch(it.key) } },
                        onEnd = { endApp(ctx, r.pkg, shizukuReady()) },
                        onProps = r.app?.let { a -> { s.appProps(a.key) } })
                }
            } else if (w.tab == 1) {
                ProcessesTab(s)
            } else {
                Graph(k, "CPU speed", cpu, Pal.graphCpu, cpu.lastOrNull()?.let { "${(it * 100).toInt()}%" } ?: "n/a")
                Graph(k, "Memory", mem, Pal.graphMem, mem.lastOrNull()?.let { "${(it * 100).toInt()}%" } ?: "n/a")
                val up = SystemClock.elapsedRealtime() / 1000
                PropLine("Physical memory", "%.1f GB".format(memInfo.totalMem / 1073741824.0))
                PropLine("Available", "%.1f GB".format(memInfo.availMem / 1073741824.0) + if (memInfo.lowMemory) " (low!)" else "")
                PropLine("Processors", "${Runtime.getRuntime().availableProcessors()}")
                PropLine("Up time", "%d:%02d:%02d".format(up / 3600, (up % 3600) / 60, up % 60))
                PropLine("Windows open", "${s.windows.size}")
                PerfExtras(s)
                if (cpu.isEmpty()) T("This phone hides CPU speed from apps.", color = Pal.muted, size = 12.sp)
            }
        }
        T("Memory: ${(mem.lastOrNull()?.times(100))?.toInt() ?: 0}%   ·   Windows: ${s.windows.size}", size = 12.sp, color = Pal.muted)
    }
}

@Composable
private fun TaskRow(
    s: LauncherState, glyph: androidx.compose.ui.graphics.vector.ImageVector?, app: AppInfo?,
    name: String, status: String, onSwitch: () -> Unit, onEnd: () -> Unit, onProps: (() -> Unit)? = null,
) {
    val k = s.skin
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            app != null -> Image(app.icon, null, Modifier.size(24.dp))
            glyph != null -> Image(glyph, null, Modifier.size(24.dp))
        }
        Pressable(Modifier.weight(1f), onClick = onSwitch, onLongClick = onProps) {
            Column {
                T(name, maxLines = 1, size = 14.sp)
                T(status, color = Pal.muted, size = 11.sp, maxLines = 1)
            }
        }
        SmallButton(k, "Switch") { onSwitch() }
        SmallButton(k, "End") { onEnd() }
    }
}

/** The classic green-on-black history graph with a grid. */
@Composable
private fun Graph(k: SkinKind, label: String, values: List<Float>, color: Color, now: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth()) {
            T(label, Modifier.weight(1f), bold = true, size = 13.sp)
            T(now, size = 13.sp)
        }
        Canvas(Modifier.fillMaxWidth().height(90.dp).background(Pal.graphScreen)) {
            val grid = Pal.graphGrid
            val step = 12.dp.toPx()
            var x = size.width; while (x > 0) { drawLine(grid, Offset(x, 0f), Offset(x, size.height), 1f); x -= step }
            var y = 0f; while (y < size.height) { drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f); y += step }
            if (values.size >= 2) {
                val dx = size.width / 59f
                val path = Path()
                values.forEachIndexed { i, v ->
                    val px = size.width - (values.size - 1 - i) * dx
                    val py = size.height - v.coerceIn(0f, 1f) * (size.height - 2f) - 1f
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(path, color, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}
