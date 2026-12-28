package dev.retrodesk.plugin.recorder

import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.retrodesk.sdk.PluginHost
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class State { IDLE, RECORDING, PAUSED }

/**
 * Recording and playback. It lives outside the window so that minimising keeps recording; closing the window
 * stops and saves. Everything here runs on the main thread.
 */
object Rec {
    var state by mutableStateOf(State.IDLE)
        private set
    var elapsed by mutableLongStateOf(0L)
        private set
    var level by mutableIntStateOf(0)
        private set
    var note by mutableStateOf("")
    /** Goes up when the list of recordings changes. */
    var changes by mutableIntStateOf(0)
    var playing by mutableStateOf<File?>(null)
        private set
    var position by mutableIntStateOf(0)
        private set
    var length by mutableIntStateOf(0)
        private set
    var paused by mutableStateOf(false)
        private set
    var speed by mutableStateOf(1f)
        private set
    /** Bits per second and samples per second for the next recording. */
    var bitRate = 128000
    var sampleRate = 44100

    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var file: File? = null
    private var host: PluginHost? = null
    private var since = 0L
    private var before = 0L
    private var secureAtStart = false
    private val main = Handler(Looper.getMainLooper())

    private val pulse = object : Runnable {
        override fun run() {
            val h = host ?: return
            if (state == State.RECORDING) {
                elapsed = before + SystemClock.elapsedRealtime() - since
                level = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                // Android mutes the microphone for an app that isn't on screen, so pause rather than record silence.
                if (!h.foreground) { pause(); note = "Paused because you left RetroDesk." }
            }
            if (state != State.IDLE && h.secure != secureAtStart) stop()
            player?.let { p -> runCatching { position = p.currentPosition } }
            if (state != State.IDLE || player != null) main.postDelayed(this, 150)
        }
    }

    private fun tick() { main.removeCallbacks(pulse); main.post(pulse) }

    @Suppress("DEPRECATION")
    fun start(h: PluginHost, folder: File) {
        if (state != State.IDLE) return
        stopPlaying()
        host = h; secureAtStart = h.secure; note = ""
        val f = File(folder, "Recording " + SimpleDateFormat("yyyy-MM-dd HHmmss", Locale.US).format(Date()) + ".m4a")
        val r = MediaRecorder()
        try {
            folder.mkdirs()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(bitRate)
            r.setAudioSamplingRate(sampleRate)
            r.setOutputFile(f.path)
            r.prepare(); r.start()
        } catch (e: Exception) {
            r.release(); f.delete()
            note = "Couldn't start recording. Another app may be using the microphone."
            return
        }
        recorder = r; file = f; before = 0; elapsed = 0; since = SystemClock.elapsedRealtime(); state = State.RECORDING
        tick()
    }

    fun pause() {
        if (state != State.RECORDING) return
        if (runCatching { recorder?.pause() }.isSuccess) {
            before += SystemClock.elapsedRealtime() - since; elapsed = before; level = 0; state = State.PAUSED
        }
    }

    fun resume() {
        if (state != State.PAUSED) return
        if (runCatching { recorder?.resume() }.isSuccess) { since = SystemClock.elapsedRealtime(); note = ""; state = State.RECORDING; tick() }
    }

    fun stop() {
        if (state == State.IDLE) return
        val r = recorder ?: return
        val ok = runCatching { r.stop() }.isSuccess
        r.release(); recorder = null; state = State.IDLE; level = 0
        if (!ok) { file?.delete(); note = "Too short to save." } else { note = "Saved " + (file?.name ?: ""); host?.filesChanged() }
        changes++
    }

    fun play(f: File) {
        if (state != State.IDLE) return
        stopPlaying()
        val p = MediaPlayer()
        try {
            p.setDataSource(f.path); p.prepare(); p.start()
        } catch (e: Exception) { p.release(); note = "Can't play that file."; return }
        p.setOnCompletionListener { paused = true; position = length }
        player = p; playing = f; length = p.duration; position = 0; paused = false
        applySpeed()
        tick()
    }

    fun togglePlay() {
        val p = player ?: return
        if (p.isPlaying) { p.pause(); paused = true } else { p.start(); paused = false; applySpeed() }
    }

    /** Setting a speed on a paused player would start it, so that waits for the next play. */
    private fun applySpeed() {
        val p = player ?: return
        if (p.isPlaying) runCatching { p.playbackParams = p.playbackParams.setSpeed(speed) }
    }

    fun cycleSpeed() {
        speed = when (speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; 2f -> 0.75f; else -> 1f }
        applySpeed()
    }

    fun seek(ms: Int) {
        val p = player ?: return
        p.seekTo(ms.coerceIn(0, length)); position = ms.coerceIn(0, length)
    }

    fun stopPlaying() {
        player?.release(); player = null; playing = null; paused = false; position = 0; length = 0
    }

    fun attach(h: PluginHost) { host = h; if (player != null || state != State.IDLE) tick() }
}
