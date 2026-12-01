package dev.retrodesk.launcher

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

private const val SEARCH_URL = "https://www.google.com/search?q="

/**
 * One Web Explorer window's browser. Kept in [LauncherState.webPages] so the page survives
 * minimising (the window's composable leaves while minimised) and is destroyed on close.
 */
@SuppressLint("SetJavaScriptEnabled")
class WebPage(ctx: Context, private val s: LauncherState, private val w: Win) {
    var url by mutableStateOf("")
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var loading by mutableStateOf(false)
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    /** Full-screen video from the page. */
    var custom by mutableStateOf<View?>(null)
    private var customCb: WebChromeClient.CustomViewCallback? = null
    /** This page, named so the WebView setup below doesn't confuse it with the WebView's own url/title/progress. */
    private val page get() = this

    val view: WebView = WebView(ctx).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            // Local .html files opened from My Computer.
            allowFileAccess = true
            mediaPlaybackRequiresUserGesture = true
            setSupportMultipleWindows(false)
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean = external(r.url)
            override fun onPageStarted(v: WebView, u: String, icon: Bitmap?) { page.loading = true; page.url = u; page.error = null; sync() }
            override fun onPageFinished(v: WebView, u: String) {
                page.loading = false; page.url = u; sync()
                if (u.startsWith("http")) addHistory(v.title ?: u, u)
            }
            override fun doUpdateVisitedHistory(v: WebView, u: String, isReload: Boolean) { page.url = u; sync() }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                if (r.isForMainFrame) { page.error = e.description?.toString() ?: "Unknown error"; page.loading = false }
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) { page.progress = p }
            override fun onReceivedTitle(v: WebView, t: String?) { page.title = t.orEmpty(); w.caption = t }
            override fun onShowCustomView(v: View, cb: CustomViewCallback) { page.custom = v; page.customCb = cb }
            override fun onHideCustomView() { page.custom = null; page.customCb = null }
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                val pick = runCatching { p.createIntent() }.getOrNull() ?: Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
                s.requestDocument(pick) { uri -> cb.onReceiveValue(uri?.let { arrayOf(it) }) }
                return true
            }
        }
        setDownloadListener { u, ua, cd, mime, _ -> download(u, ua, cd, mime) }
    }

    init { applyDesktopMode() }

    private fun sync() { canBack = view.canGoBack(); canForward = view.canGoForward() }

    /** Links to other apps (mail, phone, store, intent:) leave the browser. */
    private fun external(u: Uri): Boolean {
        val scheme = u.scheme?.lowercase() ?: return false
        if (scheme in listOf("http", "https", "about", "data", "blob", "javascript", "file")) return false
        if (scheme == "intent") {
            val i = runCatching { Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return true
            val ok = runCatching { s.ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
            if (!ok) i.getStringExtra("browser_fallback_url")?.let { view.loadUrl(it) }
            return true
        }
        s.openIntent(Intent(Intent.ACTION_VIEW, u))
        return true
    }

    private fun addHistory(t: String, u: String) {
        s.prefs.webHistory = listOf(t to u) + s.prefs.webHistory.filter { it.second != u }
    }

    private fun download(u: String, ua: String?, cd: String?, mime: String?) {
        if (!u.startsWith("http")) { s.error("Download", "This page's download can't be saved from Web Explorer."); return }
        val name = URLUtil.guessFileName(u, cd, mime)
        val ok = runCatching {
            val req = DownloadManager.Request(Uri.parse(u)).apply {
                mime?.let { setMimeType(it) }
                CookieManager.getInstance().getCookie(u)?.let { addRequestHeader("Cookie", it) }
                ua?.let { addRequestHeader("User-Agent", it) }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            }
            s.ctx.getSystemService(DownloadManager::class.java).enqueue(req)
        }.isSuccess
        if (ok) s.msgBox(DialogSpec("Download", MsgIcon.INFO, "Saving $name to Download."))
        else s.error("Download", "$name couldn't be downloaded.")
    }

    /** Typed text: an address if it looks like one, otherwise a search. */
    fun go(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val looksLikeUrl = t.contains("://") || t.startsWith("about:") ||
            (!t.contains(' ') && (t.contains('.') || t.startsWith("localhost")))
        load(
            when {
                !looksLikeUrl -> SEARCH_URL + Uri.encode(t)
                t.contains("://") || t.startsWith("about:") -> t
                else -> "https://$t"
            },
        )
    }

    fun load(u: String) { error = null; view.loadUrl(u) }

    fun applyDesktopMode() {
        view.settings.userAgentString = if (s.prefs.webDesktop) {
            WebSettings.getDefaultUserAgent(view.context)
                .replace(Regex("\\(Linux; Android [^)]*\\)"), "(X11; Linux x86_64)")
                .replace(" Mobile", "")
        } else null
        view.settings.useWideViewPort = true
    }

    fun exitFullScreen() { customCb?.onCustomViewHidden(); custom = null; customCb = null }

    fun destroy() {
        runCatching {
            (view.parent as? ViewGroup)?.removeView(view)
            view.stopLoading(); view.destroy()
        }
    }
}

/** Web Explorer: a themed browser around Android's own Chromium WebView. */
@Composable
fun WebExplorer(s: LauncherState, w: Win) {
    val k = s.skin
    val page = remember(w.id) {
        s.webPages.getOrPut(w.id) { WebPage(s.ctx, s, w).also { it.load(w.arg ?: s.prefs.webHome) } }
    }
    val focus = LocalFocusManager.current
    var address by remember { mutableStateOf(page.url) }
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(page.url, editing) { if (!editing) address = page.url }
    val secure = page.url.startsWith("https://")

    Column(Modifier.fillMaxSize()) {
        // Toolbar: icons only.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ToolButton(s, Glyphs.navBack, "Back", page.canBack) { page.view.goBack() }
            ToolButton(s, Glyphs.navForward, "Forward", page.canForward) { page.view.goForward() }
            if (page.loading) ToolButton(s, Glyphs.navStop, "Stop") { page.view.stopLoading() }
            else ToolButton(s, Glyphs.navRefresh, "Refresh") { page.error = null; page.view.reload() }
            ToolButton(s, Glyphs.navHome, "Home") { page.load(s.prefs.webHome) }
            ToolButton(s, Glyphs.navStar, "Favorites", onMenu = { r -> s.menu = MenuSpec(r.left, r.bottom, favoritesMenu(s, page)) }) {}
            Box(Modifier.weight(1f))
            ToolButton(s, null, "Tools", onMenu = { r -> s.menu = MenuSpec(r.left, r.bottom, toolsMenu(s, page)) }) {}
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Pal.groupLine))

        // Address bar.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp).height(36.dp).field(k).padding(start = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Image(if (secure) Glyphs.padlock else Glyphs.web, if (secure) "Secure" else null, Modifier.size(18.dp))
            BasicTextField(
                address, { address = it },
                Modifier.weight(1f).onFocusChanged { editing = it.isFocused },
                singleLine = true,
                textStyle = TextStyle(fontSize = 14.sp, color = Pal.text),
                cursorBrush = SolidColor(Pal.text),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { page.go(address); focus.clearFocus() }),
            )
            Pressable(onClick = { page.go(address); focus.clearFocus() }) {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { Image(Glyphs.navForward, "Go", Modifier.size(20.dp)) }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 4.dp).field(k).padding(2.dp)) {
            AndroidView(
                factory = { page.view.also { (it.parent as? ViewGroup)?.removeView(it) } },
                modifier = Modifier.fillMaxSize(),
            )
            page.error?.let { err ->
                Column(
                    Modifier.fillMaxSize().background(Pal.window).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Image(Glyphs.web, null, Modifier.size(36.dp))
                        T("This page can't be displayed", color = Pal.heading, bold = true, size = 16.sp)
                    }
                    T(page.url, color = Pal.muted, size = 12.sp, maxLines = 2)
                    T(err, color = Pal.text, size = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SkinButton(k, "Retry") { page.error = null; page.view.reload() }
                        SkinButton(k, "Home") { page.load(s.prefs.webHome) }
                    }
                }
            }
            // Suggestions from favorites and history while typing.
            if (editing && address.isNotBlank() && address != page.url) {
                val q = address.trim()
                val hits = (s.prefs.webFavorites + s.prefs.webHistory).distinctBy { it.second }
                    .filter { it.first.contains(q, true) || it.second.contains(q, true) }.take(5)
                if (hits.isNotEmpty()) Column(Modifier.fillMaxWidth().align(Alignment.TopStart).bevel(fill = Pal.menu)) {
                    hits.forEach { (t, u) ->
                        Pressable(Modifier.fillMaxWidth(), onClick = { page.load(u); focus.clearFocus() }) { p ->
                            Column(
                                Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.selection) else Modifier).padding(horizontal = 8.dp, vertical = 5.dp),
                            ) {
                                T(t.ifBlank { u }, color = if (p) Pal.selectionText else Pal.text, size = 13.sp, maxLines = 1)
                                T(u, color = if (p) Pal.selectionMuted else Pal.muted, size = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
            page.custom?.let { v ->
                Box(Modifier.fillMaxSize().background(Pal.mediaScreen)) {
                    AndroidView(factory = { v.also { (it.parent as? ViewGroup)?.removeView(it) } }, modifier = Modifier.fillMaxSize())
                }
            }
        }

        // Status bar.
        Row(
            Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val host = runCatching { Uri.parse(page.url).host }.getOrNull().orEmpty()
            T(
                when { page.loading -> "Opening $host…"; page.error != null -> "Error"; else -> "Done" },
                Modifier.weight(1f), color = Pal.muted, size = 12.sp, maxLines = 1,
            )
            if (page.loading) UsageBar(k, page.progress / 100f, Modifier.width(90.dp))
            if (secure) Image(Glyphs.padlock, "Secure", Modifier.size(14.dp))
        }
    }
}

/** Flat toolbar button that raises when pressed, as in the old browser. [onMenu] makes it open a menu. */
@Composable
private fun ToolButton(
    s: LauncherState, icon: ImageVector?, label: String, enabled: Boolean = true,
    onMenu: ((Rect) -> Unit)? = null, onClick: () -> Unit,
) {
    val k = s.skin
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Pressable(
        Modifier.onGloballyPositioned { coords = it },
        enabled = enabled,
        onLongClick = { coords?.boundsInRoot()?.let { r -> s.showTip(label, r.center.x, r.bottom, below = true) } },
        onClick = { val r = coords?.boundsInRoot(); if (onMenu != null && r != null) onMenu(r) else onClick() },
    ) { p ->
        val look = when {
            !p -> Modifier
            k == SkinKind.CLASSIC -> Modifier.bevel(sunken = true)
            else -> Modifier.background(Pal.selection.copy(alpha = 0.18f), RoundedCornerShape(3.dp))
        }
        Box(look.size(40.dp, 36.dp), contentAlignment = Alignment.Center) {
            if (icon != null) Image(icon, label, Modifier.size(24.dp), alpha = if (enabled) 1f else 0.35f)
            else T("▾", color = Pal.text, size = 16.sp)
        }
    }
}

private fun favoritesMenu(s: LauncherState, page: WebPage): List<MenuItem> = buildList {
    val favs = s.prefs.webFavorites
    add(MenuItem("Add to Favorites", bold = true, enabled = page.url.startsWith("http") && favs.none { it.second == page.url }) {
        s.prefs.webFavorites = favs + ((page.title.ifBlank { page.url }) to page.url)
    })
    if (favs.isNotEmpty()) {
        add(MenuItem("-"))
        favs.forEach { (t, u) -> add(MenuItem(t.ifBlank { u }) { page.load(u) }) }
        add(MenuItem("-"))
        add(MenuItem("Remove", sub = favs.map { (t, u) ->
            MenuItem(t.ifBlank { u }) { s.prefs.webFavorites = s.prefs.webFavorites.filter { it.second != u } }
        }))
    }
    val hist = s.prefs.webHistory.take(12)
    if (hist.isNotEmpty()) add(MenuItem("History", sub = hist.map { (t, u) -> MenuItem(t.ifBlank { u }) { page.load(u) } }))
}

private fun toolsMenu(s: LauncherState, page: WebPage): List<MenuItem> = buildList {
    val web = page.url.startsWith("http")
    add(MenuItem("Open in another browser", enabled = web) { s.openIntent(Intent(Intent.ACTION_VIEW, Uri.parse(page.url))) })
    add(MenuItem("Share page", enabled = web) { s.shareText(page.url) })
    add(MenuItem("Copy address", enabled = page.url.isNotBlank()) { s.copyText(page.url) })
    add(MenuItem("-"))
    add(MenuItem("Desktop site", checked = s.prefs.webDesktop) {
        s.prefs.webDesktop = !s.prefs.webDesktop
        s.webPages.values.forEach { it.applyDesktopMode() }
        page.view.reload()
    })
    add(MenuItem("Use this page as home", enabled = web) { s.prefs.webHome = page.url })
    if (s.prefs.webHome != WEB_DEFAULT_HOME) add(MenuItem("Reset home page") { s.prefs.webHome = WEB_DEFAULT_HOME })
    add(MenuItem("-"))
    add(MenuItem("Clear history and cookies…") {
        s.confirm("Web Explorer", "Delete browsing history, cookies and site data? Favorites stay.", "Delete") {
            s.prefs.webHistory = emptyList()
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
            s.webPages.values.forEach { it.view.clearHistory(); it.view.clearCache(true) }
        }
    })
}
