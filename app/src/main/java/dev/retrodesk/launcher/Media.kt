package dev.retrodesk.launcher

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "flac", "wav", "mid", "midi", "amr", "3ga", "wma")
private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")

fun isAudio(f: File) = f.extension.lowercase() in AUDIO_EXT
fun isImage(f: File) = f.extension.lowercase() in IMAGE_EXT

fun fmtTime(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%d:%02d".format(t / 60, t % 60)
}

/** A song Media Player can play: a MediaStore entry or a plain file. */
class Track(val uri: Uri, val title: String, val artist: String, val album: String, val duration: Long) {
    companion object {
        fun of(f: File) = Track(Uri.fromFile(f), f.nameWithoutExtension, "", "", 0L)
    }
}

/** The phone's music, from Android's media index. */
object Library {
    suspend fun load(ctx: Context): List<Track> = withContext(Dispatchers.IO) {
        val out = ArrayList<Track>()
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val cols = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION,
        )
        runCatching {
            ctx.contentResolver.query(base, cols, MediaStore.Audio.Media.IS_MUSIC + " != 0", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE")?.use { c ->
                while (c.moveToNext()) {
                    val artist = c.getString(2).orEmpty().takeIf { it != "<unknown>" }.orEmpty()
                    out.add(Track(ContentUris.withAppendedId(base, c.getLong(0)), c.getString(1).orEmpty(), artist, c.getString(3).orEmpty(), c.getLong(4)))
                }
            }
        }
        out
    }

    /** Embedded cover art, scaled to a window-sized bitmap. */
    suspend fun art(ctx: Context, uri: Uri): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, uri)
                val bytes = r.embeddedPicture ?: return@runCatching null
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var sample = 1
                while (o.outWidth / (sample * 2) >= 512) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            } finally { r.release() }
        }.getOrNull()
    }
}

/** Media Player's own playback. Lives in the launcher process, so it keeps playing while other apps are open. */
object Player {
    var queue by mutableStateOf<List<Track>>(emptyList()); private set
    var index by mutableIntStateOf(-1); private set
    var playing by mutableStateOf(false); private set
    var shuffle by mutableStateOf(false)
    /** 0 = off, 1 = repeat all, 2 = repeat one. */
    var repeat by mutableIntStateOf(0)
    var duration by mutableLongStateOf(0L); private set
    var error by mutableStateOf<String?>(null); private set

    val current: Track? get() = queue.getOrNull(index)

    private var mp: MediaPlayer? = null
    private var prepared = false
    private var app: Context? = null
    private var focus: AudioFocusRequest? = null
    private var noisyRegistered = false
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause()
    }

    /** Headphones unplugged: pause rather than blare from the speaker. */
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { pause() }
    }

    fun play(ctx: Context, list: List<Track>, at: Int) {
        app = ctx.applicationContext
        if (!noisyRegistered) {
            runCatching {
                ContextCompat.registerReceiver(app!!, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
                noisyRegistered = true
            }
        }
        queue = list
        start(at)
    }

    private fun start(i: Int) {
        val ctx = app ?: return
        release()
        val t = queue.getOrNull(i) ?: run { index = -1; playing = false; return }
        index = i; error = null; duration = t.duration
        val m = MediaPlayer()
        mp = m
        m.setAudioAttributes(attrs)
        m.setOnPreparedListener {
            prepared = true
            if (it.duration > 0) duration = it.duration.toLong()
            if (requestFocus()) { it.start(); playing = true }
        }
        m.setOnCompletionListener { onEnd() }
        m.setOnErrorListener { _, _, _ -> error = "Can't play \"${t.title}\""; playing = false; prepared = false; true }
        runCatching { m.setDataSource(ctx, t.uri); m.prepareAsync() }
            .onFailure { error = "Can't open \"${t.title}\""; playing = false }
    }

    private fun release() {
        prepared = false
        runCatching { mp?.release() }
        mp = null
    }

    private fun onEnd() {
        when {
            repeat == 2 -> start(index)
            shuffle && queue.size > 1 -> start(queue.indices.filter { it != index }.random())
            index + 1 < queue.size -> start(index + 1)
            repeat == 1 && queue.isNotEmpty() -> start(0)
            else -> { playing = false; runCatching { mp?.seekTo(0) } }
        }
    }

    fun toggle() {
        val m = mp
        when {
            m == null || !prepared -> if (current != null) start(index)
            playing -> pause()
            requestFocus() -> { m.start(); playing = true }
        }
    }

    fun pause() {
        if (prepared) runCatching { mp?.pause() }
        playing = false
    }

    fun stop() {
        pause()
        if (prepared) runCatching { mp?.seekTo(0) }
    }

    fun next() {
        if (queue.isEmpty()) return
        if (shuffle && queue.size > 1) start(queue.indices.filter { it != index }.random())
        else start(if (index + 1 < queue.size) index + 1 else 0)
    }

    fun prev() {
        if (queue.isEmpty()) return
        if (position() > 3000) seek(0) else start(if (index > 0) index - 1 else queue.lastIndex)
    }

    fun jump(i: Int) = start(i)

    fun seek(ms: Long) { if (prepared) runCatching { mp?.seekTo(ms.toInt()) } }

    fun position(): Long = if (prepared) runCatching { mp?.currentPosition?.toLong() }.getOrNull() ?: 0L else 0L

    private fun requestFocus(): Boolean {
        val am = app?.getSystemService(AudioManager::class.java) ?: return true
        val req = focus ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs).setOnAudioFocusChangeListener(focusListener).build().also { focus = it }
        return am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }
}

/** Other apps' media sessions (music, podcasts, video), read through the notification listener's access. */
object MediaHub {
    var sessions by mutableStateOf<List<MediaController>>(emptyList()); private set
    /** Bumped whenever any session's track or play state changes, so readers recompose. */
    var tick by mutableIntStateOf(0); private set

    private var msm: MediaSessionManager? = null
    private var registered = listOf<Pair<MediaController, MediaController.Callback>>()
    private val main = Handler(Looper.getMainLooper())
    private val listener = MediaSessionManager.OnActiveSessionsChangedListener { list -> update(list.orEmpty()) }

    fun start(ctx: Context) {
        runCatching {
            val m = ctx.getSystemService(MediaSessionManager::class.java) ?: return
            val cn = ComponentName(ctx, NotifService::class.java)
            m.addOnActiveSessionsChangedListener(listener, cn, main)
            msm = m
            update(m.getActiveSessions(cn))
        }
    }

    fun stop() {
        runCatching { msm?.removeOnActiveSessionsChangedListener(listener) }
        msm = null
        update(emptyList())
    }

    private fun update(list: List<MediaController>) {
        registered.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
        registered = list.map { c ->
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) { tick++ }
                override fun onMetadataChanged(metadata: MediaMetadata?) { tick++ }
                override fun onSessionDestroyed() { tick++ }
            }
            runCatching { c.registerCallback(cb, main) }
            c to cb
        }
        sessions = list
        tick++
    }

    /** The session worth showing first: whatever is playing, else the most recent one with a track. */
    val top: MediaController?
        get() = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull { it.metadata != null }
}

fun MediaController.isPlaying(): Boolean = playbackState?.state.let {
    it == PlaybackState.STATE_PLAYING || it == PlaybackState.STATE_BUFFERING
}

/** Where a session's track is now, extrapolated from its last reported position. */
private fun livePos(st: PlaybackState?): Long {
    if (st == null) return 0L
    if (st.state != PlaybackState.STATE_PLAYING) return st.position
    return st.position + ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
}

// ---------- shared controls ----------

enum class MediaIcon { PLAY, PAUSE, STOP, PREV, NEXT, SHUFFLE, REPEAT }

@Composable
fun MediaGlyph(icon: MediaIcon, color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) { drawMediaGlyph(icon, color) }
}

private fun DrawScope.drawMediaGlyph(icon: MediaIcon, c: Color) {
    val u = size.width / 18f
    fun tri(x0: Float, x1: Float, y0: Float, y1: Float) = Path().apply {
        moveTo(x0 * u, y0 * u); lineTo(x1 * u, (y0 + y1) / 2 * u); lineTo(x0 * u, y1 * u); close()
    }
    when (icon) {
        MediaIcon.PLAY -> drawPath(tri(5f, 15f, 3f, 15f), c)
        MediaIcon.PAUSE -> {
            drawRect(c, Offset(4f * u, 3f * u), Size(3.5f * u, 12f * u))
            drawRect(c, Offset(10.5f * u, 3f * u), Size(3.5f * u, 12f * u))
        }
        MediaIcon.STOP -> drawRect(c, Offset(4f * u, 4f * u), Size(10f * u, 10f * u))
        MediaIcon.PREV -> {
            drawRect(c, Offset(2.5f * u, 4f * u), Size(2f * u, 10f * u))
            drawPath(tri(15f, 4.5f, 4f, 14f), c)
        }
        MediaIcon.NEXT -> {
            drawPath(tri(3f, 13.5f, 4f, 14f), c)
            drawRect(c, Offset(13.5f * u, 4f * u), Size(2f * u, 10f * u))
        }
        MediaIcon.SHUFFLE -> {
            val sw = Stroke(1.7f * u)
            drawPath(Path().apply { moveTo(2f * u, 5f * u); cubicTo(8f * u, 5f * u, 8f * u, 13f * u, 14f * u, 13f * u) }, c, style = sw)
            drawPath(Path().apply { moveTo(2f * u, 13f * u); cubicTo(8f * u, 13f * u, 8f * u, 5f * u, 14f * u, 5f * u) }, c, style = sw)
            drawPath(tri(13.5f, 17f, 2.5f, 7.5f), c)
            drawPath(tri(13.5f, 17f, 10.5f, 15.5f), c)
        }
        MediaIcon.REPEAT -> {
            val sw = Stroke(1.7f * u)
            drawRoundRect(c, Offset(2.5f * u, 5f * u), Size(13f * u, 8.5f * u), CornerRadius(3f * u), style = sw)
            drawPath(tri(9f, 13f, 2.5f, 7.5f), c)
        }
    }
}

@Composable
fun TransportButton(k: SkinKind, icon: MediaIcon, big: Boolean = false, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Pressable(enabled = enabled, onClick = onClick) { p ->
        val sz = if (big) 46.dp else 38.dp
        Box(Modifier.size(sz).skinButton(k, p || on), contentAlignment = Alignment.Center) {
            MediaGlyph(icon, when { !enabled -> Color(0xFF9A9A9A); on -> Pal.sel(k); else -> Color(0xFF1E1E1E) }, if (big) 22.dp else 17.dp)
        }
    }
}

/** A seek bar: tap or drag; reports the new position on release. */
@Composable
fun SkinSlider(k: SkinKind, value: Float, modifier: Modifier = Modifier, enabled: Boolean = true, onSeek: (Float) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val v = (drag ?: value).coerceIn(0f, 1f)
    val input = if (!enabled) Modifier else Modifier
        .pointerInput(Unit) { detectTapGestures { o -> seek((o.x / size.width).coerceIn(0f, 1f)) } }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f) },
                onDragEnd = { drag?.let { seek(it) }; drag = null },
                onDragCancel = { drag = null },
            ) { ch, _ -> drag = (ch.position.x / size.width).coerceIn(0f, 1f) }
        }
    Canvas(modifier.height(28.dp).then(input)) {
        val p = 1.dp.toPx()
        val cy = size.height / 2
        val x = v * size.width
        when (k) {
            SkinKind.CLASSIC -> {
                // Sunken groove with a raised rectangular thumb.
                drawRect(Pal.shadow, Offset(0f, cy - 2 * p), Size(size.width, p))
                drawRect(Pal.dark, Offset(p, cy - p), Size(size.width - 2 * p, p))
                drawRect(Pal.hi, Offset(0f, cy + p), Size(size.width, p))
                val tw = 11 * p; val th = 21 * p
                val l = (x - tw / 2).coerceIn(0f, size.width - tw); val t = cy - th / 2
                drawRect(Pal.face, Offset(l, t), Size(tw, th))
                drawRect(Pal.hi, Offset(l, t), Size(tw, p)); drawRect(Pal.hi, Offset(l, t), Size(p, th))
                drawRect(Pal.dark, Offset(l, t + th - p), Size(tw, p)); drawRect(Pal.dark, Offset(l + tw - p, t), Size(p, th))
                drawRect(Pal.shadow, Offset(l + p, t + th - 2 * p), Size(tw - 2 * p, p)); drawRect(Pal.shadow, Offset(l + tw - 2 * p, t + p), Size(p, th - 2 * p))
            }
            else -> {
                val fill = if (k == SkinKind.LUNA) Color(0xFF3D95FF) else Color(0xFF2E8BE6)
                drawRoundRect(Color(0xFFD7DCE3), Offset(0f, cy - 2.5f * p), Size(size.width, 5 * p), CornerRadius(2.5f * p))
                drawRoundRect(fill, Offset(0f, cy - 2.5f * p), Size(x, 5 * p), CornerRadius(2.5f * p))
                drawRoundRect(Color(0xFF8A96A3), Offset(0f, cy - 2.5f * p), Size(size.width, 5 * p), CornerRadius(2.5f * p), style = Stroke(p))
                val r = 8 * p
                val cx = x.coerceIn(r, size.width - r)
                drawCircle(Color.White, r, Offset(cx, cy))
                drawCircle(if (k == SkinKind.LUNA) Color(0xFF3C8D2F) else Color(0xFF3A6EA5), r, Offset(cx, cy), style = Stroke(1.5f * p))
                drawCircle(fill.copy(alpha = 0.35f), r - 3 * p, Offset(cx, cy))
            }
        }
    }
}

@Composable
fun SeekRow(k: SkinKind, pos: Long, dur: Long, enabled: Boolean, onSeek: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        T(fmtTime(pos), size = 11.sp, maxLines = 1, softWrap = false)
        SkinSlider(k, if (dur > 0) pos.toFloat() / dur else 0f, Modifier.weight(1f), enabled && dur > 0) { onSeek((it * dur).toLong()) }
        T(fmtTime(dur), size = 11.sp, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun ArtBox(art: ImageBitmap?, size: Dp, k: SkinKind) {
    Box(Modifier.size(size).background(Color(0xFF1B1F24)).border(1.dp, Pal.edge(k)), contentAlignment = Alignment.Center) {
        if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Image(Glyphs.media, null, Modifier.size(size * 0.6f))
    }
}

/** Another app's player: cover, track, seek bar and transport buttons. */
@Composable
fun MiniPlayer(s: LauncherState, c: MediaController, modifier: Modifier = Modifier) {
    val k = s.skin
    @Suppress("UNUSED_VARIABLE") val t = MediaHub.tick
    val md = c.metadata
    val st = c.playbackState
    val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.description?.title?.toString().orEmpty()
    val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
        ?: md?.description?.subtitle?.toString().orEmpty()
    val art = remember(md) {
        runCatching {
            (md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON))?.asImageBitmap()
        }.getOrNull()
    }
    val dur = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    val playing = c.isPlaying()
    val actions = st?.actions ?: 0L
    var pos by remember { mutableLongStateOf(livePos(st)) }
    LaunchedEffect(st, playing) { while (true) { pos = livePos(st).coerceIn(0L, if (dur > 0) dur else Long.MAX_VALUE); delay(500) } }
    val app = s.repo.byPackage(c.packageName)
    val tc = c.transportControls
    Column(modifier.fillMaxWidth().field(k).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ArtBox(art, 56.dp, k)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                T(title.ifBlank { "Nothing playing" }, bold = true, maxLines = 1)
                if (artist.isNotBlank()) T(artist, size = 13.sp, maxLines = 1)
                Pressable(onClick = { app?.let { s.launch(it.key) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (app != null) Image(app.icon, null, Modifier.size(14.dp))
                        T(app?.label ?: c.packageName, size = 11.sp, color = Pal.muted(k), maxLines = 1)
                    }
                }
            }
        }
        if (dur > 0) SeekRow(k, pos, dur, actions and PlaybackState.ACTION_SEEK_TO != 0L) { tc.seekTo(it); pos = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            TransportButton(k, MediaIcon.PREV) { tc.skipToPrevious() }
            TransportButton(k, if (playing) MediaIcon.PAUSE else MediaIcon.PLAY, big = true) { if (playing) tc.pause() else tc.play() }
            TransportButton(k, MediaIcon.NEXT) { tc.skipToNext() }
        }
    }
}

/** Media Player's own track in the same compact form, for the top bar flyout. */
@Composable
fun LocalMiniPlayer(s: LauncherState, modifier: Modifier = Modifier) {
    val k = s.skin
    val t = Player.current ?: return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var pos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(t, Player.playing) { while (true) { pos = Player.position(); delay(500) } }
    val art by androidx.compose.runtime.produceState<ImageBitmap?>(null, t.uri) { value = Library.art(ctx, t.uri) }
    Column(modifier.fillMaxWidth().field(k).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pressable(onClick = { s.mediaFlyout = false; s.open(Builtin.MEDIA, tab = 0) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ArtBox(art, 56.dp, k)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    T(t.title, bold = true, maxLines = 1)
                    if (t.artist.isNotBlank()) T(t.artist, size = 13.sp, maxLines = 1)
                    T("Media Player", size = 11.sp, color = Pal.muted(k), maxLines = 1)
                }
            }
        }
        if (Player.duration > 0) SeekRow(k, pos, Player.duration, true) { Player.seek(it); pos = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            TransportButton(k, MediaIcon.PREV) { Player.prev() }
            TransportButton(k, if (Player.playing) MediaIcon.PAUSE else MediaIcon.PLAY, big = true) { Player.toggle() }
            TransportButton(k, MediaIcon.NEXT) { Player.next() }
        }
    }
}

/** Dropped from the top bar's music icon: every player in one place. */
@Composable
fun MediaFlyout(s: LauncherState, modifier: Modifier = Modifier) {
    val k = s.skin
    val look = when (k) {
        SkinKind.CLASSIC -> Modifier.bevel().padding(4.dp)
        SkinKind.LUNA -> Modifier.background(Pal.lunaBody, RoundedCornerShape(6.dp)).border(1.dp, Color(0xFF0831D9), RoundedCornerShape(6.dp)).padding(6.dp)
        SkinKind.AERO -> Modifier.background(Color(0xF2F0F4F9), RoundedCornerShape(6.dp)).border(1.dp, Color(0xFF6D7A8C), RoundedCornerShape(6.dp)).padding(6.dp)
    }
    Column(modifier.width(300.dp).then(look), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LocalMiniPlayer(s)
        MediaHub.sessions.take(2).forEach { c -> MiniPlayer(s, c) }
        if (Player.current == null && MediaHub.sessions.isEmpty()) T("Nothing is playing.", Modifier.padding(8.dp), color = Pal.muted(k))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            SmallButton(k, "Media Player") { s.mediaFlyout = false; s.open(Builtin.MEDIA) }
        }
    }
}

/** Animated bars for the Now Playing panel when a song has no cover. Decorative, not a real spectrum. */
@Composable
fun Visualizer(k: SkinKind, playing: Boolean, modifier: Modifier = Modifier) {
    var phase by remember { mutableLongStateOf(0L) }
    LaunchedEffect(playing) { while (playing) { phase += 1; delay(70) } }
    val bar = when (k) { SkinKind.CLASSIC -> Color(0xFF39FF14); SkinKind.LUNA -> Color(0xFF6CB4FF); SkinKind.AERO -> Color(0xFF7FE3FF) }
    Canvas(modifier) {
        val n = 24
        val gap = size.width / n
        for (i in 0 until n) {
            val h = if (!playing) 0.06f else {
                val a = kotlin.math.sin((phase * 0.35 + i * 0.7)).toFloat()
                val b = kotlin.math.sin((phase * 0.21 + i * 1.9)).toFloat()
                (0.25f + 0.35f * a * a + 0.3f * b * b).coerceIn(0.05f, 1f)
            }
            val bh = h * size.height * 0.9f
            drawRect(bar, Offset(i * gap + gap * 0.15f, size.height - bh), Size(gap * 0.7f, bh))
            drawRect(Color.White.copy(alpha = 0.6f), Offset(i * gap + gap * 0.15f, size.height - bh), Size(gap * 0.7f, 2.dp.toPx()))
        }
    }
}
