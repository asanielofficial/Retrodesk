package dev.retrodesk.plugin.recorder

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.Label
import dev.retrodesk.sdk.LocalHost
import dev.retrodesk.sdk.Panel
import dev.retrodesk.sdk.RetroPlugin
import dev.retrodesk.sdk.TextField
import dev.retrodesk.sdk.selectedRow
import java.io.File
import kotlinx.coroutines.delay

class RecorderPlugin : RetroPlugin {
    override val name = "Sound Recorder"
    @Composable override fun Content() = RecorderWindow()
    override fun closed() { Rec.stop(); Rec.stopPlaying() }
}

/** Label, bit rate, sample rate. */
private val QUALITY = listOf(Triple("Small", 48000, 22050), Triple("Normal", 128000, 44100), Triple("High", 192000, 48000))

private fun clock(ms: Long): String = "%d:%02d.%d".format(ms / 60000, ms / 1000 % 60, ms / 100 % 10)

@Composable
private fun RecorderWindow() {
    val host = LocalHost.current
    val c = host.colors
    var allowed by remember { mutableStateOf(host.has("RECORD_AUDIO")) }
    LaunchedEffect(Unit) {
        Rec.attach(host)
        while (!allowed) { delay(800); allowed = host.has("RECORD_AUDIO") }
    }
    val folder = File(host.folder("Music"), "Recordings")
    var chosen by remember { mutableStateOf<File?>(null) }
    var name by remember { mutableStateOf<String?>(null) }
    var sure by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf(0) }
    var to by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf(host.getPref("quality")?.toIntOrNull()?.coerceIn(0, 2) ?: 1) }
    Rec.bitRate = QUALITY[quality].second; Rec.sampleRate = QUALITY[quality].third
    val files = remember(folder.path, Rec.changes, host.canUseFiles) {
        folder.listFiles()?.filter { it.isFile && it.extension.lowercase() == "m4a" }?.sortedByDescending { it.lastModified() }.orEmpty()
    }
    fun choose(f: File?) { chosen = f; name = null; sure = false; from = 0; to = 0; Rec.stopPlaying() }

    Column(Modifier.fillMaxSize().padding(6.dp)) {
        if (!host.canUseFiles) {
            Label("Recordings are kept in Music/Recordings, so file access is needed.", Modifier.padding(8.dp))
            Button("Allow access") { host.askFiles() }
            return@Column
        }
        Label(clock(Rec.elapsed), size = 30f, bold = true)
        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(10.dp).background(c.shadow)) {
            Box(Modifier.fillMaxWidth((Rec.level / 20000f).coerceIn(0f, 1f)).fillMaxHeight().background(c.selection))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!allowed) Button("Allow microphone") { host.ask("RECORD_AUDIO") }
            else when (Rec.state) {
                State.IDLE -> {
                    Button("● Record") { choose(null); Rec.start(host, folder) }
                    Button(QUALITY[quality].first) { quality = (quality + 1) % QUALITY.size; host.setPref("quality", quality.toString()) }
                }
                State.RECORDING -> { Button("❚❚ Pause") { Rec.pause() }; Button("■ Stop") { Rec.stop() } }
                State.PAUSED -> { Button("● Resume") { Rec.resume() }; Button("■ Stop") { Rec.stop() } }
            }
        }
        if (Rec.note.isNotEmpty()) Label(Rec.note, Modifier.padding(top = 4.dp), size = 12f, color = c.muted)
        Panel(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
            if (files.isEmpty()) Label("No recordings yet.", Modifier.padding(10.dp))
            else LazyColumn(Modifier.fillMaxSize()) {
                items(files.size) { i ->
                    val f = files[i]
                    val on = f == chosen
                    Box(Modifier.fillMaxWidth().then(if (on) Modifier.selectedRow() else Modifier).clickable { choose(f) }.padding(10.dp)) {
                        Label("${f.nameWithoutExtension}  ·  ${f.length() / 1024} KB", size = 13f, maxLines = 1, color = if (on) c.selectionText else c.text)
                    }
                }
            }
        }
        val f = chosen?.takeIf { it.exists() } ?: return@Column
        if (Rec.state != State.IDLE) return@Column
        val on = Rec.playing == f
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(if (on && !Rec.paused) "❚❚" else "▶ Play") {
                if (!on) Rec.play(f) else { if (Rec.paused && Rec.position >= Rec.length) Rec.seek(0); Rec.togglePlay() }
            }
            if (on) { Button("−5s") { Rec.seek(Rec.position - 5000) }; Button("+5s") { Rec.seek(Rec.position + 5000) }; Button("${Rec.speed}×") { Rec.cycleSpeed() } }
            Button("Rename") { name = if (name == null) f.nameWithoutExtension else null }
            Button("Share", enabled = !host.secure) { host.share(f, "audio/mp4") }
            Button(if (sure) "Tap again to bin" else "Delete") {
                if (!sure) sure = true else { Rec.stopPlaying(); if (host.trash(f)) { choose(null); Rec.changes++ } else host.toast("Couldn't delete it") }
            }
        }
        name?.let { typed ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextField(typed, { name = it.take(80) }, Modifier.weight(1f), placeholder = "New name")
                Button("OK") {
                    val clean = typed.trim().filter { it !in "/\\:*?\"<>|" }
                    val target = File(folder, "$clean.m4a")
                    if (clean.isEmpty() || (target.exists() && target != f)) host.toast("Pick another name")
                    else { Rec.stopPlaying(); if (f.renameTo(target)) { choose(target); Rec.changes++; host.filesChanged() } else host.toast("Couldn't rename it") }
                }
            }
        }
        if (on) {
            // Tap anywhere along the bar to jump there.
            Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(18.dp).background(c.shadow).pointerInput(f) {
                detectTapGestures { at -> if (size.width > 0) Rec.seek((at.x / size.width * Rec.length).toInt()) }
            }) {
                Box(Modifier.fillMaxWidth(if (Rec.length > 0) (Rec.position.toFloat() / Rec.length).coerceIn(0f, 1f) else 0f).fillMaxHeight().background(c.selection))
            }
            Label("${clock(Rec.position.toLong())} / ${clock(Rec.length.toLong())}" + if (to > from) "   keep ${clock(from.toLong())} to ${clock(to.toLong())}" else "", Modifier.padding(top = 4.dp), size = 12f)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Button("Start here") { from = Rec.position; if (to <= from) to = Rec.length }
                Button("End here") { to = Rec.position; if (from >= to) from = 0 }
                Button(if (busy) "Trimming…" else "Save trim", enabled = !busy && to > from) {
                    busy = true
                    var target = File(folder, "${f.nameWithoutExtension} trimmed.m4a")
                    var n = 2
                    while (target.exists()) target = File(folder, "${f.nameWithoutExtension} trimmed ${n++}.m4a")
                    val a = from.toLong(); val b = to.toLong()
                    Thread {
                        val ok = trimAudio(f, target, a, b)
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            busy = false
                            Rec.note = if (ok) "Saved ${target.name}" else "Couldn't trim that file."
                            if (ok) { Rec.changes++; host.filesChanged() }
                        }
                    }.start()
                }
            }
        }
    }
}
