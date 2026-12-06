package dev.retrodesk.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableStateOf

private fun isSystemApp(ctx: Context, pkg: String): Boolean = runCatching {
    (ctx.packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM) != 0
}.getOrDefault(false)

/** Control Panel → Apps: manage installed Android apps and RetroDesk's own programs, in separate sections. */
@Composable
fun AppsTab(s: LauncherState) {
    val k = s.skin
    val ctx = LocalContext.current
    var filter by remember { mutableIntStateOf(1) }
    val apps = s.repo.apps.filter { a ->
        val sys = isSystemApp(ctx, a.component.packageName)
        when (filter) { 1 -> !sys; 2 -> sys; else -> true }
    }.sortedBy { it.label.lowercase() }

    Group(k, "Android apps") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallButton(k, listOf("All", "Installed", "System")[filter]) { filter = (filter + 1) % 3 }
            T("${apps.size} app(s)", Modifier.weight(1f), size = 12.sp, color = Pal.muted)
        }
        if (apps.isEmpty()) T("Nothing here", Modifier.padding(6.dp), color = Pal.muted, size = 13.sp)
        apps.forEach { a -> AppRow(s, ctx, a) }
    }
    Group(k, "RetroDesk programs") {
        T("These can't be uninstalled. Choose where each one shows up.", Modifier.padding(horizontal = 6.dp, vertical = 4.dp), size = 12.sp, color = Pal.muted)
        s.retroPrograms().forEach { key ->
            var rc by remember { mutableStateOf<LayoutCoordinates?>(null) }
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).onGloballyPositioned { rc = it }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EntryIcon(s, key, 24.dp)
                    T(s.label(key), maxLines = 1, size = 14.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val onDesk = s.desk.any { it.key == key }
                    SmallButton(k, (if (onDesk) "✓ " else "") + "Desktop") {
                        if (onDesk) { if (key != Builtin.BIN.key) s.removeFromDesktop(key) } else s.addToDesktop(key)
                    }
                    SmallButton(k, (if (key in s.pinned) "✓ " else "") + "Start") { s.togglePin(key) }
                    SmallButton(k, (if (key in s.quick) "✓ " else "") + "Quick") { s.toggleQuick(key) }
                    SmallButton(k, "⋯") {
                        val c = rc
                        val pt = c?.localToRoot(Offset(c.size.width * 0.8f, c.size.height * 0.7f)) ?: Offset(300f, 300f)
                        retroMenu(s, key, pt)
                    }
                }
            }
        }
    }
}

/** The ⋯ menu for a RetroDesk program: Open, Properties, Force stop (closes every window of it). */
private fun retroMenu(s: LauncherState, key: String, at: Offset) {
    val b = Builtin.of(key) ?: return
    val open = s.windows.filter { it.kind == b }
    s.menu = MenuSpec(at.x, at.y, listOf(
        MenuItem("Open", bold = true) { s.launch(key) },
        MenuItem("Properties") {
            s.msgBox(DialogSpec(
                b.label + " Properties", MsgIcon.INFO, "", height = 300f,
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Image(Glyphs.forBuiltin(b), null, Modifier.size(32.dp))
                            T(b.label, bold = true, maxLines = 2)
                        }
                        PropLine("Type", "RetroDesk program")
                        PropLine("Windows", "${s.windows.count { it.kind == b }} open")
                        PropLine("Several windows", if (b.multi) "Yes" else "No")
                        PropLine("On desktop", if (s.desk.any { it.key == key }) "Yes" else "No")
                        PropLine("Pinned to Start", if (key in s.pinned) "Yes" else "No")
                        PropLine("Quick Launch", if (key in s.quick) "Yes" else "No")
                    }
                },
            ))
        },
        MenuItem("-"),
        MenuItem("Force stop", enabled = open.isNotEmpty()) { open.toList().forEach { s.close(it) } },
    ))
}

@Composable
private fun AppRow(s: LauncherState, ctx: Context, a: AppInfo) {
    val k = s.skin
    val pkg = a.component.packageName
    val sys = remember(pkg) { isSystemApp(ctx, pkg) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val ready = shizukuReady()
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).onGloballyPositioned { coords = it },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Image(a.icon, null, Modifier.size(28.dp))
        Column(Modifier.weight(1f)) {
            T(a.label, maxLines = 1, size = 14.sp)
            T(pkg, maxLines = 1, size = 11.sp, color = Pal.muted)
        }
        if (!sys) SmallButton(k, "Uninstall") {
            s.openIntent(Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:$pkg")))
        } else if (ready) SmallButton(k, "Disable") {
            s.msgBox(DialogSpec(
                "Disable ${a.label}?", MsgIcon.WARNING,
                "This is a system app. Disabling it can break things; you can turn it back on in Android's app settings.",
                listOf("Yes" to { Thread { privSh("pm disable-user --user 0 $pkg"); s.repo.reload() }.start() }, "No" to {}),
            ))
        }
        SmallButton(k, "⋯") {
            val c = coords
            val p = c?.localToRoot(Offset(c.size.width * 0.6f, c.size.height * 0.5f)) ?: Offset(100f, 100f)
            s.menu = MenuSpec(p.x, p.y, buildList {
                add(MenuItem("Open", bold = true) { s.launch(a.key) })
                add(MenuItem("App info") { s.appInfo(a.key) })
                add(MenuItem("Properties") { s.appProps(a.key) })
                if (ready) add(MenuItem("Force stop") { endApp(ctx, pkg, true) })
                add(MenuItem("-"))
                val onDesk = s.desk.any { it.key == a.key }
                add(MenuItem(if (onDesk) "Remove from desktop" else "Add to desktop") { if (onDesk) s.removeFromDesktop(a.key) else s.addToDesktop(a.key) })
                add(MenuItem(if (a.key in s.pinned) "Unpin from Start" else "Pin to Start") { s.togglePin(a.key) })
                add(MenuItem(if (a.key in s.quick) "Remove from Quick Launch" else "Add to Quick Launch") { s.toggleQuick(a.key) })
                if (!sys) {
                    add(MenuItem("-"))
                    add(MenuItem("Uninstall") { s.openIntent(Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:$pkg"))) })
                }
            })
        }
    }
}
