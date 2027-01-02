package dev.retrodesk.launcher

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.max
import kotlin.math.min

/** Windows the launcher draws itself. Sizes are in dp. */
enum class Builtin(val id: String, val label: String, val w: Float, val h: Float, val dialog: Boolean = false) {
    MY_PHONE("myphone", "My Phone", 350f, 420f),
    BIN("bin", "Recycle Bin", 330f, 340f),
    NOTEPAD("notes", "Notepad", 340f, 400f),
    CALC("calc", "Calculator", 270f, 380f),
    DISPLAY("display", "Control Panel", 356f, 520f),
    CALENDAR("calendar", "Date and Time", 340f, 540f),
    NOTIFY("notify", "Notifications", 350f, 440f),
    SEARCH("search", "Search", 330f, 440f),
    EXPLORER("explorer", "File Explorer", 360f, 500f),
    FOLDER("folder", "Folder", 330f, 360f),
    GADGETS("gadgets", "Add Widget", 340f, 480f),
    RENAME("rename", "Rename", 300f, 190f, dialog = true),
    MSGBOX("msgbox", "Message", 320f, 200f, dialog = true),
    IMAGES("images", "Image Viewer", 360f, 460f),
    MEDIA("media", "Media Player", 350f, 520f),
    NOTIFDETAIL("notifdetail", "Notification", 330f, 420f),
    APPPROPS("appprops", "Properties", 340f, 470f),
    APPWIN("appwin", "App", 340f, 540f),
    TASKMGR("taskmgr", "Task Manager", 350f, 480f),
    SHUTDOWN("shutdown", "Shut Down", 280f, 220f, dialog = true),
    /** Not a window: the Quick Launch entry for the window switcher. */
    SWITCHER("switcher", "Switch between windows", 0f, 0f),
    WEB("web", "Web Explorer", 360f, 560f),
    CMD("cmd", "Command Prompt", 360f, 320f),
    CAMERA("camera", "Camera", 340f, 520f),
    CLOCK("clock", "Clock", 340f, 500f),
    RUN("run", "Run", 320f, 190f, dialog = true),
    /** Web Explorer's Downloads, History, Favorites and Add-ons windows; the argument says which. */
    WEB_TOOL("webtool", "Web Explorer", 340f, 440f),
    INSTALLER("packages", "Package Manager", 360f, 520f),
    PLUGIN("plugin", "Plugin", 360f, 540f),
    PROGRAM("program", "Program", 360f, 540f);

    val key get() = "b:$id"

    /** True where a second window of the same program makes sense (Notepad keeps one document, so it stays single). */
    val multi get() = this in setOf(MY_PHONE, EXPLORER, CALC, IMAGES, MEDIA, TASKMGR, WEB, CMD, APPWIN, NOTEPAD)

    companion object {
        fun of(key: String): Builtin? = entries.firstOrNull { it.key == key }
    }
}

/** A launcher window. [arg] picks which folder (or rename target) a multi-instance window shows. */
class Win(val kind: Builtin, x: Float, y: Float, val arg: String? = null, val inst: Int = 0) {
    val id = kind.key + (arg?.let { "#$it" } ?: "") + (if (inst > 0) "~$inst" else "")
    /** Size chosen by resizing, in dp; 0 means the kind's default. */
    var width by mutableFloatStateOf(0f)
    var height by mutableFloatStateOf(0f)
    /** File Explorer: current folder (null = the drive list), and view options. */
    var path by mutableStateOf<String?>(null)
    val history = mutableStateListOf<String?>()
    var hidden by mutableStateOf(false)
    /** File Explorer: paths ticked in selection mode. */
    val selected = mutableStateListOf<String>()
    /** File Explorer: sort key (0 name, 1 size, 2 date, 3 type), direction, folders-first, view (0 list, 1 details, 2 icons). */
    var sort by mutableIntStateOf(0)
    var sortDesc by mutableStateOf(false)
    var foldersFirst by mutableStateOf(true)
    var view by mutableIntStateOf(0)
    /** File Explorer: type filter (0 all, 1 pictures, 2 video, 3 audio, 4 documents, 5 archives), search text, forward stack. */
    var filter by mutableIntStateOf(0)
    var query by mutableStateOf<String?>(null)
    val forward = mutableStateListOf<String?>()
    /** Explorer: a keyboard command waiting for the window to run, and whether a text box inside it has the keys. */
    var keyCmd by mutableStateOf<String?>(null)
    var typing by mutableStateOf(false)
    /** Date and Time: the day picked in the calendar, as yyyymmdd (null = today). */
    var selDay by mutableStateOf<Int?>(null)
    var x by mutableFloatStateOf(x)
    var y by mutableFloatStateOf(y)
    var z by mutableIntStateOf(0)
    var min by mutableStateOf(false)
    var max by mutableStateOf(false)
    /** Pseudo-fullscreen: covers the whole screen, taskbar and top bar included, with no title bar. */
    var full by mutableStateOf(false)
    var tab by mutableIntStateOf(0)
    var month by mutableIntStateOf(0)
    /** Hidden while the opening zoom plays. */
    var appearing by mutableStateOf(false)
    var wrap by mutableStateOf(true)
    /** Edge snap in effect, and the size and place to go back to when it's dragged away. */
    var snap by mutableStateOf<SnapZone?>(null)
    /** Extra title text a window sets for itself (Web Explorer's page title). */
    var caption by mutableStateOf<String?>(null)
    var preSnap: FloatArray? = null
}

/** Where a dragged window lands: a half of the desktop, or maximised. */
enum class SnapZone(val label: String) { LEFT("Left half"), RIGHT("Right half"), TOP("Top half"), BOTTOM("Bottom half"), MAX("Maximize") }

/** Prefix of a desktop shortcut to a file or folder: "file:" plus its path. */
const val FILE_KEY = "file:"

/** Files being dragged from an Explorer window; [pos] is in root pixels. */
class FileDrag(val files: List<java.io.File>, var pos: Offset) { var moved by mutableStateOf(false) }

/** A place files can be dropped. [z] orders overlapping windows; [accept] receives the dropped files. */
class DropTarget(val rect: Rect, val z: Int, val accept: (List<java.io.File>) -> Unit)

/** A taskbar button held down: its window and the button's root-pixel bounds. */
class TaskPreview(val w: Win, val at: Rect)

/** A window's last drawn frame, for the switcher and taskbar previews. */
class WinShot(val layer: androidx.compose.ui.graphics.layer.GraphicsLayer) { var w = 0f; var h = 0f }

/** Outline that zooms between two root-pixel rectangles, like the classic window animation. */
class ZoomSpec(val from: Rect, val to: Rect, val onDone: () -> Unit = {}) { val id = System.nanoTime() }

enum class MsgIcon { INFO, WARNING, ERROR, QUESTION }

/** A message-box window: icon, text, optional extra content, and buttons that each close it after running. */
class DialogSpec(
    val title: String,
    val icon: MsgIcon,
    val text: String,
    val buttons: List<Pair<String, () -> Unit>> = listOf("OK" to {}),
    val width: Float = 320f,
    val height: Float = 0f,
    val content: (@androidx.compose.runtime.Composable () -> Unit)? = null,
)

/** Small yellow tooltip at a root-pixel point. */
class Tip(val text: String, val x: Float, val y: Float, val below: Boolean = false) { val id = System.nanoTime() }

/** A menu row; label "-" draws a separator. x/y are root pixels. */
/**
 * One menu row. "-" is a separator. [checked] draws a check (or a dot when [radio]) in the gutter;
 * [sub] makes it open a cascading submenu instead of running [action].
 */
class MenuItem(
    val label: String,
    val bold: Boolean = false,
    val enabled: Boolean = true,
    val checked: Boolean? = null,
    val radio: Boolean = false,
    val sub: List<MenuItem>? = null,
    val action: () -> Unit = {},
)
class MenuSpec(val x: Float, val y: Float, val items: List<MenuItem>)

/** "system" shows the phone's own Android wallpaper (including live wallpapers) behind the desktop. */
const val SYSTEM_WALL = "system"

val WALLS = listOf("default" to "Theme default", SYSTEM_WALL to "Phone wallpaper", "teal" to "Teal", "navy" to "Navy", "plum" to "Plum", "slate" to "Slate", "forest" to "Forest", "sunset" to "Sunset", "aurora" to "Aurora", "ocean" to "Ocean", "candy" to "Candy", "ember" to "Ember")

class LauncherState(val ctx: Context, val repo: AppRepo, val prefs: Prefs) {
    /** Drawing style of the current theme; the palette itself is [Theme.current]. */
    val skin: SkinKind get() = Theme.current.style
    var wall by mutableStateOf(prefs.wall)
    var iconLarge by mutableStateOf(prefs.iconLarge)
    var tapDouble by mutableStateOf(prefs.tapDouble)
    var weekMon by mutableStateOf(prefs.weekMon)
    /** Taskbar: windows of the same program share one button. */
    var taskGroup by mutableStateOf(prefs.taskGroup)
    /** New RetroDesk program windows open in pseudo-fullscreen. */
    var openFull by mutableStateOf(prefs.openFull)
    /** Web Explorer goes through the built-in Tor, and fails closed until Tor is connected. */
    var torWeb by mutableStateOf(prefs.torWeb)

    /** True while the front window is in pseudo-fullscreen, which hides the taskbar and top bar. */
    val immersive: Boolean
        get() {
            if (startOpen || switcher) return false
            val top = windows.filter { !it.min && !it.appearing && !it.kind.dialog }.maxByOrNull { it.z }
            return top?.full == true
        }

    fun setFull(w: Win, on: Boolean) {
        if (on) { w.snap = null; w.min = false; focus(w) }
        w.full = on
    }
    var menuScale by mutableFloatStateOf(prefs.menuScale)
    /** Tray flyout currently open: "battery", "volume" or "net". */
    var flyout by mutableStateOf<String?>(null)
    // Start menu customization (Control Panel → Start menu).
    var startPinned by mutableIntStateOf(prefs.startPinned)
    var startFrequent by mutableIntStateOf(prefs.startFrequent)
    val startHidden = mutableStateListOf<String>().apply { addAll(prefs.startHidden.split(",").filter { it.isNotBlank() }) }
    var startRun by mutableStateOf(prefs.startRun)
    var startStandby by mutableStateOf(prefs.startStandby)
    var startRetro by mutableStateOf(prefs.startRetro)
    var startHeader by mutableStateOf(prefs.startHeader)
    var startDirectAll by mutableStateOf(prefs.startDirectAll)
    var startByUse by mutableStateOf(prefs.startByUse)
    var startUser by mutableStateOf(prefs.startUser)
    var startBanner by mutableStateOf(prefs.startBanner)
    var startAvatar by mutableStateOf(prefs.startAvatar)
    var startSub by mutableStateOf(prefs.startSub)
    var startWidth by mutableFloatStateOf(prefs.startWidth)
    var startRows by mutableIntStateOf(prefs.startRows)
    val startExtra = mutableStateListOf<String>().apply { addAll(prefs.startExtra.split(",").filter { it.isNotBlank() }) }
    var avatarBmp by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(
        runCatching { android.graphics.BitmapFactory.decodeFile(java.io.File(ctx.filesDir, "start_avatar.png").path)?.asImageBitmap() }.getOrNull(),
    )

    /** Right-hand Start items: the defaults not hidden, then the ones added in Control Panel. */
    fun startRightKeys(): List<String> = (RIGHT.filter { it !in startHidden } + startExtra).filter { exists(it) }.distinct()

    fun movePin(key: String, dir: Int) {
        val i = pinned.indexOf(key); val j = i + dir
        if (i < 0 || j < 0 || j >= pinned.size) return
        val t = pinned[i]; pinned[i] = pinned[j]; pinned[j] = t
        saveDesk()
    }

    /** Picks a picture for the Start menu banner, cropped square and kept in RetroDesk's own storage. */
    fun pickAvatar() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
        requestDocument(pick) { uri ->
            if (uri != null) Thread {
                runCatching {
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                    var ss = 1; while (bounds.outWidth / ss > 512) ss *= 2
                    val bmp = ctx.contentResolver.openInputStream(uri)?.use {
                        android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = ss })
                    } ?: return@runCatching
                    val d = minOf(bmp.width, bmp.height)
                    val sq = android.graphics.Bitmap.createBitmap(bmp, (bmp.width - d) / 2, (bmp.height - d) / 2, d, d)
                    val out = android.graphics.Bitmap.createScaledBitmap(sq, 160, 160, true)
                    java.io.File(ctx.filesDir, "start_avatar.png").outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    avatarBmp = out.asImageBitmap(); startAvatar = "picture"; saveSettings()
                }
            }.start()
        }
    }

    /** Opens or closes Start, landing on All Programs if the user chose that. */
    fun toggleStart() { menu = null; rdPrograms = false; allPrograms = startDirectAll; startOpen = !startOpen }
    var calOk by mutableStateOf(false)
    var camOk by mutableStateOf(false)
    var micOk by mutableStateOf(false)
    /** Asks for permission to show alarm notifications (Android 13+). */
    fun requestNotifyPermission() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        (ctx as? android.app.Activity)?.let {
            if (androidx.core.content.ContextCompat.checkSelfPermission(it, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                androidx.core.app.ActivityCompat.requestPermissions(it, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 10)
        }
    }

    fun requestCameraAccess() {
        (ctx as? android.app.Activity)?.let {
            androidx.core.app.ActivityCompat.requestPermissions(it, arrayOf(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO), 9)
        }
    }
    /** Programs that declare the "sms" permission get SMS and contacts access on first launch. */
    fun requestSmsAccess() {
        val need = listOf(android.Manifest.permission.READ_SMS, android.Manifest.permission.SEND_SMS, android.Manifest.permission.READ_CONTACTS)
            .filter { androidx.core.content.ContextCompat.checkSelfPermission(ctx, it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) return
        (ctx as? android.app.Activity)?.let { androidx.core.app.ActivityCompat.requestPermissions(it, need.toTypedArray(), 11) }
    }
    fun requestCalendarAccess() {
        (ctx as? android.app.Activity)?.let {
            androidx.core.app.ActivityCompat.requestPermissions(it, arrayOf(android.Manifest.permission.READ_CALENDAR), 8)
        }
    }
    var iconHoldMs by mutableIntStateOf(prefs.iconHoldMs)
    var groupHoldMs by mutableIntStateOf(prefs.groupHoldMs)
    /** Desktop icon currently hovered long enough that dropping will group it (or file into it, or delete). */
    var armedKey by mutableStateOf<String?>(null)
    var seconds by mutableStateOf(prefs.seconds)
    var trayIcons by mutableStateOf(prefs.trayIcons)
    var topBar by mutableStateOf(prefs.topBar)
    var widgetSnap by mutableStateOf(prefs.widgetSnap)
    var appWinMode by mutableIntStateOf(prefs.appWinMode)
    /** Virtual display behind each RetroDesk app window, by window id. Kept while minimized. */
    val appDisplays = HashMap<String, Int>()
    /** Refreshed on resume: whether freeform windows work, and whether usage access is granted. */
    var freeformOk by mutableStateOf(false)
    var usageOk by mutableStateOf(false)
    /** Android apps opened in windows, and which one is in front. */
    val androidWins = mutableStateListOf<AndroidWin>()
    var frontPkg by mutableStateOf<String?>(null)
    /** The media flyout dropped from the top bar's music icon. */
    var mediaFlyout by mutableStateOf(false)
    /** One Notepad document per Notepad window. The first window's untitled text is kept in settings (the scratch pad). */
    class NoteDoc(text: String, val scratch: Boolean) {
        var text by mutableStateOf(text)
        var uri by mutableStateOf<android.net.Uri?>(null)
        var name by mutableStateOf<String?>(null)
        var dirty by mutableStateOf(false)
        /** Bumped when the text is replaced from outside the editor. */
        var rev by mutableIntStateOf(0)
    }
    private val noteDocs = HashMap<String, NoteDoc>()
    fun noteDoc(w: Win): NoteDoc = noteDocs.getOrPut(w.id) { NoteDoc(if (w.inst == 0) prefs.notes else "", scratch = w.inst == 0) }
    var noteFont by mutableFloatStateOf(15f)
    var noteWrap by mutableStateOf(true)

    val desk = mutableStateListOf<DeskItem>().apply { addAll(prefs.desk) }
    val bin = mutableStateListOf<String>().apply { addAll(prefs.bin) }
    val pinned = mutableStateListOf<String>().apply { addAll(prefs.pinned) }
    val quick = mutableStateListOf<String>().apply { addAll(prefs.quick) }
    private val usage = HashMap(prefs.usage)
    var usageTick by mutableIntStateOf(0)
        private set
    val windows = mutableStateListOf<Win>()

    var startOpen by mutableStateOf(false)
    var allPrograms by mutableStateOf(false)
    // ---------- keyboard shortcuts ----------
    var kbOn by mutableStateOf(prefs.kbOn)
    /** Chords the user changed, by action name; absent means the default. */
    val kbCustom = mutableStateMapOf<String, String>().also { m ->
        prefs.kbMap.split(";").filter { "=" in it }.forEach { e -> m[e.substringBefore("=")] = e.substringAfter("=") }
    }
    /** The action whose new chord Control Panel is waiting for. */
    var kbCapture by mutableStateOf<KeyAct?>(null)
    private var metaAlone = false

    fun chordOf(a: KeyAct): String = kbCustom[a.name] ?: a.def
    fun setChord(a: KeyAct, chord: String) {
        // Taking a chord from another action leaves that one unbound.
        if (chord.isNotBlank()) KeyAct.entries.filter { it != a && chordOf(it) == chord }.forEach { kbCustom[it.name] = "" }
        kbCustom[a.name] = chord; saveKeys()
    }
    fun resetChords() { kbCustom.clear(); saveKeys() }
    fun saveKeys() { prefs.kbOn = kbOn; prefs.kbMap = kbCustom.entries.joinToString(";") { it.key + "=" + it.value } }

    /** Every key press reaches here first; true means the launcher used it. */
    fun onKey(ev: android.view.KeyEvent): Boolean {
        val down = ev.action == android.view.KeyEvent.ACTION_DOWN
        val cap = kbCapture
        if (Chords.isMeta(ev.keyCode)) {
            if (down) { if (ev.repeatCount == 0) metaAlone = true; return cap != null || (kbOn && chordOf(KeyAct.START) == "Meta") }
            val was = metaAlone; metaAlone = false
            if (!was) return false
            if (cap != null) { setChord(cap, "Meta"); kbCapture = null; return true }
            if (kbOn && chordOf(KeyAct.START) == "Meta") { runKeyAct(KeyAct.START); return true }
            return false
        }
        if (down) metaAlone = false
        if (Chords.isModifier(ev.keyCode)) return cap != null
        val chord = Chords.of(ev) ?: return false
        if (cap != null) {
            if (!down) return true
            if (chord == "ESCAPE") kbCapture = null
            else if (Chords.valid(chord)) { setChord(cap, chord); kbCapture = null }
            return true
        }
        if (!kbOn || !down) return false
        focused?.takeIf { it.kind == Builtin.EXPLORER }?.let { ex ->
            val cmd = EXPLORER_KEYS[chord]
            val plain = !chord.contains("+") || chord == "Ctrl+A" || chord == "Ctrl+C" || chord == "Ctrl+X" || chord == "Ctrl+V"
            if (cmd != null && !(ex.typing && plain)) { ex.keyCmd = cmd; return true }
        }
        if (ev.repeatCount > 0) return false
        val act = KeyAct.entries.firstOrNull { chordOf(it) == chord } ?: return false
        runKeyAct(act)
        return true
    }

    private val EXPLORER_KEYS = mapOf(
        "Ctrl+A" to "all", "Ctrl+C" to "copy", "Ctrl+X" to "cut", "Ctrl+V" to "paste", "Ctrl+Shift+N" to "newfolder",
        "F2" to "rename", "F5" to "refresh", "FORWARD_DEL" to "delete", "Alt+DPAD_LEFT" to "back", "Alt+DPAD_RIGHT" to "forward", "Alt+DPAD_UP" to "up",
        "Ctrl+D" to "duplicate",
    )

    fun runKeyAct(a: KeyAct) {
        val f = focused
        when (a) {
            KeyAct.START -> toggleStart()
            KeyAct.RUN -> open(Builtin.RUN)
            KeyAct.EXPLORER -> open(Builtin.EXPLORER)
            KeyAct.DESKTOP -> showDesktop()
            KeyAct.SEARCH -> open(Builtin.SEARCH)
            KeyAct.LOCK -> standby = true
            KeyAct.SWITCH -> windows.filter { !it.kind.dialog }.minByOrNull { it.z }?.let { restore(it) }
            KeyAct.CLOSE -> f?.let { close(it) }
            KeyAct.NEW_WINDOW -> f?.takeIf { it.kind.multi }?.let { open(it.kind, arg = it.arg, newWindow = true) }
            KeyAct.MINIMIZE -> f?.takeIf { !it.kind.dialog }?.let { minimize(it) }
            KeyAct.MAXIMIZE -> f?.takeIf { !it.kind.dialog }?.let { it.max = !it.max }
            KeyAct.FULLSCREEN -> f?.takeIf { !it.kind.dialog }?.let { setFull(it, !it.full) }
            KeyAct.SNAP_LEFT -> f?.let { snapTo(it, SnapZone.LEFT) }
            KeyAct.SNAP_RIGHT -> f?.let { snapTo(it, SnapZone.RIGHT) }
            KeyAct.TASKMGR -> open(Builtin.TASKMGR)
            KeyAct.CMD -> open(Builtin.CMD)
            KeyAct.WEB -> open(Builtin.WEB)
        }
    }

    /** Start menu: showing the RetroDesk Programs folder. */
    var rdPrograms by mutableStateOf(false)

    /** RetroDesk's own programs, for the Start menu folder. */
    fun retroPrograms(): List<String> = listOf(
        Builtin.MY_PHONE, Builtin.EXPLORER, Builtin.WEB, Builtin.NOTEPAD, Builtin.CALC, Builtin.MEDIA, Builtin.IMAGES,
        Builtin.CMD, Builtin.CAMERA, Builtin.CLOCK, Builtin.TASKMGR, Builtin.DISPLAY, Builtin.CALENDAR, Builtin.BIN, Builtin.RUN, Builtin.INSTALLER,
    ).map { it.key } + programKeys()
    var menu by mutableStateOf<MenuSpec?>(null)
    var balloon by mutableStateOf<TrayNotif?>(null)
    var standby by mutableStateOf(false)
    var selected by mutableStateOf<String?>(null)

    // ---------- desktop pages, gestures, automation ----------
    var deskPages by mutableStateOf(prefs.deskPages)
        private set
    /** The desktop page on show, from 0. */
    var page by mutableStateOf(0)
        private set
    var gestures by mutableStateOf(prefs.gestures)
        private set
    var rules by mutableStateOf(prefs.rules)
        private set

    fun goPage(n: Int) { page = n.coerceIn(0, deskPages - 1); selected = null; menu = null }

    fun setGesture(slot: String, action: String) { gestures = gestures + (slot to action); prefs.gestures = gestures }

    fun changeRules(list: List<String>) {
        rules = list; prefs.rules = list
        // A new timed rule waits for its next time instead of running for one that has passed.
        prefs.ruleCheck = System.currentTimeMillis()
    }

    /** Sets how many pages there are. What sat on a removed page moves to the last one. */
    fun changePages(n: Int) {
        val count = n.coerceIn(1, 5)
        deskPages = count; prefs.deskPages = count
        if (page >= count) page = count - 1
        for (i in widgets.indices) if (widgets[i].p >= count) widgets[i] = widgets[i].copy(p = count - 1)
        saveWidgets()
        normalize()
    }

    private fun takenOn(pg: Int, except: String? = null) = desk.filter { it.p == pg && it.key != except }.map { it.c to it.r }.toSet()

    fun moveToPage(key: String, pg: Int) {
        val i = desk.indexOfFirst { it.key == key }; if (i < 0) return
        val me = desk[i]
        val to = pg.coerceIn(0, deskPages - 1)
        if (me.p == to) return
        val taken = takenOn(to)
        val here = me.c to me.r
        val cell = if (here !in taken && here !in widgetCells(to)) here else freeCell(taken, to)
        desk[i] = me.copy(c = cell.first, r = cell.second, p = to)
        saveDesk()
    }

    /** Applies each timed rule whose time has come since the last look, oldest first. */
    fun runTimeRules() {
        val timed = rules.filter { it.startsWith("t") }
        if (timed.isEmpty()) return
        val now = System.currentTimeMillis()
        val last = prefs.ruleCheck
        prefs.ruleCheck = now
        if (last <= 0L) return
        timed.mapNotNull { rule ->
            val hm = rule.substring(1).substringBefore('>').split(':')
            val h = hm.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            val m = hm.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
            val at = java.util.Calendar.getInstance()
            at.set(java.util.Calendar.HOUR_OF_DAY, h); at.set(java.util.Calendar.MINUTE, m)
            at.set(java.util.Calendar.SECOND, 0); at.set(java.util.Calendar.MILLISECOND, 0)
            if (at.timeInMillis > now) at.add(java.util.Calendar.DAY_OF_MONTH, -1)
            if (at.timeInMillis > last) at.timeInMillis to rule.substringAfter('>') else null
        }.sortedBy { it.first }.forEach { runRuleAction(it.second) }
    }

    fun fire(trigger: String) = rules.filter { it.substringBefore('>') == trigger }.forEach { runRuleAction(it.substringAfter('>')) }

    private fun runRuleAction(a: String) {
        val value = a.substringAfter(':', "")
        when (a.substringBefore(':')) {
            "dark1" -> setTheme(dark = true)
            "dark0" -> setTheme(dark = false)
            "theme" -> if (Themes.contains(value)) setTheme(id = value)
            "wall" -> { wall = value; saveSettings() }
            "quiet1" -> { quiet = true; saveSettings() }
            "quiet0" -> { quiet = false; saveSettings() }
            "standby" -> standby = true
            // Android only lets an app be opened from the one on screen.
            "open" -> if (Plugins.foreground) launch(value)
        }
    }

    /** Runs what a desktop gesture is set to. */
    fun gestureAction(slot: String): String = gestures[slot] ?: GESTURE_DEFAULTS[slot] ?: "none"

    fun gesture(slot: String) {
        val a = gestureAction(slot)
        when {
            a == "start" -> { allPrograms = startDirectAll; rdPrograms = false; startOpen = true }
            a == "apps" -> { allPrograms = true; rdPrograms = false; startOpen = true }
            a == "shade" -> expandShade()
            a == "search" -> open(Builtin.SEARCH)
            a == "notify" -> open(Builtin.NOTIFY)
            a == "next" -> goPage(page + 1)
            a == "prev" -> goPage(page - 1)
            a == "desktop" -> showDesktop()
            a == "standby" -> standby = true
            a == "dark" -> setTheme(dark = !Theme.dark)
            a.startsWith("app:") -> launch(a.removePrefix("app:"))
        }
    }
    var notifAccess by mutableStateOf(false)
    var zoom by mutableStateOf<ZoomSpec?>(null)
    /** Window being dragged into a snap zone, and the zone's rectangle in desktop dp. */
    var snapPreview by mutableStateOf<Pair<Win, Rect>?>(null)
    /** Window switcher open. */
    var switcher by mutableStateOf(false)
    /** Show Desktop held: windows fade to outlines. */
    var peek by mutableStateOf(false)
    var taskPreview by mutableStateOf<TaskPreview?>(null)
    val winShots = HashMap<String, WinShot>()
    /** Web Explorer pages by window id; they outlive minimising and are destroyed on close. */
    val webPages = HashMap<String, WebPage>()
    var tip by mutableStateOf<Tip?>(null)
    var pixelIcons by mutableStateOf(prefs.pixelIcons)
    var quiet by mutableStateOf(prefs.quiet)
    var animMs by mutableIntStateOf(prefs.animMs)
    var motion by mutableStateOf(Motion.parse(prefs.motion))
    init { Looks.load(prefs.looks) }
    fun setMotion(part: String, style: String) { motion = if (style == "auto") motion - part else motion + (part to style); prefs.motion = Motion.write(motion) }
    fun setLook(name: String, v: Float) { if (v == Pal.themeRd(name)) Looks.numbers.remove(name) else Looks.numbers[name] = v; prefs.looks = Looks.write() }
    fun setLookColour(name: String, c: androidx.compose.ui.graphics.Color?) { if (c == null) Looks.colours.remove(name) else Looks.colours[name] = c; prefs.looks = Looks.write() }
    /** Gives shapes, colours and animations back to the theme. */
    fun clearLooks() { Looks.load(""); prefs.looks = ""; motion = emptyMap(); prefs.motion = ""; animMs = 190; prefs.animMs = 190 }

    val folders = mutableStateListOf<Folder>().apply { addAll(prefs.folders) }
    val widgets = mutableStateListOf<WidgetItem>().apply { addAll(prefs.widgets) }
    /** Set by MainActivity; null until the widget host exists. */
    var widgetCtl: WidgetController? = null

    /** File Explorer: whether all-files access is granted, a counter bumped after every file change, and the cut/copy clipboard. */
    var filesAccess by mutableStateOf(false)
    var fsTick by mutableIntStateOf(0)
        private set
    var fileDrag by mutableStateOf<FileDrag?>(null)
    val dropTargets = HashMap<String, DropTarget>()
    var lastDropPos = Offset.Zero
    fun dropAt(drag: FileDrag) {
        lastDropPos = drag.pos
        val hit = dropTargets.values.filter { drag.pos.x in it.rect.left..it.rect.right && drag.pos.y in it.rect.top..it.rect.bottom }.maxByOrNull { it.z }
        hit?.accept(drag.files)
    }
    var quickFolders = mutableStateListOf<String>().apply { addAll(prefs.quickFolders) }
    fun togglePinnedFolder(path: String) { if (path in quickFolders) quickFolders.remove(path) else quickFolders.add(path); prefs.quickFolders = quickFolders.toList() }
    var fileClip by mutableStateOf<FileClip?>(null)

    /** Root-pixel geometry, reported by layout, used for the zoom animation. */
    var deskOrigin = Offset.Zero
    var density = 1f
    var startRect: Rect? = null
    val taskRects = HashMap<String, Rect>()

    /** Desktop area in dp, set from layout. */
    var deskW by mutableFloatStateOf(0f)
    var deskH by mutableFloatStateOf(0f)

    private var zTop = 0

    val cols get() = if (iconLarge) 4 else 5
    val cellH get() = if (iconLarge) 100f else 86f
    val rows get() = max(1, (deskH / cellH).toInt())

    val focused: Win? get() = windows.filter { !it.min }.maxByOrNull { it.z }

    // ---------- settings ----------
    fun saveSettings() = prefs.batch {
        prefs.wall = wall; prefs.iconLarge = iconLarge
        prefs.tapDouble = tapDouble; prefs.weekMon = weekMon; prefs.openFull = openFull; prefs.torWeb = torWeb; prefs.taskGroup = taskGroup; prefs.menuScale = menuScale; prefs.startPinned = startPinned; prefs.startFrequent = startFrequent; prefs.startHidden = startHidden.joinToString(",")
        prefs.startUser = startUser; prefs.startBanner = startBanner; prefs.startAvatar = startAvatar; prefs.startSub = startSub
        prefs.startWidth = startWidth; prefs.startRows = startRows; prefs.startExtra = startExtra.joinToString(",")
        prefs.startRun = startRun; prefs.startStandby = startStandby; prefs.startRetro = startRetro; prefs.startHeader = startHeader; prefs.startDirectAll = startDirectAll; prefs.startByUse = startByUse
         prefs.iconHoldMs = iconHoldMs; prefs.groupHoldMs = groupHoldMs; prefs.seconds = seconds; prefs.trayIcons = trayIcons; prefs.pixelIcons = pixelIcons; prefs.quiet = quiet; prefs.animMs = animMs; prefs.topBar = topBar; prefs.widgetSnap = widgetSnap; prefs.autoBackup = autoBackup; prefs.appWinMode = appWinMode
    }
    /** Applies and saves the three theme settings; every window, menu and dialog redraws at once. */
    fun setTheme(id: String = Theme.themeId, dark: Boolean = Theme.dark, colour: String = Theme.colourId) {
        Theme.apply(id, dark, colour)
        prefs.theme = Theme.themeId; prefs.darkMode = Theme.dark; prefs.colour = Theme.colourId
    }

    val themeFiles get() = prefs.themeFiles

    /** Installs a theme file. Returns null on success or the problem, changing nothing on error. */
    fun installThemeFile(json: String): String? {
        ThemeFile.load(json)?.let { return it }
        prefs.themeFiles = prefs.themeFiles + json
        Theme.refresh()
        return null
    }

    private fun themeFileId(j: String): String? = runCatching {
        val arr = org.json.JSONObject(j).optJSONArray("themes")
        if (arr != null && arr.length() == 1) arr.getJSONObject(0).optString("id") else null
    }.getOrNull()

    /** Reloads the theme list from the saved files, dropping any unsaved editor draft. */
    fun reloadThemes() { Themes.reset(); prefs.themeFiles.forEach { ThemeFile.load(it) } }

    /** Saves an edited theme as its own file, replacing an earlier save of the same id, and switches to it. */
    fun saveEditedTheme(id: String, json: String) {
        prefs.themeFiles = prefs.themeFiles.filterNot { themeFileId(it) == id } + json
        reloadThemes()
        setTheme(id, Theme.dark, Colours.DEFAULT)
    }

    fun isSavedTheme(id: String) = prefs.themeFiles.any { themeFileId(it) == id }

    fun deleteEditedTheme(id: String) {
        prefs.themeFiles = prefs.themeFiles.filterNot { themeFileId(it) == id }
        reloadThemes()
        setTheme(if (Themes.contains(Theme.themeId)) Theme.themeId else Themes.DEFAULT, Theme.dark, Colours.DEFAULT)
    }

    /** Removes every installed theme file and falls back to a built-in theme if needed. */
    fun clearThemeFiles() {
        prefs.themeFiles = emptyList()
        Themes.reset()
        setTheme(Theme.themeId, Theme.dark, Theme.colourId)
    }

    fun saveNotes(d: NoteDoc, v: String) {
        if (v == d.text) return
        d.text = v
        if (d.uri == null) { if (d.scratch) prefs.notes = v else d.dirty = v.isNotEmpty() } else d.dirty = true
    }

    // ---------- Notepad files ----------
    fun noteNew(d: NoteDoc) {
        d.uri = null; d.name = null; d.dirty = false
        d.text = ""; if (d.scratch) prefs.notes = ""; d.rev++
    }

    /**
     * Loads a text file (content:// from the picker, or file:// from File Explorer) into [into], or else into an empty
     * Notepad window, or else a new one. Returns an error or null.
     */
    fun noteOpen(uri: android.net.Uri, into: NoteDoc? = null): String? {
        val text = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { ins ->
                val bytes = ins.readBytes()
                if (bytes.size > 4_000_000) return "That file is too big for Notepad (4 MB max)"
                String(bytes, Charsets.UTF_8)
            }
        }.getOrNull() ?: return "Couldn't open that file"
        val pads = windows.filter { it.kind == Builtin.NOTEPAD }
        var win: Win? = if (into != null) pads.firstOrNull { noteDoc(it) === into }
            else pads.firstOrNull { noteDoc(it).let { d -> d.uri == null && d.text.isBlank() } }
        if (win == null) {
            open(Builtin.NOTEPAD, newWindow = pads.isNotEmpty())
            win = windows.lastOrNull { it.kind == Builtin.NOTEPAD }
        }
        val doc = into ?: win?.let { noteDoc(it) } ?: return "Couldn't open Notepad"
        doc.uri = uri; doc.name = displayName(uri); doc.dirty = false
        doc.text = text; doc.rev++
        win?.let { it.min = false; focus(it) }
        return null
    }

    /** Writes the text to the open document; returns false if there's no document or writing failed. */
    fun noteSave(d: NoteDoc): Boolean {
        val uri = d.uri ?: return false
        val ok = runCatching {
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(d.text.toByteArray(Charsets.UTF_8)) }
        }.isSuccess
        if (ok) d.dirty = false
        return ok
    }

    fun noteSaveAs(d: NoteDoc, onDone: (() -> Unit)? = null) {
        if (SecureMode.on) {
            // No system picker here: save straight into the sandbox's Documents folder.
            val dir = phoneDir(android.os.Environment.DIRECTORY_DOCUMENTS).also { it.mkdirs() }
            val base = (d.name ?: "Note.txt").let { if (it.contains('.')) it else "$it.txt" }
            var f = java.io.File(dir, base); var n = 1
            while (f.exists() && d.uri?.path != f.path) f = java.io.File(dir, base.substringBeforeLast('.') + " (${n++})." + base.substringAfterLast('.'))
            val wasScratch = d.uri == null
            d.uri = android.net.Uri.fromFile(f); d.name = f.name
            if (noteSave(d)) { if (wasScratch && d.scratch) prefs.notes = ""; filesChanged(); onDone?.invoke() }
            return
        }
        val pick = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
            .putExtra(Intent.EXTRA_TITLE, d.name ?: "Untitled.txt")
        requestDocument(pick) { uri ->
            if (uri != null) {
                val wasScratch = d.uri == null
                d.uri = uri; d.name = displayName(uri)
                if (noteSave(d)) { if (wasScratch && d.scratch) prefs.notes = ""; onDone?.invoke() }
            }
        }
    }

    fun noteOpenPicker(d: NoteDoc) {
        if (SecureMode.on) { openExplorer(phoneDir(android.os.Environment.DIRECTORY_DOCUMENTS).also { it.mkdirs() }.path); return }
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/*", "application/json", "application/xml"))
        requestDocument(pick) { uri -> if (uri != null) noteOpen(uri, d) }
    }

    fun displayName(uri: android.net.Uri): String =
        if (uri.scheme == "file") uri.lastPathSegment ?: "Untitled.txt"
        else runCatching {
            ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "Untitled.txt"

    // ---------- system file pickers ----------
    private var docCallback: ((android.net.Uri?) -> Unit)? = null

    /** Starts a system document picker; [cb] gets the chosen file, or null if cancelled. */
    fun requestDocument(intent: Intent, cb: (android.net.Uri?) -> Unit) {
        if (SecureMode.on) { error("Secure Mode", "The system file picker shows the whole phone, so it is off. Use File Explorer."); return cb(null) }
        val act = ctx as? android.app.Activity ?: return cb(null)
        docCallback = cb
        @Suppress("DEPRECATION")
        runCatching { act.startActivityForResult(intent, REQ_DOC) }.onFailure { docCallback = null; cb(null) }
    }

    fun onDocResult(req: Int, res: Int, data: Intent?): Boolean {
        if (req != REQ_DOC) return false
        val cb = docCallback; docCallback = null
        cb?.invoke(if (res == android.app.Activity.RESULT_OK) data?.data else null)
        return true
    }

    // ---------- settings backup ----------
    val appVersion: String get() = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
    var autoBackup by mutableStateOf(prefs.autoBackup)

    fun backupSettings() {
        saveSettings(); saveDesk(); saveWidgets(); widgetCtl?.recordProviders()
        val pick = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, "retrodesk-backup.json")
        requestDocument(pick) { uri ->
            if (uri != null) runCatching {
                ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Backup.create(ctx, prefs, appVersion, full = true).toByteArray()) }
            }
        }
    }

    fun restoreSettings(onError: () -> Unit) {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        requestDocument(pick) { uri ->
            if (uri == null) return@requestDocument
            val text = runCatching { ctx.contentResolver.openInputStream(uri)!!.use { String(it.readBytes()) } }.getOrNull()
            if (text == null || !confirmRestore(text)) onError()
        }
    }

    /** Asks before replacing everything. Returns false if [text] isn't a backup. */
    fun confirmRestore(text: String): Boolean {
        val about = prefs.describe(text) ?: return false
        confirm(
            "Restore settings",
            "$about\n\nThis replaces your desktop, Start menu, widgets, theme and options. Widgets may need their settings again.",
            "Restore",
        ) {
            // Rebuild everything from the restored settings by restarting the activity.
            if (!replaceWith(text, keepPersonal = false)) error("Restore settings", "That file isn't a RetroDesk backup.")
        }
        return true
    }

    // ---------- profiles ----------
    /** Set once a backup or profile has replaced the settings, so what is still in memory isn't written over them. */
    private var replaced = false

    private fun replaceWith(text: String, keepPersonal: Boolean): Boolean {
        if (!Backup.apply(ctx, prefs, text, keepPersonal)) return false
        replaced = true
        (ctx as? android.app.Activity)?.recreate()
        return true
    }

    fun saveProfile(name: String) {
        saveSettings(); saveDesk(); saveWidgets(); widgetCtl?.recordProviders()
        if (!Backup.save(ctx, prefs, appVersion, name)) error("Profiles", "That profile couldn't be saved.")
    }

    fun switchProfile(name: String) {
        confirm("Switch profile", "Change the desktop, theme, icons and keyboard to \"$name\"? Save the current setup first if you want it back.", "Switch") {
            val text = Backup.read(ctx, name)
            if (text == null || !replaceWith(text, keepPersonal = true)) error("Profiles", "That profile couldn't be read.")
        }
    }

    /** Writes Documents/RetroDesk/retrodesk-autobackup.json at most once a day, when turned on and allowed. */
    fun autoBackupNow(force: Boolean = false) {
        if (replaced || !prefs.autoBackup || SecureMode.on || SecureMode.ending) return
        if (!force && System.currentTimeMillis() - prefs.lastAutoBackup < 20L * 3600_000L) return
        if (backingUp) return
        runCatching { saveSettings(); saveDesk(); saveWidgets(); widgetCtl?.recordProviders() }
        backingUp = true
        // Reading icons and sounds and asking the keyboard for its copy is slow, so it runs off the screen's thread.
        Thread {
            runCatching {
                val json = Backup.create(ctx, prefs, appVersion, full = false)
                if (SecureMode.on || SecureMode.ending) return@runCatching
                val dir = java.io.File(phoneDir(android.os.Environment.DIRECTORY_DOCUMENTS), "RetroDesk")
                dir.mkdirs()
                // Written beside the old copy first, so being stopped half way can't leave a broken backup.
                val part = java.io.File(dir, "$AUTO_BACKUP.part")
                part.writeText(json)
                if (!part.renameTo(java.io.File(dir, AUTO_BACKUP))) { java.io.File(dir, AUTO_BACKUP).writeText(json); part.delete() }
                prefs.lastAutoBackup = System.currentTimeMillis()
            }
            backingUp = false
            mainHandler.post { backupsDone++ }
        }.start()
    }
    @Volatile private var backingUp = false
    /** Goes up when a daily backup finishes, so Control Panel's "last backup" line redraws. */
    var backupsDone by mutableStateOf(0)
        private set
    private fun saveDesk() = prefs.batch {
        prefs.desk = desk.toList(); prefs.bin = bin.toList(); prefs.pinned = pinned.toList(); prefs.quick = quick.toList()
        prefs.folders = folders.toList()
    }

    // ---------- entries ----------
    fun programKeys(): List<String> = Programs.items.map { PROG_KEY + it.id } + Plugins.items.map { PLUG_KEY + it.pkg }

    fun label(key: String): String = if (key.startsWith(PLUG_KEY)) (Plugins.find(key.removePrefix(PLUG_KEY))?.label ?: "Missing plugin") else if (key.startsWith(PROG_KEY)) (Programs.find(key.removePrefix(PROG_KEY))?.name ?: "Missing program") else if (key.startsWith(FILE_KEY)) java.io.File(key.removePrefix(FILE_KEY)).name.ifBlank { "/" } else Builtin.of(key)?.label ?: folder(key)?.name ?: repo.find(key)?.label ?: "Missing app"
    fun exists(key: String) = if (key.startsWith(PLUG_KEY)) Plugins.find(key.removePrefix(PLUG_KEY)) != null else if (key.startsWith(PROG_KEY)) Programs.find(key.removePrefix(PROG_KEY)) != null else if (key.startsWith(FILE_KEY)) java.io.File(key.removePrefix(FILE_KEY)).exists() else Builtin.of(key) != null || folder(key) != null || repo.find(key) != null
    fun folder(key: String): Folder? = if (key.startsWith("f:")) folders.firstOrNull { it.key == key } else null

    /** Title-bar and taskbar text for a window. */
    fun title(w: Win): String = baseTitle(w) + (if (w.inst > 0) " (${w.inst + 1})" else "")

    private fun baseTitle(w: Win): String = when (w.kind) {
        Builtin.FOLDER -> folders.firstOrNull { it.id == w.arg }?.name ?: "Folder"
        Builtin.EXPLORER -> w.path?.let { explorerName(it) } ?: "My Phone"
        Builtin.RENAME -> if (w.arg?.startsWith("n:") == true) "New Folder" else "Rename"
        Builtin.MSGBOX -> dialogs[w.arg]?.title ?: "Message"
        Builtin.NOTIFDETAIL -> NotifHub.find(w.arg)?.let { n -> repo.byPackage(n.pkg)?.label } ?: "Notification"
        Builtin.APPPROPS -> (repo.find(w.arg ?: "")?.label ?: "App") + " Properties"
        Builtin.APPWIN -> repo.find(w.arg ?: "")?.label ?: "App"
        Builtin.IMAGES -> (w.path?.let { java.io.File(it).name + " - " } ?: "") + "Image Viewer"
        Builtin.NOTEPAD -> noteDoc(w).let { (if (it.dirty) "*" else "") + (it.name ?: "Untitled") + " - Notepad" }
        Builtin.WEB -> (w.caption?.takeIf { it.isNotBlank() }?.let { "$it - " } ?: "") + "Web Explorer"
        Builtin.INSTALLER -> "Package Manager"
        Builtin.PLUGIN -> Plugins.find(w.arg)?.label ?: "Plugin"
        Builtin.PROGRAM -> Programs.find(w.arg ?: "")?.name ?: "Program"
        Builtin.WEB_TOOL -> when (w.arg) { "downloads" -> "Downloads"; "history" -> "History"; "favorites" -> "Favorites"; "addons" -> "Add-ons"; else -> "Web Explorer" }
        else -> w.kind.label
    }

    /** Everything that can be launched, for All Programs and Search. */
    fun allEntries(): List<String> {
        val b = listOf(Builtin.MY_PHONE, Builtin.EXPLORER, Builtin.NOTEPAD, Builtin.CALC, Builtin.MEDIA, Builtin.IMAGES, Builtin.TASKMGR, Builtin.DISPLAY, Builtin.CALENDAR, Builtin.WEB, Builtin.CMD, Builtin.CAMERA, Builtin.CLOCK, Builtin.INSTALLER).map { it.key } + programKeys()
        val all = b + repo.apps.map { it.key }
        return if (startByUse) { usageTick; all.sortedWith(compareByDescending<String> { usage[it] ?: 0 }.thenBy { label(it).lowercase() }) }
        else all.sortedBy { label(it).lowercase() }
    }

    fun seedDefaults() {
        val apps = repo.defaultPackages().mapNotNull { repo.byPackage(it)?.key }
        val keys = listOf(Builtin.MY_PHONE.key, Builtin.BIN.key, Builtin.EXPLORER.key, Builtin.WEB.key, Builtin.NOTEPAD.key, Builtin.CALC.key) + apps
        desk.clear()
        keys.forEachIndexed { i, k -> desk.add(DeskItem(k, i % 4, i / 4)) }
        pinned.clear(); pinned.addAll(apps)
        quick.clear(); quick.addAll(apps.take(2))
        saveDesk()
    }

    // ---------- desktop ----------
    /** Moves icons that fall outside the grid (after rotation or an icon-size change) into free cells. */
    fun normalize() {
        if (deskH <= 0f) return
        desk.removeAll { !exists(it.key) && repo.apps.isNotEmpty() }
        // Cells under widgets count as taken, so icons move out from beneath them.
        val taken = HashMap<Int, HashSet<Pair<Int, Int>>>()
        fun on(pg: Int) = taken.getOrPut(pg) { HashSet(widgetCells(pg)) }
        val items = desk.map { if (it.p in 0 until deskPages) it else it.copy(p = deskPages - 1) }
        val fixed = items.map { if (it.c < cols && it.r < rows && on(it.p).add(it.c to it.r)) it else null }
        val out = items.mapIndexed { i, it ->
            fixed[i] ?: freeCell(on(it.p), it.p).let { cell -> on(it.p).add(cell); it.copy(c = cell.first, r = cell.second) }
        }
        if (out != desk.toList()) { desk.clear(); desk.addAll(out); saveDesk() }
    }

    private fun freeCell(taken: Set<Pair<Int, Int>>, pg: Int = page): Pair<Int, Int> {
        val covered = widgetCells(pg)
        val blocked = taken + covered
        for (r in 0 until rows) for (c in 0 until cols) if ((c to r) !in blocked) return c to r
        // Grid full: fall back to any cell not under a widget, then to the corner.
        for (r in 0 until rows) for (c in 0 until cols) if ((c to r) !in covered) return c to r
        return 0 to 0
    }

    /** Icon cells whose centre lies under a widget. */
    fun widgetCells(pg: Int = page): Set<Pair<Int, Int>> {
        if (deskW <= 0f || deskH <= 0f) return emptySet()
        val cw = cellW; val ch = cellH
        val out = HashSet<Pair<Int, Int>>()
        for (wi in widgets.filter { it.p == pg }) for (r in 0 until rows) for (c in 0 until cols) {
            val cx = c * cw + cw / 2; val cy = r * ch + ch / 2
            if (cx >= wi.x && cx <= wi.x + wi.w && cy >= wi.y && cy <= wi.y + wi.h) out.add(c to r)
        }
        return out
    }

    /** Nearest cell to [c], [r] that is not under a widget. */
    private fun nearestOpen(c: Int, r: Int): Pair<Int, Int> {
        val blocked = widgetCells()
        if ((c to r) !in blocked) return c to r
        var best = c to r; var bd = Int.MAX_VALUE
        for (rr in 0 until rows) for (cc in 0 until cols) {
            if ((cc to rr) in blocked) continue
            val d = (cc - c) * (cc - c) + (rr - r) * (rr - r)
            if (d < bd) { bd = d; best = cc to rr }
        }
        return best
    }

    /** Nearest cell that is neither under a widget nor holding another icon. */
    private fun nearestFree(c: Int, r: Int, except: String): Pair<Int, Int> {
        val blocked = widgetCells() + takenOn(page, except)
        var best = c to r; var bd = Int.MAX_VALUE
        for (rr in 0 until rows) for (cc in 0 until cols) {
            if ((cc to rr) in blocked) continue
            val d = (cc - c) * (cc - c) + (rr - r) * (rr - r)
            if (d < bd) { bd = d; best = cc to rr }
        }
        return best
    }

    /** [group] is true only when the icon hovered over its target long enough; otherwise it just lands in a free cell. */
    fun drop(key: String, c: Int, r: Int, group: Boolean = true) {
        // An icon dropped on a widget lands in the nearest open cell instead.
        val (cc0, rr0) = nearestOpen(c.coerceIn(0, cols - 1), r.coerceIn(0, rows - 1))
        val i = desk.indexOfFirst { it.key == key }; if (i < 0) return
        val me = desk[i]
        var cc = cc0; var rr = rr0
        if (!group && desk.any { it.key != key && it.p == page && it.c == cc && it.r == rr }) { val f = nearestFree(cc, rr, key); cc = f.first; rr = f.second }
        val j = desk.indexOfFirst { it.key != key && it.p == page && it.c == cc && it.r == rr }
        val target = if (j >= 0) desk[j].key else null
        when {
            target == null -> desk[i] = me.copy(c = cc, r = rr)
            // Dropping on the Recycle Bin deletes the shortcut, as on Windows.
            target == Builtin.BIN.key -> { if (key != Builtin.BIN.key) { removeFromDesktop(key); return } }
            // Dropping on a folder files the icon inside it.
            folder(target) != null && folder(key) == null && key != Builtin.BIN.key -> { addToFolder(target, key); desk.removeAt(i) }
            // Dropping one icon on another makes a new folder holding both.
            folder(key) == null && key != Builtin.BIN.key -> {
                val f = Folder(newFolderId(), "New Folder", listOf(target, key))
                folders.add(f)
                val at = desk[j]
                desk.removeAll { it.key == key || it.key == target }
                desk.add(DeskItem(f.key, at.c, at.r, at.p))
            }
            else -> { desk[j] = desk[j].copy(c = me.c, r = me.r); desk[i] = me.copy(c = cc, r = rr) }
        }
        saveDesk()
    }

    fun addToDesktop(key: String) {
        if (desk.any { it.key == key }) return
        // This page if it has room, else the first that does.
        val pg = if (deskH <= 0f) page else (listOf(page) + (0 until deskPages)).firstOrNull { (takenOn(it) + widgetCells(it)).size < cols * rows } ?: page
        val cell = freeCell(takenOn(pg), pg)
        desk.add(DeskItem(key, cell.first, cell.second, pg))
        bin.remove(key); saveDesk()
    }

    fun removeFromDesktop(key: String) {
        desk.removeAll { it.key == key }
        if (key !in bin) bin.add(key)
        saveDesk()
    }

    fun restoreFromBin(key: String) = addToDesktop(key)
    fun emptyBin() {
        // Folders in the bin are gone for good; their contents were only shortcuts.
        folders.removeAll { f -> f.key in bin && desk.none { it.key == f.key } }
        bin.clear(); saveDesk()
    }

    // ---------- folders ----------
    private fun newFolderId() = java.lang.Long.toString(System.currentTimeMillis(), 36)

    /** Desktop menu's New Folder: an empty folder in the first free cell, then the rename box. */
    fun newFolder() {
        val f = Folder(newFolderId(), "New Folder", emptyList())
        folders.add(f)
        val cell = freeCell(takenOn(page))
        desk.add(DeskItem(f.key, cell.first, cell.second, page))
        saveDesk()
        open(Builtin.RENAME, arg = f.key)
    }

    private fun updateFolder(key: String, change: (Folder) -> Folder) {
        val i = folders.indexOfFirst { it.key == key }; if (i < 0) return
        folders[i] = change(folders[i]); saveDesk()
    }

    fun addToFolder(folderKey: String, key: String) =
        updateFolder(folderKey) { f -> if (key in f.items) f else f.copy(items = f.items + key) }

    fun renameFolder(folderKey: String, name: String) =
        updateFolder(folderKey) { it.copy(name = name.replace(Regex("[~|]"), "").trim().ifEmpty { "New Folder" }) }

    fun moveOutOfFolder(folderKey: String, key: String) {
        updateFolder(folderKey) { it.copy(items = it.items - key) }
        addToDesktop(key)
    }

    // ---------- widgets ----------
    fun placeWidget(id: Int, wDp: Float, hDp: Float) {
        val w = wDp.coerceIn(120f, max(120f, deskW - 16f)); val h = hDp.coerceIn(60f, max(60f, deskH - 16f))
        val n = widgets.size % 4
        val item = WidgetItem(id, max(4f, (deskW - w) / 2 + n * 10f), 16f + n * 16f, w, h, page)
        widgets.add(if (widgetSnap) snapped(item) else item)
        prefs.widgets = widgets.toList()
        normalize()
    }

    // Widget grid: the desktop icon cells, with a small gap so neighbours don't touch.
    val cellW get() = if (cols > 0 && deskW > 0f) deskW / cols else 80f
    private val GAP = 4f

    /** Where [it] lands on the icon grid: corners on cell lines, size in whole cells. */
    fun snapped(it: WidgetItem): WidgetItem {
        val cw = cellW; val ch = cellH
        val cx = max(1, kotlin.math.round((it.w + 2 * GAP) / cw).toInt()).coerceAtMost(cols)
        val cy = max(1, kotlin.math.round((it.h + 2 * GAP) / ch).toInt()).coerceAtMost(max(1, rows))
        val w = cx * cw - 2 * GAP; val h = cy * ch - 2 * GAP
        val c = kotlin.math.round(it.x / cw).toInt().coerceIn(0, max(0, cols - cx))
        val r = kotlin.math.round(it.y / ch).toInt().coerceIn(0, max(0, rows - cy))
        return it.copy(x = c * cw + GAP, y = r * ch + GAP, w = w, h = h)
    }

    /** Size of [it] in grid cells, for menus and the picker. */
    fun cellsFor(wDp: Float, hDp: Float): Pair<Int, Int> =
        max(1, kotlin.math.ceil((wDp + 2 * GAP) / cellW).toInt()) to max(1, kotlin.math.ceil((hDp + 2 * GAP) / cellH).toInt())

    /** Drop or resize finished: line up with the grid if snapping is on, then save. */
    fun settleWidget(id: Int) {
        if (widgetSnap) { val i = widgets.indexOfFirst { it.id == id }; if (i >= 0) widgets[i] = snapped(widgets[i]) }
        saveWidgets()
        normalize()
    }

    /** Draws this widget above the others. */
    fun widgetToFront(id: Int) {
        val i = widgets.indexOfFirst { it.id == id }
        if (i in 0 until widgets.lastIndex) { val w = widgets.removeAt(i); widgets.add(w); saveWidgets() }
    }

    /** Resizes to [cx] × [cy] cells, keeping the top-left corner. */
    fun resizeWidgetCells(id: Int, cx: Int, cy: Int) {
        updateWidget(id) { it.copy(w = cx * cellW - 2 * GAP, h = cy * cellH - 2 * GAP) }
        settleWidget(id)
    }

    /** Lines every widget up with the grid at once. */
    fun snapAllWidgets() {
        for (i in widgets.indices) widgets[i] = snapped(widgets[i])
        saveWidgets()
        normalize()
    }

    fun updateWidget(id: Int, change: (WidgetItem) -> WidgetItem) {
        val i = widgets.indexOfFirst { it.id == id }; if (i < 0) return
        val c = change(widgets[i])
        widgets[i] = c.copy(
            x = c.x.coerceIn(-c.w + 60f, max(0f, deskW - 60f)), y = c.y.coerceIn(0f, max(0f, deskH - 30f)),
            w = c.w.coerceIn(60f, max(60f, deskW)), h = c.h.coerceIn(40f, max(40f, deskH)),
        )
    }

    /** Adds a RetroDesk widget. Its id is negative: -(copy number * 1000 + kind + 1). */
    fun addRdWidget(kind: RdWidget) {
        val seq = (widgets.filter { it.id < 0 }.maxOfOrNull { (-it.id) / 1000 } ?: 0) + 1
        placeWidget(-(seq * 1000 + kind.ordinal + 1), kind.w, kind.h)
    }

    fun saveWidgets() { prefs.widgets = widgets.toList() }

    /** A restored widget was bound again under a new id; keep its place and size. */
    fun replaceWidgetId(old: Int, new: Int) {
        val i = widgets.indexOfFirst { it.id == old }; if (i < 0) return
        widgets[i] = widgets[i].copy(id = new); saveWidgets()
    }

    fun removeWidget(id: Int) {
        widgets.removeAll { it.id == id }; saveWidgets()
        widgetCtl?.delete(id)
    }

    // ---------- files ----------
    fun filesChanged() { fsTick++; refreshBinState() }

    fun openExplorer(path: String?, newWindow: Boolean = false) {
        open(Builtin.EXPLORER, newWindow = newWindow)
        (if (newWindow) windows.lastOrNull { it.kind == Builtin.EXPLORER } else windows.firstOrNull { it.kind == Builtin.EXPLORER })?.let { w ->
            if (w.path != path) { w.history.add(w.path); w.path = path }
        }
    }

    fun requestFilesAccess() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val uri = android.net.Uri.parse("package:" + ctx.packageName)
            runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { openIntent(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        } else (ctx as? android.app.Activity)?.let {
            androidx.core.app.ActivityCompat.requestPermissions(
                it, arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 7,
            )
        }
    }

    fun arrange() {
        val first = listOf(Builtin.MY_PHONE.key, Builtin.BIN.key)
        val others = desk.filter { it.p != page }
        val sorted = desk.filter { it.p == page }.sortedWith(compareBy<DeskItem>({ first.indexOf(it.key).let { i -> if (i < 0) 9 else i } }, { label(it.key).lowercase() }))
        desk.clear(); desk.addAll(others)
        // Fill cells in reading order, skipping those under widgets.
        val blocked = widgetCells()
        val cells = (0 until max(rows, 1) + sorted.size).flatMap { r -> (0 until cols).map { c -> c to r } }.filter { it !in blocked }
        sorted.forEachIndexed { i, it -> val cell = cells[i]; desk.add(it.copy(c = cell.first, r = cell.second)) }
        saveDesk()
    }

    fun togglePin(key: String) {
        if (key in pinned) pinned.remove(key) else pinned.add(key)
        saveDesk()
    }

    fun toggleQuick(key: String) {
        if (key in quick) quick.remove(key) else quick.add(key)
        saveDesk()
    }

    /** Most-launched entries that are not already pinned, for the Start menu. */
    fun frequent(n: Int = 5): List<String> {
        usageTick // read so callers recompose after a launch
        return usage.entries.asSequence()
            .filter { it.key !in pinned && !it.key.startsWith("f:") && exists(it.key) && Builtin.of(it.key)?.dialog != true }
            .sortedByDescending { it.value }.take(n).map { it.key }.toList()
    }

    private fun recordLaunch(key: String) {
        usage[key] = (usage[key] ?: 0) + 1
        prefs.usage = usage
        usageTick++
    }

    // ---------- launching ----------
    fun launch(key: String) {
        startOpen = false; menu = null
        recordLaunch(key)
        val b = Builtin.of(key)
        val f = folder(key)
        when {
            key.startsWith(PLUG_KEY) -> Plugins.find(key.removePrefix(PLUG_KEY))?.let { p ->
                if ("sms" in p.permissions) requestSmsAccess()
                open(Builtin.PLUGIN, arg = p.pkg)
            }
            key.startsWith(PROG_KEY) -> Programs.find(key.removePrefix(PROG_KEY))?.let { p ->
                if ("sms" in p.permissions) requestSmsAccess()
                open(Builtin.PROGRAM, arg = p.id)
            }
            key.startsWith(FILE_KEY) -> openPath(java.io.File(key.removePrefix(FILE_KEY)))
            b != null -> open(b)
            f != null -> open(Builtin.FOLDER, arg = f.id)
            else -> repo.find(key)?.let { a -> launchApp(a) }
        }
    }

    /** Opens a file or folder from a desktop shortcut: folders in Explorer, pictures and music in RetroDesk's viewers. */
    fun openPath(f: java.io.File) {
        when {
            !f.exists() -> error("RetroDesk", "\u201C${f.name}\u201D isn't there any more.")
            f.isDirectory -> openExplorer(f.path)
            isImage(f) -> viewImage(f.path)
            isAudio(f) -> playFile(f)
            f.extension.lowercase() in listOf("html", "htm", "xhtml") -> openUrl(android.net.Uri.fromFile(f).toString())
            else -> runCatching {
                val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                val view = android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, Files.mime(f))
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                openIntent(android.content.Intent.createChooser(view, f.name).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }
        }
    }

    /** Files dropped from Explorer become desktop shortcuts, placed where they were dropped (nearest free cell). */
    fun dropFilesOnDesktop(files: List<java.io.File>, at: Offset) {
        val cw = cellW; val ch = cellH
        var c = ((at.x - deskOrigin.x) / density / cw).toInt().coerceIn(0, cols - 1)
        var r = ((at.y - deskOrigin.y) / density / ch).toInt().coerceIn(0, rows - 1)
        files.forEach { f ->
            val key = FILE_KEY + f.path
            if (desk.any { it.key == key }) return@forEach
            val taken = takenOn(page)
            var cell = nearestOpen(c, r)
            if (cell in taken) cell = freeCell(taken)
            desk.add(DeskItem(key, cell.first, cell.second, page)); c = cell.first; r = cell.second
        }
        saveDesk()
    }

    /** True while the real-file Recycle Bin holds anything, so the desktop icon shows it full. */
    var binHasFiles by mutableStateOf(false)
    fun refreshBinState() { Thread { val any = runCatching { BinStore.list().isNotEmpty() }.getOrDefault(false); binHasFiles = any }.start() }

    // ---------- Android apps in windows ----------
    /** Opens an app the way Control Panel says; falls back to full screen when windows aren't available. */
    fun launchApp(a: AppInfo, newWindow: Boolean = false) {
        if (SecureMode.on) { error("Secure Mode", "Android apps are turned off in Secure Mode."); return }
        when {
            appWinMode == 1 && ShizukuBridge.status in setOf(ShizukuBridge.Status.READY, ShizukuBridge.Status.CONNECTING, ShizukuBridge.Status.NO_PERMISSION) ->
                open(Builtin.APPWIN, arg = a.key, newWindow = newWindow)
            appWinMode == 2 && freeformOk -> launchWindowed(a, newWindow)
            else -> repo.launch(a)
        }
    }

    /** Whether "Open in new window" applies to this entry (a built-in that allows several, or an Android app opened in windows). */
    fun canOpenNew(key: String): Boolean {
        val b = Builtin.of(key)
        if (b != null) return b.multi
        if (key.startsWith(FILE_KEY)) return java.io.File(key.removePrefix(FILE_KEY)).isDirectory
        return repo.find(key) != null && appWinMode != 0
    }

    /** Opens the entry in a window of its own even if one is already open. */
    /** Opens a Command Prompt window already sitting in [path]. */
    fun cmdHere(path: String) {
        open(Builtin.CMD, newWindow = true)
        windows.lastOrNull { it.kind == Builtin.CMD }?.let { w ->
            cmdSessions[w.id] = CmdSession(path).also { it.lines.addAll(banner()) }
        }
    }

    /** Opens a notification's app like any launch (in a RetroDesk window if that is the setting); apps RetroDesk can't list use the notification's own intent. */
    fun openNotifApp(n: TrayNotif) {
        balloon = null
        val app = repo.byPackage(n.pkg)
        if (app != null) launch(app.key) else NotifHub.open(n)
    }

    fun launchNew(key: String) {
        startOpen = false; menu = null
        recordLaunch(key)
        val b = Builtin.of(key)
        when {
            key.startsWith(FILE_KEY) -> openExplorer(key.removePrefix(FILE_KEY), newWindow = true)
            b != null -> open(if (b == Builtin.MY_PHONE) Builtin.MY_PHONE else b, newWindow = true)
            else -> repo.find(key)?.let { launchApp(it, newWindow = true) }
        }
    }

    /** Opens (or brings forward) an app in a floating window, cascaded below the top bar. */
    fun launchWindowed(a: AppInfo, newWindow: Boolean = false) {
        val pkg = a.component.packageName
        val existing = if (newWindow) -1 else androidWins.indexOfFirst { it.pkg == pkg }
        val n = if (existing >= 0) existing else androidWins.size
        val d = density
        val left = (deskW * 0.05f + (n % 4) * 22f) * d
        val top = deskOrigin.y + (12f + (n % 4) * 28f) * d
        val w = deskW * 0.88f * d
        val h = deskH * 0.62f * d
        val r = android.graphics.Rect(left.toInt(), top.toInt(), (left + w).toInt(), (top + h).toInt())
        if (newWindow) {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            runCatching { ctx.startActivity(i, Freeform.options(r)) }
        } else repo.launch(a, null, Freeform.options(r))
        if (existing < 0) androidWins.add(AndroidWin(a.key, pkg, System.currentTimeMillis()))
        frontPkg = pkg
    }

    fun appFullScreen(w: AndroidWin) {
        repo.find(w.key)?.let { repo.launch(it, null, Freeform.options(null, fullscreen = true)) }
        androidWins.remove(w)
    }

    /** Drops taskbar buttons for windows that have closed, using usage events. */
    fun refreshAndroidWins() {
        if (androidWins.isEmpty()) { frontPkg = null; return }
        val st = Freeform.states(ctx, androidWins.toList())
        if (st.isEmpty()) return
        androidWins.removeAll { st[it.pkg]?.first == 23 }
        frontPkg = st.filter { it.value.first == 1 && androidWins.any { w -> w.pkg == it.key } }.maxByOrNull { it.value.second }?.key
    }

    // ---------- phone services ----------
    /** Puts Web Explorer on the desktop once, for people upgrading from an older version. */
    fun seedWebOnce() {
        if (prefs.seededWeb) return
        prefs.seededWeb = true
        if (desk.none { it.key == Builtin.WEB.key }) addToDesktop(Builtin.WEB.key)
    }

    /** Opens [url] in Web Explorer. */
    fun openUrl(url: String) = open(Builtin.WEB, arg = url)

    /** Command Prompt text and history per window. */
    val cmdSessions = HashMap<String, CmdSession>()

    /** Start → Run. Returns an error message, or null when something was opened. */
    fun runText(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty()) return "Type something to open."
        val lower = t.lowercase()
        // A file or folder: a DOS-style path, an Android path, or a file:// address.
        val root = phoneRoot().path
        val asPath = when {
            lower.length >= 2 && lower[1] == ':' && lower[0] == 'c' -> java.io.File(root, t.drop(2).trim('\\', '/').replace('\\', '/'))
            t.startsWith("/") -> java.io.File(t)
            else -> null
        }
        if (asPath != null) return if (asPath.exists()) { openPath(asPath); null } else "Windows can't find \u201C$t\u201D."
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("about:") || lower.startsWith("file://")) { openUrl(t); return null }
        // Programs: exact name, then the start of a name, from the built-in programs and the installed apps.
        val names = mapOf("camera" to Builtin.CAMERA.key, "clock" to Builtin.CLOCK.key, "timedate.cpl" to Builtin.CLOCK.key, "cmd" to Builtin.CMD.key, "command" to Builtin.CMD.key, "explorer" to Builtin.EXPLORER.key, "notepad" to Builtin.NOTEPAD.key,
            "packages" to Builtin.INSTALLER.key, "pkgmgr" to Builtin.INSTALLER.key, "setup" to Builtin.INSTALLER.key,
            "calc" to Builtin.CALC.key, "taskmgr" to Builtin.TASKMGR.key, "control" to Builtin.DISPLAY.key, "iexplore" to Builtin.WEB.key,
            "mplayer2" to Builtin.MEDIA.key, "wmplayer" to Builtin.MEDIA.key)
        names[lower.removeSuffix(".exe")]?.let { launch(it); return null }
        val all = allEntries()
        val hit = all.firstOrNull { label(it).equals(t, true) } ?: all.firstOrNull { label(it).startsWith(t, true) }
        if (hit != null) { launch(hit); return null }
        // Something that looks like an address.
        if (!t.contains(' ') && t.contains('.')) { openUrl("https://$t"); return null }
        return "Windows can't find \u201C$t\u201D. Check the name and try again."
    }

    fun webSearch(q: String) = openIntent(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q))

    fun showVolume() {
        val am = ctx.getSystemService(AudioManager::class.java)
        runCatching { am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI) }
    }

    /** Pulls down Android's notification shade. Uses a hidden API that every launcher relies on. */
    @Suppress("WrongConstant")
    fun expandShade() {
        runCatching {
            val sb = ctx.getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb)
        }
    }

    fun copyText(text: String) {
        ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Notepad", text))
    }

    fun pasteText(): String? =
        ctx.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(ctx)?.toString()

    fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        openIntent(Intent.createChooser(send, "Share note"))
    }

    fun showTip(text: String, x: Float, y: Float, below: Boolean = false) { tip = Tip(text, x, y, below) }

    /** Opens a picture in Image Viewer, reusing its window. */
    fun viewImage(path: String) {
        open(Builtin.IMAGES)
        windows.lastOrNull { it.kind == Builtin.IMAGES }?.path = path
    }

    /** Plays an audio file (with the rest of its folder queued) in Media Player. */
    fun playFile(f: java.io.File) {
        val list = (f.parentFile?.listFiles() ?: arrayOf(f)).filter { it.isFile && isAudio(it) }.sortedBy { it.name.lowercase() }
        Player.play(ctx, list.map { Track.of(it) }, list.indexOfFirst { it.path == f.path }.coerceAtLeast(0))
        open(Builtin.MEDIA)
    }

    fun appInfo(key: String) { repo.find(key)?.let { repo.openAppInfo(it) } }

    fun openIntent(intent: Intent) {
        runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun openNotifAccess() = openIntent(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))

    // ---------- windows ----------
    fun open(kind: Builtin, tab: Int? = null, arg: String? = null, size: Pair<Float, Float>? = null, newWindow: Boolean = false) {
        startOpen = false; menu = null
        if (kind == Builtin.SWITCHER) { taskPreview = null; switcher = true; return }
        if (SecureMode.on && kind == Builtin.CMD) { error("Secure Mode", "Command Prompt reaches outside Tor and the sandbox, so it is off."); return }
        val fresh = newWindow && kind.multi
        if (!fresh) windows.firstOrNull { it.kind == kind && it.arg == arg }?.let { w ->
            if (tab != null) w.tab = tab
            w.min = false; focus(w); return
        }
        val inst = if (fresh) (windows.filter { it.kind == kind && it.arg == arg }.maxOfOrNull { it.inst } ?: -1) + 1 else 0
        val ww = min(size?.first ?: kind.w, deskW - 12f); val hh = min(size?.second ?: kind.h, deskH - 12f)
        val n = windows.size % 4
        val x = if (kind.dialog) (deskW - ww) / 2 else max(4f, (deskW - ww) / 2 + n * 12f - 18f)
        val y = if (kind.dialog) max(4f, (deskH - hh) / 2) else max(4f, min(deskH - hh - 4f, 14f + n * 20f))
        val w = Win(kind, x, y, arg, inst)
        if (openFull && !kind.dialog && kind != Builtin.APPWIN && kind != Builtin.WEB_TOOL) w.full = true
        if (size != null) { w.width = ww; w.height = hh }
        if (tab != null) w.tab = tab
        windows.add(w); focus(w)
        zoomIn(w, startRect)
    }

    /** Root-pixel rectangle a window occupies. */
    fun winRect(w: Win): Rect {
        if (w.max) return Rect(deskOrigin, androidx.compose.ui.geometry.Size(deskW * density, deskH * density))
        val (ww, hh) = winSize(w)
        val tl = deskOrigin + Offset(w.x * density, w.y * density)
        return Rect(tl, androidx.compose.ui.geometry.Size(ww * density, hh * density))
    }

    private fun zoomIn(w: Win, from: Rect?) {
        if (from == null || deskW <= 0f || animMs == 0) return
        w.appearing = true
        zoom = ZoomSpec(from, winRect(w)) { w.appearing = false }
    }

    /** A closing window leaves an outline that shrinks into its middle, unless window animation is off. */
    private fun zoomOut(w: Win) {
        if (w.min || w.appearing || w.kind.dialog || deskW <= 0f || animMs == 0 || zoom != null) return
        if (Motion.resolve(motion["window"] ?: "auto", "window", skin) == "none") return
        val from = winRect(w)
        val d = minOf(from.width, from.height) * 0.3f
        zoom = ZoomSpec(from, Rect(from.left + d, from.top + d, from.right - d, from.bottom - d))
    }

    fun winSize(w: Win): Pair<Float, Float> {
        // Snapped windows fill their zone exactly; others keep a small margin.
        val m = if (w.snap != null) 0f else 8f
        return min(if (w.width > 0f) w.width else w.kind.w, deskW - m) to min(if (w.height > 0f) w.height else w.kind.h, deskH - m)
    }

    // ---------- snapping ----------
    /** Snap zone under a finger at desktop position [x], [y] (dp), or null. */
    fun zoneAt(x: Float, y: Float): SnapZone? {
        val e = 22f
        return when {
            y < e -> if (x < deskW * 0.22f || x > deskW * 0.78f) SnapZone.TOP else SnapZone.MAX
            y > deskH - e -> SnapZone.BOTTOM
            x < e -> SnapZone.LEFT
            x > deskW - e -> SnapZone.RIGHT
            else -> null
        }
    }

    fun zoneRect(z: SnapZone): Rect = when (z) {
        SnapZone.LEFT -> Rect(0f, 0f, deskW / 2, deskH)
        SnapZone.RIGHT -> Rect(deskW / 2, 0f, deskW, deskH)
        SnapZone.TOP -> Rect(0f, 0f, deskW, deskH / 2)
        SnapZone.BOTTOM -> Rect(0f, deskH / 2, deskW, deskH)
        SnapZone.MAX -> Rect(0f, 0f, deskW, deskH)
    }

    fun snapTo(w: Win, z: SnapZone) {
        if (w.kind.dialog) return
        if (z == SnapZone.MAX) { w.max = true; return }
        if (w.snap == null && !w.max) { val (ww, hh) = winSize(w); w.preSnap = floatArrayOf(w.x, w.y, ww, hh) }
        w.max = false
        val r = zoneRect(z)
        w.x = r.left; w.y = r.top; w.width = r.width; w.height = r.height; w.snap = z
        focus(w)
    }

    /** Back to the size it had before snapping. */
    fun unsnap(w: Win) {
        val p = w.preSnap
        w.snap = null; w.preSnap = null
        if (p != null) { w.x = p[0]; w.y = p[1]; w.width = p[2]; w.height = p[3] }
    }

    /** A title-bar drag begins at desktop point [px], [py]: maximised and snapped windows come loose under the finger. */
    fun dragStart(w: Win, px: Float, py: Float) {
        if (w.kind.dialog) return
        if (w.max || w.snap != null) {
            val (curW, _) = if (w.max) deskW to deskH else winSize(w)
            val frac = if (w.max) px / max(1f, deskW) else ((px - w.x) / max(1f, curW)).coerceIn(0f, 1f)
            if (w.snap != null) unsnap(w)
            w.max = false
            val (ww, _) = winSize(w)
            w.x = px - ww * frac; w.y = max(0f, py - 14f)
        }
    }

    fun dragMove(w: Win, dx: Float, dy: Float, px: Float, py: Float) {
        moveBy(w, dx, dy)
        // Only write when the zone changes: a state write per touch event recomposes the whole screen.
        val z = if (w.kind.dialog) null else zoneAt(px, py)
        val cur = snapPreview
        if (z == null) { if (cur != null) snapPreview = null }
        else if (cur == null || cur.first != w || cur.second != zoneRect(z)) snapPreview = w to zoneRect(z)
    }

    fun dragEnd(w: Win) {
        val target = snapPreview?.takeIf { it.first == w }
        snapPreview = null
        if (target != null) zoneAt(target.second)?.let { snapTo(w, it) }
    }

    private fun zoneAt(r: Rect): SnapZone? = SnapZone.entries.firstOrNull { zoneRect(it) == r }

    /** Window menu: the title bar's long-press or the icon's tap. */
    fun windowMenu(w: Win): List<MenuItem> = buildList {
        val loose = w.max || w.snap != null
        add(MenuItem("Restore", enabled = loose) { if (w.max) w.max = false else unsnap(w) })
        if (!w.kind.dialog) {
            add(MenuItem("Minimize") { minimize(w) })
            add(MenuItem("Maximize", enabled = !w.max) { w.max = true })
            add(MenuItem("Snap", sub = listOf(SnapZone.LEFT, SnapZone.RIGHT, SnapZone.TOP, SnapZone.BOTTOM).map { z ->
                MenuItem(z.label, checked = w.snap == z, radio = true) { snapTo(w, z) }
            }))
        }
        if (!w.kind.dialog) add(MenuItem("Full screen", checked = w.full) { setFull(w, !w.full) })
        if (w.kind.multi) {
            add(MenuItem("-"))
            add(MenuItem("New window") {
                if (w.kind == Builtin.APPWIN) open(Builtin.APPWIN, arg = w.arg, newWindow = true) else open(w.kind, arg = w.arg, newWindow = true)
            })
        }
        add(MenuItem("-"))
        add(MenuItem("Close", bold = true) { close(w) })
    }

    /** Switcher or taskbar preview picked a window. */
    fun switchTo(w: Win) { switcher = false; taskPreview = null; restore(w) }

    /** Bottom-right size grip. */
    fun resizeBy(w: Win, dx: Float, dy: Float) {
        if (w.max || w.kind.dialog) return
        if (w.snap != null) { w.snap = null; w.preSnap = null }
        val (ww, hh) = winSize(w)
        w.width = (ww + dx).coerceIn(min(200f, deskW), max(200f, deskW - w.x - 4f))
        w.height = (hh + dy).coerceIn(min(150f, deskH), max(150f, deskH - w.y - 4f))
    }

    fun focus(w: Win) { if (w.z != zTop || zTop == 0) w.z = ++zTop }

    /** The desktop changed size (rotation, display change): keep snapped windows on their zones and the rest reachable. */
    fun fitWindows() {
        if (deskW <= 0f || deskH <= 0f) return
        windows.forEach { w ->
            if (w.kind.dialog) { val (ww, hh) = winSize(w); w.x = w.x.coerceIn(0f, max(0f, deskW - ww)); w.y = w.y.coerceIn(0f, max(0f, deskH - hh)); return@forEach }
            val z = w.snap
            if (z != null) { val r = zoneRect(z); w.x = r.left; w.y = r.top; w.width = r.width; w.height = r.height; return@forEach }
            val (ww, hh) = winSize(w)
            if (w.width > 0f) w.width = ww
            if (w.height > 0f) w.height = hh
            w.x = w.x.coerceIn(min(0f, deskW - ww), max(0f, deskW - ww))
            w.y = w.y.coerceIn(0f, max(0f, deskH - min(hh, 34f)))
        }
    }
    fun minimize(w: Win) {
        val to = taskRects[w.id]
        if (to != null && !w.min) zoom = ZoomSpec(winRect(w), to)
        w.min = true
    }
    fun restore(w: Win) {
        val wasMin = w.min
        w.min = false; focus(w)
        if (wasMin) zoomIn(w, taskRects[w.id])
    }
    fun close(w: Win, force: Boolean = false) {
        val doc = if (w.kind == Builtin.NOTEPAD) noteDocs[w.id] else null
        if (!force && doc != null && doc.dirty) {
            focus(w)
            msgBox(DialogSpec(
                "Notepad", MsgIcon.QUESTION, "Save changes to ${doc.name ?: "Untitled"}?",
                listOf(
                    "Save" to { if (doc.uri != null && noteSave(doc)) close(w, true) else noteSaveAs(doc) { close(w, true) } },
                    "Don't save" to { close(w, true) },
                    "Cancel" to {},
                ),
            ))
            return
        }
        zoomOut(w)
        windows.remove(w); taskRects.remove(w.id)
        if (snapPreview?.first == w) snapPreview = null
        if (taskPreview?.w == w) taskPreview = null
        if (w.kind == Builtin.WEB || w.kind == Builtin.PROGRAM) webPages.remove(w.id)?.destroy()
        if (w.kind == Builtin.APPWIN) appDisplays.remove(w.id)?.let { id -> runCatching { ShizukuBridge.service?.release(id) } }
        if (w.kind == Builtin.PLUGIN) w.arg?.let { Plugins.closed(it) }
        if (w.kind == Builtin.MSGBOX) dialogs.remove(w.arg)
        if (w.kind == Builtin.NOTEPAD) noteDocs.remove(w.id)
    }

    // ---------- message boxes ----------
    val dialogs = HashMap<String, DialogSpec>()

    fun msgBox(d: DialogSpec) {
        val id = java.lang.Long.toString(System.nanoTime(), 36)
        dialogs[id] = d
        // Height: room for the text plus buttons, unless the dialog asks for more.
        val lines = d.text.length / 34 + d.text.count { it == '\n' } + 1
        val h = if (d.height > 0f) d.height else (130f + lines * 19f).coerceAtMost(420f)
        open(Builtin.MSGBOX, arg = id, size = d.width to h)
    }

    fun error(title: String, text: String) = msgBox(DialogSpec(title, MsgIcon.ERROR, text))

    fun confirm(title: String, text: String, yes: String, onYes: () -> Unit) =
        msgBox(DialogSpec(title, MsgIcon.QUESTION, text, listOf(yes to onYes, "Cancel" to {})))

    fun appProps(key: String) { if (repo.find(key) != null) open(Builtin.APPPROPS, arg = key) }
    fun toggleMax(w: Win) {
        if (w.kind.dialog) return
        if (w.snap != null && !w.max) { unsnap(w); return }
        w.max = !w.max
    }

    fun moveBy(w: Win, dx: Float, dy: Float) {
        if (w.max) return
        val (ww, _) = winSize(w)
        w.x = (w.x + dx).coerceIn(80f - ww, max(80f - ww, deskW - 80f))
        w.y = (w.y + dy).coerceIn(0f, max(0f, deskH - 34f))
    }

    fun taskTap(w: Win) { if (focused == w) minimize(w) else restore(w) }

    // ---------- system buttons ----------
    /** Back: close the topmost thing; a launcher never exits. */
    fun back() {
        when {
            menu != null -> menu = null
            switcher -> switcher = false
            taskPreview != null -> taskPreview = null
            mediaFlyout -> mediaFlyout = false
            flyout != null -> flyout = null
            startOpen -> startOpen = false
            windows.any { it.full && !it.min } && immersive -> windows.filter { it.full }.maxByOrNull { it.z }?.full = false
            standby -> standby = false
            // Back inside an app window goes to the app, like the phone's own Back.
            focused?.kind == Builtin.APPWIN && appDisplays[focused!!.id] != null ->
                runCatching { ShizukuBridge.service?.key(appDisplays[focused!!.id]!!, android.view.KeyEvent.KEYCODE_BACK) }
            // Back in Web Explorer leaves full-screen video, then goes back a page.
            focused?.kind == Builtin.WEB && webPages[focused!!.id]?.tab?.fullscreen == true -> webPages[focused!!.id]!!.tab!!.session.exitFullScreen()
            focused?.kind == Builtin.WEB && webPages[focused!!.id]?.popupSession != null -> webPages[focused!!.id]!!.closePopup()
            focused?.kind == Builtin.WEB && webPages[focused!!.id]?.overview == true -> webPages[focused!!.id]!!.overview = false
            focused?.kind == Builtin.WEB && webPages[focused!!.id]?.find != null -> webPages[focused!!.id]!!.endFind()
            focused?.kind == Builtin.WEB && webPages[focused!!.id]?.tab?.canBack == true -> webPages[focused!!.id]!!.tab!!.session.goBack()
            focused != null -> close(focused!!)
            page > 0 -> goPage(0)
        }
    }

    /** Home pressed while already home: show the desktop. */
    fun home() {
        // Home on an already clear desktop goes to the first page.
        if (!startOpen && menu == null && windows.all { it.min }) page = 0
        menu = null; startOpen = false; balloon = null; mediaFlyout = false; flyout = null; switcher = false; taskPreview = null
        windows.forEach { it.min = true }
    }

    /** Quick Launch's Show Desktop: minimize everything, or bring it all back if already clear. */
    fun showDesktop() {
        if (windows.any { !it.min }) home() else windows.forEach { it.min = false }
    }

    // ---------- Secure Mode ----------
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    fun secureToggle() { if (SecureMode.on) confirmExitSecure() else confirmEnterSecure() }

    private fun confirmEnterSecure() {
        if (!shizukuReady()) { error("Secure Mode", "Secure Mode needs Shizuku running and allowed for RetroDesk."); return }
        confirm(
            "Secure Mode",
            "Web Explorer goes through Tor only. Files live in a private sandbox. " +
                "${SecureMode.targets(ctx, prefs.secureKeep).size} apps are turned off and the screen is pinned. " +
                "When you exit, apps come back, everything from this session is erased and RetroDesk restarts.",
            "Enter",
        ) { enterSecure() }
    }

    private fun confirmExitSecure() {
        confirm("Exit Secure Mode", "Everything from this session will be erased.", "Exit") { exitSecure() }
    }

    private fun enterSecure() {
        // 1. Remember exactly how things are, so exiting can put them back.
        saveSettings(); saveDesk(); saveWidgets(); widgetCtl?.recordProviders()
        val snap = runCatching { SecureMode.snapshotFile(ctx).writeText(prefs.export(appVersion)) }
        if (snap.isFailure) { error("Secure Mode", "Couldn't prepare the session."); return }
        Thread {
            val prev = runCatching { privSh("settings get secure lock_to_app_enabled").trim() }.getOrDefault("0")
            runCatching { SecureMode.lockAppFile(ctx).writeText(if (prev == "1") "1" else "0") }
            runCatching { privSh("settings put secure lock_to_app_enabled 1") }
            runCatching { SecureMode.disableApps(ctx, SecureMode.targets(ctx, prefs.secureKeep).map { it.first }) }
            mainHandler.post {
                prefs.secureOn = true
                SecureMode.root = SecureMode.create(ctx)
                SecureMode.on = true
                prefs.notes = ""; noteDocs.clear()
                torWeb = true; saveSettings()                 // Tor is part of Secure Mode
                SecureMode.clearClipboard(ctx)
                restartLauncher()                              // close everything that was open
                (ctx as? android.app.Activity)?.let { a -> runCatching { a.startLockTask() } }
            }
        }.start()
    }

    private fun exitSecure() {
        (ctx as? android.app.Activity)?.let { a -> runCatching { a.stopLockTask() } }
        Thread {
            val prev = runCatching { SecureMode.lockAppFile(ctx).readText().trim() }.getOrDefault("0")
            runCatching { privSh("settings put secure lock_to_app_enabled ${if (prev == "1") 1 else 0}") }
            val _back = if (shizukuReady()) runCatching { SecureMode.reenableApps(ctx) }.getOrDefault(false) else false
            mainHandler.post {
                SecureMode.ending = true
                webPages.values.forEach { it.destroy() }; webPages.clear(); windows.clear()
                SecureMode.wipe(ctx)
                SecureMode.restore(ctx, prefs)
                SecureMode.on = false; SecureMode.root = null
                // A new process, so nothing from the session is left in memory.
                val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(ctx, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                ctx.startActivity(home)
                mainHandler.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 400)
            }
        }.start()
    }

    /** Pins the screen again if Android's pinning was left (Back + Overview) during a session. */
    fun repin() {
        if (!SecureMode.on) return
        val a = ctx as? android.app.Activity ?: return
        val am = a.getSystemService(android.app.ActivityManager::class.java)
        if (am.lockTaskModeState == android.app.ActivityManager.LOCK_TASK_MODE_NONE) runCatching { a.startLockTask() }
    }

    /** Apps that Secure Mode disabled and couldn't bring back (Shizuku was down). Tries again whenever Shizuku is ready. */
    var appsPending by mutableStateOf(SecureMode.pending(ctx).size)

    fun reenableNow() {
        if (!shizukuReady()) { error("Secure Mode", "Start Shizuku and allow RetroDesk first, then try again."); return }
        Thread {
            val ok = SecureMode.reenableApps(ctx)
            mainHandler.post { appsPending = SecureMode.pending(ctx).size; repo.reload(); if (!ok) error("Secure Mode", "Some apps are still off. In Android Settings > Apps, open the app and tap Enable.") }
        }.start()
    }

    fun restartLauncher() {
        webPages.values.forEach { it.destroy() }; webPages.clear()
        windows.clear(); startOpen = false; menu = null; balloon = null
        repo.reload()
    }
}

private const val REQ_DOC = 4201
val GESTURE_DEFAULTS = mapOf("up" to "start", "down" to "shade", "left" to "next", "right" to "prev", "double" to "none")
const val AUTO_BACKUP = "retrodesk-autobackup.json"

/** Files cut or copied in File Explorer, waiting to be pasted. */
class FileClip(val files: List<java.io.File>, val cut: Boolean)

/** Explorer's DOS-style name for a path: the storage root is C:, a removable card D:. */
fun explorerName(path: String): String {
    val f = java.io.File(path)
    return when {
        path == phoneRoot().path -> "Internal storage (C:)"
        f.parentFile?.path == "/storage" -> "SD card (D:)"
        else -> f.name
    }
}
