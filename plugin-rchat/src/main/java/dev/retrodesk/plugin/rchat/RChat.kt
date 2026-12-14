package dev.retrodesk.plugin.rchat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import dev.retrodesk.sdk.PluginHost
import dev.retrodesk.sdk.RetroPlugin
import dev.retrodesk.sdk.SmsMessage
import dev.retrodesk.sdk.SmsThread
import dev.retrodesk.sdk.TextField
import dev.retrodesk.sdk.selectedRow
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

class RChatPlugin : RetroPlugin {
    override val name = "RChat"
    @Composable override fun Content() { RChatApp() }
}

private class Room(val name: String, val pass: String)

private const val SMS = "@sms"

private fun loadRooms(h: PluginHost): List<Room> = runCatching {
    val a = JSONArray(h.getPref("rooms") ?: "[]")
    (0 until a.length()).map { a.getJSONObject(it) }.map { Room(it.getString("name"), it.getString("pass")) }
}.getOrDefault(emptyList())

private fun saveRooms(h: PluginHost, rooms: List<Room>) {
    h.setPref("rooms", JSONArray().apply { rooms.forEach { put(JSONObject().put("name", it.name).put("pass", it.pass)) } }.toString())
}

@Composable
private fun RChatApp() {
    val host = LocalHost.current
    val rooms = remember { mutableStateListOf<Room>().apply { addAll(loadRooms(host)) } }
    var current by remember { mutableStateOf(host.getPref("current") ?: if (rooms.isEmpty()) SMS else rooms[0].name) }
    var nick by remember { mutableStateOf(host.getPref("nick") ?: "Guest${(100..999).random()}") }
    var server by remember { mutableStateOf(host.getPref("server") ?: "https://ntfy.sh") }
    var screen by remember { mutableStateOf("chat") }   // chat, join, settings
    val c = host.colors

    Column(Modifier.fillMaxSize().background(c.face)) {
        Row(Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Tab("Phone", current == SMS && screen == "chat") { current = SMS; screen = "chat"; host.setPref("current", SMS) }
                rooms.forEach { r -> Tab(r.name, current == r.name && screen == "chat") { current = r.name; screen = "chat"; host.setPref("current", r.name) } }
            }
            Button("+", Modifier.widthIn(min = 40.dp)) { screen = "join" }
            Button("⚙", Modifier.widthIn(min = 40.dp)) { screen = "settings" }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp).padding(bottom = 6.dp)) {
            when (screen) {
                "join" -> JoinForm(onCancel = { screen = "chat" }) { name, pass ->
                    rooms.removeAll { it.name.equals(name, true) }; rooms.add(Room(name, pass)); saveRooms(host, rooms)
                    current = name; host.setPref("current", name); screen = "chat"
                }
                "settings" -> SettingsForm(nick, server, canLeave = current != SMS, onCancel = { screen = "chat" },
                    onLeave = {
                        rooms.removeAll { it.name == current }; saveRooms(host, rooms)
                        current = if (rooms.isEmpty()) SMS else rooms[0].name; host.setPref("current", current); screen = "chat"
                    },
                ) { n, s -> nick = n; server = s; host.setPref("nick", n); host.setPref("server", s); screen = "chat" }
                else -> if (current == SMS) SmsView() else rooms.firstOrNull { it.name == current }?.let { RoomView(it, nick, server) }
                    ?: Label("Tap + to join a room.", color = c.muted)
            }
        }
    }
}

@Composable
private fun Tab(text: String, on: Boolean, onClick: () -> Unit) {
    val c = LocalHost.current.colors
    Box(Modifier.then(if (on) Modifier.selectedRow() else Modifier.border(1.dp, c.border)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Label(text, color = if (on) c.selectionText else c.text, maxLines = 1)
    }
}

@Composable
private fun JoinForm(onCancel: () -> Unit, onJoin: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label("Join a room", bold = true)
        Label("Room name", size = 12f)
        TextField(name, { name = it }, Modifier.fillMaxWidth())
        Label("Passphrase (everyone in the room uses the same one)", size = 12f)
        TextField(pass, { pass = it }, Modifier.fillMaxWidth(), password = true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            Button("Cancel", onClick = onCancel)
            Button("Join", enabled = name.isNotBlank() && pass.isNotEmpty()) { onJoin(name.trim(), pass) }
        }
    }
}

@Composable
private fun SettingsForm(nick: String, server: String, canLeave: Boolean, onCancel: () -> Unit, onLeave: () -> Unit, onSave: (String, String) -> Unit) {
    var n by remember { mutableStateOf(nick) }
    var s by remember { mutableStateOf(server) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label("Settings", bold = true)
        Label("Your name", size = 12f)
        TextField(n, { n = it.take(24) }, Modifier.fillMaxWidth())
        Label("Server (any ntfy server)", size = 12f)
        TextField(s, { s = it }, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            if (canLeave) Button("Leave room", onClick = onLeave)
            Button("Cancel", onClick = onCancel)
            Button("Save", enabled = n.isNotBlank() && (s.startsWith("http://") || s.startsWith("https://"))) { onSave(n.trim(), s.trim().trimEnd('/')) }
        }
    }
}

private fun time(t: Long) = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(t))
private fun day(t: Long): String {
    val d = Date(t); val now = Date()
    return if (DateFormat.getDateInstance().format(d) == DateFormat.getDateInstance().format(now)) time(t) else DateFormat.getDateInstance(DateFormat.SHORT).format(d)
}

private class Line(val id: String, val who: String, val time: Long, val text: String, val mine: Boolean)

@Composable
private fun Bubble(who: String, stamp: String, text: String, mine: Boolean) {
    val c = LocalHost.current.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        Label(if (mine || who.isEmpty()) stamp else "$who  $stamp", size = 11f, color = c.muted)
        Box(
            Modifier.widthIn(max = 280.dp)
                .then(if (mine) Modifier.selectedRow() else Modifier.background(c.face).border(1.dp, c.border))
                .padding(horizontal = 9.dp, vertical = 6.dp),
        ) { Label(text, color = if (mine) c.selectionText else c.text) }
    }
}

@Composable
private fun Composer(enabled: Boolean, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        TextField(text, { text = it.take(2000) }, Modifier.weight(1f), placeholder = "Message")
        Button("Send", enabled = enabled && text.isNotBlank()) { onSend(text.trim()); text = "" }
    }
}

@Composable
private fun RoomView(room: Room, nick: String, server: String) {
    val host = LocalHost.current
    val c = host.colors
    val lines = remember(room.name, room.pass, server) { mutableStateListOf<Line>() }
    var status by remember(room.name, room.pass, server) { mutableStateOf("Connecting…") }
    val seen = remember(room.name, room.pass, server) { HashSet<String>() }
    val key = remember(room.name, room.pass) { arrayOfNulls<javax.crypto.spec.SecretKeySpec>(1) }
    val topic = remember(room.name) { Crypto.topic(room.name) }
    val list = rememberLazyListState()

    DisposableEffect(room.name, room.pass, server) {
        var sse: Sse? = null
        if (!host.online) status = "Secure Mode blocks network access."
        else {
            Thread {
                val k = Crypto.key(room.name, room.pass); key[0] = k
                sse = Sse("$server/$topic/sse?since=12h",
                    { data ->
                        val e = runCatching { JSONObject(data) }.getOrNull()
                        if (e != null && e.optString("event") == "message") {
                            Crypto.open(k, e.optString("message"))?.let { m ->
                                val fresh = synchronized(seen) { seen.add(m.id) }
                                if (fresh) lines.add(Line(m.id, m.nick, m.time, m.text, m.nick == nick))
                            }
                        }
                    }, { st -> status = st }).also { it.start() }
            }.start()
        }
        onDispose { sse?.close() }
    }
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) list.scrollToItem(lines.size - 1) }

    Column(Modifier.fillMaxSize()) {
        Label(status + " · end-to-end encrypted with the room passphrase", size = 11f, color = c.muted)
        Panel(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize().padding(8.dp), state = list) {
                items(lines.sortedBy { it.time }) { l -> Bubble(l.who, time(l.time), l.text, l.mine) }
            }
        }
        Composer(enabled = host.online) { text ->
            val k = key[0]
            if (k != null) Thread {
                val err = Net.post("$server/$topic", Crypto.seal(k, java.util.UUID.randomUUID().toString(), nick, text))
                if (err != null) status = err
            }.start()
        }
    }
}

// ---------------------------------------------------------------- Phone (SMS) ----

private fun sentKey(a: String) = "sent." + (a.filter { it.isDigit() }.takeLast(10).ifEmpty { a })

@Composable
private fun SmsView() {
    val host = LocalHost.current
    val c = host.colors
    var perm by remember { mutableStateOf(true) }
    var threads by remember { mutableStateOf<List<SmsThread>>(emptyList()) }
    var addr by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var msgs by remember { mutableStateOf<List<SmsMessage>>(emptyList()) }
    var note by remember { mutableStateOf("") }
    var newNumber by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    val list = rememberLazyListState()

    // Refresh every few seconds on a worker thread.
    DisposableEffect(addr) {
        var run = true
        val th = Thread {
            while (run) {
                try {
                    val ok = host.sms.canRead(); perm = ok
                    if (ok) {
                        val a = addr
                        if (a == null) threads = host.sms.threads() else msgs = host.sms.messages(a)
                    }
                } catch (e: Exception) { note = e.message ?: "" }
                try { Thread.sleep(6000) } catch (e: InterruptedException) { break }
            }
        }
        th.isDaemon = true; th.start()
        onDispose { run = false; th.interrupt() }
    }
    LaunchedEffect(tick, addr) {
        // After sending, read again soon instead of waiting for the timer.
        if (tick > 0) Thread { try { Thread.sleep(700); addr?.let { msgs = host.sms.messages(it) } } catch (e: Exception) { } }.start()
    }

    if (!perm) {
        Label("SMS access is off. In Android settings, open RetroDesk, Permissions, and allow SMS and Contacts.", color = c.muted)
        return
    }
    val nr = newNumber
    if (nr != null) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Label("New text message", bold = true)
            Label("Phone number", size = 12f)
            var n by remember { mutableStateOf("") }
            TextField(n, { n = it }, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                Button("Cancel") { newNumber = null }
                Button("Open", enabled = n.isNotBlank()) { addr = n.trim(); title = n.trim(); msgs = emptyList(); newNumber = null }
            }
        }
        return
    }
    val a = addr
    if (a == null) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Label("SMS and MMS. RCS chats stay in your messaging app.", Modifier.weight(1f), size = 11f, color = c.muted)
                Button("New") { newNumber = "" }
            }
            Panel(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(threads) { t ->
                        Column(Modifier.fillMaxWidth().clickable { addr = t.address; title = t.name ?: t.address; msgs = emptyList() }.padding(horizontal = 8.dp, vertical = 7.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Label(t.name ?: t.address, Modifier.weight(1f), bold = true, maxLines = 1)
                                Label(day(t.date), size = 11f, color = c.muted)
                            }
                            Label((if (t.type == 2) "You: " else "") + t.last, size = 13f, color = c.muted, maxLines = 1)
                        }
                    }
                }
            }
        }
        return
    }
    LaunchedEffect(msgs.size, a) { if (msgs.isNotEmpty()) list.scrollToItem(msgs.size - 1) }
    // Texts sent from here only reach the phone's database when RetroDesk is the default messaging app, so keep our own copy too.
    val mine = remember(a, tick, msgs) { runCatching { JSONArray(host.getPref(sentKey(a)) ?: "[]").let { arr -> (0 until arr.length()).map { arr.getJSONObject(it) } } }.getOrDefault(emptyList()) }
    val extra = mine.filter { m -> msgs.none { g -> g.type == 2 && g.body == m.getString("body") && kotlin.math.abs(g.date - m.getLong("date")) < 300000 } }
    val all = (msgs.map { Triple(it.body, it.date, it.type) } + extra.map { Triple(it.getString("body"), it.getLong("date"), 2) }).sortedBy { it.second }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Button("‹") { addr = null }
            Label(title, Modifier.weight(1f), bold = true, maxLines = 1)
            Button("RCS") { host.sms.compose(a, "") }
        }
        if (note.isNotEmpty()) Label(note, size = 12f, color = c.alert)
        Panel(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
            LazyColumn(Modifier.fillMaxSize().padding(8.dp), state = list) {
                items(all) { m -> Bubble("", day(m.second), m.first, m.third == 2) }
            }
        }
        Composer(enabled = true) { text ->
            Thread {
                val err = host.sms.send(a, text)
                if (err != null) note = err else {
                    note = ""
                    val arr = runCatching { JSONArray(host.getPref(sentKey(a)) ?: "[]") }.getOrDefault(JSONArray())
                    arr.put(JSONObject().put("body", text).put("date", System.currentTimeMillis()))
                    val keep = JSONArray(); for (i in maxOf(0, arr.length() - 200) until arr.length()) keep.put(arr.get(i))
                    host.setPref(sentKey(a), keep.toString())
                    tick++
                }
            }.start()
        }
    }
}
