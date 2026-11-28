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
        Builtin.MY_PHONE -> MyPhone(s)
        Builtin.BIN -> RecycleBin(s)
        Builtin.NOTEPAD -> Notepad(s)
        Builtin.CALC -> Calculator(s.skin)
        Builtin.DISPLAY -> DisplayProps(s, w)
        Builtin.CALENDAR -> DateTime(s, w)
        Builtin.NOTIFY -> Notifications(s)
        Builtin.SEARCH -> Search(s, w)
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
@Composable
private fun MyPhone(s: LauncherState) {
    val ctx = LocalContext.current
    val k = s.skin
    val internal = remember { runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull() }
    val sd = remember {
        ctx.getExternalFilesDirs(null).drop(1).firstOrNull { it != null }?.let { runCatching { StatFs(it.path) }.getOrNull() }
    }
    val batt = remember {
        ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let {
            val lvl = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val sc = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val st = it.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            "${lvl * 100 / sc}%" + if (charging) ", charging" else ""
        } ?: "Unknown"
    }
    Pad {
        Section(k, "Storage")
        internal?.let { Drive(s, Glyphs.drive, "Internal storage (C:)", it) { s.openIntent(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) } }
        sd?.let { Drive(s, Glyphs.sd, "SD card (D:)", it) { s.openIntent(Intent(Settings.ACTION_MEMORY_CARD_SETTINGS)) } }
        Section(k, "Device")
        KV("Model", Build.MODEL)
        KV("Android", Build.VERSION.RELEASE)
        KV("Battery", batt)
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
    var tv by remember { mutableStateOf(TextFieldValue(s.notes, TextRange(s.notes.length))) }
    fun set(v: TextFieldValue) { tv = v; if (v.text != s.notes) s.saveNotes(v.text) }
    /** Replace the selection (or insert at the cursor), as Notepad's Paste and F5 did. */
    fun insert(text: String) {
        val a = minOf(tv.selection.start, tv.selection.end); val b = maxOf(tv.selection.start, tv.selection.end)
        val t = tv.text.substring(0, a) + text + tv.text.substring(b)
        set(TextFieldValue(t, TextRange(a + text.length)))
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
            MenuBarItem(s, "File") {
                listOf(
                    MenuItem("New") { set(TextFieldValue("")) },
                    MenuItem("Share…", enabled = tv.text.isNotBlank()) { s.shareText(tv.text) },
                )
            }
            MenuBarItem(s, "Edit") {
                val hasSel = !tv.selection.collapsed
                listOf(
                    MenuItem("Copy", enabled = hasSel) { s.copyText(tv.text.substring(tv.selection.min, tv.selection.max)) },
                    MenuItem("Copy all", enabled = tv.text.isNotEmpty()) { s.copyText(tv.text) },
                    MenuItem("Paste") { s.pasteText()?.let { insert(it) } },
                    MenuItem("-"),
                    MenuItem("Select All") { tv = tv.copy(selection = TextRange(0, tv.text.length)) },
                    MenuItem("Time/Date") {
                        insert(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date()))
                    },
                )
            }
        }
        BasicTextField(
            value = tv,
            onValueChange = { set(it) },
            modifier = Modifier.fillMaxWidth().weight(1f).padding(2.dp).field(s.skin).padding(8.dp),
            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp, color = Color.Black),
        )
    }
}

/** A window menu-bar label (File, Edit…) that drops its menu just below itself. */
@Composable
private fun MenuBarItem(s: LauncherState, label: String, items: () -> List<MenuItem>) {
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
        Tabs(k, listOf("Theme", "Desktop", "Behavior"), w.tab) { w.tab = it }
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
                else -> {
                    Group(k, "Open desktop icons with") {
                        Choice(k, "One tap", !s.tapDouble, radio = true) { s.tapDouble = false; s.saveSettings() }
                        Choice(k, "Double tap", s.tapDouble, radio = true) { s.tapDouble = true; s.saveSettings() }
                    }
                    Group(k, "Taskbar") {
                        Choice(k, "Show seconds", s.seconds, radio = false) { s.seconds = !s.seconds; s.saveSettings() }
                        Choice(k, "Notification icons", s.trayIcons, radio = false) { s.trayIcons = !s.trayIcons; s.saveSettings() }
                    }
                    Group(k, "Android") {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SkinButton(k, "Home app") { s.openIntent(Intent(Settings.ACTION_HOME_SETTINGS)) }
                            SkinButton(k, "Settings") { s.openIntent(Intent(Settings.ACTION_SETTINGS)) }
                        }
                        if (!s.notifAccess) SkinButton(k, "Allow notification access", Modifier.padding(bottom = 4.dp)) { s.openNotifAccess() }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { SkinButton(k, "OK") { s.close(w) } }
    }
}

/** Mini preview of a skin: wallpaper, a window and a taskbar. */
@Composable
private fun ThemeThumb(sk: SkinKind, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier.border(1.dp, Color.Black)) {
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
private fun Notifications(s: LauncherState) {
    val k = s.skin
    if (!s.notifAccess) {
        Pad {
            T("Notification access is off.", color = Pal.muted(k))
            SkinButton(k, "Allow") { s.openNotifAccess() }
        }
        return
    }
    val items = NotifHub.items
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T("No notifications", color = Pal.muted(k)) }
        return
    }
    Pad {
        items.forEach { n ->
            Row(Modifier.fillMaxWidth().panel(k).padding(8.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pressable(Modifier.weight(1f), onClick = { NotifHub.open(n) }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val app = s.repo.byPackage(n.pkg)
                        if (app != null) Image(app.icon, null, Modifier.size(28.dp)) else Image(Glyphs.bell, null, Modifier.size(28.dp))
                        Column(Modifier.weight(1f)) {
                            if (n.title.isNotBlank()) T(n.title, bold = true, maxLines = 1)
                            if (n.text.isNotBlank()) T(n.text, maxLines = 3)
                            T(
                                (app?.label ?: n.pkg) + " · " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(n.time)),
                                color = Pal.muted(k), size = 12.sp, maxLines = 1,
                            )
                        }
                    }
                }
                if (n.clearable) SmallButton(k, "✕") { NotifHub.dismiss(n.key) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { SkinButton(k, "Clear all") { NotifHub.clearAll(); s.balloon = null } }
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
            matches.forEach { key ->
                Pressable(Modifier.fillMaxWidth(), onClick = { go(key) }) { p ->
                    Row(
                        Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.sel(k)) else Modifier).height(42.dp).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        EntryIcon(s, key, 26.dp)
                        T(s.label(key), color = if (p) Color.White else Color.Black, maxLines = 1)
                    }
                }
            }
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
