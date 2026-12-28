package dev.retrodesk.launcher

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.webkit.URLUtil
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.io.InputStream
import kotlin.concurrent.thread

private typealias PD = GeckoSession.PromptDelegate
private typealias PR = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>

const val UBO_ID = "uBlock0@raymondhill.net"
const val UBO_ASSET = "resource://android/assets/extensions/ublock/"
const val UBO_AMO = "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi"

/** A file the browser is saving or has saved. */
class WebDownload(val name: String, val url: String, val total: Long) {
    var bytes by mutableStateOf(0L)
    var state by mutableIntStateOf(0) // 0 saving, 1 done, 2 failed
    var dest: File? = null
}

/** A question from a page (alert, confirm, text, choice, sign-in), drawn by the window. */
class PromptUi(
    val title: String,
    val message: String?,
    val field: String? = null,
    val field2: String? = null,
    val choices: List<Pair<String, String>>? = null,
    val multi: Boolean = false,
    val ok: String? = "OK",
    val cancel: String? = null,
    val done: (ok: Boolean, text: String, text2: String, picked: List<String>) -> Unit,
)

/** One tab: a Gecko session and what the toolbar shows about it. */
class WebTab(val session: GeckoSession, val private: Boolean) {
    var url by mutableStateOf("")
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var loading by mutableStateOf(false)
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    var secure by mutableStateOf(false)
    var issuer by mutableStateOf<String?>(null)
    var fullscreen by mutableStateOf(false)
    var crashed by mutableStateOf(false)
}

/** The Firefox engine, shared by every Web Explorer window, with its add-ons and downloads. */
object Gecko {
    private var rt: GeckoRuntime? = null
    val addons = mutableStateListOf<WebExtension>()
    val downloads = mutableStateListOf<WebDownload>()
    val actions = mutableStateMapOf<String, WebExtension.Action>()
    var popup by mutableStateOf<GeckoSession?>(null)
    var popupOwner: WebPage? = null
    var blocker by mutableStateOf<WebExtension?>(null)
    private val ui = Handler(Looper.getMainLooper())

    fun runtime(s: LauncherState): GeckoRuntime {
        rt?.let { return it }
        val settings = GeckoRuntimeSettings.Builder().aboutConfigEnabled(false).consoleOutput(false).build()
        val r = GeckoRuntime.create(s.ctx.applicationContext, settings)
        rt = r
        r.settings.setAutomaticFontSizeAdjustment(false)
        setTextSize(s.prefs.webTextSize)
        setupExtensions(r, s)
        applyTor(s)
        return r
    }

    private val TOR_PREFS = listOf(
        "network.proxy.type", "network.proxy.socks", "network.proxy.socks_port", "network.proxy.socks_version",
        "network.proxy.socks_remote_dns", "network.proxy.failover_direct", "network.proxy.allow_bypass", "network.proxy.no_proxies_on",
        "network.trr.mode", "media.peerconnection.enabled", "privacy.resistFingerprinting", "geo.enabled",
        "network.dns.disablePrefetch", "network.prefetch-next", "network.predictor.enabled", "network.http.speculative-parallel-limit",
    )

    /**
     * Sends Web Explorer through Tor, or puts it back on the normal network. Until Tor is confirmed the proxy
     * points at a closed port, so nothing can leave by another route (no fallback to a direct connection).
     */
    fun applyTor(s: LauncherState) {
        if (rt == null) return
        val u = GeckoPreferenceController.PREF_BRANCH_USER
        if (!s.torWeb) { TOR_PREFS.forEach { GeckoPreferenceController.clearGeckoUserPref(it) }; return }
        val port = if (TorNet.ready) TorNet.socksPort else 1
        fun i(n: String, v: Int) = GeckoPreferenceController.setGeckoPref(n, v, u)
        fun b(n: String, v: Boolean) = GeckoPreferenceController.setGeckoPref(n, v, u)
        fun t(n: String, v: String) = GeckoPreferenceController.setGeckoPref(n, v, u)
        i("network.proxy.type", 1); t("network.proxy.socks", "127.0.0.1"); i("network.proxy.socks_port", port)
        i("network.proxy.socks_version", 5); b("network.proxy.socks_remote_dns", true)
        b("network.proxy.failover_direct", false); b("network.proxy.allow_bypass", false); t("network.proxy.no_proxies_on", "")
        i("network.trr.mode", 5)                      // no DNS-over-HTTPS side channel
        b("media.peerconnection.enabled", false)      // WebRTC would reveal the real address
        b("privacy.resistFingerprinting", true); b("geo.enabled", false)
        b("network.dns.disablePrefetch", true); b("network.prefetch-next", false); b("network.predictor.enabled", false)
        i("network.http.speculative-parallel-limit", 0)
    }

    fun setTextSize(percent: Int) { rt?.settings?.setFontSizeFactor(percent / 100f) }

    // ---------- add-ons ----------

    private fun setupExtensions(r: GeckoRuntime, s: LauncherState) {
        val c = r.webExtensionController
        c.setPromptDelegate(object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(
                extension: WebExtension, permissions: Array<String>, origins: Array<String>, dataCollectionPermissions: Array<String>,
            ): GeckoResult<WebExtension.PermissionPromptResponse>? {
                val res = GeckoResult<WebExtension.PermissionPromptResponse>()
                if (extension.id == UBO_ID) { res.complete(WebExtension.PermissionPromptResponse(true, true, false)); return res }
                val what = (permissions + origins).take(8).joinToString("\n") { "• $it" }
                s.msgBox(DialogSpec(
                    "Add ${extension.metaData.name ?: "add-on"}?", MsgIcon.QUESTION,
                    "This add-on asks to:\n$what".trim(),
                    listOf(
                        "Add" to { res.complete(WebExtension.PermissionPromptResponse(true, true, false)) },
                        "Cancel" to { res.complete(WebExtension.PermissionPromptResponse(false, false, false)) },
                    ),
                    height = 300f,
                ))
                return res
            }
            override fun onUpdatePrompt(
                extension: WebExtension, newPermissions: Array<String>, newOrigins: Array<String>, newDataCollectionPermissions: Array<String>,
            ): GeckoResult<AllowOrDeny>? = GeckoResult.fromValue(AllowOrDeny.ALLOW)
            override fun onOptionalPrompt(
                extension: WebExtension, permissions: Array<String>, origins: Array<String>, dataCollectionPermissions: Array<String>,
            ): GeckoResult<AllowOrDeny>? = GeckoResult.fromValue(AllowOrDeny.DENY)
        })
        startAdblock(s)
        refreshAddons()
    }

    /** Toolbar button and popup support for an add-on. */
    private fun hookActions(ext: WebExtension) {
        ext.setActionDelegate(object : WebExtension.ActionDelegate {
            override fun onBrowserAction(extension: WebExtension, session: GeckoSession?, action: WebExtension.Action) {
                actions[extension.id + "|" + (session?.hashCode() ?: 0)] = action
            }
            override fun onTogglePopup(extension: WebExtension, action: WebExtension.Action): GeckoResult<GeckoSession>? {
                val p = popupOwner ?: return null
                val ps = GeckoSession(GeckoSessionSettings.Builder().build())
                popup = ps
                p.popupOpened(ps)
                return GeckoResult.fromValue(ps)
            }
        })
    }

    /** uBlock Origin ships inside the app; if that copy is missing it is fetched from Mozilla's add-on site. */
    private fun startAdblock(s: LauncherState) {
        val r = rt ?: return
        val c = r.webExtensionController
        c.ensureBuiltIn(UBO_ASSET, UBO_ID).accept(
            { ext -> if (ext != null) readyBlocker(s, ext) },
            { _ -> c.install(UBO_AMO).accept({ ext -> if (ext != null) readyBlocker(s, ext) }, { _ -> }) },
        )
    }

    private fun readyBlocker(s: LauncherState, ext: WebExtension) {
        val c = rt?.webExtensionController ?: return
        hookActions(ext)
        blocker = ext
        c.setAllowedInPrivateBrowsing(ext, true)
        if (!s.prefs.webAdblock) c.disable(ext, WebExtensionController.EnableSource.USER)
        refreshAddons()
    }

    fun setAdblock(s: LauncherState, on: Boolean) {
        val c = rt?.webExtensionController ?: return
        val ext = blocker ?: return
        s.prefs.webAdblock = on
        (if (on) c.enable(ext, WebExtensionController.EnableSource.USER) else c.disable(ext, WebExtensionController.EnableSource.USER))
            .accept({ refreshAddons() }, { _ -> })
    }

    fun refreshAddons() {
        rt?.webExtensionController?.list()?.accept({ list ->
            addons.clear(); addons.addAll(list.orEmpty())
            list?.forEach { if (it.id != UBO_ID) hookActions(it) }
        }, { _ -> })
    }

    fun installFrom(s: LauncherState, uri: String) {
        val c = rt?.webExtensionController ?: return
        c.install(uri).accept(
            { ext -> refreshAddons(); s.msgBox(DialogSpec("Add-ons", MsgIcon.INFO, "${ext?.metaData?.name ?: "Add-on"} was added.")) },
            { e -> s.error("Add-ons", "Couldn't add it: ${e?.message ?: "unknown error"}") },
        )
    }

    fun remove(s: LauncherState, ext: WebExtension) {
        rt?.webExtensionController?.uninstall(ext)?.accept({ refreshAddons() }, { _ -> s.error("Add-ons", "Couldn't remove it.") })
    }

    fun toggle(ext: WebExtension) {
        val c = rt?.webExtensionController ?: return
        (if (ext.metaData.enabled) c.disable(ext, WebExtensionController.EnableSource.USER) else c.enable(ext, WebExtensionController.EnableSource.USER))
            .accept({ refreshAddons() }, { _ -> })
    }

    // ---------- downloads ----------

    fun downloadDir(s: LauncherState): File {
        val pub = phoneDir(Environment.DIRECTORY_DOWNLOADS)
        pub.mkdirs()
        return if ((s.filesAccess || SecureMode.on) && pub.canWrite()) pub else s.ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: s.ctx.filesDir
    }

    fun save(s: LauncherState, name: String, input: InputStream, total: Long, url: String) {
        val d = WebDownload(name, url, total)
        downloads.add(0, d)
        thread {
            runCatching {
                val dest = Files.freeName(downloadDir(s), name)
                dest.outputStream().buffered().use { out ->
                    input.use { ins ->
                        val buf = ByteArray(32 * 1024)
                        while (true) { val n = ins.read(buf); if (n < 0) break; out.write(buf, 0, n); d.bytes += n }
                    }
                }
                d.dest = dest; d.state = 1
            }.onFailure { d.state = 2 }
            ui.post { s.filesChanged() }
        }
    }

    /** A link the page asks to download, handled by the browser itself. */
    fun fetch(s: LauncherState, r: WebResponse) {
        val h = r.headers.entries.associate { it.key.lowercase() to it.value }
        val mime = h["content-type"]?.substringBefore(';')?.trim()
        if (mime == "application/x-xpinstall" || r.uri.substringBefore('?').endsWith(".xpi")) { runCatching { r.body?.close() }; installFrom(s, r.uri); return }
        val body = r.body ?: return
        save(s, URLUtil.guessFileName(r.uri, h["content-disposition"], mime), body, h["content-length"]?.toLongOrNull() ?: -1L, r.uri)
        s.msgBox(DialogSpec("Download", MsgIcon.INFO, "Saving to Downloads. Progress is in the Downloads window."))
    }

    fun post(r: Runnable, delay: Long = 0) { ui.postDelayed(r, delay) }
}

/**
 * One Web Explorer window's browser. Kept in [LauncherState.webPages] so its tabs survive minimising
 * (the window's composable leaves while minimised) and are closed with the window.
 */
class WebPage(private val s: LauncherState, private val w: Win) {
    private val rt = Gecko.runtime(s)
    val tabs = mutableStateListOf<WebTab>()
    var cur by mutableIntStateOf(0)
    var overview by mutableStateOf(false)
    var prompt by mutableStateOf<PromptUi?>(null)
    var find by mutableStateOf<String?>(null)
    var findInfo by mutableStateOf("")
    var popupSession by mutableStateOf<GeckoSession?>(null)
    val tab: WebTab? get() = tabs.getOrNull(cur)

    val view: GeckoView = GeckoView(s.ctx).apply {
        // TextureView draws inside the window like any other view, so windows can overlap it.
        setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW)
    }

    private fun settings(private: Boolean): GeckoSessionSettings {
        val desktop = s.prefs.webDesktop
        return GeckoSessionSettings.Builder()
            .usePrivateMode(private)
            .userAgentMode(if (desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .viewportMode(if (desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
            .build()
    }

    fun newTab(url: String?, private: Boolean = false, select: Boolean = true): WebTab {
        val private = private || SecureMode.on   // Secure Mode never keeps history, cookies or cache
        val t = WebTab(GeckoSession(settings(private)), private)
        wire(t)
        t.session.open(rt)
        tabs.add(t)
        if (select) select(tabs.lastIndex)
        url?.let { t.session.loadUri(it) }
        return t
    }

    fun select(i: Int) {
        val t = tabs.getOrNull(i) ?: return
        cur = i; overview = false; find = null
        tabs.forEachIndexed { j, x -> if (x.session.isOpen) x.session.setActive(j == i) }
        view.setSession(t.session)
        w.caption = t.title.ifBlank { null }
    }

    fun close(t: WebTab) {
        val i = tabs.indexOf(t); if (i < 0) return
        tabs.removeAt(i)
        runCatching { t.session.close() }
        if (tabs.isEmpty()) newTab(s.prefs.webHome)
        else select(minOf(if (i < cur) cur - 1 else cur, tabs.lastIndex))
    }

    fun go(text: String) {
        val t = text.trim(); if (t.isEmpty()) return
        val looksLikeUrl = t.contains("://") || t.startsWith("about:") || (!t.contains(' ') && (t.contains('.') || t.startsWith("localhost")))
        tab?.session?.loadUri(when {
            !looksLikeUrl -> "https://www.google.com/search?q=" + Uri.encode(t)
            t.contains("://") || t.startsWith("about:") -> t
            else -> "https://$t"
        })
    }
    fun load(u: String) { tab?.session?.loadUri(u) }

    fun reload() { val t = tab ?: return; if (!t.session.isOpen) t.session.open(rt); t.crashed = false; t.session.reload() }

    fun applyDesktop() {
        tabs.forEach {
            val d = s.prefs.webDesktop
            it.session.settings.setUserAgentMode(if (d) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            it.session.settings.setViewportMode(if (d) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
        }
        reload()
    }

    // ---------- page tools ----------

    fun findText(q: String, forward: Boolean = true) {
        val t = tab ?: return
        if (q.isEmpty()) { t.session.finder.clear(); findInfo = ""; return }
        t.session.finder.find(q, if (forward) GeckoSession.FINDER_FIND_FORWARD else GeckoSession.FINDER_FIND_BACKWARDS).accept(
            { r -> findInfo = if (r == null || !r.found) "0" else "${r.current}/${r.total}" },
            { _ -> findInfo = "" },
        )
    }
    fun endFind() { find = null; findInfo = ""; runCatching { tab?.session?.finder?.clear() } }

    fun savePdf() {
        val t = tab ?: return
        t.session.saveAsPdf().accept(
            { ins ->
                if (ins != null) {
                    val name = (t.title.ifBlank { "page" }.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(60)) + ".pdf"
                    Gecko.save(s, name, ins, -1L, t.url)
                    s.msgBox(DialogSpec("Save as PDF", MsgIcon.INFO, "Saving $name to Downloads."))
                }
            },
            { _ -> s.error("Save as PDF", "This page can't be saved as a PDF.") },
        )
    }

    fun pageInfo() {
        val t = tab ?: return
        s.msgBox(DialogSpec(
            "Page properties", MsgIcon.INFO,
            "${t.title.ifBlank { "(no title)" }}\n\n${t.url}\n\n" +
                (if (t.secure) "Connection: secure" + (t.issuer?.let { "\nIssued by: $it" } ?: "") else "Connection: not secure"),
            listOf("OK" to {}, "Copy address" to { s.copyText(t.url) }), height = 280f,
        ))
    }

    fun popupOpened(ps: GeckoSession) { ps.open(rt); popupSession = ps }
    fun closePopup() { popupSession?.let { runCatching { it.close() } }; popupSession = null; Gecko.popup = null }

    // ---------- context menu ----------

    private fun contextMenu(t: WebTab, x: Int, y: Int, e: GeckoSession.ContentDelegate.ContextElement) {
        val link = e.linkUri
        val img = e.srcUri.takeIf { e.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE }
        val items = buildList {
            if (link != null) {
                add(MenuItem("Open", bold = true) { t.session.loadUri(link) })
                add(MenuItem("Open in new tab") { newTab(link, t.private, select = false); s.showTip("Opened in a new tab", x.toFloat(), y.toFloat()) })
                add(MenuItem("Open in new private tab") { newTab(link, true) })
                add(MenuItem("Copy link address") { s.copyText(link) })
                add(MenuItem("Share link") { s.shareText(link) })
            }
            if (img != null) {
                if (link != null) add(MenuItem("-"))
                add(MenuItem("Save image") { saveUrl(img) })
                add(MenuItem("Open image in new tab") { newTab(img, t.private) })
                add(MenuItem("Copy image address") { s.copyText(img) })
            }
        }
        if (items.isNotEmpty()) s.menu = MenuSpec(x.toFloat(), y.toFloat(), items)
    }

    /** Saves a plain address (an image) with Android's download service. */
    private fun saveUrl(u: String) {
        if (!u.startsWith("http")) { s.error("Download", "This image can't be saved from here."); return }
        // Android's download service connects by itself, outside Tor and outside the sandbox.
        if (s.torWeb || SecureMode.on) { s.error("Download", "Saving images this way is off while Tor or Secure Mode is on."); return }
        val name = URLUtil.guessFileName(u, null, null)
        val ok = runCatching {
            val req = android.app.DownloadManager.Request(Uri.parse(u)).apply {
                setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            }
            s.ctx.getSystemService(android.app.DownloadManager::class.java).enqueue(req)
        }.isSuccess
        if (ok) s.msgBox(DialogSpec("Download", MsgIcon.INFO, "Saving $name to Download.")) else s.error("Download", "$name couldn't be saved.")
    }

    // ---------- wiring a session ----------

    private fun external(u: String): Boolean {
        val scheme = Uri.parse(u).scheme?.lowercase() ?: return false
        if (scheme in listOf("http", "https", "about", "data", "blob", "javascript", "file", "resource", "moz-extension", "view-source")) return false
        if (scheme == "intent") {
            val i = runCatching { Intent.parseUri(u, Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return true
            val ok = runCatching { s.ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
            if (!ok) i.getStringExtra("browser_fallback_url")?.let { load(it) }
            return true
        }
        s.openIntent(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
        return true
    }

    private fun ask(ui: PromptUi) { prompt = ui }

    private fun wire(t: WebTab) {
        val ss = t.session
        ss.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) { t.loading = true; t.progress = 0; t.crashed = false }
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                t.loading = false
                if (success && t.url.startsWith("http") && !t.private) {
                    s.prefs.webHistory = listOf(t.title.ifBlank { t.url } to t.url) + s.prefs.webHistory.filter { it.second != t.url }
                }
            }
            override fun onProgressChange(session: GeckoSession, progress: Int) { t.progress = progress }
            override fun onSecurityChange(session: GeckoSession, securityInfo: GeckoSession.ProgressDelegate.SecurityInformation) {
                t.secure = securityInfo.isSecure
                t.issuer = securityInfo.certificate?.issuerX500Principal?.name?.substringAfter("CN=", "")?.substringBefore(',')?.ifBlank { null }
            }
        }
        ss.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(session: GeckoSession, url: String?, perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>, hasUserGesture: Boolean) { t.url = url.orEmpty() }
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) { t.canBack = canGoBack }
            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) { t.canForward = canGoForward }
            override fun onLoadRequest(session: GeckoSession, request: GeckoSession.NavigationDelegate.LoadRequest): GeckoResult<AllowOrDeny>? =
                if (external(request.uri)) GeckoResult.fromValue(AllowOrDeny.DENY) else null
            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                val nt = WebTab(GeckoSession(settings(t.private)), t.private)
                wire(nt)
                tabs.add(nt)
                // Gecko opens the session it is handed; show it once that has happened.
                var tries = 0
                lateinit var pick: Runnable
                pick = Runnable { if (nt.session.isOpen || tries++ > 20) { val i = tabs.indexOf(nt); if (i >= 0 && nt.session.isOpen) select(i) } else Gecko.post(pick, 100) }
                Gecko.post(pick, 100)
                return GeckoResult.fromValue(nt.session)
            }
        }
        ss.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                t.title = title.orEmpty(); if (tab === t) w.caption = title
            }
            override fun onCloseRequest(session: GeckoSession) { close(t) }
            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) { t.fullscreen = fullScreen }
            override fun onContextMenu(session: GeckoSession, screenX: Int, screenY: Int, element: GeckoSession.ContentDelegate.ContextElement) = contextMenu(t, screenX, screenY, element)
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) { Gecko.fetch(s, response) }
            override fun onCrash(session: GeckoSession) { t.crashed = true; t.loading = false }
            override fun onKill(session: GeckoSession) { t.crashed = true; t.loading = false }
        }
        ss.promptDelegate = object : PD {
            private fun host() = runCatching { Uri.parse(t.url).host }.getOrNull() ?: "Web page"

            override fun onAlertPrompt(session: GeckoSession, prompt: GeckoSession.PromptDelegate.AlertPrompt): PR? {
                val r = PR()
                ask(PromptUi(prompt.title ?: host(), prompt.message) { _, _, _, _ -> r.complete(prompt.dismiss()) })
                return r
            }
            override fun onButtonPrompt(session: GeckoSession, prompt: GeckoSession.PromptDelegate.ButtonPrompt): PR? {
                val r = PR()
                ask(PromptUi(prompt.title ?: host(), prompt.message, ok = "OK", cancel = "Cancel") { ok, _, _, _ ->
                    r.complete(if (ok) prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE) else prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE))
                })
                return r
            }
            override fun onTextPrompt(session: GeckoSession, prompt: GeckoSession.PromptDelegate.TextPrompt): PR? {
                val r = PR()
                ask(PromptUi(prompt.title ?: host(), prompt.message, field = prompt.defaultValue.orEmpty(), cancel = "Cancel") { ok, text, _, _ ->
                    r.complete(if (ok) prompt.confirm(text) else prompt.dismiss())
                })
                return r
            }
            override fun onAuthPrompt(session: GeckoSession, prompt: GeckoSession.PromptDelegate.AuthPrompt): PR? {
                val r = PR()
                val onlyPassword = (prompt.authOptions.flags and GeckoSession.PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD) != 0
                ask(PromptUi(prompt.title ?: host(), prompt.message, field = if (onlyPassword) null else "", field2 = "", cancel = "Cancel", ok = "Sign in") { ok, a, b, _ ->
                    r.complete(if (!ok) prompt.dismiss() else if (onlyPassword) prompt.confirm(b) else prompt.confirm(a, b))
                })
                return r
            }
            override fun onChoicePrompt(session: GeckoSession, prompt: GeckoSession.PromptDelegate.ChoicePrompt): PR? {
                val r = PR()
                val flat = prompt.choices.filter { !it.separator && !it.disabled }.map { it.id to it.label }
                val multi = prompt.type == GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE
                ask(PromptUi(prompt.title ?: host(), prompt.message, choices = flat, multi = multi, ok = if (multi) "OK" else null, cancel = "Cancel") { ok, _, _, picked ->
                    r.complete(if (ok && picked.isNotEmpty()) prompt.confirm(if (multi) picked.toTypedArray() else arrayOf(picked[0])) else prompt.dismiss())
                })
                return r
            }
            override fun onFilePrompt(session: GeckoSession, prompt: GeckoSession.PromptDelegate.FilePrompt): PR? {
                val r = PR()
                val pick = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                prompt.mimeTypes?.filter { it.contains('/') }?.takeIf { it.isNotEmpty() }?.let { pick.putExtra(Intent.EXTRA_MIME_TYPES, it.toTypedArray()) }
                s.requestDocument(pick) { uri -> r.complete(if (uri != null) prompt.confirm(s.ctx, uri) else prompt.dismiss()) }
                return r
            }
            override fun onBeforeUnloadPrompt(session: GeckoSession, prompt: GeckoSession.PromptDelegate.BeforeUnloadPrompt): PR? {
                val r = PR()
                ask(PromptUi("Leave this page?", "Changes you made may not be saved.", ok = "Leave", cancel = "Stay") { ok, _, _, _ ->
                    r.complete(prompt.confirm(if (ok) AllowOrDeny.ALLOW else AllowOrDeny.DENY))
                })
                return r
            }
            override fun onRepostConfirmPrompt(session: GeckoSession, prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt): PR? {
                val r = PR()
                ask(PromptUi("Send again?", "To show this page, the form needs to be sent again.", ok = "Send", cancel = "Cancel") { ok, _, _, _ ->
                    r.complete(prompt.confirm(if (ok) AllowOrDeny.ALLOW else AllowOrDeny.DENY))
                })
                return r
            }
        }
    }

    fun destroy() {
        runCatching {
            closePopup()
            tabs.forEach { runCatching { it.session.close() } }
            tabs.clear()
            view.releaseSession()
            (view.parent as? android.view.ViewGroup)?.removeView(view)
        }
    }
}
