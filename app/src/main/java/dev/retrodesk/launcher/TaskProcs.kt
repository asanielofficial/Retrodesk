package dev.retrodesk.launcher

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** One running process, as `ps` lists it. */
class Proc(val pid: Int, val user: String, val rssKb: Long, val name: String) {
    val pkg get() = name.substringBefore(':')
    val part get() = if (':' in name) name.substringAfter(':') else ""
}

fun shizukuReady() = ShizukuBridge.status == ShizukuBridge.Status.READY && ShizukuBridge.service != null

/** Runs a command as the shell user when Shizuku is up, else as RetroDesk itself. */
fun privSh(cmd: String): String {
    val svc = ShizukuBridge.service
    return if (svc != null) runCatching { svc.exec(cmd) }.getOrElse { "error: ${it.message}" } else runShell(cmd)
}

fun readProcs(): List<Proc> = privSh("ps -A -o PID,USER,RSS,NAME").lineSequence().drop(1).mapNotNull { l ->
    val p = l.trim().split(Regex("\\s+"), 4)
    if (p.size < 4) return@mapNotNull null
    val pid = p[0].toIntOrNull() ?: return@mapNotNull null
    Proc(pid, p[1], p[2].toLongOrNull() ?: 0L, p[3])
}.toList()

/** Per-core busy fractions between two reads of /proc/stat (index 0 is all cores), or null if it can't be read. */
private fun readStat(): List<LongArray>? {
    val out = privSh("cat /proc/stat")
    val rows = out.lineSequence().filter { it.startsWith("cpu") }.map { l ->
        val f = l.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }.take(8)
        // [total, idle]
        longArrayOf(f.sum(), f.getOrElse(3) { 0L } + f.getOrElse(4) { 0L })
    }.toList()
    return rows.ifEmpty { null }
}

private fun mb(kb: Long) = if (kb >= 1048576) "%.1f GB".format(kb / 1048576.0) else "%d MB".format(kb / 1024)

@Composable
fun ProcessesTab(s: LauncherState) {
    val k = s.skin
    val ctx = LocalContext.current
    var procs by remember { mutableStateOf<List<Proc>>(emptyList()) }
    var sort by remember { mutableIntStateOf(0) }
    var appsOnly by remember { mutableStateOf(true) }
    val ready = shizukuReady()
    LaunchedEffect(Unit) {
        while (true) {
            procs = withContext(Dispatchers.IO) { readProcs() }
            delay(3000)
        }
    }
    val shown = procs.filter { !appsOnly || s.repo.byPackage(it.pkg) != null }.let { l ->
        when (sort) { 0 -> l.sortedByDescending { it.rssKb }; 1 -> l.sortedBy { s.repo.byPackage(it.pkg)?.label?.lowercase() ?: it.name.lowercase() }; else -> l.sortedBy { it.pid } }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        SmallButton(k, listOf("By memory", "By name", "By PID")[sort]) { sort = (sort + 1) % 3 }
        SmallButton(k, if (appsOnly) "Apps only" else "All processes") { appsOnly = !appsOnly }
        T("${shown.size} · ${mb(shown.sumOf { it.rssKb })}", Modifier.weight(1f), size = 12.sp, color = Pal.muted, align = androidx.compose.ui.text.style.TextAlign.End)
    }
    if (!ready) T("Without Shizuku only RetroDesk's own processes are visible, and End uses Android's gentle kill.", size = 12.sp, color = Pal.muted)
    if (shown.isEmpty()) T("Nothing to show", color = Pal.muted, size = 13.sp)
    shown.forEach { p ->
        val app = s.repo.byPackage(p.pkg)
        val own = p.pkg == ctx.packageName
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (app != null) Image(app.icon, null, Modifier.size(24.dp)) else Image(Glyphs.cmd, null, Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                T((app?.label ?: p.name) + if (p.part.isNotEmpty() && app != null) " (${p.part})" else "", maxLines = 1, size = 14.sp)
                T("PID ${p.pid} · ${mb(p.rssKb)} · ${p.user}", color = Pal.muted, size = 11.sp, maxLines = 1)
            }
            if (app != null && !own) SmallButton(k, "End") {
                endApp(ctx, p.pkg, ready)
                procs = procs.filter { it.pkg != p.pkg }
            }
        }
    }
}

/** Stops an app: force-stop under Shizuku, else a background kill. */
fun endApp(ctx: Context, pkg: String, privileged: Boolean) {
    if (privileged) Thread { privSh("am force-stop $pkg") }.start()
    else runCatching { ctx.getSystemService(ActivityManager::class.java)?.killBackgroundProcesses(pkg) }
}

/** Per-core load (needs Shizuku to read /proc/stat), battery and storage, for the Performance tab. */
@Composable
fun PerfExtras(s: LauncherState) {
    val k = s.skin
    val ctx = LocalContext.current
    var cores by remember { mutableStateOf<List<Float>>(emptyList()) }
    var battery by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        var prev: List<LongArray>? = null
        while (true) {
            val cur = withContext(Dispatchers.IO) { if (shizukuReady()) readStat() else null }
            val p = prev
            if (cur != null && p != null && p.size == cur.size) {
                cores = cur.indices.drop(1).map { i ->
                    val dt = (cur[i][0] - p[i][0]).toFloat(); val di = (cur[i][1] - p[i][1]).toFloat()
                    if (dt <= 0f) 0f else (1f - di / dt).coerceIn(0f, 1f)
                }
            }
            prev = cur
            val b = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (b != null) {
                val lvl = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val sc = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val t = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
                val chg = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                battery = "${if (sc > 0) lvl * 100 / sc else lvl}%" + (if (chg) ", charging" else "") + ", %.1f°C".format(t)
            }
            delay(1000)
        }
    }
    if (cores.isNotEmpty()) {
        T("Cores", bold = true, size = 13.sp)
        Canvas(Modifier.fillMaxWidth().height(60.dp).background(Pal.graphScreen)) {
            val n = cores.size; val gap = 4.dp.toPx(); val bw = (size.width - gap * (n + 1)) / n
            cores.forEachIndexed { i, v ->
                val h = (size.height - 4f) * v
                drawRect(Pal.graphCpu, Offset(gap + i * (bw + gap), size.height - 2f - h), Size(bw, h))
            }
        }
    } else T("Per-core load needs Shizuku.", color = Pal.muted, size = 12.sp)
    val st = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
    if (st != null) PropLine("Storage", "%.1f of %.1f GB free".format(st.availableBytes / 1.0737e9, st.totalBytes / 1.0737e9))
    if (battery.isNotEmpty()) PropLine("Battery", battery)
}
