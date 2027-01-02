package dev.retrodesk.launcher

import android.content.Context
import androidx.core.content.edit

enum class SkinKind { CLASSIC, LUNA, AERO }

data class DeskItem(val key: String, val c: Int, val r: Int, val p: Int = 0)

data class Folder(val id: String, val name: String, val items: List<String>) { val key get() = "f:$id" }

const val WEB_DEFAULT_HOME = "https://www.google.com/"

data class WidgetItem(val id: Int, val x: Float, val y: Float, val w: Float, val h: Float, val p: Int = 0)

/** Small settings store. Lists are kept as delimited strings; keys never contain '|' or '@'. */
/** HyperBoard options and their defaults (the keyboard uses the same defaults). */
val KB_EXTRA = mapOf(
    "layout" to "qwerty", "corner" to "-1", "font" to "sans", "bold" to "0", "popup" to "1", "hints" to "0",
    "longms" to "380", "vibe" to "0", "cursor" to "14", "repeat" to "45", "emojikey" to "1", "clipkey" to "1",
    "tools" to "1", "toolbar" to "themes,settings,gif,sticker,image,emoji,clip,edit,kit",
    "calc" to "1", "swipedel" to "1", "leftkey" to "auto", "spacew" to "4", "numh" to "100", "striph" to "100", "borders" to "1",
    "gifsrc" to "klipy", "imgsrc" to "openverse", "klipykey" to "", "giphykey" to "", "safe" to "1", "packs" to "0",
)

class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("retrodesk", Context.MODE_PRIVATE)

    private var open: android.content.SharedPreferences.Editor? = null
    private var owner: Thread? = null

    private fun write(action: android.content.SharedPreferences.Editor.() -> Unit) {
        val e = open
        if (e != null && owner == Thread.currentThread()) e.action() else p.edit(action = action)
    }

    /**
     * Collects every setting written inside [block] into one save. Android otherwise queues a file write
     * per setting, which stalls sliders and the switch away from RetroDesk. Don't read settings back inside it.
     */
    fun batch(block: () -> Unit) {
        if (open != null) return block()
        val e = p.edit()
        owner = Thread.currentThread(); open = e
        try { block() } finally { open = null; owner = null; e.apply() }
    }

    val firstRun: Boolean get() = !p.contains("desk")

    /** Every setting as JSON, for Control Panel's backup. [version] and the time go in a header. */
    fun export(version: String = ""): String {
        val o = org.json.JSONObject()
        p.all.forEach { (k, v) ->
            when (v) {
                is Boolean -> o.put(k, org.json.JSONObject().put("b", v))
                is Int -> o.put(k, org.json.JSONObject().put("i", v))
                is Long -> o.put(k, org.json.JSONObject().put("l", v))
                is Float -> o.put(k, org.json.JSONObject().put("f", v.toDouble()))
                is String -> o.put(k, org.json.JSONObject().put("s", v))
            }
        }
        return org.json.JSONObject().put("retrodesk", 1).put("app", version).put("saved", System.currentTimeMillis())
            .put("prefs", o).toString(2)
    }

    /** What a backup holds, for the confirm box; null if it isn't one. */
    fun describe(json: String): String? = runCatching {
        val root = org.json.JSONObject(json)
        if (!root.has("retrodesk")) return null
        val o = root.getJSONObject("prefs")
        val saved = root.optLong("saved", 0L)
        val desk = o.optJSONObject("desk")?.optString("s").orEmpty().split('|').count { it.isNotBlank() }
        val widgets = o.optJSONObject("widgets")?.optString("s").orEmpty().split('|').count { it.isNotBlank() }
        buildString {
            if (saved > 0) append("Saved ").append(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(saved)))
            root.optString("app").takeIf { it.isNotBlank() }?.let { append(" from RetroDesk ").append(it) }
            if (isNotEmpty()) append(".\n")
            append("$desk desktop icons, $widgets widgets.")
        }
    }.getOrNull()

    /** Widget providers by widget id, so widgets can be re-attached after a restore on a fresh install. */
    var widgetProviders: Map<Int, String>
        get() = (p.getString("widgetProviders", "") ?: "").split('|').mapNotNull { e ->
            val i = e.indexOf('='); if (i <= 0) null else e.substring(0, i).toIntOrNull()?.let { it to e.substring(i + 1) }
        }.toMap()
        set(v) = write { putString("widgetProviders", v.entries.joinToString("|") { "${it.key}=${it.value}" }) }

    // Web Explorer.
    var webHome: String
        get() = p.getString("webHome", null) ?: WEB_DEFAULT_HOME
        set(v) = write { putString("webHome", v) }
    var webAdblock: Boolean
        get() = p.getBoolean("webAdblock", true)
        set(v) = write { putBoolean("webAdblock", v) }
    /** Page text size in percent. */
    var webTextSize: Int
        get() = p.getInt("webTextSize", 100)
        set(v) = write { putInt("webTextSize", v) }
    var webDesktop: Boolean
        get() = p.getBoolean("webDesktop", false)
        set(v) = write { putBoolean("webDesktop", v) }
    /** Favorites and recent pages as title/url pairs, newest history first. */
    var webFavorites: List<Pair<String, String>>
        get() = pairs("webFavorites")
        set(v) = setPairs("webFavorites", v)
    var webHistory: List<Pair<String, String>>
        get() = pairs("webHistory")
        set(v) = setPairs("webHistory", v.take(80))

    private fun pairs(key: String): List<Pair<String, String>> = runCatching {
        val a = org.json.JSONArray(p.getString(key, "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); o.optString("t") to o.optString("u") }.filter { it.second.isNotBlank() }
    }.getOrDefault(emptyList())

    private fun setPairs(key: String, v: List<Pair<String, String>>) {
        val a = org.json.JSONArray()
        v.forEach { a.put(org.json.JSONObject().put("t", it.first).put("u", it.second)) }
        write { putString(key, a.toString()) }
    }

    /** Set once Web Explorer has been put on the desktop for people upgrading. */
    var seededWeb: Boolean
        get() = p.getBoolean("seededWeb", false)
        set(v) = write { putBoolean("seededWeb", v) }

    /** Daily copy of the backup in Documents/RetroDesk. */
    var deskPages: Int
        get() = p.getInt("deskPages", 1).coerceIn(1, 5)
        set(v) = write { putInt("deskPages", v) }
    /** What each desktop gesture does, as slot=action. */
    var gestures: Map<String, String>
        get() = (p.getString("gestures", "") ?: "").split('|').mapNotNull { e ->
            val i = e.indexOf('='); if (i <= 0) null else e.substring(0, i) to e.substring(i + 1)
        }.toMap()
        set(v) = write { putString("gestures", v.entries.joinToString("|") { "${it.key}=${it.value}" }) }
    /** Automation rules, each "trigger>action". */
    var rules: List<String>
        get() = (p.getString("rules", "") ?: "").split('|').filter { '>' in it }
        set(v) = write { putString("rules", v.joinToString("|")) }
    /** When the timed rules were last looked at. */
    var ruleCheck: Long
        get() = p.getLong("ruleCheck", 0L)
        set(v) = write { putLong("ruleCheck", v) }
    var autoBackup: Boolean
        get() = p.getBoolean("autoBackup", false)
        set(v) = write { putBoolean("autoBackup", v) }
    var lastAutoBackup: Long
        get() = p.getLong("lastAutoBackup", 0L)
        set(v) = write { putLong("lastAutoBackup", v) }

    /** Replaces every setting from a backup. Returns false if the text isn't a RetroDesk backup. */
    fun import(json: String): Boolean {
        val o = runCatching { org.json.JSONObject(json).getJSONObject("prefs") }.getOrNull() ?: return false
        p.edit(commit = true) {
            clear()
            o.keys().forEach { k ->
                val e = o.getJSONObject(k)
                when {
                    e.has("b") -> putBoolean(k, e.getBoolean("b"))
                    e.has("i") -> putInt(k, e.getInt("i"))
                    e.has("l") -> putLong(k, e.getLong("l"))
                    e.has("f") -> putFloat(k, e.getDouble("f").toFloat())
                    e.has("s") -> putString(k, e.getString("s"))
                }
            }
        }
        return true
    }

    /** Theme id (THEMING.md section 5). Migrates the old "skin" enum the first time. */
    var theme: String
        get() = Themes.canon(p.getString("theme", null)
            ?: p.getString("skin", null)?.lowercase()?.takeIf { it in listOf("classic", "luna", "aero") }
            ?: "bevel")!!
        set(v) = write { putString("theme", v) }
    var darkMode: Boolean
        get() = p.getBoolean("darkMode", false)
        set(v) = write { putBoolean("darkMode", v) }
    var colour: String
        get() = p.getString("colour", null) ?: "default"
        set(v) = write { putString("colour", v) }
    /** Installed theme files, as their JSON text, in install order. */
    var themeFiles: List<String>
        get() = runCatching {
            val a = org.json.JSONArray(p.getString("themeFiles", "[]"))
            (0 until a.length()).map { a.getString(it) }
        }.getOrDefault(emptyList())
        set(v) = write { putString("themeFiles", org.json.JSONArray(v).toString()) }

    var wall: String
        get() = p.getString("wall", "default") ?: "default"
        set(v) = write { putString("wall", v) }

    var iconLarge: Boolean
        get() = p.getBoolean("iconLarge", true)
        set(v) = write { putBoolean("iconLarge", v) }

    /** Milliseconds to hold an icon before it can be moved, and to hover over another before it groups or deletes. */
    var iconHoldMs: Int
        get() = p.getInt("iconHoldMs", 500)
        set(v) = write { putInt("iconHoldMs", v) }
    var groupHoldMs: Int
        get() = p.getInt("groupHoldMs", 900)
        set(v) = write { putInt("groupHoldMs", v) }
    var weekMon: Boolean
        get() = p.getBoolean("weekMon", false)
        set(v) = write { putBoolean("weekMon", v) }
    /** Size of context menus and tray flyouts: 0.85 small, 1 normal, 1.25 large, 1.5 extra large. */
    var menuScale: Float
        get() = p.getFloat("menuScale", 1f)
        set(v) = write { putFloat("menuScale", v) }
    // Start menu customization.
    var startPinned: Int
        get() = p.getInt("startPinned", 6)
        set(v) = write { putInt("startPinned", v) }
    var startFrequent: Int
        get() = p.getInt("startFrequent", 5)
        set(v) = write { putInt("startFrequent", v) }
    var startHidden: String
        get() = p.getString("startHidden", "") ?: ""
        set(v) = write { putString("startHidden", v) }
    var startUser: String
        get() = p.getString("startUser", "Owner") ?: "Owner"
        set(v) = write { putString("startUser", v) }
    var startBanner: String
        get() = p.getString("startBanner", "Retrodesk") ?: "Retrodesk"
        set(v) = write { putString("startBanner", v) }
    var startAvatar: String
        get() = p.getString("startAvatar", "user") ?: "user"
        set(v) = write { putString("startAvatar", v) }
    var startSub: Boolean
        get() = p.getBoolean("startSub", true)
        set(v) = write { putBoolean("startSub", v) }
    var startWidth: Float
        get() = p.getFloat("startWidth", 1f)
        set(v) = write { putFloat("startWidth", v) }
    var startRows: Int
        get() = p.getInt("startRows", 1)
        set(v) = write { putInt("startRows", v) }
    var startExtra: String
        get() = p.getString("startExtra", "") ?: ""
        set(v) = write { putString("startExtra", v) }
    var taskGroup: Boolean
        get() = p.getBoolean("taskGroup", true)
        set(v) = write { putBoolean("taskGroup", v) }
    var openFull: Boolean
        get() = p.getBoolean("openFull", false)
        set(v) = write { putBoolean("openFull", v) }
    /** True while a Secure Mode session is running; if it is still true at launch, the session was cut short. */
    var secureOn: Boolean
        get() = p.getBoolean("secureOn", false)
        set(v) = p.edit(commit = true) { putBoolean("secureOn", v) }
    /** Apps Secure Mode leaves enabled, on top of the essentials it always keeps. */
    var secureKeep: Set<String>
        get() = (p.getString("secureKeep", "") ?: "").split(',').filter { it.isNotBlank() }.toSet()
        set(v) = write { putString("secureKeep", v.joinToString(",")) }
    /** On-screen keyboard (HyperBoard app) settings, sent to it by [ThemeProvider]. */
    var kbOneHand: String
        get() = p.getString("kbOneHand", "off") ?: "off"
        set(v) = write { putString("kbOneHand", v) }
    var kbMargin: Int
        get() = p.getInt("kbMargin", 0)
        set(v) = write { putInt("kbMargin", v) }
    var kbGap: Int
        get() = p.getInt("kbGap", 3)
        set(v) = write { putInt("kbGap", v) }
    var kbText: Int
        get() = p.getInt("kbText", 100)
        set(v) = write { putInt("kbText", v) }
    var kbClick: Boolean
        get() = p.getBoolean("kbClick", false)
        set(v) = write { putBoolean("kbClick", v) }
    var kbAutoFix: Boolean
        get() = p.getBoolean("kbAutoFix", true)
        set(v) = write { putBoolean("kbAutoFix", v) }
    var kbAutoCap: Boolean
        get() = p.getBoolean("kbAutoCap", true)
        set(v) = write { putBoolean("kbAutoCap", v) }
    var kbDouble: Boolean
        get() = p.getBoolean("kbDouble", true)
        set(v) = write { putBoolean("kbDouble", v) }
    var kbSwipe: Boolean
        get() = p.getBoolean("kbSwipe", true)
        set(v) = write { putBoolean("kbSwipe", v) }
    /** Package Manager: address of the catalog JSON. */
    var catalogUrl: String
        get() = p.getString("catalogUrl", "") ?: ""
        set(v) = write { putString("catalogUrl", v) }

    /** Words and "shortcut = expansion" lines, symbol rows and long-press letters for HyperBoard. */
    var kbWords: String
        get() = p.getString("kbWords", "") ?: ""
        set(v) = write { putString("kbWords", v) }
    var kbSymbols: String
        get() = p.getString("kbSymbols", "") ?: ""
        set(v) = write { putString("kbSymbols", v) }
    var kbAlts: String
        get() = p.getString("kbAlts", "") ?: ""
        set(v) = write { putString("kbAlts", v) }
    /** Newer keyboard options, kept as text and sent to HyperBoard as they are. */
    fun kbx(k: String): String = p.getString("kbx_$k", null) ?: KB_EXTRA.getValue(k)
    fun setKbx(k: String, v: String) = write { putString("kbx_$k", v) }
    var kbHeight: Int
        get() = p.getInt("kbHeight", 100)
        set(v) = write { putInt("kbHeight", v) }
    var kbNumbers: Boolean
        get() = p.getBoolean("kbNumbers", true)
        set(v) = write { putBoolean("kbNumbers", v) }
    var kbPc: Boolean
        get() = p.getBoolean("kbPc", true)
        set(v) = write { putBoolean("kbPc", v) }
    var kbHaptic: Boolean
        get() = p.getBoolean("kbHaptic", true)
        set(v) = write { putBoolean("kbHaptic", v) }
    var kbSuggest: Boolean
        get() = p.getBoolean("kbSuggest", true)
        set(v) = write { putBoolean("kbSuggest", v) }
    var torWeb: Boolean
        get() = p.getBoolean("torWeb", false)
        set(v) = write { putBoolean("torWeb", v) }
    var startRun: Boolean
        get() = p.getBoolean("startRun", true)
        set(v) = write { putBoolean("startRun", v) }
    var startStandby: Boolean
        get() = p.getBoolean("startStandby", true)
        set(v) = write { putBoolean("startStandby", v) }
    var startRetro: Boolean
        get() = p.getBoolean("startRetro", true)
        set(v) = write { putBoolean("startRetro", v) }
    var startHeader: Boolean
        get() = p.getBoolean("startHeader", true)
        set(v) = write { putBoolean("startHeader", v) }
    var startDirectAll: Boolean
        get() = p.getBoolean("startDirectAll", false)
        set(v) = write { putBoolean("startDirectAll", v) }
    var startByUse: Boolean
        get() = p.getBoolean("startByUse", false)
        set(v) = write { putBoolean("startByUse", v) }
    var tapDouble: Boolean
        get() = p.getBoolean("tapDouble", false)
        set(v) = write { putBoolean("tapDouble", v) }

    var seconds: Boolean
        get() = p.getBoolean("seconds", false)
        set(v) = write { putBoolean("seconds", v) }

    var trayIcons: Boolean
        get() = p.getBoolean("trayIcons", true)
        set(v) = write { putBoolean("trayIcons", v) }

    var notes: String
        get() = p.getString("notes", "") ?: ""
        set(v) = write { putString("notes", v) }

    var desk: List<DeskItem>
        get() = (p.getString("desk", "") ?: "").split('|').mapNotNull { s ->
            runCatching {
                val at = s.lastIndexOf('@')
                val n = s.substring(at + 1).split(',')
                DeskItem(s.substring(0, at), n[0].toInt(), n[1].toInt(), n.getOrNull(2)?.toInt() ?: 0)
            }.getOrNull()
        }
        set(v) = write { putString("desk", v.joinToString("|") { "${it.key}@${it.c},${it.r}" + (if (it.p > 0) ",${it.p}" else "") }) }

    /** Cap on the real-file bin in MB; 0 means keep everything until emptied. */
    var binCapMb: Int
        get() = p.getInt("binCapMb", 0)
        set(v) = write { putInt("binCapMb", v) }
    var quickFolders: List<String>
        get() = (p.getString("quickFolders", "") ?: "").split('|').filter { it.isNotBlank() }
        set(v) = write { putString("quickFolders", v.joinToString("|")) }
    var bin: List<String>
        get() = (p.getString("bin", "") ?: "").split('|').filter { it.isNotBlank() }
        set(v) = write { putString("bin", v.joinToString("|")) }

    var quick: List<String>
        get() = (p.getString("quick", "") ?: "").split('|').filter { it.isNotBlank() }
        set(v) = write { putString("quick", v.joinToString("|")) }

    /** Launch counts for the Start menu's frequently-used list, stored as key=count. */
    var usage: Map<String, Int>
        get() = (p.getString("usage", "") ?: "").split('|').mapNotNull { e ->
            val i = e.lastIndexOf('='); if (i <= 0) null else e.substring(i + 1).toIntOrNull()?.let { e.substring(0, i) to it }
        }.toMap()
        set(v) = write { putString("usage", v.entries.joinToString("|") { "${it.key}=${it.value}" }) }

    /** Quiet mode: no notification balloons. */
    var quiet: Boolean
        get() = p.getBoolean("quiet", false)
        set(v) = write { putBoolean("quiet", v) }

    /** Tray and clock in a bar across the status-bar strip instead of the taskbar. */
    /** Widgets line up with the desktop icon grid when dropped or resized. */
    var widgetSnap: Boolean
        get() = p.getBoolean("widgetSnap", true)
        set(v) = write { putBoolean("widgetSnap", v) }
    var topBar: Boolean
        get() = p.getBoolean("topBar", true)
        set(v) = write { putBoolean("topBar", v) }

    /** Open Android apps in freeform windows when the phone supports them. */
    /** How Android apps open: 0 full screen, 1 in RetroDesk windows (Shizuku), 2 in Android's floating windows. */
    var appWinMode: Int
        get() = p.getInt("appWinMode", 1)
        set(v) = write { putInt("appWinMode", v) }

    /** Hardware keyboard shortcuts: on/off, and "ACTION=chord;..." for the ones the user changed ("ACTION=" means cleared). */
    var kbOn: Boolean
        get() = p.getBoolean("kbOn", true)
        set(v) = write { putBoolean("kbOn", v) }
    var kbMap: String
        get() = p.getString("kbMap", "") ?: ""
        set(v) = write { putString("kbMap", v) }

    /** Length of menu and window animations in ms; 0 turns them off. */
    var animMs: Int
        get() = p.getInt("animMs", 190)
        set(v) = write { putInt("animMs", v) }
    /** "part=style,..." for the arrivals you changed. */
    var motion: String
        get() = p.getString("motion", "") ?: ""
        set(v) = write { putString("motion", v) }
    /** Your own shape and colour choices, see [Looks]. */
    var looks: String
        get() = p.getString("looks", "") ?: ""
        set(v) = write { putString("looks", v) }

    var pixelIcons: Boolean
        get() = p.getBoolean("pixelIcons", false)
        set(v) = write { putBoolean("pixelIcons", v) }

    /** Desktop folders as id~name~key,key. Keys never contain '~' or ','. */
    var folders: List<Folder>
        get() = (p.getString("folders", "") ?: "").split('|').mapNotNull { e ->
            val parts = e.split('~'); if (parts.size < 2 || parts[0].isBlank()) null
            else Folder(parts[0], parts[1], parts.getOrNull(2)?.split(',')?.filter { it.isNotBlank() } ?: emptyList())
        }
        set(v) = write { putString("folders", v.joinToString("|") { "${it.id}~${it.name.replace(Regex("[~|]"), "")}~${it.items.joinToString(",")}" }) }

    /** Android widgets on the desktop as appWidgetId@x,y,w,h (dp). */
    var widgets: List<WidgetItem>
        get() = (p.getString("widgets", "") ?: "").split('|').mapNotNull { e ->
            runCatching {
                val (id, rest) = e.split('@'); val n = rest.split(',').map { it.toFloat() }
                WidgetItem(id.toInt(), n[0], n[1], n[2], n[3], n.getOrNull(4)?.toInt() ?: 0)
            }.getOrNull()
        }
        set(v) = write { putString("widgets", v.joinToString("|") { "${it.id}@${it.x},${it.y},${it.w},${it.h}" + (if (it.p > 0) ",${it.p}" else "") }) }

    /** Clock app: alarms and timers as JSON (read by the alarm receivers too), world-clock zone ids. */
    var alarmsJson: String
        get() = p.getString("alarms", "[]") ?: "[]"
        set(v) = write { putString("alarms", v) }
    var timersJson: String
        get() = p.getString("timers", "[]") ?: "[]"
        set(v) = write { putString("timers", v) }
    var zones: List<String>
        get() = (p.getString("zones", "") ?: "").split('|').filter { it.isNotBlank() }
        set(v) = write { putString("zones", v.joinToString("|")) }

    /** Text of a Note widget, by widget id. */
    fun widgetNote(id: Int): String = p.getString("wnote$id", "") ?: ""
    fun setWidgetNote(id: Int, v: String) = write { putString("wnote$id", v) }

    var pinned: List<String>
        get() = (p.getString("pinned", "") ?: "").split('|').filter { it.isNotBlank() }
        set(v) = write { putString("pinned", v.joinToString("|")) }
}
