package dev.retrodesk.plugin.rchat

import androidx.compose.runtime.mutableStateMapOf
import dev.retrodesk.sdk.PluginHost
import org.json.JSONObject

/** Listens to every joined room while RetroDesk runs, so messages arrive with the window closed. */
object Live {
    /** Unread messages per room; read while drawing. */
    val unread = mutableStateMapOf<String, Int>()
    /** The room on screen, if any. */
    @Volatile var open: String? = null
    private var running = false

    private class Watch(val key: String, var sse: Sse? = null, @Volatile var closed: Boolean = false) {
        fun close() { closed = true; sse?.close() }
    }

    fun start(host: PluginHost) {
        synchronized(this) { if (running) return; running = true }
        val watches = HashMap<String, Watch>()
        Thread {
            while (true) {
                runCatching { sync(host, watches) }
                try { Thread.sleep(5000) } catch (e: InterruptedException) { break }
            }
        }.also { it.isDaemon = true }.start()
    }

    /** Opens and closes connections to match the joined rooms and settings. */
    private fun sync(host: PluginHost, watches: HashMap<String, Watch>) {
        val rooms = if (host.online && host.getPref("notify") != "0") loadRooms(host) else emptyList()
        val server = host.getPref("server") ?: "https://ntfy.sh"
        val wanted = rooms.associateBy { "$server\n${it.name}\n${it.pass}" }
        watches.keys.filter { it !in wanted }.forEach { watches.remove(it)?.close() }
        wanted.forEach { (id, room) -> if (id !in watches) watches[id] = listen(host, server, room) }
    }

    private fun listen(host: PluginHost, server: String, room: Room): Watch {
        val w = Watch(room.name)
        val seen = HashSet<String>()
        Thread {
            val key = Crypto.key(room.name, room.pass)
            val sse = Sse("$server/${Crypto.topic(room.name)}/sse?since=12h", { data ->
                val e = runCatching { JSONObject(data) }.getOrNull()
                if (e != null && e.optString("event") == "message") {
                    Crypto.open(key, e.optString("message"))?.let { m -> if (seen.add(m.id) && !(m.re.isNotEmpty() && m.emoji.isEmpty())) arrived(host, room.name, m.nick, m.text, m.time) }
                }
            }, { })
            synchronized(w) { if (!w.closed) { w.sse = sse; sse.start() } }
        }.start()
        return w
    }

    private fun mark(host: PluginHost, key: String) = host.getPref(key)?.toLongOrNull() ?: 0L

    private fun arrived(host: PluginHost, room: String, nick: String, text: String, time: Long) {
        if (nick == host.getPref("nick") || time <= mark(host, "read.$room")) return
        if (open == room && host.foreground) { read(host, room, time); return }
        unread[room] = (unread[room] ?: 0) + 1
        // Remembered so a restart doesn't announce the same messages again.
        if (time > mark(host, "told.$room")) {
            host.setPref("told.$room", time.toString())
            host.notify(room.hashCode(), "$nick · $room", text)
        }
    }

    fun read(host: PluginHost, room: String, newest: Long) {
        if (newest > mark(host, "read.$room")) host.setPref("read.$room", newest.toString())
        unread.remove(room)
    }
}
