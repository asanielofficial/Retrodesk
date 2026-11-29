package dev.retrodesk.launcher

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@Composable
fun WindowContent(s: LauncherState, w: Win) {
    when (w.kind) {
        Builtin.MY_PHONE -> MyPhone(s, w)
        Builtin.BIN -> RecycleBin(s)
        Builtin.NOTEPAD -> Notepad(s)
        Builtin.CALC -> Calculator(s.skin)
        Builtin.DISPLAY -> DisplayProps(s, w)
        Builtin.CALENDAR -> DateTime(s, w)
        Builtin.NOTIFY -> Notifications(s, w)
        Builtin.SEARCH -> Search(s, w)
        Builtin.EXPLORER -> Explorer(s, w)
        Builtin.FOLDER -> FolderView(s, w)
        Builtin.GADGETS -> GadgetPicker(s, w)
        Builtin.RENAME -> RenameDialog(s, w)
        Builtin.MSGBOX -> MsgBox(s, w)
        Builtin.IMAGES -> ImageViewer(s, w)
        Builtin.MEDIA -> MediaPlayerWin(s, w)
        Builtin.NOTIFDETAIL -> NotifDetail(s, w)
        Builtin.APPPROPS -> AppProps(s, w)
        Builtin.TASKMGR -> TaskManager(s, w)
        Builtin.SHUTDOWN -> ShutDown(s, w)
    }
}

@Composable
private fun Pad(scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
private fun Section(k: SkinKind, title: String) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        T(title, bold = true, color = if (k == SkinKind.LUNA) Color(0xFF0046D5) else Color.Black)
        Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(1.dp).background(Pal.edge(k)))
    }
}

private fun gb(bytes: Long) = "%.1f GB".format(bytes / 1_000_000_000.0)

// ---------- My Phone ----------
/** System Properties: General, Hardware and Storage tabs. */
@Composable
private fun MyPhone(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    // Refresh live numbers (RAM, battery, uptime) every few seconds while the window is open.
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { delay(3000); tick++ } }
    val info = remember(tick) { PhoneInfo.read(ctx, s) }
    Pad {
        Tabs(k, listOf("General", "Hardware", "Storage"), w.tab) { w.tab = it }
        Column(Modifier.fillMaxWidth().panel(k).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (w.tab) {
                0 -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Image(Glyphs.myPhone, null, Modifier.size(56.dp))
                        Column {
                            T(info.device, bold = true, maxLines = 2)
                            T(info.manufacturer, color = Pal.muted(k), size = 13.sp)
                        }
                    }
                    Section(k, "System")
                    KV("Android", info.android)
                    KV("Security patch", info.patch)
                    KV("Build", info.build)
                    KV("Kernel", info.kernel)
                    KV("Up time", info.uptime)
                    Section(k, "Software")
                    KV("Apps", "${s.repo.apps.size} installed")
                    KV("Launcher", "RetroDesk ${info.launcher}")
                }
                1 -> {
                    Section(k, "Processor")
                    KV("Chip", info.chip)
                    KV("Cores", info.cores)
                    KV("Architecture", info.abi)
                    Section(k, "Memory")
                    UsageBar(k, info.ramUsed)
                    KV("RAM", info.ram)
                    Section(k, "Display")
                    KV("Resolution", info.resolution)
                    KV("Density", info.density)
                    KV("Refresh rate", info.refresh)
                    Section(k, "Battery")
                    KV("Charge", info.battery)
                    KV("Health", info.health)
                    KV("Temperature", info.temp)
                    KV("Voltage", info.voltage)
                    KV("Type", info.tech)
                    Section(k, "Network")
                    KV("Connection", info.network)
                    KV("IP address", info.ip)
                }
                else -> {
                    val internal = remember { runCatching { StatFs(Environment.getExternalStorageDirectory().path) }.getOrNull() }
                    val sdDir = remember { ctx.getExternalFilesDirs(null).drop(1).firstOrNull { it != null }?.path?.substringBefore("/Android/") }
                    val sd = remember(sdDir) { sdDir?.let { runCatching { StatFs(it) }.getOrNull() } }
                    internal?.let { Drive(s, Glyphs.drive, "Internal storage (C:)", it) { s.openExplorer(Environment.getExternalStorageDirectory().path) } }
                    sd?.let { Drive(s, Glyphs.sd, "SD card (D:)", it) { s.openExplorer(sdDir) } }
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        SkinButton(k, "Open Explorer") { s.openExplorer(null) }
                        SkinButton(k, "Storage settings") { s.openIntent(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Drive(s: LauncherState, icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, st: StatFs, onClick: () -> Unit) {
    val total = st.totalBytes; val used = total - st.availableBytes
    Pressable(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(icon, null, Modifier.size(34.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                T(name, bold = true, maxLines = 1)
                UsageBar(s.skin, if (total > 0) used.toFloat() / total else 0f)
                T("${gb(used)} used of ${gb(total)}", color = Pal.muted(s.skin), size = 12.sp)
            }
        }
    }
}

@Composable
private fun KV(key: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        T(key, Modifier.weight(0.35f), color = Color(0xFF555555))
        T(value, Modifier.weight(0.65f))
    }
}

// ---------- Recycle Bin ----------
@Composable
private fun RecycleBin(s: LauncherState) {
    val k = s.skin
    if (s.bin.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T("Empty", color = Pal.muted(k)) }
        return
    }
    Pad {
        Column(Modifier.fillMaxWidth().field(k).padding(4.dp)) {
            s.bin.toList().forEach { key ->
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EntryIcon(s, key, 24.dp)
                    T(s.label(key), Modifier.weight(1f), maxLines = 1)
                    SkinButton(k, "Restore") { s.restoreFromBin(key) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { SkinButton(k, "Empty") { s.emptyBin() } }
    }
}

// ---------- Notepad ----------
@Composable
private fun Notepad(s: LauncherState) {
    val k = s.skin
    var tv by remember(s.noteRev) { mutableStateOf(TextFieldValue(s.notes, TextRange(0))) }
    var find by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    fun set(v: TextFieldValue) { tv = v; s.saveNotes(v.text) }
    /** Replace the selection (or insert at the cursor), as Notepad's Paste and F5 did. */
    fun insert(text: String) {
        val a = tv.selection.min; val b = tv.selection.max
        set(TextFieldValue(tv.text.substring(0, a) + text + tv.text.substring(b), TextRange(a + text.length)))
    }
    fun findNext(q: String) {
        if (q.isEmpty()) return
        var i = tv.text.indexOf(q, tv.selection.max, ignoreCase = true)
        if (i < 0) i = tv.text.indexOf(q, 0, ignoreCase = true)
        if (i < 0) status = "Cannot find \u201C$q\u201D" else { tv = tv.copy(selection = TextRange(i, i + q.length)); status = null }
    }
    fun save() { if (s.noteUri == null || !s.noteSave()) s.noteSaveAs() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
            MenuBarItem(s, "File") {
                listOf(
                    MenuItem("New") { s.noteNew() },
                    MenuItem("Open…") { s.noteOpenPicker() },
                    MenuItem("Save", bold = true) { save() },
                    MenuItem("Save As…") { s.noteSaveAs() },
                    MenuItem("-"),
                    MenuItem("Send to…", enabled = tv.text.isNotBlank()) { s.shareText(tv.text) },
                )
            }
            MenuBarItem(s, "Edit") {
                val hasSel = !tv.selection.collapsed
                listOf(
                    MenuItem("Cut", enabled = hasSel) { s.copyText(tv.text.substring(tv.selection.min, tv.selection.max)); insert("") },
                    MenuItem("Copy", enabled = hasSel) { s.copyText(tv.text.substring(tv.selection.min, tv.selection.max)) },
                    MenuItem("Paste") { s.pasteText()?.let { insert(it) } },
                    MenuItem("Delete", enabled = hasSel) { insert("") },
                    MenuItem("-"),
                    MenuItem("Find…") { find = find ?: "" },
                    MenuItem("Select All") { tv = tv.copy(selection = TextRange(0, tv.text.length)) },
                    MenuItem("Time/Date") { insert(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())) },
                )
            }
            MenuBarItem(s, "Format") {
                listOf(
                    MenuItem((if (s.noteWrap) "✓ " else "   ") + "Word Wrap") { s.noteWrap = !s.noteWrap },
                    MenuItem("   Larger text", enabled = s.noteFont < 28f) { s.noteFont += 2f },
                    MenuItem("   Smaller text", enabled = s.noteFont > 9f) { s.noteFont -= 2f },
                )
            }
        }
        // Find bar.
        find?.let { q ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicTextField(
                    value = q, onValueChange = { find = it; status = null }, singleLine = true,
                    modifier = Modifier.weight(1f).height(32.dp).field(k).padding(horizontal = 6.dp, vertical = 7.dp),
                    textStyle = TextStyle(fontSize = 14.sp, color = Color.Black),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { findNext(q) }),
                )
                SkinButton(k, "Find next") { findNext(q) }
                Pressable(onClick = { find = null; status = null }) { Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { T("✕") } }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(2.dp).field(k)) {
            val hs = rememberScrollState()
            BasicTextField(
                value = tv,
                onValueChange = { set(it) },
                modifier = Modifier.fillMaxSize()
                    .then(if (s.noteWrap) Modifier else Modifier.horizontalScroll(hs).widthIn(min = maxWidth))
                    .padding(8.dp),
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = s.noteFont.sp, color = Color.Black),
            )
        }
        // Status bar: line and column, like Notepad's.
        val pos = tv.selection.start
        val before = tv.text.substring(0, pos.coerceIn(0, tv.text.length))
        val ln = before.count { it == '\n' } + 1
        val col = pos - (before.lastIndexOf('\n') + 1) + 1
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp)) {
            T(status ?: "${tv.text.length} chars", Modifier.weight(1f), size = 12.sp, color = Pal.muted(k), maxLines = 1)
            T("Ln $ln, Col $col", size = 12.sp, color = Pal.muted(k))
        }
    }
}

/** A window menu-bar label (File, Edit…) that drops its menu just below itself. */
@Composable
fun MenuBarItem(s: LauncherState, label: String, items: () -> List<MenuItem>) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Pressable(
        Modifier.onGloballyPositioned { coords = it },
        onClick = {
            coords?.let { c ->
                val p = c.localToRoot(Offset(0f, c.size.height.toFloat()))
                s.menu = MenuSpec(p.x, p.y, items())
            }
        },
    ) { p ->
        val hl = when {
            !p -> Modifier
            s.skin == SkinKind.CLASSIC -> Modifier.background(Pal.navy)
            else -> Modifier.background(Pal.sel(s.skin))
        }
        T(label, hl.padding(horizontal = 10.dp, vertical = 6.dp), color = if (p) Color.White else Color.Black, size = 14.sp)
    }
}

// ---------- Calculator ----------
@Composable
private fun Calculator(k: SkinKind) {
    var cur by remember { mutableStateOf("0") }
    var acc by remember { mutableStateOf<Double?>(null) }
    var op by remember { mutableStateOf<String?>(null) }
    var fresh by remember { mutableStateOf(true) }

    fun compute() {
        val x = cur.toDoubleOrNull() ?: return
        val a = acc ?: x
        val r = when (op) { "+" -> a + x; "−" -> a - x; "×" -> a * x; "÷" -> if (x == 0.0) Double.NaN else a / x; else -> x }
        cur = if (r.isFinite()) r.toBigDecimal().round(java.math.MathContext(12)).stripTrailingZeros().toPlainString() else "Cannot divide by zero"
        acc = r
    }
    fun press(key: String) {
        when {
            key.length == 1 && (key[0].isDigit() || key == ".") -> {
                if (fresh || cur.toDoubleOrNull() == null) { cur = if (key == ".") "0." else key; fresh = false }
                else if (!(key == "." && "." in cur)) cur = if (cur == "0" && key != ".") key else cur + key
            }
            key in listOf("+", "−", "×", "÷") -> { if (op != null && !fresh) compute(); acc = cur.toDoubleOrNull(); op = key; fresh = true }
            key == "=" -> if (op != null) { compute(); op = null; fresh = true }
            key == "C" -> { cur = "0"; acc = null; op = null; fresh = true }
            key == "CE" -> { cur = "0"; fresh = true }
            key == "←" -> if (!fresh) cur = if (cur.length > 1) cur.dropLast(1) else "0"
            key == "±" -> if ((cur.toDoubleOrNull() ?: 0.0) != 0.0) cur = if (cur.startsWith("-")) cur.drop(1) else "-$cur"
        }
    }
    val keys = listOf("C", "CE", "←", "÷", "7", "8", "9", "×", "4", "5", "6", "−", "1", "2", "3", "+", "±", "0", ".", "=")
    Pad(scroll = false) {
        Box(Modifier.fillMaxWidth().height(48.dp).field(k).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterEnd) {
            T(cur, size = 24.sp, maxLines = 1)
        }
        keys.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { key ->
                    val isOp = key in listOf("÷", "×", "−", "+", "=")
                    Pressable(Modifier.weight(1f).fillMaxSize(), onClick = { press(key) }) { p ->
                        Box(Modifier.fillMaxSize().skinButton(k, p), contentAlignment = Alignment.Center) {
                            T(key, size = 17.sp, bold = isOp, color = if (isOp) Color(0xFFB00000) else Color.Black)
                        }
                    }
                }
            }
        }
    }
}

// ---------- Display Properties (Control Panel) ----------
@Composable
private fun DisplayProps(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    Pad {
        Tabs(k, listOf("Theme", "Desktop", "Behavior", "System"), w.tab) { w.tab = it }
        Column(Modifier.fillMaxWidth().panel(k).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (w.tab) {
                0 -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkinKind.entries.forEach { sk ->
                        val on = sk == s.skin
                        Pressable(Modifier.weight(1f), onClick = { s.skin = sk; s.saveSettings() }) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ThemeThumb(sk, Modifier.fillMaxWidth().aspectRatio(0.78f).then(if (on) Modifier.border(2.dp, Pal.sel(k)) else Modifier).padding(3.dp))
                                T(
                                    sk.name.lowercase().replaceFirstChar { it.uppercase() },
                                    if (on) Modifier.background(Pal.sel(k)).padding(horizontal = 4.dp) else Modifier.padding(horizontal = 4.dp),
                                    color = if (on) Color.White else Color.Black, size = 13.sp,
                                )
                            }
                        }
                    }
                }
                1 -> {
                    Group(k, "Wallpaper") {
                        Column(Modifier.fillMaxWidth().field(k).padding(2.dp)) {
                            WALLS.forEach { (id, label) ->
                                val on = s.wall == id
                                Pressable(Modifier.fillMaxWidth(), onClick = { s.wall = id; s.saveSettings() }) {
                                    Row(
                                        Modifier.fillMaxWidth().then(if (on) Modifier.background(Pal.sel(k)) else Modifier).padding(horizontal = 8.dp).height(38.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Wallpaper(s.skin, id, Modifier.size(26.dp, 18.dp).border(1.dp, Color.Black), preview = true)
                                        T(label, color = if (on) Color.White else Color.Black)
                                    }
                                }
                            }
                        }
                        if (s.wall == SYSTEM_WALL) Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
                            SkinButton(k, "Change…") {
                                s.openIntent(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Set wallpaper"))
                            }
                        }
                    }
                    Group(k, "Icon size") {
                        Choice(k, "Large, 4 per row", s.iconLarge, radio = true) { s.iconLarge = true; s.saveSettings(); s.normalize() }
                        Choice(k, "Small, 5 per row", !s.iconLarge, radio = true) { s.iconLarge = false; s.saveSettings(); s.normalize() }
                    }
                }
                2 -> {
                    Group(k, "Open desktop icons with") {
                        Choice(k, "One tap", !s.tapDouble, radio = true) { s.tapDouble = false; s.saveSettings() }
                        Choice(k, "Double tap", s.tapDouble, radio = true) { s.tapDouble = true; s.saveSettings() }
                    }
                    Group(k, "Taskbar") {
                        Choice(k, "Tray and clock in the top bar", s.topBar, radio = false) { s.topBar = !s.topBar; s.saveSettings() }
                        Choice(k, "Show seconds", s.seconds, radio = false) { s.seconds = !s.seconds; s.saveSettings() }
                        Choice(k, "Notification icons", s.trayIcons, radio = false) { s.trayIcons = !s.trayIcons; s.saveSettings() }
                    }
                    Group(k, "Icons") {
                        Choice(k, "Pixel-crisp icons (32×32)", s.pixelIcons, radio = false) { s.pixelIcons = !s.pixelIcons; s.saveSettings() }
                    }
                }
                else -> SystemTab(s, ctx)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { SkinButton(k, "OK") { s.close(w) } }
    }
}

/** Mini preview of a skin: wallpaper, a window and a taskbar. */
/** Control Panel → System: RetroDesk's own Android settings, permissions, shortcuts and backup. */
@Composable
private fun SystemTab(s: LauncherState, ctx: android.content.Context) {
    val k = s.skin
    val pkg = android.net.Uri.parse("package:" + ctx.packageName)
    Group(k, "RetroDesk") {
        LinkRow(s, Glyphs.gear, "App settings", "Permissions, storage, notifications") {
            s.openIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
        }
        LinkRow(s, Glyphs.myPhone, "Default home app", "Choose which launcher Home opens") { s.openIntent(Intent(Settings.ACTION_HOME_SETTINGS)) }
    }
    Group(k, "Access") {
        AccessRow(s, "Notifications in the tray", s.notifAccess) { s.openNotifAccess() }
        AccessRow(s, "Files for File Explorer", s.filesAccess) { s.requestFilesAccess() }
        AccessRow(s, "Usage access (app windows on the taskbar)", s.usageOk) { s.openIntent(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
    }
    Group(k, "App windows") {
        Choice(k, "Open Android apps in windows", s.appWindows, radio = false) { s.appWindows = !s.appWindows; s.saveSettings() }
        val dev = remember(s.freeformOk) { Freeform.devOption(ctx) }
        val resizable = remember(s.freeformOk) { Freeform.forceResizable(ctx) }
        T(
            when {
                s.freeformOk && resizable -> "Freeform windows are on."
                s.freeformOk -> "Freeform windows are on. Turn on \u201CForce activities to be resizable\u201D too, or some apps will still open full screen."
                dev -> "Freeform is switched on but needs a restart of the phone."
                else -> "This phone needs freeform windows switched on. In Developer options, turn on \u201CEnable freeform windows\u201D and \u201CForce activities to be resizable\u201D, then restart the phone."
            },
            Modifier.padding(horizontal = 6.dp, vertical = 4.dp), size = 12.sp, color = Pal.muted(k),
        )
        if (!s.freeformOk || !resizable) {
            LinkRow(s, Glyphs.gear, "Developer options", "Not listed? Tap Build number 7 times in About phone") {
                runCatching {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { s.openIntent(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }
            }
        }
    }
    Group(k, "Android shortcuts") {
        LinkRow(s, Glyphs.gear, "All settings", null) { s.openIntent(Intent(Settings.ACTION_SETTINGS)) }
        LinkRow(s, Glyphs.gear, "Wi-Fi", null) { s.openIntent(Intent(Settings.ACTION_WIFI_SETTINGS)) }
        LinkRow(s, Glyphs.gear, "Bluetooth", null) { s.openIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        LinkRow(s, Glyphs.gear, "Display", null) { s.openIntent(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }
        LinkRow(s, Glyphs.gear, "Sound", null) { s.openIntent(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        LinkRow(s, Glyphs.gear, "Battery", null) { s.openIntent(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
        LinkRow(s, Glyphs.gear, "Apps", null) { s.openIntent(Intent(Settings.ACTION_APPLICATION_SETTINGS)) }
    }
    Group(k, "Layout and backup") {
        LinkRow(s, Glyphs.folder, "Arrange desktop icons", null) { s.arrange() }
        LinkRow(s, Glyphs.drive, "Back up settings…", "Desktop, folders, Start menu and options to a file") { s.backupSettings() }
        LinkRow(s, Glyphs.drive, "Restore settings…", "From a RetroDesk backup file") {
            s.restoreSettings { s.error("Restore settings", "That file isn't a RetroDesk backup.") }
        }
    }
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
    T("RetroDesk $version", Modifier.fillMaxWidth().padding(top = 4.dp), color = Pal.muted(k), size = 12.sp, align = TextAlign.Center)
}

@Composable
private fun LinkRow(s: LauncherState, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, detail: String?, onClick: () -> Unit) {
    val k = s.skin
    Pressable(Modifier.fillMaxWidth(), onClick = onClick) { p ->
        Row(
            Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.sel(k)) else Modifier).defaultMinSize(minHeight = 40.dp).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Image(icon, null, Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                T(label, color = if (p) Color.White else Color.Black, maxLines = 1)
                detail?.let { T(it, color = if (p) Color(0xDDFFFFFF) else Pal.muted(k), size = 11.sp, maxLines = 2) }
            }
            T("›", color = if (p) Color.White else Pal.muted(k), size = 18.sp)
        }
    }
}

@Composable
private fun AccessRow(s: LauncherState, label: String, granted: Boolean, onAllow: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 40.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        T(if (granted) "✓" else "✕", color = if (granted) Color(0xFF2E8B2E) else Color(0xFFC0392B), bold = true)
        T(label, Modifier.weight(1f), maxLines = 2)
        if (!granted) SkinButton(s.skin, "Allow") { onAllow() }
    }
}

@Composable
private fun ThemeThumb(sk: SkinKind, modifier: Modifier) {
    // clipToBounds: the Luna hills are drawn larger than the thumbnail and spilled onto its neighbours.
    androidx.compose.foundation.Canvas(modifier.border(1.dp, Color.Black).clipToBounds()) {
        drawWallpaper(sk, "default")
        val w = size.width; val h = size.height
        val wx = w * 0.14f; val wy = h * 0.16f; val ww = w * 0.64f; val wh = h * 0.42f
        val bar = h * 0.1f
        when (sk) {
            SkinKind.CLASSIC -> {
                drawRect(Pal.face, androidx.compose.ui.geometry.Offset(wx, wy), androidx.compose.ui.geometry.Size(ww, wh))
                drawRect(Pal.navy, androidx.compose.ui.geometry.Offset(wx + 2, wy + 2), androidx.compose.ui.geometry.Size(ww - 4, h * 0.07f))
                drawRect(Pal.face, androidx.compose.ui.geometry.Offset(0f, h - bar), androidx.compose.ui.geometry.Size(w, bar))
            }
            SkinKind.LUNA -> {
                drawRect(Pal.lunaBlue, androidx.compose.ui.geometry.Offset(wx, wy), androidx.compose.ui.geometry.Size(ww, wh))
                drawRect(Pal.lunaBody, androidx.compose.ui.geometry.Offset(wx + 3, wy + h * 0.08f), androidx.compose.ui.geometry.Size(ww - 6, wh - h * 0.08f - 3))
                drawRect(Color(0xFF245DDB), androidx.compose.ui.geometry.Offset(0f, h - bar), androidx.compose.ui.geometry.Size(w, bar))
                drawRect(Color(0xFF3C9A3C), androidx.compose.ui.geometry.Offset(0f, h - bar), androidx.compose.ui.geometry.Size(w * 0.26f, bar))
            }
            SkinKind.AERO -> {
                drawRect(Color(0x99B4D2F0), androidx.compose.ui.geometry.Offset(wx, wy), androidx.compose.ui.geometry.Size(ww, wh))
                drawRect(Color.White, androidx.compose.ui.geometry.Offset(wx + 3, wy + h * 0.08f), androidx.compose.ui.geometry.Size(ww - 6, wh - h * 0.08f - 3))
                drawRect(Color(0xCC0C1626), androidx.compose.ui.geometry.Offset(0f, h - bar), androidx.compose.ui.geometry.Size(w, bar))
                drawCircle(Color(0xFF3AA0EE), bar * 0.4f, androidx.compose.ui.geometry.Offset(bar * 0.6f, h - bar / 2))
            }
        }
    }
}

// ---------- Date and Time ----------
@Composable
private fun DateTime(s: LauncherState, w: Win) {
    val k = s.skin
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000 - now % 1000) } }
    val today = Calendar.getInstance()
    val cal = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, w.month) }
    val title = java.text.SimpleDateFormat("LLLL yyyy", java.util.Locale.getDefault()).format(cal.time)
    val first = cal.get(Calendar.DAY_OF_WEEK) - 1
    val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val isThisMonth = w.month == 0
    Pad {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SmallButton(k, "◀") { w.month-- }
            T(title, Modifier.weight(1f), bold = true, align = TextAlign.Center)
            SmallButton(k, "▶") { w.month++ }
        }
        Column(Modifier.fillMaxWidth().field(k).padding(6.dp)) {
            val cells = listOf("S", "M", "T", "W", "T", "F", "S") + List(first) { "" } + (1..days).map { it.toString() }
            cells.chunked(7).forEachIndexed { ri, row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { c ->
                        val on = isThisMonth && ri > 0 && c == today.get(Calendar.DAY_OF_MONTH).toString()
                        Box(Modifier.weight(1f).height(34.dp).then(if (on) Modifier.background(Pal.sel(k)) else Modifier), contentAlignment = Alignment.Center) {
                            T(c, color = if (on) Color.White else if (ri == 0) Pal.muted(k) else Color.Black, bold = ri == 0)
                        }
                    }
                    repeat(7 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        T(
            DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(now)),
            Modifier.fillMaxWidth().padding(top = 8.dp), size = 30.sp, align = TextAlign.Center,
        )
    }
}

// ---------- Notifications ----------
@Composable
private fun Notifications(s: LauncherState, w: Win) {
    val k = s.skin
    if (!s.notifAccess) {
        Pad {
            T("Notification access is off.", color = Pal.muted(k))
            SkinButton(k, "Allow") { s.openNotifAccess() }
        }
        return
    }
    val collapsed = remember { mutableStateListOf<String>() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp)) {
            Tabs(k, listOf("Current", "History"), w.tab) { w.tab = it }
        }
        Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp).panel(k).padding(6.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val items = (if (w.tab == 0) NotifHub.items else NotifHub.history)
                .filter { n -> !n.media || MediaHub.sessions.none { it.packageName == n.pkg } }
            if (w.tab == 0) MediaHub.sessions.forEach { c -> MiniPlayer(s, c) }
            if (items.isEmpty() && (w.tab == 1 || MediaHub.sessions.isEmpty())) T(if (w.tab == 0) "No notifications" else "Nothing dismissed yet", Modifier.padding(10.dp), color = Pal.muted(k))
            // Grouped by app, apps ordered by their newest notification.
            items.groupBy { it.pkg }.forEach { (pkg, group) ->
                val app = s.repo.byPackage(pkg)
                val open = pkg !in collapsed
                Row(
                    Modifier.fillMaxWidth().background(Pal.sel(k).copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Pressable(Modifier.weight(1f), onClick = { if (open) collapsed.add(pkg) else collapsed.remove(pkg) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            T(if (open) "▾" else "▸", size = 13.sp)
                            if (app != null) Image(app.icon, null, Modifier.size(20.dp)) else Image(Glyphs.bell, null, Modifier.size(20.dp))
                            T("${app?.label ?: pkg}  (${group.size})", bold = true, maxLines = 1)
                        }
                    }
                    if (w.tab == 0 && group.any { it.clearable }) SmallButton(k, "Clear") { NotifHub.dismissApp(pkg) }
                }
                if (open) group.forEach { n -> NotifCard(s, n, app, live = w.tab == 0) }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.weight(1f)) { Choice(k, "Quiet mode", s.quiet, radio = false) { s.quiet = !s.quiet; s.saveSettings() } }
            if (w.tab == 0) SkinButton(k, "Clear all") { NotifHub.clearAll(); s.balloon = null }
            else SkinButton(k, "Clear history") { NotifHub.history = emptyList() }
        }
    }
}

@Composable
private fun NotifCard(s: LauncherState, n: TrayNotif, app: AppInfo?, live: Boolean) {
    val k = s.skin
    var expanded by remember(n.key) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().field(k).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Tap: details window. Long-press: expand in place.
            Pressable(Modifier.weight(1f), onClick = { s.open(Builtin.NOTIFDETAIL, arg = n.key) }, onLongClick = { expanded = !expanded }) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (n.title.isNotBlank()) T(n.title, bold = true, maxLines = 2)
                    val body = if (expanded && n.bigText.isNotBlank()) n.bigText else n.text.ifBlank { n.bigText }
                    if (body.isNotBlank()) T(body, maxLines = if (expanded) 30 else 3, size = 13.sp)
                }
            }
            if (live && n.clearable) SmallButton(k, "✕") { NotifHub.dismiss(n.key) }
        }
        n.picture?.let { pic ->
            Image(pic, null, Modifier.fillMaxWidth().heightIn(max = 140.dp).border(1.dp, Pal.edge(k)), contentScale = ContentScale.Fit)
        }
        n.progress?.let { p -> if (p < 0f) T("Working…", color = Pal.muted(k), size = 12.sp) else UsageBar(k, p.coerceIn(0f, 1f)) }
        if (live) NotifActions(s, n)
        T(notifMeta(app, n), color = Pal.muted(k), size = 11.sp, maxLines = 1)
    }
}

private fun notifMeta(app: AppInfo?, n: TrayNotif) = listOfNotNull(
    app?.label ?: n.pkg, n.subText.ifBlank { null },
    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(n.time)), if (n.ongoing) "ongoing" else null,
).joinToString(" · ")

/** The notification's own buttons, with an inline reply box for Reply-style actions. */
@Composable
private fun NotifActions(s: LauncherState, n: TrayNotif, onDone: () -> Unit = {}) {
    val k = s.skin
    val ctx = LocalContext.current
    var replying by remember(n.key) { mutableStateOf<NotifAction?>(null) }
    var reply by remember(n.key) { mutableStateOf("") }
    fun send(a: NotifAction) { if (reply.isNotBlank() && NotifHub.reply(ctx, a, reply)) { reply = ""; replying = null; onDone() } }
    if (n.actions.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            n.actions.forEach { a -> SmallButton(k, a.title) { if (a.input != null) replying = a else { NotifHub.act(a); onDone() } } }
        }
    }
    replying?.let { a ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicTextField(
                value = reply, onValueChange = { reply = it },
                modifier = Modifier.weight(1f).heightIn(min = 34.dp).field(k).padding(horizontal = 6.dp, vertical = 8.dp),
                textStyle = TextStyle(fontSize = 14.sp, color = Color.Black),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send(a) }),
            )
            SkinButton(k, "Send") { send(a) }
        }
    }
}

/** A notification opened in its own window: everything it carries, its buttons, and Open / Dismiss. */
@Composable
private fun NotifDetail(s: LauncherState, w: Win) {
    val k = s.skin
    val n = NotifHub.find(w.arg)
    if (n == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T("This notification is gone.", color = Pal.muted(k)) }; return }
    val live = NotifHub.items.any { it.key == n.key }
    val app = s.repo.byPackage(n.pkg)
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (app != null) Image(app.icon, null, Modifier.size(36.dp)) else Image(Glyphs.bell, null, Modifier.size(36.dp))
            Column(Modifier.weight(1f)) {
                T(app?.label ?: n.pkg, bold = true, maxLines = 1)
                T(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(n.time)) +
                    (if (n.subText.isNotBlank()) " · ${n.subText}" else "") + if (!live) " · dismissed" else "",
                    color = Pal.muted(k), size = 12.sp, maxLines = 2)
            }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).field(k).padding(10.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (n.title.isNotBlank()) T(n.title, bold = true, size = 15.sp)
            val body = n.bigText.ifBlank { n.text }
            if (body.isNotBlank()) T(body, size = 14.sp)
            n.picture?.let { Image(it, null, Modifier.fillMaxWidth().border(1.dp, Pal.edge(k)), contentScale = ContentScale.FillWidth) }
            n.progress?.let { p ->
                if (p < 0f) T("Working…", color = Pal.muted(k), size = 12.sp)
                else { UsageBar(k, p.coerceIn(0f, 1f)); T("${(p * 100).toInt()}%", color = Pal.muted(k), size = 12.sp) }
            }
        }
        val player = if (n.media && live) MediaHub.sessions.firstOrNull { it.packageName == n.pkg } else null
        if (player != null) MiniPlayer(s, player) else if (live) NotifActions(s, n)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
            SkinButton(k, "Open app", enabled = n.intent != null || app != null) {
                if (n.intent != null) NotifHub.open(n) else app?.let { s.launch(it.key) }
                s.close(w)
            }
            if (live && n.clearable) SkinButton(k, "Dismiss") { NotifHub.dismiss(n.key); s.close(w) }
            SkinButton(k, "Close") { s.close(w) }
        }
    }
}

// ---------- Search ----------
@Composable
private fun Search(s: LauncherState, w: Win) {
    val k = s.skin
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val matches = s.allEntries().filter { s.label(it).contains(q.trim(), ignoreCase = true) }
    fun go(key: String) { s.close(w); s.launch(key) }
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(40.dp).field(k).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
            if (q.isEmpty()) T("Search apps", color = Color(0xFF888888))
            BasicTextField(
                value = q, onValueChange = { q = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                textStyle = TextStyle(fontSize = 15.sp, color = Color.Black),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = {
                    val m = matches.firstOrNull()
                    if (m != null) go(m) else if (q.isNotBlank()) { s.close(w); s.webSearch(q.trim()) }
                }),
            )
        }
        Column(Modifier.fillMaxWidth().weight(1f).field(k).padding(2.dp).verticalScroll(rememberScrollState())) {
            if (matches.isEmpty() && q.isBlank()) T("No matches", Modifier.padding(10.dp), color = Pal.muted(k))
            matches.forEach { key -> SearchRow(s, key, onOpen = { go(key) }) }
            if (q.isNotBlank()) {
                Pressable(Modifier.fillMaxWidth(), onClick = { s.close(w); s.webSearch(q.trim()) }) { p ->
                    Row(
                        Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.sel(k)) else Modifier).height(42.dp).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Image(Glyphs.search, null, Modifier.size(26.dp))
                        T("Search the web for \u201C${q.trim()}\u201D", color = if (p) Color.White else Color.Black, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** A search result; hold for the same options an app has elsewhere (Start, desktop, Properties). */
@Composable
private fun SearchRow(s: LauncherState, key: String, onOpen: () -> Unit) {
    val k = s.skin
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Pressable(
        Modifier.fillMaxWidth().onGloballyPositioned { coords = it },
        onLongClick = {
            val c = coords?.takeIf { it.isAttached }
            val at = c?.localToRoot(Offset(c.size.width * 0.35f, c.size.height * 0.8f)) ?: Offset(100f, 100f)
            s.menu = MenuSpec(at.x, at.y, entryMenu(s, key, onOpen))
        },
        onClick = onOpen,
    ) { p ->
        Row(
            Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.sel(k)) else Modifier).height(42.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EntryIcon(s, key, 26.dp)
            T(s.label(key), color = if (p) Color.White else Color.Black, maxLines = 1)
        }
    }
}

/** Context menu for any launchable entry outside the desktop. */
fun entryMenu(s: LauncherState, key: String, onOpen: () -> Unit): List<MenuItem> = buildList {
    add(MenuItem("Open", bold = true) { onOpen() })
    add(MenuItem("-"))
    val onDesk = s.desk.any { it.key == key }
    add(MenuItem(if (onDesk) "On desktop" else "Add to desktop", enabled = !onDesk) { s.addToDesktop(key) })
    add(MenuItem(if (key in s.pinned) "Unpin from Start" else "Pin to Start") { s.togglePin(key) })
    add(MenuItem(if (key in s.quick) "Remove from Quick Launch" else "Add to Quick Launch") { s.toggleQuick(key) })
    val app = if (Builtin.of(key) == null) s.repo.find(key) else null
    if (app != null) {
        add(MenuItem("-"))
        add(MenuItem("App info") { s.appInfo(key) })
        add(MenuItem("Uninstall") {
            s.openIntent(Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:" + app.component.packageName)))
        })
        add(MenuItem("Properties") { s.appProps(key) })
    }
}

// ---------- Desktop folder ----------
@Composable
private fun FolderView(s: LauncherState, w: Win) {
    val k = s.skin
    val f = s.folders.firstOrNull { it.id == w.arg }
    if (f == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T("Folder not found", color = Pal.muted(k)) }; return }
    val items = f.items.filter { s.exists(it) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().weight(1f).padding(4.dp).field(k).verticalScroll(rememberScrollState())) {
            if (items.isEmpty()) T("This folder is empty. Drag desktop icons onto it.", Modifier.padding(12.dp), color = Pal.muted(k))
            items.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { key -> FolderIcon(s, f, key, Modifier.weight(1f)) }
                    repeat(4 - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
        // Status bar, as in Explorer.
        T("${items.size} object(s)", Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), size = 12.sp, color = Pal.muted(k))
    }
}

@Composable
private fun FolderIcon(s: LauncherState, f: Folder, key: String, modifier: Modifier) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Pressable(
        modifier.onGloballyPositioned { coords = it },
        onLongClick = {
            val c = coords
            val p = c?.localToRoot(Offset(c.size.width / 2f, c.size.height / 2f)) ?: Offset(100f, 100f)
            s.menu = MenuSpec(p.x, p.y, buildList {
                add(MenuItem("Open", bold = true) { s.launch(key) })
                add(MenuItem("Move to desktop") { s.moveOutOfFolder(f.key, key) })
                if (Builtin.of(key) == null) add(MenuItem("Properties") { s.appProps(key) })
            })
        },
        onClick = { s.launch(key) },
    ) { p ->
        Column(
            Modifier.padding(vertical = 8.dp, horizontal = 2.dp).then(if (p) Modifier.background(Pal.sel(s.skin).copy(alpha = 0.25f)) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            EntryIcon(s, key, 36.dp)
            T(s.label(key), size = 12.sp, maxLines = 2, align = TextAlign.Center)
        }
    }
}

// ---------- Rename / New Folder ----------
/** One text box with OK. [Win.arg] says what to name: f:<folder>, p:<file path>, or n:<parent dir> for a new folder. */
@Composable
private fun RenameDialog(s: LauncherState, w: Win) {
    val k = s.skin
    val arg = w.arg ?: ""
    val initial = remember(arg) {
        when {
            arg.startsWith("f:") -> s.folder(arg)?.name ?: ""
            arg.startsWith("p:") -> java.io.File(arg.removePrefix("p:")).name
            else -> "New Folder"
        }
    }
    var tv by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.substringBeforeLast('.').ifEmpty { initial }.length))) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun ok() {
        val name = tv.text.trim()
        if (name.isEmpty() || name.contains('/')) { error = "Not a valid name"; return }
        error = when {
            arg.startsWith("f:") -> { s.renameFolder(arg, name); null }
            arg.startsWith("p:") -> Files.rename(java.io.File(arg.removePrefix("p:")), name)
            arg.startsWith("n:") -> Files.mkdir(java.io.File(arg.removePrefix("n:")), name)
            else -> null
        }
        if (error == null) { s.filesChanged(); s.close(w) }
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T(if (arg.startsWith("n:")) "Folder name:" else "New name:")
        BasicTextField(
            value = tv, onValueChange = { tv = it; error = null }, singleLine = true,
            modifier = Modifier.fillMaxWidth().height(36.dp).field(k).padding(horizontal = 6.dp, vertical = 8.dp).focusRequester(focus),
            textStyle = TextStyle(fontSize = 15.sp, color = Color.Black),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { ok() }),
        )
        error?.let { T(it, color = Color(0xFFC0392B), size = 12.sp) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            SkinButton(k, "OK") { ok() }
            SkinButton(k, "Cancel") { s.close(w) }
        }
    }
}

// ---------- Shut Down ----------
@Composable
private fun ShutDown(s: LauncherState, w: Win) {
    val k = s.skin
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SkinButton(k, "Stand by", Modifier.fillMaxWidth()) { s.close(w); s.standby = true }
        SkinButton(k, "Restart launcher", Modifier.fillMaxWidth()) { s.close(w); s.restartLauncher() }
        SkinButton(k, "Cancel", Modifier.fillMaxWidth()) { s.close(w) }
    }
}
