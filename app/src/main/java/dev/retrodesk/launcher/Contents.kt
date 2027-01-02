package dev.retrodesk.launcher

import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.File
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
import androidx.compose.ui.graphics.Brush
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
        Builtin.NOTEPAD -> Notepad(s, w)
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
        Builtin.APPWIN -> AppWindow(s, w)
        Builtin.TASKMGR -> TaskManager(s, w)
        Builtin.SHUTDOWN -> ShutDown(s, w)
        Builtin.WEB -> WebExplorer(s, w)
        Builtin.CMD -> CommandPrompt(s, w)
        Builtin.CAMERA -> CameraApp(s, w)
        Builtin.CLOCK -> ClockApp(s, w)
        Builtin.RUN -> RunDialog(s, w)
        Builtin.WEB_TOOL -> WebTool(s, w)
        Builtin.INSTALLER -> PackageManager(s, w)
        Builtin.PLUGIN -> PluginWindow(s, w)
        Builtin.PROGRAM -> ProgramWindow(s, w)
        Builtin.SWITCHER -> {}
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
        T(title, bold = true, color = Pal.heading)
        Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(1.dp).background(Pal.outline))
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
                        GIcon(Glyphs.myPhone, null, Modifier.size(56.dp))
                        Column {
                            T(info.device, bold = true, maxLines = 2)
                            T(info.manufacturer, color = Pal.muted, size = 13.sp)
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
                    val internal = remember { runCatching { StatFs(phoneRoot().path) }.getOrNull() }
                    val sdDir = remember { if (SecureMode.on) null else ctx.getExternalFilesDirs(null).drop(1).firstOrNull { it != null }?.path?.substringBefore("/Android/") }
                    val sd = remember(sdDir) { sdDir?.let { runCatching { StatFs(it) }.getOrNull() } }
                    internal?.let { Drive(s, Glyphs.drive, "Internal storage (C:)", it) { s.openExplorer(phoneRoot().path) } }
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
            GIcon(icon, null, Modifier.size(34.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                T(name, bold = true, maxLines = 1)
                UsageBar(s.skin, if (total > 0) used.toFloat() / total else 0f)
                T("${gb(used)} used of ${gb(total)}", color = Pal.muted, size = 12.sp)
            }
        }
    }
}

@Composable
private fun KV(key: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        T(key, Modifier.weight(0.35f), color = Pal.muted)
        T(value, Modifier.weight(0.65f))
    }
}

// ---------- Recycle Bin ----------
@Composable
private fun RecycleBin(s: LauncherState) {
    val k = s.skin
    val scope = rememberCoroutineScope()
    val files by produceState<List<BinItem>>(emptyList(), s.fsTick) { value = withContext(Dispatchers.IO) { BinStore.list() } }
    val picked = remember { mutableStateListOf<String>() }
    val df = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT) }
    fun work(block: () -> String?) = scope.launch {
        val err = withContext(Dispatchers.IO) { runCatching(block).getOrElse { "Something went wrong" } }
        picked.clear(); s.filesChanged(); if (err != null) s.error("Recycle Bin", err)
    }
    val chosen = files.filter { it.id in picked }
    fun restoreSel() = work { chosen.mapNotNull { BinStore.restore(it) }.firstOrNull() }
    fun deleteSel() = s.msgBox(DialogSpec(
        "Confirm Delete", MsgIcon.WARNING, "Permanently delete ${chosen.size} item(s)? This can't be undone.",
        listOf("Yes" to { work { chosen.forEach { BinStore.purge(it) }; null } }, "No" to {}),
    ))
    fun emptyAll() = s.msgBox(DialogSpec(
        "Empty Recycle Bin", MsgIcon.WARNING, "Permanently delete everything in the Recycle Bin?",
        listOf("Yes" to { s.emptyBin(); work { BinStore.empty(); null } }, "No" to {}),
    ))
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
            MenuBarItem(s, "File") {
                listOf(
                    MenuItem("Restore", enabled = chosen.isNotEmpty()) { restoreSel() },
                    MenuItem("Delete", enabled = chosen.isNotEmpty()) { deleteSel() },
                    MenuItem("-"),
                    MenuItem("Empty Recycle Bin", enabled = files.isNotEmpty() || s.bin.isNotEmpty()) { emptyAll() },
                )
            }
            MenuBarItem(s, "Size limit") {
                listOf(0, 256, 1024, 4096).map { mb ->
                    MenuItem(if (mb == 0) "No limit" else if (mb < 1024) "$mb MB" else "${mb / 1024} GB", checked = s.prefs.binCapMb == mb, radio = true) {
                        s.prefs.binCapMb = mb; work { BinStore.enforceCap(mb * 1048576L); null }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(4.dp).field(k)) {
            if (files.isEmpty() && s.bin.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T("Empty", color = Pal.muted) }
            else androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
                items(s.bin.toList(), key = { "s:$it" }) { key ->
                    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EntryIcon(s, key, 24.dp)
                        T(s.label(key), Modifier.weight(1f), maxLines = 1)
                        SkinButton(k, "Restore") { s.restoreFromBin(key) }
                    }
                }
                items(files, key = { it.id }) { i ->
                    val on = i.id in picked
                    Pressable(Modifier.fillMaxWidth(), onClick = { if (on) picked.remove(i.id) else picked.add(i.id) }) { p ->
                        Row(
                            Modifier.fillMaxWidth().then(if (on || p) Modifier.selectionFill() else Modifier).padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GIcon(if (i.isDir) Glyphs.folder else Glyphs.forFile(i.name), null, Modifier.size(26.dp))
                            Column(Modifier.weight(1f)) {
                                T(i.name, color = if (on || p) Pal.selectionText else Pal.text, maxLines = 1, size = 14.sp)
                                T(File(i.origin).parent.orEmpty() + "  ·  " + Files.size(i.size) + "  ·  " + df.format(java.util.Date(i.deleted)),
                                    color = if (on || p) Pal.selectionMuted else Pal.muted, size = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            T(Files.size(BinStore.totalSize(files)), Modifier.weight(1f), size = 12.sp, color = Pal.muted, maxLines = 1)
            if (chosen.isNotEmpty()) { SkinButton(k, "Restore") { restoreSel() }; SkinButton(k, "Delete") { deleteSel() } }
            else SkinButton(k, "Empty") { emptyAll() }
        }
    }
}

// ---------- Notepad ----------
@Composable
private fun Notepad(s: LauncherState, w: Win) {
    val k = s.skin
    val d = s.noteDoc(w)
    var tv by remember(d.rev) { mutableStateOf(TextFieldValue(d.text, TextRange(0))) }
    var find by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var repl by remember { mutableStateOf<String?>(null) }
    fun set(v: TextFieldValue) { tv = v; s.saveNotes(d, v.text) }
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
    fun save() { if (d.uri == null || !s.noteSave(d)) s.noteSaveAs(d) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
            MenuBarItem(s, "File") {
                listOf(
                    MenuItem("New") { s.noteNew(d) },
                    MenuItem("Open…") { s.noteOpenPicker(d) },
                    MenuItem("Save", bold = true) { save() },
                    MenuItem("Save As…") { s.noteSaveAs(d) },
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
                    MenuItem("Replace…") { find = find ?: ""; repl = repl ?: "" },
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
                    textStyle = TextStyle(fontSize = 14.sp, color = Pal.text),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { findNext(q) }),
                )
                SkinButton(k, "Find next") { findNext(q) }
                Pressable(onClick = { find = null; repl = null; status = null }) { Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { T("✕") } }
            }
            repl?.let { r ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BasicTextField(
                        value = r, onValueChange = { repl = it }, singleLine = true,
                        modifier = Modifier.weight(1f).height(32.dp).field(k).padding(horizontal = 6.dp, vertical = 7.dp),
                        textStyle = TextStyle(fontSize = 14.sp, color = Pal.text),
                    )
                    SkinButton(k, "Replace") {
                        val sel = tv.text.substring(tv.selection.min, tv.selection.max)
                        if (q.isNotEmpty() && sel.equals(q, ignoreCase = true)) insert(r)
                        findNext(q)
                    }
                    SkinButton(k, "All") {
                        if (q.isNotEmpty()) {
                            val rx = Regex(Regex.escape(q), RegexOption.IGNORE_CASE)
                            val n = rx.findAll(tv.text).count()
                            if (n > 0) set(TextFieldValue(rx.replace(tv.text, Regex.escapeReplacement(r)), TextRange(0)))
                            status = "Replaced $n"
                        }
                    }
                }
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
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = s.noteFont.sp, color = Pal.text),
            )
        }
        // Status bar: line and column, like Notepad's.
        val pos = tv.selection.start
        val before = tv.text.substring(0, pos.coerceIn(0, tv.text.length))
        val ln = before.count { it == '\n' } + 1
        val col = pos - (before.lastIndexOf('\n') + 1) + 1
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp)) {
            T(status ?: "${tv.text.length} chars", Modifier.weight(1f), size = 12.sp, color = Pal.muted, maxLines = 1)
            T("Ln $ln, Col $col", size = 12.sp, color = Pal.muted)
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
            s.skin == SkinKind.CLASSIC -> Modifier.selectionFill()
            else -> Modifier.selectionFill()
        }
        T(label, hl.padding(horizontal = 10.dp, vertical = 6.dp), color = if (p) Pal.selectionText else Pal.text, size = 14.sp)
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
                            T(key, size = 17.sp, bold = isOp, color = if (isOp) Pal.danger else Pal.text)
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
    val pend = remember(w.id) { PendingTheme() }
    Pad {
        if (w.tab != 10) SkinButton(k, "Customize visually…", Modifier.fillMaxWidth()) { w.tab = 10 }
        Tabs(k, listOf("Theme", "Desktop", "Behavior", "Apps", "Start menu", "Keyboard", "Secure", "System", "Editor", "Icons", "Visual", "Gestures"), w.tab) { w.tab = it }
        Column(Modifier.fillMaxWidth().panel(k).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (w.tab) {
                0 -> ThemesTab(s, pend)
                8 -> ThemeEditorTab(s)
                9 -> IconsTab(s)
                10 -> Studio(s)
                11 -> GesturesTab(s)
                1 -> {
                    Group(k, "Wallpaper") {
                        Column(Modifier.fillMaxWidth().field(k).padding(2.dp)) {
                            WALLS.forEach { (id, label) ->
                                val on = s.wall == id
                                Pressable(Modifier.fillMaxWidth(), onClick = { s.wall = id; s.saveSettings() }) {
                                    Row(
                                        Modifier.fillMaxWidth().then(if (on) Modifier.selectionFill() else Modifier).padding(horizontal = 8.dp).height(38.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Wallpaper(s.skin, id, Modifier.size(26.dp, 18.dp).border(1.dp, Pal.dark), preview = true)
                                        T(label, color = if (on) Pal.selectionText else Pal.text)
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
                        Choice(k, "Large, 4 per row", s.iconLarge, radio = true) { s.iconLarge = true; s.saveSettings(); s.normalize(); if (s.widgetSnap) s.snapAllWidgets() }
                        Choice(k, "Small, 5 per row", !s.iconLarge, radio = true) { s.iconLarge = false; s.saveSettings(); s.normalize(); if (s.widgetSnap) s.snapAllWidgets() }
                    }
                    Group(k, "Widgets") {
                        Choice(k, "Snap widgets to the icon grid", s.widgetSnap, radio = false) {
                            s.widgetSnap = !s.widgetSnap; s.saveSettings(); if (s.widgetSnap) s.snapAllWidgets()
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                            SkinButton(k, "Add a widget…") { s.open(Builtin.GADGETS) }
                        }
                    }
                }
                2 -> {
                    Group(k, "Open desktop icons with") {
                        Choice(k, "One tap", !s.tapDouble, radio = true) { s.tapDouble = false; s.saveSettings() }
                        Choice(k, "Double tap", s.tapDouble, radio = true) { s.tapDouble = true; s.saveSettings() }
                    }
                    Group(k, "Windows") {
                        Choice(k, "Open RetroDesk programs full screen", s.openFull, radio = false) { s.openFull = !s.openFull; s.saveSettings() }
                    }
                    Group(k, "Tor") {
                        Choice(k, "Route Web Explorer through Tor", s.torWeb, radio = false) { s.torWeb = !s.torWeb; s.saveSettings() }
                        if (s.torWeb) {
                            T(
                                when (TorNet.state) { "on" -> "Connected"; "starting" -> "Connecting"; "error" -> "Not connected"; else -> "Off" } +
                                    if (TorNet.detail.isNotEmpty() && TorNet.state != "off") " · " + TorNet.detail else "",
                                size = 13.sp, color = if (TorNet.state == "error") Pal.alert else Pal.muted,
                            )
                            if (TorNet.state == "error") SkinButton(k, "Retry") { TorNet.restart(s.ctx) }
                        }
                    }
                    Group(k, "Taskbar") {
                        Choice(k, "Group windows of the same program", s.taskGroup, radio = false) { s.taskGroup = !s.taskGroup; s.saveSettings() }
                    }
                    Group(k, "Animations") {
                        SkinButton(k, "Edit animations visually…") { w.tab = 10 }
                    }
                    Group(k, "Menu size") {
                        listOf("Extra small" to 0.7f, "Small" to 0.85f, "Normal" to 1f, "Large" to 1.25f, "Extra large" to 1.5f).forEach { (n, v) ->
                            Choice(k, n, s.menuScale == v, radio = true) { s.menuScale = v; s.saveSettings() }
                        }
                    }
                    Group(k, "Hold an icon before it moves") {
                        listOf("Short" to 300, "Normal" to 500, "Long" to 800).forEach { (n, ms) ->
                            Choice(k, n, s.iconHoldMs == ms, radio = true) { s.iconHoldMs = ms; s.saveSettings() }
                        }
                    }
                    Group(k, "Hover over an icon before it groups") {
                        listOf("At once" to 0, "Normal" to 900, "Long" to 1500).forEach { (n, ms) ->
                            Choice(k, n, s.groupHoldMs == ms, radio = true) { s.groupHoldMs = ms; s.saveSettings() }
                        }
                    }
                    Group(k, "Taskbar") {
                        Choice(k, "Tray and clock in the top bar", s.topBar, radio = false) { s.topBar = !s.topBar; s.saveSettings() }
                        Choice(k, "Show seconds", s.seconds, radio = false) { s.seconds = !s.seconds; s.saveSettings() }
                        Choice(k, "Notification icons", s.trayIcons, radio = false) { s.trayIcons = !s.trayIcons; s.saveSettings() }
                    }
                    Group(k, "Icons") {
                        SkinButton(k, "Change icons…") { IconStore.target = null; w.tab = 9 }
                    }
                }
                3 -> AppsTab(s)
                4 -> StartTab(s)
                5 -> KeyboardTab(s)
                6 -> SecureTab(s)
                else -> SystemTab(s, ctx)
            }
        }
        // Theme choices wait for OK or Apply; Cancel drops them. Other tabs apply as you go.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
            SkinButton(k, "OK") { pend.commit(s); s.close(w) }
            SkinButton(k, "Cancel") { s.close(w) }
            SkinButton(k, "Apply", enabled = pend.changed) { pend.commit(s) }
        }
    }
}

/** Themes tab choices not yet applied. */
private class PendingTheme {
    var id by mutableStateOf(Theme.themeId)
    var dark by mutableStateOf(Theme.dark)
    var colour by mutableStateOf(Theme.colourId)
    val changed get() = id != Theme.themeId || dark != Theme.dark || colour != Theme.colourId
    fun commit(s: LauncherState) { if (changed) s.setTheme(id, dark, colour) }
}

@Composable
private fun ThemesTab(s: LauncherState, pend: PendingTheme) {
    val k = s.skin
    val ctx = LocalContext.current
    Group(k, "Mode") {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.weight(1f)) { Choice(k, "Light", !pend.dark, radio = true) { pend.dark = false } }
            Box(Modifier.weight(1f)) { Choice(k, "Dark", pend.dark, radio = true) { pend.dark = true } }
        }
    }
    Group(k, "Theme") {
        Column(Modifier.fillMaxWidth().field(k).padding(2.dp)) {
            Themes.all(pend.dark).forEach { t ->
                val on = pend.id == t.id
                Pressable(Modifier.fillMaxWidth(), onClick = { pend.id = t.id }) {
                    Row(
                        Modifier.fillMaxWidth().then(if (on) Modifier.selectionFill() else Modifier).padding(horizontal = 8.dp).height(36.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        T(t.name, Modifier.weight(1f), color = if (on) Pal.selectionText else Pal.text, maxLines = 1)
                        if (!Themes.builtIn(t.id)) T("file", color = if (on) Pal.selectionMuted else Pal.muted, size = 11.sp)
                    }
                }
            }
        }
    }
    Group(k, "Color") {
        // Swatches show the colour as it lands on the chosen theme's title bar.
        Colours.all.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { c ->
                    val on = pend.colour == c.id
                    val sw = Theme.make(pend.id, pend.dark, c.id)
                    Pressable(Modifier.weight(1f), onClick = { pend.colour = c.id }) {
                        Column(
                            Modifier.fillMaxWidth().then(if (on) Modifier.border(2.dp, Pal.selection) else Modifier).padding(3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Box(Modifier.fillMaxWidth().height(18.dp).background(Brush.horizontalGradient(listOf(sw.title1, sw.title2))).border(1.dp, Pal.outline))
                            T(c.name, color = Pal.text, size = 11.sp, maxLines = 1)
                        }
                    }
                }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
    Group(k, "Preview") {
        ThemePreview(Theme.make(pend.id, pend.dark, pend.colour), Modifier.fillMaxWidth())
    }
    Group(k, "Theme files") {
        T(
            if (s.themeFiles.isEmpty()) "Open a theme .json file in My Computer to install it."
            else "${s.themeFiles.size} installed. Open another .json file in My Computer to add more.",
            color = Pal.muted, size = 12.sp,
        )
        if (s.themeFiles.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
            SkinButton(k, "Remove all") {
                s.clearThemeFiles()
                if (!Themes.contains(pend.id)) pend.id = Theme.themeId
                if (Colours.all.none { it.id == pend.colour }) pend.colour = Theme.colourId
            }
        }
    }
}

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
    Group(k, "Android apps open") {
        Choice(k, "Full screen", s.appWinMode == 0, radio = true) { s.appWinMode = 0; s.saveSettings() }
        Choice(k, "In RetroDesk windows (Shizuku)", s.appWinMode == 1, radio = true) { s.appWinMode = 1; s.saveSettings() }
        Choice(k, "In Android floating windows", s.appWinMode == 2, radio = true) { s.appWinMode = 2; s.saveSettings() }
        if (s.appWinMode == 1) {
            val st = ShizukuBridge.status
            T(ShizukuBridge.describe(st) + if (st != ShizukuBridge.Status.READY) " Until then, apps open full screen." else "",
                Modifier.padding(horizontal = 6.dp, vertical = 4.dp), size = 12.sp, color = Pal.muted)
            when (st) {
                ShizukuBridge.Status.NO_PERMISSION -> SkinButton(k, "Allow RetroDesk") { ShizukuBridge.requestPermission() }
                ShizukuBridge.Status.NOT_RUNNING -> LinkRow(s, Glyphs.gear, "Open Shizuku", "Start it, then come back") {
                    ctx.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let { s.openIntent(it) }
                }
                ShizukuBridge.Status.NOT_INSTALLED, ShizukuBridge.Status.UNSUPPORTED -> LinkRow(s, Glyphs.gear, "Get Shizuku", "shizuku.rikka.app") {
                    s.openIntent(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://shizuku.rikka.app/download/")))
                }
                else -> {}
            }
        }
        if (s.appWinMode == 2) {
            val dev = remember(s.freeformOk) { Freeform.devOption(ctx) }
            val resizable = remember(s.freeformOk) { Freeform.forceResizable(ctx) }
            T(
                when {
                    s.freeformOk && resizable -> "Freeform windows are on."
                    s.freeformOk -> "Freeform windows are on. Turn on \u201CForce activities to be resizable\u201D too, or some apps will still open full screen."
                    dev -> "Freeform is switched on but needs a restart of the phone."
                    else -> "In Developer options, turn on \u201CEnable freeform windows\u201D and \u201CForce activities to be resizable\u201D, then restart the phone."
                },
                Modifier.padding(horizontal = 6.dp, vertical = 4.dp), size = 12.sp, color = Pal.muted,
            )
            if (!s.freeformOk || !resizable) {
                LinkRow(s, Glyphs.gear, "Developer options", "Not listed? Tap Build number 7 times in About phone") {
                    runCatching {
                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure { s.openIntent(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }
                }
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
    ProfilesGroup(s)
    Group(k, "Layout and backup") {
        LinkRow(s, Glyphs.folder, "Arrange desktop icons", null) { s.arrange() }
        LinkRow(s, Glyphs.drive, "Back up settings…", "Desktop, folders, Start menu and options to a file") { s.backupSettings() }
        LinkRow(s, Glyphs.drive, "Restore settings…", "From a RetroDesk backup file") {
            s.restoreSettings { s.error("Restore settings", "That file isn't a RetroDesk backup.") }
        }
        Choice(k, "Keep a daily backup in Documents/RetroDesk", s.autoBackup, radio = false) {
            s.autoBackup = !s.autoBackup; s.saveSettings()
            if (s.autoBackup) { if (!s.filesAccess) s.requestFilesAccess(); s.autoBackupNow(force = true) }
        }
        if (s.autoBackup) {
            val last = s.backupsDone.let { s.prefs.lastAutoBackup }
            T(
                when {
                    !s.filesAccess -> "Needs file access to write the backup."
                    last > 0 -> "Last saved " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(last)) + ". Open it in My Computer to restore."
                    else -> "Saves when you leave the home screen."
                },
                Modifier.padding(start = 30.dp), color = Pal.muted, size = 12.sp,
            )
        }
    }
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
    T("RetroDesk $version", Modifier.fillMaxWidth().padding(top = 4.dp), color = Pal.muted, size = 12.sp, align = TextAlign.Center)
}

@Composable
private fun LinkRow(s: LauncherState, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, detail: String?, onClick: () -> Unit) {
    val k = s.skin
    Pressable(Modifier.fillMaxWidth(), onClick = onClick) { p ->
        Row(
            Modifier.fillMaxWidth().then(if (p) Modifier.selectionFill() else Modifier).defaultMinSize(minHeight = 40.dp).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GIcon(icon, null, Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                T(label, color = if (p) Pal.selectionText else Pal.text, maxLines = 1)
                detail?.let { T(it, color = if (p) Pal.selectionMuted else Pal.muted, size = 11.sp, maxLines = 2) }
            }
            T("›", color = if (p) Pal.selectionText else Pal.muted, size = 18.sp)
        }
    }
}

@Composable
private fun AccessRow(s: LauncherState, label: String, granted: Boolean, onAllow: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 40.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        T(if (granted) "✓" else "✕", color = if (granted) Pal.ok else Pal.danger, bold = true)
        T(label, Modifier.weight(1f), maxLines = 2)
        if (!granted) SkinButton(s.skin, "Allow") { onAllow() }
    }
}

// ---------- Date and Time ----------
// ---------- Notifications ----------
@Composable
private fun Notifications(s: LauncherState, w: Win) {
    val k = s.skin
    if (!s.notifAccess) {
        Pad {
            T("Notification access is off.", color = Pal.muted)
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
            if (items.isEmpty() && (w.tab == 1 || MediaHub.sessions.isEmpty())) T(if (w.tab == 0) "No notifications" else "Nothing dismissed yet", Modifier.padding(10.dp), color = Pal.muted)
            // Grouped by app, apps ordered by their newest notification.
            items.groupBy { it.pkg }.forEach { (pkg, group) ->
                val app = s.repo.byPackage(pkg)
                val open = pkg !in collapsed
                Row(
                    Modifier.fillMaxWidth().background(Pal.selection.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Pressable(Modifier.weight(1f), onClick = { if (open) collapsed.add(pkg) else collapsed.remove(pkg) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            T(if (open) "▾" else "▸", size = 13.sp)
                            if (app != null) Image(app.icon, null, Modifier.size(20.dp)) else GIcon(Glyphs.bell, null, Modifier.size(20.dp))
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
            // Tap: open the app (in a window per your setting). Long-press: expand in place. ⓘ: details window.
            Pressable(Modifier.weight(1f), onClick = { s.openNotifApp(n) }, onLongClick = { expanded = !expanded }) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (n.title.isNotBlank()) T(n.title, bold = true, maxLines = 2)
                    val body = if (expanded && n.bigText.isNotBlank()) n.bigText else n.text.ifBlank { n.bigText }
                    if (body.isNotBlank()) T(body, maxLines = if (expanded) 30 else 3, size = 13.sp)
                }
            }
            SmallButton(k, "ⓘ") { s.open(Builtin.NOTIFDETAIL, arg = n.key) }
            if (live && n.clearable) SmallButton(k, "✕") { NotifHub.dismiss(n.key) }
        }
        n.picture?.let { pic ->
            Image(pic, null, Modifier.fillMaxWidth().heightIn(max = 140.dp).border(1.dp, Pal.outline), contentScale = ContentScale.Fit)
        }
        n.progress?.let { p -> if (p < 0f) T("Working…", color = Pal.muted, size = 12.sp) else UsageBar(k, p.coerceIn(0f, 1f)) }
        if (live) NotifActions(s, n)
        T(notifMeta(app, n), color = Pal.muted, size = 11.sp, maxLines = 1)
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
                textStyle = TextStyle(fontSize = 14.sp, color = Pal.text),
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
    if (n == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T("This notification is gone.", color = Pal.muted) }; return }
    val live = NotifHub.items.any { it.key == n.key }
    val app = s.repo.byPackage(n.pkg)
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (app != null) Image(app.icon, null, Modifier.size(36.dp)) else GIcon(Glyphs.bell, null, Modifier.size(36.dp))
            Column(Modifier.weight(1f)) {
                T(app?.label ?: n.pkg, bold = true, maxLines = 1)
                T(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(n.time)) +
                    (if (n.subText.isNotBlank()) " · ${n.subText}" else "") + if (!live) " · dismissed" else "",
                    color = Pal.muted, size = 12.sp, maxLines = 2)
            }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).field(k).padding(10.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (n.title.isNotBlank()) T(n.title, bold = true, size = 15.sp)
            val body = n.bigText.ifBlank { n.text }
            if (body.isNotBlank()) T(body, size = 14.sp)
            n.picture?.let { Image(it, null, Modifier.fillMaxWidth().border(1.dp, Pal.outline), contentScale = ContentScale.FillWidth) }
            n.progress?.let { p ->
                if (p < 0f) T("Working…", color = Pal.muted, size = 12.sp)
                else { UsageBar(k, p.coerceIn(0f, 1f)); T("${(p * 100).toInt()}%", color = Pal.muted, size = 12.sp) }
            }
        }
        val player = if (n.media && live) MediaHub.sessions.firstOrNull { it.packageName == n.pkg } else null
        if (player != null) MiniPlayer(s, player) else if (live) NotifActions(s, n)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
            SkinButton(k, "Open app", enabled = n.intent != null || app != null) {
                s.openNotifApp(n)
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
    val matches = (s.allEntries() + s.folders.map { it.key }).filter { s.label(it).contains(q.trim(), ignoreCase = true) }
    fun go(key: String) { s.close(w); s.launch(key) }
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(40.dp).field(k).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
            if (q.isEmpty()) T("Apps, files, settings or a sum", color = Pal.muted)
            BasicTextField(
                value = q, onValueChange = { q = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                textStyle = TextStyle(fontSize = 15.sp, color = Pal.text),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = {
                    val m = matches.firstOrNull()
                    if (m != null) go(m) else if (q.isNotBlank()) { s.close(w); s.webSearch(q.trim()) }
                }),
            )
        }
        Column(Modifier.fillMaxWidth().weight(1f).field(k).padding(2.dp).verticalScroll(rememberScrollState())) {
            if (matches.isEmpty() && q.isBlank()) T("No matches", Modifier.padding(10.dp), color = Pal.muted)
            SearchExtrasTop(q)
            matches.forEach { key -> SearchRow(s, key, onOpen = { go(key) }) }
            SearchExtras(s, q, onFile = { f -> s.close(w); s.openPath(f) }, onSetting = { action -> s.close(w); s.openIntent(Intent(action)) })
            if (q.isNotBlank()) {
                Pressable(Modifier.fillMaxWidth(), onClick = { s.close(w); s.webSearch(q.trim()) }) { p ->
                    Row(
                        Modifier.fillMaxWidth().then(if (p) Modifier.selectionFill() else Modifier).height(42.dp).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GIcon(Glyphs.search, null, Modifier.size(26.dp))
                        T("Search the web for \u201C${q.trim()}\u201D", color = if (p) Pal.selectionText else Pal.text, maxLines = 1)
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
            Modifier.fillMaxWidth().then(if (p) Modifier.selectionFill() else Modifier).height(42.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EntryIcon(s, key, 26.dp)
            T(s.label(key), color = if (p) Pal.selectionText else Pal.text, maxLines = 1)
        }
    }
}

/** Context menu for any launchable entry outside the desktop. */
fun entryMenu(s: LauncherState, key: String, onOpen: () -> Unit): List<MenuItem> = buildList {
    add(MenuItem("Open", bold = true) { onOpen() })
    if (s.canOpenNew(key)) add(MenuItem("Open in new window") { s.launchNew(key) })
    val a = if (Builtin.of(key) == null) s.repo.find(key) else null
    if (a != null && ShizukuBridge.status == ShizukuBridge.Status.READY) {
        if (s.appWinMode == 1) add(MenuItem("Open full screen") { s.repo.launch(a) })
        else add(MenuItem("Open in window") { s.open(Builtin.APPWIN, arg = a.key) })
    }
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
    if (f == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T("Folder not found", color = Pal.muted) }; return }
    val items = f.items.filter { s.exists(it) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().weight(1f).padding(4.dp).field(k).verticalScroll(rememberScrollState())) {
            if (items.isEmpty()) T("This folder is empty. Drag desktop icons onto it.", Modifier.padding(12.dp), color = Pal.muted)
            items.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { key -> FolderIcon(s, f, key, Modifier.weight(1f)) }
                    repeat(4 - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
        // Status bar, as in Explorer.
        T("${items.size} object(s)", Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), size = 12.sp, color = Pal.muted)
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
            Modifier.padding(vertical = 8.dp, horizontal = 2.dp).then(if (p) Modifier.background(Pal.selection.copy(alpha = 0.25f)) else Modifier),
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
            textStyle = TextStyle(fontSize = 15.sp, color = Pal.text),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { ok() }),
        )
        error?.let { T(it, color = Pal.danger, size = 12.sp) }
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

/** Control Panel > Secure: what Secure Mode does, whether it can start, and the switch. */
@Composable
private fun SecureTab(s: LauncherState) {
    val k = s.skin
    Group(k, "Secure Mode") {
        T(
            "A session that leaves nothing behind: Web Explorer only through Tor, files in a private sandbox, " +
                "every other app turned off, screen pinned. Exiting brings apps back, erases the session and restarts RetroDesk.",
            size = 13.sp, color = Pal.muted,
        )
        if (SecureMode.on) {
            T("Secure Mode is on", bold = true)
            SkinButton(k, "Exit Secure Mode") { s.secureToggle() }
        } else {
            T(if (shizukuReady()) "Shizuku: ready" else "Shizuku: not running. Start it and allow RetroDesk first.", size = 13.sp, color = if (shizukuReady()) Pal.muted else Pal.alert)
            SkinButton(k, "Enter Secure Mode") { s.secureToggle() }
        }
    }
    if (s.appsPending > 0 && !SecureMode.on) Group(k, "Apps still off") {
        T("${s.appsPending} apps are turned off by Secure Mode.", size = 13.sp, color = Pal.alert)
        SkinButton(k, "Turn them back on") { s.reenableNow() }
    }
    val ctx = LocalContext.current
    var keep by remember { mutableStateOf(s.prefs.secureKeep) }
    val apps = remember { SecureMode.targets(ctx, emptySet()) }
    Group(k, "Keep these apps on") {
        T("Secure Mode turns off every app with an icon except RetroDesk, Shizuku, Settings, your home screen, keyboards and the phone app.", size = 13.sp, color = Pal.muted)
        apps.forEach { (pkg, label) ->
            Choice(k, label, pkg in keep, radio = false) {
                keep = if (pkg in keep) keep - pkg else keep + pkg
                s.prefs.secureKeep = keep
            }
        }
    }
    Group(k, "While it's on") {
        listOf(
            "Tor connects first; the browser can't go out until it is confirmed.",
            "Browser tabs are private. Downloads, photos and notes go to the sandbox.",
            "Apps are turned off with Shizuku and come back on exit, or automatically when Shizuku is next running.",
            "The system file picker and Command Prompt are blocked.",
            "If RetroDesk is closed or crashes, the session is erased the next time it opens.",
        ).forEach { T("• $it", size = 13.sp, color = Pal.muted) }
    }
}
