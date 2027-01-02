package dev.retrodesk.launcher

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.PhoneNumberUtils
import android.telephony.SmsManager
import dev.retrodesk.sdk.SmsApi
import dev.retrodesk.sdk.SmsMessage
import dev.retrodesk.sdk.SmsThread
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom

/**
 * A small web server on 127.0.0.1 that lets RetroDesk programs (packages) reach SMS. It only answers
 * requests that carry this run's random token and come from a local file page (no web origin), and a
 * program only gets the address if its app.json asks for the "sms" permission.
 *
 * GET  /sms/status                  {read, send, contacts}
 * GET  /sms/threads                 [{address, name, last, date, type, count}]
 * GET  /sms/messages?address=...    [{body, date, type}]  (type 1 received, 2 sent)
 * POST /sms/send    {address,text} sends a text message
 * POST /compose     {address,text} opens the phone's messaging app with the text ready (RCS when both sides have it)
 */
object HostBridge {
    private var server: ServerSocket? = null
    private val token = ByteArray(18).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private val sendTimes = ArrayDeque<Long>()
    @Volatile private var app: Context? = null

    /** Query string a program page receives so it can find the bridge. */
    fun params(ctx: Context): String {
        ensure(ctx)
        val port = server?.localPort ?: return ""
        return "&bridge=" + Uri.encode("http://127.0.0.1:$port") + "&bt=" + token
    }

    @Synchronized
    private fun ensure(ctx: Context) {
        app = ctx.applicationContext
        if (server != null) return
        val s = runCatching { ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")) }.getOrNull() ?: return
        server = s
        Thread {
            while (!s.isClosed) {
                val c = runCatching { s.accept() }.getOrNull() ?: break
                Thread { runCatching { handle(c) }; runCatching { c.close() } }.start()
            }
        }.also { it.isDaemon = true }.start()
    }

    private fun has(p: String) = app?.let { it.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED } == true

    private fun handle(c: Socket) {
        c.soTimeout = 8000
        val inp = c.getInputStream().buffered()
        fun line(): String? {
            val sb = StringBuilder()
            while (true) {
                val b = inp.read(); if (b < 0) return if (sb.isEmpty()) null else sb.toString()
                if (b == '\n'.code) return sb.toString().trimEnd('\r')
                if (sb.length > 8192) return null
                sb.append(b.toChar())
            }
        }
        val first = line() ?: return
        val parts = first.split(' ')
        if (parts.size < 2) return
        val method = parts[0]; val target = parts[1]
        var len = 0; var origin: String? = null
        while (true) {
            val h = line() ?: return
            if (h.isEmpty()) break
            val i = h.indexOf(':'); if (i < 0) continue
            val k = h.substring(0, i).trim().lowercase(); val v = h.substring(i + 1).trim()
            if (k == "content-length") len = v.toIntOrNull()?.coerceIn(0, 65536) ?: 0
            if (k == "origin") origin = v
        }
        val body = if (len > 0) String(ByteArray(len).also { b -> var n = 0; while (n < len) { val r = inp.read(b, n, len - n); if (r < 0) break; n += r } }) else ""
        val out = c.getOutputStream()
        fun reply(code: Int, text: String) {
            val b = text.toByteArray()
            out.write(("HTTP/1.1 $code OK\r\nContent-Type: application/json; charset=utf-8\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: *\r\nAccess-Control-Allow-Methods: GET, POST\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n").toByteArray())
            out.write(b); out.flush()
        }
        if (method == "OPTIONS") { reply(204, ""); return }
        // Pages loaded from the web carry an http(s) origin; only local pages ("null" or none) may use the bridge.
        if (origin != null && origin != "null" && !origin.startsWith("file:")) { reply(403, "{\"error\":\"origin\"}"); return }
        val uri = Uri.parse("http://x$target")
        if (uri.getQueryParameter("t") != token) { reply(403, "{\"error\":\"token\"}"); return }
        val res = try { route(method, uri, body) } catch (e: Exception) { JSONObject().put("error", e.message ?: "error").toString() }
        reply(200, res)
    }

    private fun route(method: String, uri: Uri, body: String): String = when (uri.path) {
        "/sms/status" -> JSONObject().put("read", has(Manifest.permission.READ_SMS)).put("send", has(Manifest.permission.SEND_SMS))
            .put("contacts", has(Manifest.permission.READ_CONTACTS)).toString()
        "/sms/threads" -> threads()
        "/sms/messages" -> messages(uri.getQueryParameter("address") ?: "")
        "/sms/send" -> if (method == "POST") send(JSONObject(body)) else "{\"error\":\"POST\"}"
        "/compose" -> if (method == "POST") compose(JSONObject(body)) else "{\"error\":\"POST\"}"
        else -> "{\"error\":\"not found\"}"
    }

    private fun key(a: String): String {
        val d = a.filter { it.isDigit() }
        return if (a.any { it.isLetter() } || d.length < 5) a.lowercase() else d.takeLast(10)
    }

    private class SmsRow(val address: String, val body: String, val date: Long, val type: Int, val pictures: List<Long> = emptyList(), val group: Boolean = false)

    /** Texts and picture messages together, newest first. */
    private fun rows(limit: Int): List<SmsRow> = (smsRows(limit) + mmsRows(500)).sortedByDescending { it.date }.take(limit)

    /** Downloaded messages don't change, so each one's parts are read once. */
    private val mmsCache = HashMap<Long, SmsRow>()

    @Synchronized
    private fun mmsRows(limit: Int): List<SmsRow> {
        val ctx = app ?: return emptyList()
        if (!has(Manifest.permission.READ_SMS)) return emptyList()
        val out = ArrayList<SmsRow>()
        // Some phones refuse parts of the MMS tables; texts still show if so.
        runCatching {
            ctx.contentResolver.query(Uri.parse("content://mms"), arrayOf("_id", "date", "msg_box", "m_type"), null, null, "date DESC")?.use { c ->
                var n = 0
                while (n < limit && c.moveToNext()) {
                    n++
                    val id = c.getLong(0); val date = c.getLong(1) * 1000; val box = c.getInt(2); val kind = c.getInt(3)
                    if (box != 1 && box != 2 && box != 4) continue
                    val row = mmsCache[id] ?: readMms(ctx, id, date, if (box == 1) 1 else 2, kind == 130) ?: continue
                    if (kind != 130) mmsCache[id] = row
                    out.add(row)
                }
            }
        }
        return out
    }

    private fun readMms(ctx: Context, id: Long, date: Long, type: Int, waiting: Boolean): SmsRow? {
        val cr = ctx.contentResolver
        var from: String? = null
        val to = ArrayList<String>()
        cr.query(Uri.parse("content://mms/$id/addr"), arrayOf("address", "type"), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val a = c.getString(0) ?: continue
                if (a == "insert-address-token") continue
                if (c.getInt(1) == 137) from = a else if (c.getInt(1) == 151) to.add(a)
            }
        }
        val address = (if (type == 1) from else to.firstOrNull()) ?: return null
        val text = StringBuilder()
        val pictures = ArrayList<Long>()
        cr.query(Uri.parse("content://mms/part"), arrayOf("_id", "ct", "text"), "mid=?", arrayOf(id.toString()), null)?.use { c ->
            while (c.moveToNext()) {
                val part = c.getLong(0); val ct = c.getString(1) ?: continue
                when {
                    ct == "text/plain" -> {
                        val t = c.getString(2) ?: runCatching { cr.openInputStream(Uri.parse("content://mms/part/$part"))?.use { String(it.readBytes()) } }.getOrNull()
                        if (!t.isNullOrEmpty()) { if (text.isNotEmpty()) text.append('\n'); text.append(t) }
                    }
                    ct.startsWith("image/") -> pictures.add(part)
                    ct.startsWith("video/") -> text.append(" [Video]")
                    ct.startsWith("audio/") -> text.append(" [Audio]")
                }
            }
        }
        if (waiting && text.isEmpty()) text.append("[Picture message not downloaded. Open it in your messaging app.]")
        return SmsRow(address, text.toString().trim(), date, type, pictures, to.size > 1)
    }

    private val pictures = android.util.LruCache<Long, android.graphics.Bitmap>(12)

    private fun picture(part: Long): android.graphics.Bitmap? {
        pictures.get(part)?.let { return it }
        val ctx = app ?: return null
        if (!has(Manifest.permission.READ_SMS)) return null
        val uri = Uri.parse("content://mms/part/$part")
        return runCatching {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 900) sample *= 2
            ctx.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }.getOrNull()?.also { pictures.put(part, it) }
    }

    private fun smsRows(limit: Int): List<SmsRow> {
        val ctx = app ?: return emptyList()
        if (!has(Manifest.permission.READ_SMS)) return emptyList()
        val q = Bundle().apply {
            putStringArray(android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf("date"))
            putInt(android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION, android.content.ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, limit)
        }
        val out = ArrayList<SmsRow>()
        ctx.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf("address", "body", "date", "type"), q, null)?.use { c ->
            while (c.moveToNext()) {
                val t = c.getInt(3)
                if (t != 1 && t != 2 && t != 4 && t != 6) continue
                out.add(SmsRow(c.getString(0) ?: continue, c.getString(1) ?: "", c.getLong(2), if (t == 1) 1 else 2))
            }
        }
        return out
    }

    /** Contact names by number; "" means none, so unknown numbers aren't looked up again every refresh. */
    private val names = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun nameOf(address: String): String? {
        val ctx = app ?: return null
        if (!has(Manifest.permission.READ_CONTACTS)) return null
        names[address]?.let { return it.ifEmpty { null } }
        val found = runCatching {
                ctx.contentResolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address)),
                    arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull()
        names[address] = found.orEmpty()
        return found
    }

    private fun threads(): String {
        val seen = LinkedHashMap<String, JSONObject>()
        val counts = HashMap<String, Int>()
        for (r in rows(3000)) {
            val k = key(r.address)
            counts[k] = (counts[k] ?: 0) + 1
            if (k !in seen) seen[k] = JSONObject().put("address", r.address).put("name", nameOf(r.address) ?: JSONObject.NULL)
                .put("last", r.body.ifEmpty { if (r.pictures.isNotEmpty()) "Picture" else "" }.take(140)).put("date", r.date).put("type", r.type)
        }
        val arr = JSONArray()
        seen.forEach { (k, o) -> arr.put(o.put("count", counts[k] ?: 0)) }
        return arr.toString()
    }

    private fun messages(address: String): String {
        val k = key(address)
        val arr = JSONArray()
        rows(3000).filter { key(it.address) == k }.take(300).reversed().forEach {
            arr.put(JSONObject().put("body", if (it.group) "[Group] " + it.body else it.body).put("date", it.date).put("type", it.type)
                .put("pictures", JSONArray(it.pictures)))
        }
        return arr.toString()
    }

    private val ADDRESS = Regex("[+0-9() .-]{3,24}")

    private fun send(o: JSONObject): String {
        val ctx = app ?: return "{\"error\":\"unavailable\"}"
        if (!has(Manifest.permission.SEND_SMS)) return "{\"error\":\"SMS permission is off\"}"
        val address = o.optString("address").trim(); val text = o.optString("text")
        if (!ADDRESS.matches(address)) return "{\"error\":\"That doesn't look like a phone number\"}"
        if (text.isBlank() || text.length > 1600) return "{\"error\":\"Message is empty or too long\"}"
        synchronized(sendTimes) {
            val now = System.currentTimeMillis()
            while (sendTimes.isNotEmpty() && now - sendTimes.first() > 60_000) sendTimes.removeFirst()
            if (sendTimes.size >= 20) return "{\"error\":\"Too many messages in a minute\"}"
            sendTimes.addLast(now)
        }
        @Suppress("DEPRECATION")
        val sm = if (android.os.Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
        val parts = sm.divideMessage(text)
        if (parts.size > 1) sm.sendMultipartTextMessage(address, null, parts, null, null) else sm.sendTextMessage(address, null, text, null, null)
        return "{\"ok\":true}"
    }

    private fun compose(o: JSONObject): String {
        val ctx = app ?: return "{\"error\":\"unavailable\"}"
        val address = o.optString("address").trim()
        if (address.isNotEmpty() && !ADDRESS.matches(address)) return "{\"error\":\"bad number\"}"
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(address))).putExtra("sms_body", o.optString("text")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        return "{\"ok\":true}"
    }

    fun attach(ctx: Context) { app = ctx.applicationContext }

    /** The same SMS access, as typed calls for plugins running inside RetroDesk. */
    val api: SmsApi = object : SmsApi {
        override fun canRead() = has(Manifest.permission.READ_SMS)
        override fun threads(): List<SmsThread> {
            val arr = JSONArray(this@HostBridge.threads())
            return (0 until arr.length()).map { arr.getJSONObject(it) }.map {
                SmsThread(it.getString("address"), if (it.isNull("name")) null else it.getString("name"), it.getString("last"), it.getLong("date"), it.getInt("type"), it.getInt("count"))
            }
        }
        override fun messages(address: String): List<SmsMessage> {
            val arr = JSONArray(this@HostBridge.messages(address))
            return (0 until arr.length()).map { arr.getJSONObject(it) }.map { o ->
                val p = o.getJSONArray("pictures")
                SmsMessage(o.getString("body"), o.getLong("date"), o.getInt("type"), (0 until p.length()).map { p.getLong(it) })
            }
        }
        override fun send(address: String, text: String): String? =
            JSONObject(this@HostBridge.send(JSONObject().put("address", address).put("text", text))).optString("error").ifEmpty { null }
        override fun picture(id: Long) = this@HostBridge.picture(id)
        override fun compose(address: String, text: String) { this@HostBridge.compose(JSONObject().put("address", address).put("text", text)) }
    }
}
