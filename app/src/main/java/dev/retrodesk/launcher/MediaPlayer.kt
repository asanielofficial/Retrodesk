package dev.retrodesk.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Media Player: its own music library and queue, plus remote controls for other apps' players. */
@Composable
fun MediaPlayerWin(s: LauncherState, w: Win) {
    val k = s.skin
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp)) {
            Tabs(k, listOf("Now Playing", "Library", "Other apps"), w.tab) { w.tab = it }
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(start = 8.dp, end = 8.dp, bottom = 8.dp).panel(k).padding(6.dp)) {
            when (w.tab) {
                0 -> NowPlaying(s, w)
                1 -> LibraryTab(s)
                else -> OtherApps(s)
            }
        }
    }
}

@Composable
private fun NowPlaying(s: LauncherState, w: Win) {
    val k = s.skin
    val ctx = LocalContext.current
    val t = Player.current
    var pos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(t, Player.playing) { while (true) { pos = Player.position(); delay(300) } }
    val art by produceState<ImageBitmap?>(null, t?.uri) { value = t?.let { Library.art(ctx, it.uri) } }
    val screen = when (k) {
        SkinKind.CLASSIC -> Modifier.background(Color.Black)
        SkinKind.LUNA -> Modifier.background(Brush.verticalGradient(listOf(Color(0xFF0B2A6B), Color(0xFF040E26))))
        SkinKind.AERO -> Modifier.background(Brush.verticalGradient(listOf(Color(0xFF1B2733), Color(0xFF05090D))))
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // The "screen": cover art, or bars while playing a song without one.
        Box(Modifier.fillMaxWidth().weight(1f).heightIn(min = 90.dp).then(screen).border(1.dp, Pal.edge(k)), contentAlignment = Alignment.Center) {
            when {
                art != null -> Image(art!!, null, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
                t != null -> Visualizer(k, Player.playing, Modifier.fillMaxSize().padding(10.dp))
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    T("Nothing queued", color = Color(0xFFB8C4D0))
                    SmallButton(k, "Open Library") { w.tab = 1 }
                }
            }
        }
        T(t?.title ?: "Media Player", Modifier.fillMaxWidth(), bold = true, maxLines = 1, align = TextAlign.Center)
        val sub = listOfNotNull(t?.artist?.ifBlank { null }, t?.album?.ifBlank { null }).joinToString(" — ")
        if (sub.isNotBlank()) T(sub, Modifier.fillMaxWidth(), size = 12.sp, color = Pal.muted(k), maxLines = 1, align = TextAlign.Center)
        Player.error?.let { T(it, Modifier.fillMaxWidth(), size = 12.sp, color = Color(0xFFB00020), maxLines = 2, align = TextAlign.Center) }
        SeekRow(k, pos, Player.duration, t != null) { Player.seek(it); pos = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            TransportButton(k, MediaIcon.SHUFFLE, on = Player.shuffle) { Player.shuffle = !Player.shuffle }
            TransportButton(k, MediaIcon.PREV, enabled = t != null) { Player.prev() }
            TransportButton(k, if (Player.playing) MediaIcon.PAUSE else MediaIcon.PLAY, big = true, enabled = t != null) { Player.toggle() }
            TransportButton(k, MediaIcon.STOP, enabled = t != null) { Player.stop() }
            TransportButton(k, MediaIcon.NEXT, enabled = t != null) { Player.next() }
            Box {
                TransportButton(k, MediaIcon.REPEAT, on = Player.repeat > 0) { Player.repeat = (Player.repeat + 1) % 3 }
                if (Player.repeat == 2) T("1", Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 1.dp), size = 10.sp, bold = true, color = Pal.sel(k))
            }
        }
        // Up next.
        if (Player.queue.size > 1) {
            val list = rememberLazyListState()
            LaunchedEffect(Player.index) { if (Player.index >= 0) runCatching { list.animateScrollToItem(Player.index) } }
            LazyColumn(Modifier.fillMaxWidth().height(110.dp).field(k), state = list) {
                itemsIndexed(Player.queue) { i, tr -> TrackRow(s, tr, i == Player.index) { Player.jump(i) } }
            }
        }
    }
}

@Composable
private fun TrackRow(s: LauncherState, t: Track, current: Boolean, onClick: () -> Unit) {
    val k = s.skin
    Pressable(Modifier.fillMaxWidth(), onClick = onClick) { p ->
        val hl = if (current || p) Modifier.background(Pal.sel(k)) else Modifier
        val fg = if (current || p) Color.White else Color.Black
        Row(hl.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                T(t.title, color = fg, bold = current, maxLines = 1, size = 13.sp)
                if (t.artist.isNotBlank()) T(t.artist, color = if (current || p) Color(0xFFDDE6F5) else Pal.muted(k), maxLines = 1, size = 11.sp)
            }
            if (t.duration > 0) T(fmtTime(t.duration), color = fg, size = 11.sp, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun LibraryTab(s: LauncherState) {
    val k = s.skin
    val ctx = LocalContext.current
    val tracks by produceState<List<Track>?>(null, s.fsTick, s.filesAccess) { value = Library.load(ctx) }
    var q by remember { mutableStateOf("") }
    val all = tracks
    if (all == null) { T("Looking for music…", Modifier.padding(8.dp), color = Pal.muted(k)); return }
    if (all.isEmpty()) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T(if (s.filesAccess) "No music found on this phone." else "Media Player needs file access to find your music.", color = Pal.muted(k))
            if (!s.filesAccess) SkinButton(k, "Allow access") { s.requestFilesAccess() }
            SkinButton(k, "Browse files…") { s.openExplorer(android.os.Environment.getExternalStorageDirectory().path + "/Music") }
        }
        return
    }
    val shown = if (q.isBlank()) all else all.filter {
        it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(36.dp).field(k).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
            if (q.isEmpty()) T("Search ${all.size} songs", color = Color(0xFF888888))
            BasicTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(fontSize = 14.sp, color = Color.Black))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallButton(k, "Play all") { Player.shuffle = false; Player.play(ctx, shown, 0) }
            SmallButton(k, "Shuffle") { Player.shuffle = true; if (shown.isNotEmpty()) Player.play(ctx, shown, shown.indices.random()) }
            T("${shown.size} songs", size = 12.sp, color = Pal.muted(k), maxLines = 1)
        }
        val cur = Player.current?.uri
        LazyColumn(Modifier.fillMaxWidth().weight(1f).field(k)) {
            itemsIndexed(shown) { i, t -> TrackRow(s, t, t.uri == cur) { Player.play(ctx, shown, i) } }
        }
    }
}

@Composable
private fun OtherApps(s: LauncherState) {
    val k = s.skin
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            !s.notifAccess -> {
                T("Controlling other apps' players needs notification access.", Modifier.padding(4.dp), color = Pal.muted(k))
                SkinButton(k, "Allow") { s.openNotifAccess() }
            }
            MediaHub.sessions.isEmpty() -> T("No other app is playing anything.", Modifier.padding(8.dp), color = Pal.muted(k))
            else -> MediaHub.sessions.forEach { c -> MiniPlayer(s, c) }
        }
    }
}
