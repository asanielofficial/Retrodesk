package dev.retrodesk.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Tor built into RetroDesk (Guardian Project's tor-android). The service is driven through reflection so
 * a library change can only break Tor, never the build. A connection counts as ready only once a real
 * request has gone through Tor and check.torproject.org has confirmed it.
 */
object TorNet {
    /** "off", "starting", "on" or "error". */
    var state by mutableStateOf("off")
    var detail by mutableStateOf("")
    var socksPort by mutableIntStateOf(0)

    private var conn: ServiceConnection? = null
    private var service: Any? = null
    @Volatile private var run = 0

    val ready get() = state == "on" && socksPort > 0

    fun start(ctx: Context) {
        if (state == "starting" || state == "on") return
        val token = ++run
        state = "starting"; detail = "Starting Tor"; socksPort = 0
        val app = ctx.applicationContext
        runCatching {
            val cls = Class.forName("org.torproject.jni.TorService")
            val i = Intent(app, cls)
            val c = object : ServiceConnection {
                override fun onServiceConnected(n: ComponentName, b: IBinder) {
                    service = runCatching { b.javaClass.getMethod("getService").invoke(b) }.getOrNull()
                }
                override fun onServiceDisconnected(n: ComponentName) { service = null }
            }
            conn = c
            app.startService(i)
            app.bindService(i, c, Context.BIND_AUTO_CREATE)
        }.onFailure { state = "error"; detail = "Tor isn't available: ${it.message}"; return }
        Thread { probe(token) }.also { it.isDaemon = true }.start()
    }

    fun stop(ctx: Context) {
        run++
        val app = ctx.applicationContext
        runCatching { conn?.let { app.unbindService(it) } }
        runCatching { app.stopService(Intent(app, Class.forName("org.torproject.jni.TorService"))) }
        conn = null; service = null
        state = "off"; detail = ""; socksPort = 0
    }

    fun restart(ctx: Context) { stop(ctx); start(ctx) }

    /** Waits for Tor to answer through a real circuit; gives up after three minutes. */
    private fun probe(token: Int) {
        val deadline = System.currentTimeMillis() + 180_000L
        var last = "Waiting for Tor"
        while (token == run && System.currentTimeMillis() < deadline) {
            val reported = runCatching { service?.javaClass?.getMethod("getSocksPort")?.invoke(service) as? Int }.getOrNull() ?: 0
            val ports = (listOf(reported) + listOf(9050, 9150)).filter { it > 0 }.distinct()
            for (p in ports) {
                if (token != run) return
                val r = runCatching { verify(p) }
                if (r.getOrNull() == true) {
                    if (token == run) postState("on", "Connected through Tor", p)
                    return
                }
                last = r.exceptionOrNull()?.message ?: "Not through Tor"
            }
            postDetail(if (ports.isEmpty()) "Waiting for Tor" else "Building a circuit ($last)")
            Thread.sleep(2500)
        }
        if (token == run) postState("error", "Tor didn't connect in time: $last", 0)
    }

    private fun postState(st: String, d: String, port: Int) {
        android.os.Handler(android.os.Looper.getMainLooper()).post { socksPort = port; detail = d; state = st }
    }

    private fun postDetail(d: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post { if (state == "starting") detail = d }
    }

    /** True when check.torproject.org, reached through Tor on [port], reports that we're using Tor. */
    private fun verify(port: Int): Boolean {
        val raw = connectVia(port, "check.torproject.org", 443)
        raw.soTimeout = 15_000
        val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, "check.torproject.org", 443, true) as SSLSocket
        ssl.use {
            it.startHandshake()
            it.getOutputStream().write("GET /api/ip HTTP/1.0\r\nHost: check.torproject.org\r\nConnection: close\r\n\r\n".toByteArray())
            it.getOutputStream().flush()
            val text = it.getInputStream().readBytes().toString(Charsets.UTF_8)
            return text.contains("\"IsTor\":true")
        }
    }

    /** A TCP connection to [host]:[port] made by Tor itself, so even the name lookup happens at the exit. */
    fun connectVia(socks: Int, host: String, port: Int): Socket {
        val s = Socket()
        try {
            s.connect(InetSocketAddress("127.0.0.1", socks), 5_000)
            s.soTimeout = 20_000
            val o = s.getOutputStream(); val i = s.getInputStream()
            o.write(byteArrayOf(5, 1, 0)); o.flush()
            val a = ByteArray(2); i.readFully(a)
            if (a[0].toInt() != 5 || a[1].toInt() != 0) error("Not a SOCKS5 proxy")
            val h = host.toByteArray()
            o.write(byteArrayOf(5, 1, 0, 3, h.size.toByte()) + h + byteArrayOf((port shr 8).toByte(), port.toByte())); o.flush()
            val r = ByteArray(4); i.readFully(r)
            if (r[1].toInt() != 0) error("Tor refused (code ${r[1]})")
            when (r[3].toInt()) {
                1 -> i.readFully(ByteArray(6))
                3 -> { val n = i.read(); i.readFully(ByteArray(n + 2)) }
                4 -> i.readFully(ByteArray(18))
            }
            return s
        } catch (e: Exception) {
            runCatching { s.close() }
            throw e
        }
    }

    private fun InputStream.readFully(b: ByteArray) {
        var n = 0
        while (n < b.size) { val r = read(b, n, b.size - n); if (r < 0) error("Connection closed"); n += r }
    }
}
