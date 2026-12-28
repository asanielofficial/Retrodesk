package dev.retrodesk.plugin.contacts

import androidx.compose.foundation.background
import android.content.ClipboardManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.retrodesk.sdk.Button
import dev.retrodesk.sdk.Label
import dev.retrodesk.sdk.LocalHost
import dev.retrodesk.sdk.Panel
import dev.retrodesk.sdk.RetroPlugin
import dev.retrodesk.sdk.TextField
import kotlinx.coroutines.delay

class ContactsPlugin : RetroPlugin {
    override val name = "Contacts"
    @Composable override fun Content() = ContactsWindow()
}

private class Person(val id: Long, val key: String, val name: String, val starred: Boolean) {
    val phones = ArrayList<Pair<String, String>>()
    val emails = ArrayList<Pair<String, String>>()
}

private fun heading(p: Person): String = if (p.starred) "★ Favourites" else p.name.firstOrNull()?.takeIf { it.isLetter() }?.uppercase() ?: "#"

private object Book {
    var people by mutableStateOf<List<Person>?>(null)
    var open by mutableStateOf<Long?>(null)
    var find by mutableStateOf("")
    var favourites by mutableStateOf(false)

    fun load(ctx: Context) {
        val app = ctx.applicationContext
        Thread {
            val byId = LinkedHashMap<Long, Person>()
            runCatching {
                val r = app.contentResolver
                r.query(
                    ContactsContract.Contacts.CONTENT_URI,
                    arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY, ContactsContract.Contacts.STARRED),
                    null, null, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " COLLATE LOCALIZED",
                )?.use {
                    while (it.moveToNext()) {
                        val name = it.getString(2) ?: continue
                        byId[it.getLong(0)] = Person(it.getLong(0), it.getString(1) ?: "", name, it.getInt(3) != 0)
                    }
                }
                r.query(Phone.CONTENT_URI, arrayOf(Phone.CONTACT_ID, Phone.NUMBER, Phone.TYPE, Phone.LABEL), null, null, null)?.use {
                    while (it.moveToNext()) {
                        val p = byId[it.getLong(0)] ?: continue
                        val number = it.getString(1) ?: continue
                        val label = Phone.getTypeLabel(app.resources, it.getInt(2), it.getString(3)).toString()
                        // Accounts that sync twice list the same number twice, spaced differently.
                        if (p.phones.none { old -> old.second.filter(Char::isDigit) == number.filter(Char::isDigit) }) p.phones.add(label to number)
                    }
                }
                r.query(Email.CONTENT_URI, arrayOf(Email.CONTACT_ID, Email.ADDRESS, Email.TYPE, Email.LABEL), null, null, null)?.use {
                    while (it.moveToNext()) {
                        val p = byId[it.getLong(0)] ?: continue
                        val address = it.getString(1) ?: continue
                        if (p.emails.none { old -> old.second.equals(address, true) }) p.emails.add(Email.getTypeLabel(app.resources, it.getInt(2), it.getString(3)).toString() to address)
                    }
                }
            }
            val list = byId.values.sortedByDescending { it.starred }
            Handler(Looper.getMainLooper()).post { people = list }
        }.start()
    }
}

@Composable
private fun ContactsWindow() {
    val host = LocalHost.current
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().padding(6.dp)) {
        if (host.secure) { Label("Contacts are off in Secure Mode.", Modifier.padding(8.dp)); return@Column }
        var allowed by androidx.compose.runtime.remember { mutableStateOf(host.has("READ_CONTACTS")) }
        LaunchedEffect(allowed) {
            while (!allowed) { delay(800); allowed = host.has("READ_CONTACTS") }
            Book.load(ctx)
        }
        if (!allowed) {
            Label("Contacts needs permission to read your address book.", Modifier.padding(8.dp))
            Button("Allow") { host.ask("READ_CONTACTS") }
            return@Column
        }
        fun copy(text: String) {
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText("Contact", text))
            host.toast("Copied")
        }
        fun go(i: Intent) { runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { host.toast("No app can do that") } }
        val people = Book.people
        if (people == null) { Label("Reading contacts…", Modifier.padding(8.dp)); return@Column }
        val person = people.firstOrNull { it.id == Book.open }
        if (person != null) {
            val uri = ContactsContract.Contacts.getLookupUri(person.id, person.key)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Button("Back") { Book.open = null }
                Button("Edit") { go(Intent(Intent.ACTION_EDIT).setDataAndType(uri, ContactsContract.Contacts.CONTENT_ITEM_TYPE)) }
            }
            Column(Modifier.fillMaxSize().padding(top = 8.dp).verticalScroll(rememberScrollState())) {
                Label(person.name, size = 20f, bold = true)
                if (person.phones.isEmpty() && person.emails.isEmpty()) Label("No number or email.", Modifier.padding(top = 8.dp))
                person.phones.forEach { (label, number) ->
                    Label("$label  $number", Modifier.padding(top = 10.dp), size = 14f)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button("Call") { go(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))) }
                        Button("Text") { host.sms.compose(number, "") }
                        Button("Copy") { copy(number) }
                    }
                }
                person.emails.forEach { (label, address) ->
                    Label("$label  $address", Modifier.padding(top = 10.dp), size = 14f)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button("Email") { go(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", address, null))) }
                        Button("Copy") { copy(address) }
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextField(Book.find, { Book.find = it }, Modifier.weight(1f), placeholder = "Find")
                Button(if (Book.favourites) "★" else "☆") { Book.favourites = !Book.favourites }
                Button("New") { go(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)) }
                Button("↻") { Book.load(ctx) }
            }
            val q = Book.find.trim()
            val digits = q.filter(Char::isDigit)
            val pool = if (Book.favourites) people.filter { it.starred } else people
            val shown = if (q.isEmpty()) pool else pool.filter { p ->
                p.name.contains(q, true) || p.emails.any { it.second.contains(q, true) } || (digits.length >= 3 && p.phones.any { it.second.filter(Char::isDigit).contains(digits) })
            }
            Panel(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(shown.size) { i ->
                        val p = shown[i]
                        // A heading wherever the first letter changes; favourites stay together at the top.
                        val head = heading(p)
                        Column(Modifier.fillMaxWidth()) {
                            if (q.isEmpty() && (i == 0 || heading(shown[i - 1]) != head)) Box(Modifier.fillMaxWidth().background(host.colors.face).padding(horizontal = 10.dp, vertical = 3.dp)) {
                                Label(head, size = 12f, bold = true)
                            }
                            Box(Modifier.fillMaxWidth().clickable { Book.open = p.id }.padding(horizontal = 10.dp, vertical = 11.dp)) {
                                Label(p.name, size = 15f, maxLines = 1)
                            }
                        }
                    }
                }
            }
            Label("${shown.size} of ${people.size}", size = 11f, color = host.colors.muted)
        }
    }
}
