package dev.retrodesk.keyboard

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast

/** Dictation through the phone's own speech recognizer. */
class Voice(private val ime: RetroIme) {
    private var recognizer: SpeechRecognizer? = null
    /** What has been heard so far; null when not listening. */
    var heard: String? = null
        private set

    private fun say(t: String) = Toast.makeText(ime, t, Toast.LENGTH_SHORT).show()

    fun start(language: String) {
        if (heard != null) { stop(); return }
        if (ime.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ime.startActivity(Intent(ime, VoiceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ime.hide()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(ime)) { say("This phone has no speech recognizer"); return }
        val r = runCatching { SpeechRecognizer.createSpeechRecognizer(ime) }.getOrNull() ?: run { say("Voice typing couldn't start"); return }
        recognizer = r
        heard = ""
        r.setRecognitionListener(object : RecognitionListener {
            private fun first(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            override fun onPartialResults(partialResults: Bundle?) { if (recognizer === r) { heard = first(partialResults); ime.redraw() } }
            override fun onResults(results: Bundle?) {
                if (recognizer !== r) return
                val t = first(results)
                stop()
                if (t.isNotEmpty()) ime.dictated(t)
            }
            override fun onError(error: Int) {
                if (recognizer !== r) return
                stop()
                say(when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice typing needs a connection"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Voice typing isn't allowed to use the microphone"
                    else -> "Voice typing failed ($error)"
                })
            }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true),
        )
        ime.redraw()
    }

    fun stop() {
        val r = recognizer
        recognizer = null
        heard = null
        runCatching { r?.destroy() }
        ime.redraw()
    }
}

/** Asks for the microphone, which a keyboard cannot ask for itself. */
class VoiceActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED)
            Toast.makeText(this, "Allow the microphone in Android settings to dictate", Toast.LENGTH_LONG).show()
        finish()
    }
}
