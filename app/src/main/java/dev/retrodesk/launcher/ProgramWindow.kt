package dev.retrodesk.launcher

import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding

/**
 * A RetroDesk program (.rdpkg) in a window of its own: the page fills the window, with no address bar, tabs or
 * other browser chrome. It reuses the Web Explorer page machinery, so it keeps state while minimised and is
 * closed with the window.
 */
@Composable
fun ProgramWindow(s: LauncherState, w: Win) {
    val p = Programs.find(w.arg ?: "")
    if (p == null) { T("This program isn't installed.", Modifier.padding(12.dp)); return }
    val page = remember(w.id) {
        s.webPages.getOrPut(w.id) { WebPage(s, w).also { it.newTab(Programs.url(s.ctx, p)) } }
    }
    // After minimising, put the page back on the view.
    LaunchedEffect(page.cur) { if (page.tab != null && page.view.session !== page.tab!!.session) page.select(page.cur) }
    AndroidView(
        factory = { page.view.also { v -> (v.parent as? ViewGroup)?.removeView(v) } },
        modifier = Modifier.fillMaxSize(),
    )
}
