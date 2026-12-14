package dev.retrodesk.plugin.rchat

import java.net.HttpURLConnection
import java.net.URL

/** Reads an ntfy server-sent-event stream on a thread, reconnecting until closed. */
class Sse(private val url: String, private val onData: (String) -> Unit, private val onStatus: (String) -> Unit) {
    @Volatile private var closed = false
    @Volatile private var http: HttpURLConnection? = null

    fun start() {
        Thread {
            var wait = 1000L
            while (!closed) {
                try {
                    val c = URL(url).openConnection() as HttpURLConnection
                    http = c; c.connectTimeout = 15000; c.readTimeout = 90000
                    val r = c.inputStream.bufferedReader()
                    onStatus("Connected")
                    wait = 1000L
                    r.use {
                        while (!closed) {
                            val line = it.readLine() ?: break
                            if (line.startsWith("data:")) onData(line.substring(5).trim())
                        }
                    }
                } catch (e: Exception) {
                    if (!closed) onStatus("Reconnecting…")
                }
                if (!closed) { try { Thread.sleep(wait) } catch (e: InterruptedException) { } ; wait = (wait * 2).coerceAtMost(15000L) }
            }
        }.also { it.isDaemon = true }.start()
    }

    fun close() { closed = true; runCatching { http?.disconnect() } }
}

object Net {
    /** Posts [body] to [url]. Returns null on success or the problem. */
    fun post(url: String, body: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15000; c.readTimeout = 15000
        c.outputStream.use { it.write(body.toByteArray()) }
        if (c.responseCode in 200..299) null else "Send failed (${c.responseCode})"
    } catch (e: Exception) { "Send failed: ${e.message}" }
}
