package dev.retrodesk.launcher

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController

/** Web Explorer: a themed browser around Firefox's engine (GeckoView), with tabs and add-ons. */
@Composable
fun WebExplorer(s: LauncherState, w: Win) {
    val k = s.skin
    val page = remember(w.id) {
        s.webPages.getOrPut(w.id) { WebPage(s, w).also { it.newTab(w.arg ?: s.prefs.webHome) } }
    }
    val t = page.tab
    val focus = LocalFocusManager.current
    var address by remember { mutableStateOf(t?.url.orEmpty()) }
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(t?.url, page.cur, editing) { if (!editing) address = t?.url.orEmpty() }
    // The window may have been minimised: put the current tab back on the view.
    LaunchedEffect(page.cur) { if (page.tab != null && page.view.session !== page.tab!!.session) page.select(page.cur) }
    DisposableEffectOwner(page)

    val gecko = @Composable {
        AndroidView(
            factory = { page.view.also { v -> (v.parent as? ViewGroup)?.removeView(v) } },
            modifier = Modifier.fillMaxSize(),
        )
    }
    if (t?.fullscreen == true) { Box(Modifier.fillMaxSize().background(Pal.mediaScreen)) { gecko() }; return }

    Column(Modifier.fillMaxSize()) {
        // Toolbar: icons only.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            ToolButton(s, Glyphs.navBack, "Back", t?.canBack == true) { t?.session?.goBack() }
            ToolButton(s, Glyphs.navForward, "Forward", t?.canForward == true) { t?.session?.goForward() }
            if (t?.loading == true) ToolButton(s, Glyphs.navStop, "Stop") { t.session.stop() }
            else ToolButton(s, Glyphs.navRefresh, "Refresh") { page.reload() }
            ToolButton(s, Glyphs.navHome, "Home") { page.load(s.prefs.webHome) }
            ToolButton(s, Glyphs.navStar, "Favorites", onMenu = { r -> s.menu = MenuSpec(r.left, r.bottom, favoritesMenu(s, page)) }) {}
            Box(Modifier.weight(1f))
            if (Gecko.blocker != null && s.prefs.webAdblock) {
                val badge = t?.let { (Gecko.actions[UBO_ID + "|" + it.session.hashCode()] ?: Gecko.actions[UBO_ID + "|0"])?.badgeText }
                Box {
                    ToolButton(s, Glyphs.shield, "Ad blocker") {
                        Gecko.popupOwner = page
                        val a = t?.let { Gecko.actions[UBO_ID + "|" + it.session.hashCode()] ?: Gecko.actions[UBO_ID + "|0"] }
                        a?.click()
                    }
                    if (!badge.isNullOrBlank()) T(badge, Modifier.align(Alignment.TopEnd).padding(end = 2.dp).background(Pal.selection).padding(horizontal = 2.dp), color = Pal.selectionText, size = 9.sp, maxLines = 1)
                }
            }
            // Tab count; opens the tab overview.
            Pressable(onClick = { page.overview = !page.overview }) { p ->
                Box(Modifier.size(40.dp, 36.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(22.dp).then(if (page.overview || p) Modifier.background(Pal.selection) else Modifier).bevelOutline(),
                        contentAlignment = Alignment.Center,
                    ) { T("${page.tabs.size}", color = if (page.overview || p) Pal.selectionText else Pal.text, size = 12.sp, bold = true) }
                }
            }
            ToolButton(s, null, "Tools", onMenu = { r -> s.menu = MenuSpec(r.left, r.bottom, toolsMenu(s, page)) }) {}
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Pal.groupLine))

        // Address bar.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp).height(36.dp).field(k).padding(start = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Image(if (t?.secure == true) Glyphs.padlock else Glyphs.web, if (t?.secure == true) "Secure" else null, Modifier.size(18.dp))
            if (s.torWeb) T(if (TorNet.ready) "Tor" else "Tor…", size = 11.sp, bold = true, color = if (TorNet.ready) Pal.text else Pal.alert, maxLines = 1)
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

        // Find on page.
        page.find?.let { q ->
            val req = remember { FocusRequester() }
            LaunchedEffect(Unit) { req.requestFocus() }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp).height(32.dp).field(k).padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BasicTextField(
                    q, { page.find = it; page.findText(it) }, Modifier.weight(1f).focusRequester(req),
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp, color = Pal.text), cursorBrush = SolidColor(Pal.text),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { page.findText(q) }),
                )
                T(page.findInfo, color = Pal.muted, size = 12.sp, maxLines = 1)
                Pressable(onClick = { page.findText(q, false) }) { Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { T("▲", size = 12.sp) } }
                Pressable(onClick = { page.findText(q, true) }) { Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { T("▼", size = 12.sp) } }
                Pressable(onClick = { page.endFind() }) { Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { T("✕", size = 12.sp) } }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 4.dp).field(k).padding(2.dp)) {
            gecko()
            if (t?.crashed == true) Column(
                Modifier.fillMaxSize().background(Pal.window).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                T("This tab stopped working", color = Pal.heading, bold = true, size = 16.sp)
                SkinButton(k, "Reload") { page.reload() }
            }
            // Suggestions from favorites and history while typing.
            if (editing && address.isNotBlank() && address != t?.url) {
                val q = address.trim()
                val hits = (s.prefs.webFavorites + s.prefs.webHistory).distinctBy { it.second }
                    .filter { it.first.contains(q, true) || it.second.contains(q, true) }.take(5)
                if (hits.isNotEmpty()) Column(Modifier.fillMaxWidth().align(Alignment.TopStart).bevel(fill = Pal.menu)) {
                    hits.forEach { (title, u) ->
                        Pressable(Modifier.fillMaxWidth(), onClick = { page.load(u); focus.clearFocus() }) { p ->
                            Column(Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.selection) else Modifier).padding(horizontal = 8.dp, vertical = 5.dp)) {
                                T(title.ifBlank { u }, color = if (p) Pal.selectionText else Pal.text, size = 13.sp, maxLines = 1)
                                T(u, color = if (p) Pal.selectionMuted else Pal.muted, size = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
            if (page.overview) TabOverview(s, page)
            page.popupSession?.let { ps -> AddonPopup(page, ps) }
            page.prompt?.let { ui -> PromptOverlay(s, ui) { page.prompt = null } }
        }

        // Status bar.
        Row(
            Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val host = runCatching { Uri.parse(t?.url).host }.getOrNull().orEmpty()
            T(
                when { t?.loading == true -> "Opening $host…"; t?.private == true -> "Private"; else -> "Done" },
                Modifier.weight(1f), color = Pal.muted, size = 12.sp, maxLines = 1,
            )
            if (t?.loading == true) UsageBar(k, t.progress / 100f, Modifier.width(90.dp))
            if (t?.secure == true) Image(Glyphs.padlock, "Secure", Modifier.size(14.dp))
        }
    }
}

/** Keeps the page's popup state tied to this window while it is showing. */
@Composable
private fun DisposableEffectOwner(page: WebPage) {
    androidx.compose.runtime.DisposableEffect(page) {
        Gecko.popupOwner = page
        onDispose { if (Gecko.popupOwner === page) Gecko.popupOwner = null }
    }
}

private fun Modifier.bevelOutline(): Modifier = this.border(1.5.dp, Pal.text)

/** All tabs as rows over the page: tap to switch, ✕ to close, buttons for a new tab or a new private tab. */
@Composable
private fun TabOverview(s: LauncherState, page: WebPage) {
    val k = s.skin
    Column(Modifier.fillMaxSize().background(Pal.window).padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            SkinButton(k, "+ Tab") { page.newTab(s.prefs.webHome) }
            SkinButton(k, "+ Private") { page.newTab(s.prefs.webHome, private = true) }
            Box(Modifier.weight(1f))
            Pressable(onClick = { page.overview = false }) { Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { T("✕") } }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(page.tabs.toList(), key = { it.session.hashCode() }) { tab ->
                val on = tab === page.tab
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp).then(if (on) Modifier.background(Pal.selection) else Modifier.field(k))
                        .pointerInput(tab) { detectTapGestures { page.select(page.tabs.indexOf(tab)) } }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Image(if (tab.private) Glyphs.padlock else Glyphs.web, null, Modifier.size(22.dp))
                    Column(Modifier.weight(1f)) {
                        T(tab.title.ifBlank { tab.url.ifBlank { "New tab" } }, color = if (on) Pal.selectionText else Pal.text, size = 14.sp, maxLines = 1)
                        T((if (tab.private) "Private  ·  " else "") + tab.url, color = if (on) Pal.selectionMuted else Pal.muted, size = 11.sp, maxLines = 1)
                    }
                    Pressable(onClick = { page.close(tab) }) { Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { T("✕", color = if (on) Pal.selectionText else Pal.text) } }
                }
            }
        }
    }
}

/** An add-on's popup, such as uBlock Origin's panel, over the page. */
@Composable
private fun AddonPopup(page: WebPage, ps: org.mozilla.geckoview.GeckoSession) {
    val ctx = LocalContext.current
    val view = remember(ps) { GeckoView(ctx).apply { setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW); setSession(ps) } }
    Box(Modifier.fillMaxSize().background(Pal.scrim).pointerInput(Unit) { detectTapGestures { page.closePopup() } }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(320.dp, 460.dp).background(Pal.window).pointerInput(Unit) { detectTapGestures { } }) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Alerts, questions, sign-in and drop-down lists from web pages. */
@Composable
private fun PromptOverlay(s: LauncherState, ui: PromptUi, close: () -> Unit) {
    val k = s.skin
    var a by remember(ui) { mutableStateOf(ui.field.orEmpty()) }
    var b by remember(ui) { mutableStateOf("") }
    val picked = remember(ui) { mutableStateListOf<String>() }
    fun finish(ok: Boolean) { close(); ui.done(ok, a, b, picked.toList()) }
    Box(Modifier.fillMaxSize().background(Pal.scrim).pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
        Column(Modifier.padding(16.dp).fillMaxWidth().bevel(fill = Pal.face).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T(ui.title, bold = true, maxLines = 2)
            ui.message?.let { T(it, size = 13.sp) }
            if (ui.field != null) Box(Modifier.fillMaxWidth().height(32.dp).field(k).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                BasicTextField(a, { a = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(fontSize = 14.sp, color = Pal.text), cursorBrush = SolidColor(Pal.text))
            }
            if (ui.field2 != null) Box(Modifier.fillMaxWidth().height(32.dp).field(k).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                BasicTextField(
                    b, { b = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(fontSize = 14.sp, color = Pal.text), cursorBrush = SolidColor(Pal.text),
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                )
            }
            ui.choices?.let { list ->
                LazyColumn(Modifier.fillMaxWidth().height((list.size.coerceAtMost(6) * 36).dp).field(k)) {
                    items(list, key = { it.first }) { (id, label) ->
                        val on = id in picked
                        Pressable(Modifier.fillMaxWidth(), onClick = {
                            if (ui.multi) { if (on) picked.remove(id) else picked.add(id) } else { picked.clear(); picked.add(id); finish(true) }
                        }) { p ->
                            Row(Modifier.fillMaxWidth().then(if (p || on) Modifier.background(Pal.selection) else Modifier).height(36.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                T((if (ui.multi) (if (on) "☑ " else "☐ ") else "") + label, color = if (p || on) Pal.selectionText else Pal.text, maxLines = 1)
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                ui.ok?.let { SkinButton(k, it) { finish(true) } }
                ui.cancel?.let { SkinButton(k, it) { finish(false) } }
            }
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
        Box(look.size(36.dp, 36.dp), contentAlignment = Alignment.Center) {
            if (icon != null) Image(icon, label, Modifier.size(24.dp), alpha = if (enabled) 1f else 0.35f)
            else T("▾", color = Pal.text, size = 16.sp)
        }
    }
}

private fun favoritesMenu(s: LauncherState, page: WebPage): List<MenuItem> = buildList {
    val favs = s.prefs.webFavorites
    val t = page.tab
    add(MenuItem("Add to Favorites", bold = true, enabled = t != null && t.url.startsWith("http") && favs.none { it.second == t.url }) {
        t?.let { s.prefs.webFavorites = favs + ((it.title.ifBlank { it.url }) to it.url) }
    })
    add(MenuItem("Organize Favorites…") { s.open(Builtin.WEB_TOOL, arg = "favorites") })
    if (favs.isNotEmpty()) {
        add(MenuItem("-"))
        favs.take(15).forEach { (title, u) -> add(MenuItem(title.ifBlank { u }) { page.load(u) }) }
    }
    val hist = s.prefs.webHistory.take(10)
    add(MenuItem("-"))
    if (hist.isNotEmpty()) add(MenuItem("Recent history", sub = hist.map { (title, u) -> MenuItem(title.ifBlank { u }) { page.load(u) } }))
    add(MenuItem("History…") { s.open(Builtin.WEB_TOOL, arg = "history") })
}

private fun toolsMenu(s: LauncherState, page: WebPage): List<MenuItem> = buildList {
    val t = page.tab
    val web = t?.url?.startsWith("http") == true
    add(MenuItem("New tab", bold = true) { page.newTab(s.prefs.webHome) })
    add(MenuItem("New private tab") { page.newTab(s.prefs.webHome, private = true) })
    add(MenuItem("-"))
    add(MenuItem("Find on page", enabled = t != null) { page.find = "" })
    add(MenuItem("Text size", sub = listOf(75, 90, 100, 125, 150, 200).map { pct ->
        MenuItem("$pct%", checked = s.prefs.webTextSize == pct, radio = true) { s.prefs.webTextSize = pct; Gecko.setTextSize(pct) }
    }))
    add(MenuItem("Save page as PDF", enabled = web) { page.savePdf() })
    add(MenuItem("Page properties", enabled = t != null) { page.pageInfo() })
    add(MenuItem("-"))
    add(MenuItem("Open in another browser", enabled = web) { s.openIntent(Intent(Intent.ACTION_VIEW, Uri.parse(t!!.url))) })
    add(MenuItem("Share page", enabled = web) { s.shareText(t!!.url) })
    add(MenuItem("Copy address", enabled = !t?.url.isNullOrBlank()) { s.copyText(t!!.url) })
    add(MenuItem("-"))
    add(MenuItem("Desktop site", checked = s.prefs.webDesktop) {
        s.prefs.webDesktop = !s.prefs.webDesktop
        s.webPages.values.forEach { it.applyDesktop() }
    })
    add(MenuItem("Block ads (uBlock Origin)", checked = s.prefs.webAdblock, enabled = Gecko.blocker != null) { Gecko.setAdblock(s, !s.prefs.webAdblock) })
    add(MenuItem("Use this page as home", enabled = web) { s.prefs.webHome = t!!.url })
    if (s.prefs.webHome != WEB_DEFAULT_HOME) add(MenuItem("Reset home page") { s.prefs.webHome = WEB_DEFAULT_HOME })
    add(MenuItem("-"))
    add(MenuItem("Downloads…") { s.open(Builtin.WEB_TOOL, arg = "downloads") })
    add(MenuItem("History…") { s.open(Builtin.WEB_TOOL, arg = "history") })
    add(MenuItem("Add-ons…") { s.open(Builtin.WEB_TOOL, arg = "addons") })
    add(MenuItem("-"))
    add(MenuItem("Clear history and site data…") {
        s.confirm("Web Explorer", "Delete browsing history, cookies and site data? Favorites stay.", "Delete") {
            s.prefs.webHistory = emptyList()
            Gecko.runtime(s).storageController.clearData(StorageController.ClearFlags.ALL)
        }
    })
}

// ---------- Downloads, History, Favorites and Add-ons windows ----------

@Composable
fun WebTool(s: LauncherState, w: Win) {
    when (w.arg) {
        "downloads" -> DownloadsList(s)
        "history" -> UrlList(s, history = true)
        "favorites" -> UrlList(s, history = false)
        "addons" -> AddonsList(s)
        else -> Box(Modifier.fillMaxSize())
    }
}

/** Opens [url] in the Web Explorer window that was used last, or a new one. */
private fun openInWeb(s: LauncherState, url: String) {
    val win = s.windows.lastOrNull { it.kind == Builtin.WEB }
    val page = win?.let { s.webPages[it.id] }
    if (win != null && page != null) { page.newTab(url); s.switchTo(win) } else s.openUrl(url)
}

@Composable
private fun DownloadsList(s: LauncherState) {
    val k = s.skin
    val list = Gecko.downloads
    Column(Modifier.fillMaxSize().padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth().field(k)) {
            if (list.isEmpty()) T("No downloads yet.", Modifier.padding(10.dp), color = Pal.muted)
            else LazyColumn(Modifier.fillMaxSize()) {
                items(list.toList(), key = { System.identityHashCode(it) }) { d ->
                    Pressable(Modifier.fillMaxWidth(), onClick = { d.dest?.parent?.let { s.openExplorer(it) } }) { p ->
                        Column(Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.selection) else Modifier).padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            T(d.name, color = if (p) Pal.selectionText else Pal.text, maxLines = 1, size = 14.sp)
                            if (d.state == 0) {
                                if (d.total > 0) UsageBar(k, d.bytes.toFloat() / d.total, Modifier.fillMaxWidth())
                                T(Files.size(d.bytes) + if (d.total > 0) " of " + Files.size(d.total) else "", color = if (p) Pal.selectionMuted else Pal.muted, size = 11.sp)
                            } else T(if (d.state == 1) Files.size(d.bytes) + "  ·  Done" else "Failed", color = if (p) Pal.selectionMuted else Pal.muted, size = 11.sp)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
            SkinButton(k, "Open folder") { s.openExplorer(Gecko.downloadDir(s).path) }
            SkinButton(k, "Clear", enabled = list.any { it.state != 0 }) { list.removeAll { it.state != 0 } }
        }
    }
}

@Composable
private fun UrlList(s: LauncherState, history: Boolean) {
    val k = s.skin
    // Reading the preference inside composition would not notice changes, so keep a copy that we refresh.
    var items by remember { mutableStateOf(if (history) s.prefs.webHistory else s.prefs.webFavorites) }
    var q by remember { mutableStateOf("") }
    fun save(v: List<Pair<String, String>>) { if (history) s.prefs.webHistory = v else s.prefs.webFavorites = v; items = v }
    val shown = items.filter { q.isBlank() || it.first.contains(q, true) || it.second.contains(q, true) }
    Column(Modifier.fillMaxSize().padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().height(30.dp).field(k).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
            BasicTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(fontSize = 14.sp, color = Pal.text), cursorBrush = SolidColor(Pal.text))
            if (q.isEmpty()) Image(Glyphs.search, null, Modifier.size(16.dp).align(Alignment.CenterEnd), alpha = 0.5f)
        }
        Box(Modifier.weight(1f).fillMaxWidth().field(k)) {
            if (shown.isEmpty()) T(if (history) "No history." else "No favorites.", Modifier.padding(10.dp), color = Pal.muted)
            else LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.second }) { (title, u) ->
                    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    Row(Modifier.fillMaxWidth().onGloballyPositioned { coords = it }, verticalAlignment = Alignment.CenterVertically) {
                        Pressable(Modifier.weight(1f), onClick = { openInWeb(s, u) }) { p ->
                            Column(Modifier.fillMaxWidth().then(if (p) Modifier.background(Pal.selection) else Modifier).padding(horizontal = 8.dp, vertical = 5.dp)) {
                                T(title.ifBlank { u }, color = if (p) Pal.selectionText else Pal.text, size = 14.sp, maxLines = 1)
                                T(u, color = if (p) Pal.selectionMuted else Pal.muted, size = 11.sp, maxLines = 1)
                            }
                        }
                        if (!history) {
                            val idx = items.indexOfFirst { it.second == u }
                            Pressable(enabled = idx > 0, onClick = { save(items.toMutableList().also { l -> l.add(idx - 1, l.removeAt(idx)) }) }) { Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { T("▲", size = 11.sp, color = if (idx > 0) Pal.text else Pal.muted) } }
                            Pressable(enabled = idx in 0 until items.lastIndex, onClick = { save(items.toMutableList().also { l -> l.add(idx + 1, l.removeAt(idx)) }) }) { Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { T("▼", size = 11.sp, color = if (idx in 0 until items.lastIndex) Pal.text else Pal.muted) } }
                        } else Pressable(onClick = { if (s.prefs.webFavorites.none { it.second == u }) s.prefs.webFavorites = s.prefs.webFavorites + (title to u) }) {
                            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { Image(Glyphs.navStar, "Add to Favorites", Modifier.size(18.dp)) }
                        }
                        Pressable(onClick = { save(items.filter { it.second != u }) }) { Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { T("✕", size = 12.sp) } }
                    }
                }
            }
        }
        if (history) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            SkinButton(k, "Clear all", enabled = items.isNotEmpty()) { s.confirm("History", "Delete all browsing history?", "Delete") { save(emptyList()) } }
        }
    }
}

@Composable
private fun AddonsList(s: LauncherState) {
    val k = s.skin
    var url by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth().field(k)) {
            val list = Gecko.addons
            if (list.isEmpty()) T("No add-ons yet.", Modifier.padding(10.dp), color = Pal.muted)
            else LazyColumn(Modifier.fillMaxSize()) {
                items(list.toList(), key = { it.id }) { ext ->
                    val md = ext.metaData
                    Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        T(md.name ?: ext.id, bold = true, maxLines = 1)
                        md.description?.let { T(it, size = 12.sp, color = Pal.muted, maxLines = 2) }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            T("v" + md.version + if (ext.id == UBO_ID) "  ·  built in" else "", Modifier.weight(1f), size = 11.sp, color = Pal.muted, maxLines = 1)
                            SkinButton(k, if (md.enabled) "Turn off" else "Turn on") { if (ext.id == UBO_ID) Gecko.setAdblock(s, !md.enabled) else Gecko.toggle(ext) }
                            if (ext.id != UBO_ID) SkinButton(k, "Remove") { s.confirm("Add-ons", "Remove ${md.name ?: "this add-on"}?", "Remove") { Gecko.remove(s, ext) } }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Pal.divider))
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(1f).height(32.dp).field(k).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                BasicTextField(
                    url, { url = it }, Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = TextStyle(fontSize = 13.sp, color = Pal.text), cursorBrush = SolidColor(Pal.text),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (url.isNotBlank()) { Gecko.installFrom(s, url.trim()); url = "" } }),
                )
                if (url.isEmpty()) T("Address of an .xpi file", color = Pal.muted, size = 13.sp)
            }
            SkinButton(k, "Add", enabled = url.startsWith("http")) { Gecko.installFrom(s, url.trim()); url = "" }
        }
        SkinButton(k, "Browse add-ons", Modifier.fillMaxWidth()) { openInWeb(s, "https://addons.mozilla.org/firefox/") }
    }
}
