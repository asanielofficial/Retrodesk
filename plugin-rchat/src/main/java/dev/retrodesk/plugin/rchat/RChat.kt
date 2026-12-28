package dev.retrodesk.plugin.rchat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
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
    override fun background(host: PluginHost) = Live.start(host)
}

internal class Room(val name: String, val pass: String)

private const val SMS = "@sms"

internal fun loadRooms(h: PluginHost): List<Room> = runCatching {
    val a = JSONArray(h.getPref("rooms") ?: "[]")
    (0 until a.length()).map { a.getJSONObject(it) }.map { Room(it.getString("name"), it.getString("pass")) }
}.getOrDefault(emptyList())

private fun saveRooms(h: PluginHost, rooms: List<Room>) {
    h.setPref("rooms", JSONArray().apply { rooms.forEach { put(JSONObject().put("name", it.name).put("pass", it.pass)) } }.toString())
}

@Composable
private fun RChatApp() {
    val host = LocalHost.current
    // Also covers a RetroDesk that was running before this update was installed.
    LaunchedEffect(Unit) { Live.start(host) }
    val rooms = remember { mutableStateListOf<Room>().apply { addAll(loadRooms(host)) } }
    var current by remember { mutableStateOf(host.getPref("current") ?: if (rooms.isEmpty()) SMS else rooms[0].name) }
    var nick by remember { mutableStateOf(host.getPref("nick") ?: "Guest${(100..999).random()}") }
    var server by remember { mutableStateOf(host.getPref("server") ?: "https://ntfy.sh") }
    val dialogs = remember { Dialogs() }
    var look by remember { mutableStateOf(ChatLook.read(host.getPref("look"))) }
    fun customize() = dialogs.open("Appearance") { Appearance(look) { look = it; host.setPref("look", it.write()) } }
    var notify by remember { mutableStateOf(host.getPref("notify") != "0") }
    val c = host.colors
    fun go(name: String) { current = name; host.setPref("current", name) }
    fun leave(name: String) {
        rooms.removeAll { it.name == name }; saveRooms(host, rooms); Live.unread.remove(name)
        if (current == name) go(if (rooms.isEmpty()) SMS else rooms[0].name)
    }
    fun confirmLeave(name: String) = dialogs.open("Leave room") {
        Label("Leave “$name”? Joining again needs the passphrase.")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            Button("Cancel") { dialogs.close() }
            Button("Leave") { dialogs.close(); leave(name) }
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(LocalLook provides look) {
    Box(Modifier.fillMaxSize().background(c.face)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Tab("Phone", current == SMS, onHold = {}) { go(SMS) }
                    rooms.forEach { r ->
                        Tab(r.name + (Live.unread[r.name]?.let { " ($it)" } ?: ""), current == r.name, onHold = {
                            dialogs.open(r.name) {
                                MenuLine("Open") { dialogs.close(); go(r.name) }
                                MenuLine("Mark as read") { dialogs.close(); Live.read(host, r.name, System.currentTimeMillis()) }
                                MenuLine("Leave room…") { confirmLeave(r.name) }
                            }
                        }) { go(r.name) }
                    }
                }
                Button("+", Modifier.widthIn(min = 40.dp)) {
                    dialogs.open("Join a room") {
                        JoinForm(onCancel = { dialogs.close() }) { name, pass ->
                            rooms.removeAll { it.name.equals(name, true) }; rooms.add(Room(name, pass)); saveRooms(host, rooms)
                            go(name); dialogs.close()
                        }
                    }
                }
                Button("⚙", Modifier.widthIn(min = 40.dp)) {
                    dialogs.open("Settings") {
                        MenuLine("Appearance…") { customize() }
                        SettingsForm(nick, server, notify, { notify = it; host.setPref("notify", if (it) "1" else "0") }, onCancel = { dialogs.close() }) { n, sv ->
                            nick = n; server = sv; host.setPref("nick", n); host.setPref("server", sv); dialogs.close()
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp).padding(bottom = 6.dp)) {
                if (current == SMS) SmsView(dialogs) else rooms.firstOrNull { it.name == current }?.let { key(it.name) { RoomView(it, nick, server, dialogs) } }
                    ?: Label("Tap + to join a room.", color = c.muted)
            }
        }
        DialogHost(dialogs)
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tab(text: String, on: Boolean, onHold: () -> Unit, onClick: () -> Unit) {
    val c = LocalHost.current.colors
    Box(Modifier.then(if (on) Modifier.selectedRow() else Modifier.border(1.dp, c.border)).combinedClickable(onClick = onClick, onLongClick = onHold).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Label(text, color = if (on) c.selectionText else c.text, maxLines = 1)
    }
}

@Composable
private fun JoinForm(onCancel: () -> Unit, onJoin: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
private fun SettingsForm(nick: String, server: String, notify: Boolean, onNotify: (Boolean) -> Unit, onCancel: () -> Unit, onSave: (String, String) -> Unit) {
    var n by remember { mutableStateOf(nick) }
    var s by remember { mutableStateOf(server) }
    var tell by remember { mutableStateOf(notify) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label("Your name", size = 12f)
        TextField(n, { n = it.take(24) }, Modifier.fillMaxWidth())
        Label("Server (any ntfy server)", size = 12f)
        TextField(s, { s = it }, Modifier.fillMaxWidth())
        Button(if (tell) "✓ Notify me of room messages" else "Room notifications are off") { tell = !tell; onNotify(tell) }
        Label("Texts are announced by your phone's messaging app.", size = 12f, color = LocalHost.current.colors.muted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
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

private class Line(val id: String, val who: String, val time: Long, val text: String, val mine: Boolean, val re: String = "", val emoji: String = "")

private fun sameDay(a: Long, b: Long) = DateFormat.getDateInstance().format(Date(a)) == DateFormat.getDateInstance().format(Date(b))

/** The date between two days of messages. */
@Composable
private fun DayMark(t: Long) {
    val c = LocalHost.current.colors
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Label(if (sameDay(t, System.currentTimeMillis())) "Today" else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t)), size = 11f, color = c.muted)
    }
}

/** A round badge with the person's initials, or # for a bare number. */
@Composable
private fun Avatar(name: String) {
    if (!LocalLook.current.avatars) return
    val c = LocalHost.current.colors
    val initials = name.split(' ').filter { it.firstOrNull()?.isLetter() == true }.take(2).joinToString("") { it.take(1).uppercase() }
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(c.titleStart, c.titleEnd))).border(1.dp, c.border, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Label(initials.ifEmpty { "#" }, color = c.selectionText, bold = true) }
}

/** A picture from an MMS; tap to see it larger. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Picture(id: Long, onHold: () -> Unit) {
    val host = LocalHost.current
    var image by remember(id) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    var big by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        Thread {
            val b = runCatching { host.sms.picture(id)?.asImageBitmap() }.getOrNull()
            if (b == null) failed = true else image = b
        }.start()
    }
    val img = image
    if (img != null) {
        Image(img, "Picture", Modifier.widthIn(max = if (big) 320.dp else 180.dp).heightIn(max = if (big) 420.dp else 220.dp).combinedClickable(onClick = { big = !big }, onLongClick = onHold).padding(bottom = 4.dp), contentScale = ContentScale.Fit)
    } else Label(if (failed) "[Picture can't be shown]" else "Loading picture…", size = 12f, color = host.colors.muted)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Bubble(who: String, stamp: String, text: String, mine: Boolean, pictures: List<Long> = emptyList(), reactions: List<String> = emptyList(), onHold: () -> Unit) {
    val c = LocalHost.current.colors
    val look = LocalLook.current
    val r = look.round.dp
    val tail = minOf(look.round, 2f).dp
    val shape = RoundedCornerShape(topStart = r, topEnd = r, bottomStart = if (mine) r else tail, bottomEnd = if (mine) tail else r)
    val own = if (mine) look.mine else look.theirs
    val ink = if (own != 0) readableOn(Color(own)) else if (mine) c.selectionText else c.text
    Column(Modifier.fillMaxWidth().padding(vertical = look.gap.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        if (who.isNotEmpty() && !mine) Label(who, size = 11f, bold = true, color = c.muted)
        Column(
            Modifier.widthIn(max = look.width.dp).clip(shape)
                .then(
                    if (own != 0) Modifier.background(Color(own)).border(1.dp, c.border, shape)
                    else if (mine) Modifier.selectedRow() else Modifier.background(c.face).border(1.dp, c.border, shape),
                )
                .combinedClickable(onClick = {}, onLongClick = onHold)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            pictures.forEach { Picture(it, onHold) }
            if (text.isNotEmpty()) Label(text, size = look.text, color = ink)
        }
        if (reactions.isNotEmpty()) {
            val pill = RoundedCornerShape(12.dp)
            Box(Modifier.padding(top = 2.dp).clip(pill).background(c.window).border(1.dp, c.border, pill).clickable(onClick = onHold).padding(horizontal = 8.dp, vertical = 2.dp)) {
                Label(reactions.groupingBy { it }.eachCount().entries.joinToString("  ") { if (it.value > 1) "${it.key} ${it.value}" else it.key }, size = 13f, color = c.text)
            }
        }
        if (look.times) Label(stamp, size = 10f, color = c.muted)
    }
}

/** The row of reactions at the top of a message's dialog; the one you gave is marked. */
@Composable
private fun ReactionRow(mine: String?, onPick: (String) -> Unit) {
    val c = LocalHost.current.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LocalLook.current.reactions.forEach { e ->
            Box(Modifier.size(44.dp).then(if (e == mine) Modifier.selectedRow() else Modifier.border(1.dp, c.border)).clickable { onPick(e) }, contentAlignment = Alignment.Center) {
                Label(e, size = 20f)
            }
        }
    }
}

/** Half-written messages, one per room or number, so switching away doesn't lose them. */
private val drafts = HashMap<String, String>()

@Composable
private fun Composer(draft: String, enabled: Boolean, replyTo: String? = null, onDropReply: () -> Unit = {}, onSend: (String) -> Unit) {
    var text by remember(draft) { mutableStateOf(drafts[draft] ?: "") }
    Column(Modifier.fillMaxWidth()) {
        if (replyTo != null) Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("Replying to “${quoted(replyTo)}”", Modifier.weight(1f), size = 12f, color = LocalHost.current.colors.muted, maxLines = 1)
            Button("✕", Modifier.widthIn(min = 36.dp), onClick = onDropReply)
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextField(text, { text = it.take(2000); drafts[draft] = text }, Modifier.weight(1f), placeholder = "Message")
            Button("Send", enabled = enabled && text.isNotBlank()) { onSend(text.trim()); text = ""; drafts.remove(draft) }
        }
    }
}

private fun withQuote(replyTo: String?, text: String) = if (replyTo == null) text else "> ${quoted(replyTo).replace('\n', ' ')}\n$text"

@Composable
private fun RoomView(room: Room, nick: String, server: String, dialogs: Dialogs) {
    val host = LocalHost.current
    val clipboard = LocalClipboardManager.current
    var replyTo by remember(room.name) { mutableStateOf<String?>(null) }
    val hidden = remember(room.name) { mutableStateListOf<String>() }
    val c = host.colors
    val lines = remember(room.name, room.pass, server) { mutableStateListOf<Line>() }
    var status by remember(room.name, room.pass, server) { mutableStateOf("Connecting…") }
    val seen = remember(room.name, room.pass, server) { HashSet<String>() }
    val key = remember(room.name, room.pass) { arrayOfNulls<javax.crypto.spec.SecretKeySpec>(1) }
    val topic = remember(room.name) { Crypto.topic(room.name) }
    val list = rememberLazyListState()
    val count = remember(room.name, room.pass, server) { IntArray(1) }

    DisposableEffect(room.name, room.pass, server) {
        var sse: Sse? = null
        var gone = false
        val lock = Any()
        if (!host.online) status = "Secure Mode blocks network access."
        else {
            Thread {
                val k = Crypto.key(room.name, room.pass); key[0] = k
                val made = Sse("$server/$topic/sse?since=12h",
                    { data ->
                        val e = runCatching { JSONObject(data) }.getOrNull()
                        if (e != null && e.optString("event") == "message") {
                            Crypto.open(k, e.optString("message"))?.let { m ->
                                val fresh = synchronized(seen) { seen.add(m.id) }
                                if (fresh) lines.add(Line(m.id, m.nick, m.time, m.text, m.nick == nick, m.re, m.emoji))
                            }
                        }
                    }, { st -> status = st })
                // Leaving the room while the key was being worked out must not leave a connection open.
                synchronized(lock) { if (!gone) { sse = made; made.start() } }
            }.start()
        }
        onDispose { synchronized(lock) { gone = true; sse?.close() } }
    }
    DisposableEffect(room.name) { Live.open = room.name; onDispose { if (Live.open == room.name) Live.open = null } }
    LaunchedEffect(lines.size) {
        val shown = lines.count { it.re.isEmpty() && it.id !in hidden }
        // A reaction alone shouldn't pull the list to the bottom.
        if (shown > 0 && shown != count[0]) { count[0] = shown; list.scrollToItem(shown - 1) }
        if (lines.isNotEmpty()) Live.read(host, room.name, lines.maxOf { it.time })
    }

    fun post(text: String, re: String = "", emoji: String = "") {
        val k = key[0]
        if (k == null || !host.online) { host.toast("Not connected yet"); return }
        Thread {
            val err = Net.post("$server/$topic", Crypto.seal(k, java.util.UUID.randomUUID().toString(), nick, text, re, emoji))
            if (err != null) status = err
        }.start()
    }

    Column(Modifier.fillMaxSize()) {
        Label(status + " · end-to-end encrypted with the room passphrase", size = 11f, color = c.muted)
        Panel(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize().padding(8.dp), state = list) {
                val all = lines.sortedBy { it.time }
                // Each person's latest reaction to a message is the one that counts.
                val given = HashMap<String, LinkedHashMap<String, String>>()
                all.filter { it.re.isNotEmpty() }.forEach { given.getOrPut(it.re) { LinkedHashMap() }[it.who] = it.emoji }
                val sorted = all.filter { it.re.isEmpty() && it.id !in hidden }
                items(sorted.size) { i ->
                    val l = sorted[i]
                    val reactions = given[l.id]?.values?.filter { it.isNotEmpty() }.orEmpty()
                    Column {
                        if (i == 0 || !sameDay(sorted[i - 1].time, l.time)) DayMark(l.time)
                        Bubble(l.who, time(l.time), l.text, l.mine, reactions = reactions) {
                            val mine = given[l.id]?.get(nick)?.takeIf { it.isNotEmpty() }
                            dialogs.open(if (l.mine) "Your message" else l.who) {
                                ReactionRow(mine) { e ->
                                    dialogs.close()
                                    val off = e == mine
                                    post(reactionText(e, l.text, off), l.id, if (off) "" else e)
                                }
                                MenuLine("Reply") { dialogs.close(); replyTo = l.text }
                                MenuLine("Copy") { dialogs.close(); clipboard.setText(AnnotatedString(l.text)) }
                                MenuLine("Details") {
                                    dialogs.open("Details") {
                                        Label("From: ${l.who}")
                                        Label("Sent: ${DateFormat.getDateTimeInstance().format(Date(l.time))}")
                                        given[l.id]?.filterValues { it.isNotEmpty() }?.forEach { (who, e) -> Label("$e  $who") }
                                    }
                                }
                                MenuLine("Hide") { dialogs.close(); hidden.add(l.id) }
                            }
                        }
                    }
                }
            }
        }
        Composer("room:" + room.name, enabled = host.online, replyTo = replyTo, onDropReply = { replyTo = null }) { text ->
            post(withQuote(replyTo, text).take(2000)); replyTo = null
        }
    }
}

// ---------------------------------------------------------------- Phone (SMS) ----

private fun sameThreads(a: List<SmsThread>, b: List<SmsThread>) = a.size == b.size && a.indices.all { i ->
    a[i].address == b[i].address && a[i].name == b[i].name && a[i].last == b[i].last && a[i].date == b[i].date && a[i].type == b[i].type && a[i].count == b[i].count
}

private fun sameMessages(a: List<SmsMessage>, b: List<SmsMessage>) = a.size == b.size && a.indices.all { i ->
    a[i].body == b[i].body && a[i].date == b[i].date && a[i].type == b[i].type && a[i].pictures == b[i].pictures
}

private fun sentKey(a: String) = "sent." + (a.filter { it.isDigit() }.takeLast(10).ifEmpty { a })

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SmsView(dialogs: Dialogs) {
    val host = LocalHost.current
    val clipboard = LocalClipboardManager.current
    var replyTo by remember { mutableStateOf<String?>(null) }
    var reacted by remember { mutableStateOf(0) }
    val c = host.colors
    var perm by remember { mutableStateOf(true) }
    var threads by remember { mutableStateOf<List<SmsThread>>(emptyList()) }
    var addr by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var msgs by remember { mutableStateOf<List<SmsMessage>>(emptyList()) }
    var note by remember { mutableStateOf("") }
    var find by remember { mutableStateOf("") }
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
                        if (a == null) {
                            val got = host.sms.threads()
                            if (run && !sameThreads(threads, got)) threads = got
                        } else {
                            val got = host.sms.messages(a)
                            // A slow read for a conversation you have left must not show up in the next one.
                            if (run && !sameMessages(msgs, got)) msgs = got
                        }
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
        val sentIn = addr
        if (tick > 0 && sentIn != null) Thread { try { Thread.sleep(700); val got = host.sms.messages(sentIn); if (addr == sentIn) msgs = got } catch (e: Exception) { } }.start()
    }

    if (!perm) {
        Label("SMS access is off. In Android settings, open RetroDesk, Permissions, and allow SMS and Contacts.", color = c.muted)
        return
    }
    val a = addr
    if (a == null) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextField(find, { find = it }, Modifier.weight(1f), placeholder = "Search")
                Button("New") {
                    dialogs.open("New text message") {
                        var n by remember { mutableStateOf("") }
                        Label("Phone number", size = 12f)
                        TextField(n, { n = it }, Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                            Button("Cancel") { dialogs.close() }
                            Button("Open", enabled = n.isNotBlank()) { addr = n.trim(); title = n.trim(); msgs = emptyList(); replyTo = null; dialogs.close() }
                        }
                    }
                }
            }
            Panel(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
                val shown = threads.filter { find.isBlank() || (it.name ?: "").contains(find, true) || it.address.contains(find) || it.last.contains(find, true) }
                if (shown.isEmpty()) Label(if (threads.isEmpty()) "No messages yet." else "Nothing matches.", Modifier.padding(12.dp), color = c.muted)
                LazyColumn(Modifier.fillMaxSize()) {
                    items(shown) { t ->
                        Row(
                            Modifier.fillMaxWidth().combinedClickable(
                                onClick = { addr = t.address; title = t.name ?: t.address; msgs = emptyList(); replyTo = null },
                                onLongClick = {
                                    dialogs.open(t.name ?: t.address) {
                                        MenuLine("Open") { dialogs.close(); addr = t.address; title = t.name ?: t.address; msgs = emptyList(); replyTo = null }
                                        MenuLine("Open in Messages") { dialogs.close(); host.sms.compose(t.address, "") }
                                        MenuLine("Copy number") { dialogs.close(); clipboard.setText(AnnotatedString(t.address)) }
                                    }
                                },
                            ).padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Avatar(t.name ?: t.address)
                            Column(Modifier.weight(1f)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Label(t.name ?: t.address, Modifier.weight(1f), bold = true, maxLines = 1)
                                    Label(day(t.date), size = 11f, color = c.muted)
                                }
                                Label((if (t.type == 2) "You: " else "") + (tapback(t.last)?.let { if (it.removed) "Removed a reaction" else "Reacted ${it.emoji} to a message" } ?: t.last), size = 13f, color = c.muted, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        return
    }
        // Texts sent from here only reach the phone's database when RetroDesk is the default messaging app, so keep our own copy too.
    val mine = remember(a, tick, msgs) { runCatching { JSONArray(host.getPref(sentKey(a)) ?: "[]").let { arr -> (0 until arr.length()).map { arr.getJSONObject(it) } } }.getOrDefault(emptyList()) }
    // Reactions kept only on this phone.
    val localKey = "react." + sentKey(a)
    val local = remember(a, reacted) { runCatching { JSONArray(host.getPref(localKey) ?: "[]").let { arr -> (0 until arr.length()).map { arr.getJSONObject(it) } } }.getOrDefault(emptyList()) }
    fun same(o: JSONObject, m: SmsMessage) = o.getString("b") == m.body && o.getInt("t") == m.type && kotlin.math.abs(o.getLong("d") - m.date) < 300000
    // Matching reactions to messages compares every pair, so it is only redone when something changed.
    val sorted = remember(msgs, mine, local) {
        val extra = mine.filter { m -> msgs.none { g -> g.type == 2 && g.body == m.getString("body") && kotlin.math.abs(g.date - m.getLong("date")) < 300000 } }
        val all = (msgs + extra.map { SmsMessage(it.getString("body"), it.getLong("date"), 2) }).sortedBy { it.date }
        // Reactions arrive as ordinary texts: pin each to the message it quotes and leave the text out.
        val theirsOn = HashMap<SmsMessage, String>()
        val mineOn = HashMap<SmsMessage, String>()
        val shown = ArrayList<SmsMessage>()
        for (m in all) {
            val tb = tapback(m.body)
            val target = tb?.let { r -> shown.lastOrNull { quotes(r.quote, it.body) || (r.quote == "an image" && it.pictures.isNotEmpty()) } }
            if (tb == null || target == null) { shown.add(m); continue }
            val side = if (m.type == 2) mineOn else theirsOn
            if (tb.removed) side.remove(target) else side[target] = tb.emoji
        }
        for (o in local) shown.lastOrNull { same(o, it) }?.let { mineOn[it] = o.getString("e") }
        Triple(shown, theirsOn, mineOn)
    }
    val (shown, theirsOn, mineOn) = sorted

    LaunchedEffect(shown.size, a) { if (shown.isNotEmpty()) list.scrollToItem(shown.size - 1) }

    fun keepHere(m: SmsMessage, emoji: String?) {
        val arr = JSONArray()
        local.filterNot { same(it, m) }.takeLast(199).forEach { arr.put(it) }
        if (emoji != null) arr.put(JSONObject().put("b", m.body).put("d", m.date).put("t", m.type).put("e", emoji))
        host.setPref(localKey, arr.toString()); reacted++
    }

    fun sendText(text: String) {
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

    fun menu(m: SmsMessage) = dialogs.open(if (m.type == 2) "Your message" else title) {
        var send by remember { mutableStateOf(host.getPref("react.send") != "0") }
        val mine = mineOn[m]
        val body = m.body.ifEmpty { "an image" }
        ReactionRow(mine) { e ->
            dialogs.close()
            val off = e == mine
            val wasHere = local.any { same(it, m) }
            // A reaction that was never sent is taken off without telling them.
            if (send && !(off && wasHere)) {
                if (wasHere) keepHere(m, null)
                sendText(if (m.body.isEmpty()) (if (off) "Removed $e from “an image”" else "$e to “an image”") else reactionText(e, body, off))
            } else keepHere(m, if (off) null else e)
        }
        MenuLine(if (send) "☑ Send reactions as a text" else "☐ Keep reactions on this phone") { send = !send; host.setPref("react.send", if (send) "1" else "0") }
        if (send) Label("$title gets a text like 👍 to “…”. Carrier rates apply.", size = 11f, color = c.muted)
        if (m.body.isNotEmpty()) {
            MenuLine("Reply") { dialogs.close(); replyTo = m.body }
            MenuLine("Copy") { dialogs.close(); clipboard.setText(AnnotatedString(m.body)) }
            MenuLine("Forward…") { dialogs.close(); host.sms.compose("", m.body) }
        }
        MenuLine("Details") {
            dialogs.open("Details") {
                Label(if (m.type == 2) "To: $title" else "From: $title")
                Label(a, color = c.muted)
                Label(DateFormat.getDateTimeInstance().format(Date(m.date)))
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Button("‹") { addr = null }
            Avatar(title)
            Label(title, Modifier.weight(1f), bold = true, maxLines = 1)
            Button("Open in Messages") { host.sms.compose(a, "") }
        }
        if (note.isNotEmpty()) Label(note, size = 12f, color = c.alert)
        Panel(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
            LazyColumn(Modifier.fillMaxSize().padding(8.dp), state = list) {
                items(shown.size) { i ->
                    val m = shown[i]
                    Column {
                        if (i == 0 || !sameDay(shown[i - 1].date, m.date)) DayMark(m.date)
                        Bubble("", time(m.date), m.body, m.type == 2, m.pictures, listOfNotNull(theirsOn[m], mineOn[m])) { menu(m) }
                    }
                }
            }
        }
        Composer("sms:" + (addr ?: ""), enabled = true, replyTo = replyTo, onDropReply = { replyTo = null }) { text ->
            sendText(withQuote(replyTo, text)); replyTo = null
        }
    }
}
