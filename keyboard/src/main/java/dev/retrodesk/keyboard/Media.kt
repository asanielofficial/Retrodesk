package dev.retrodesk.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

/** One result: a small picture for the grid and what gets sent. Both are https addresses, or file paths for saved stickers. */
class MediaItem(val thumb: String, val full: String, val mime: String)

/**
 * GIF, sticker and image search. GIFs and stickers come from KLIPY or GIPHY (each needs a free key);
 * stickers can also be packs saved on the phone. Images come from Openverse or Wikimedia Commons; Google and
 * Yahoo are shown as web pages instead (see [KeyboardRoot]). No images need a key. Nothing here runs in Secure Mode.
 */
object Media {
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(4)

    var items: List<MediaItem> = emptyList()
        private set
    /** Shown in the middle of the grid when there is nothing to show. */
    var status = ""
        private set
    /** Called on the main thread when results or a thumbnail arrive. */
    var changed: () -> Unit = {}

    private var shown = ""
    private var gen = 0

    private val thumbs = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val pending = HashSet<String>()
    private val failed = HashSet<String>()

    fun sourceName(page: Page, s: KbSkin): String = when {
        page == Page.IMAGE -> when (s.imgSource) { "wikimedia" -> "Wikimedia"; "google" -> "Google"; "yahoo" -> "Yahoo"; else -> "Openverse" }
        page == Page.STICKER && s.stickerPacks -> "Packs"
        s.gifSource == "giphy" -> "GIPHY"
        else -> "KLIPY"
    }

    /** Which saved pack is on screen. */
    private var pack = 0
    fun nextPack() { pack++; shown = "" }

    fun forget() { shown = ""; failed.clear() }

    fun wipe(ctx: Context) {
        gen++; items = emptyList(); status = ""; shown = ""
        thumbs.evictAll()
        File(ctx.cacheDir, "media").deleteRecursively()
    }

    /** Searches, or shows what is popular when [q] is blank. */
    fun load(ctx: Context, page: Page, q: String, s: KbSkin) {
        if (s.secure) { items = emptyList(); status = "Off in Secure Mode"; shown = ""; changed(); return }
        val src = sourceName(page, s)
        if (src == "Packs") { saved(ctx, q); return }
        if (src == "Google" || src == "Yahoo") {
            gen++; shown = ""; items = emptyList()
            status = if (q.isBlank()) "Tap the search bar" else ""
            changed(); return
        }
        val key = if (src == "GIPHY") s.giphyKey else s.klipyKey
        val id = "$page|$src|$q|${key.hashCode()}|${s.safe}"
        if (id == shown) return
        shown = id
        val mine = ++gen
        items = emptyList()
        if (page != Page.IMAGE && key.isBlank()) {
            status = "No $src key. Add one in Control Panel or quick settings."
            shown = ""; changed(); return
        }
        if (page == Page.IMAGE && q.isBlank()) { status = "Tap the search bar"; changed(); return }
        status = "Loading"
        changed()
        pool.execute {
            val result = runCatching { fetch(page, src, key, q, s.safe) }
            main.post {
                if (mine != gen) return@post
                items = result.getOrDefault(emptyList())
                status = when {
                    result.isFailure -> "Could not reach $src. Tap to retry."
                    items.isEmpty() -> "Nothing found"
                    else -> ""
                }
                if (result.isFailure) shown = ""
                changed()
            }
        }
    }

    /** Saved stickers: the chosen pack, or every sticker whose emoji or pack name matches [q]. */
    private fun saved(ctx: Context, q: String) {
        gen++; shown = ""
        val packs = Stickers.packs(ctx)
        val shelf = listOfNotNull(Stickers.recent(ctx)) + packs
        val files = if (q.isBlank()) shelf.getOrNull(if (shelf.isEmpty()) 0 else pack % shelf.size)?.files.orEmpty()
        else packs.flatMap { p -> p.files.filter { p.title.contains(q, true) || p.tag(it).contains(q) } }
        items = files.map { MediaItem(it.path, it.path, Stickers.mimeOf(it)) }
        status = when {
            packs.isEmpty() -> "No packs yet. Tap + to add one."
            items.isEmpty() -> "Nothing found"
            else -> ""
        }
        changed()
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun fetch(page: Page, src: String, key: String, q: String, safe: Boolean): List<MediaItem> {
        val sticker = page == Page.STICKER
        val kind = if (sticker) "stickers" else "gifs"
        return when (src) {
            "KLIPY" -> {
                val op = if (q.isBlank()) "trending?" else "search?q=${enc(q)}&"
                val filter = if (safe) "&content_filter=high" else ""
                klipy(json("https://api.klipy.com/api/v1/${enc(key)}/$kind/${op}page=1&per_page=30$filter"), sticker)
            }
            "GIPHY" -> {
                val op = if (q.isBlank()) "trending?" else "search?q=${enc(q)}&"
                val rating = if (safe) "g" else "pg-13"
                giphy(json("https://api.giphy.com/v1/$kind/${op}api_key=${enc(key)}&limit=30&rating=$rating"))
            }
            "Wikimedia" -> wikimedia(json(
                "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6" +
                    "&gsrlimit=30&gsrsearch=${enc("$q filetype:bitmap")}&prop=imageinfo&iiprop=url%7Cmime&iiurlwidth=320",
            ))
            else -> openverse(json("https://api.openverse.org/v1/images/?q=${enc(q)}&page_size=20&mature=${!safe}"))
        }
    }

    private fun pick(file: JSONObject, sizes: List<String>, types: List<String>): Pair<String, String>? {
        for (size in sizes) {
            val o = file.optJSONObject(size) ?: continue
            for (t in types) {
                val url = o.optJSONObject(t)?.optString("url").orEmpty()
                if (url.isNotEmpty()) return url to "image/$t"
            }
        }
        return null
    }

    private fun klipy(root: JSONObject, sticker: Boolean): List<MediaItem> {
        val arr = root.getJSONObject("data").getJSONArray("data")
        val types = if (sticker) listOf("png", "webp", "gif") else listOf("gif")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            if (o.optString("type") == "ad") return@mapNotNull null
            val file = o.optJSONObject("file") ?: return@mapNotNull null
            val small = pick(file, listOf("sm", "xs", "md"), types) ?: return@mapNotNull null
            val big = pick(file, listOf("md", "hd", "sm"), types) ?: return@mapNotNull null
            MediaItem(small.first, big.first, big.second)
        }
    }

    private fun giphy(root: JSONObject): List<MediaItem> {
        val arr = root.getJSONArray("data")
        return (0 until arr.length()).mapNotNull { i ->
            val images = arr.getJSONObject(i).optJSONObject("images") ?: return@mapNotNull null
            fun url(name: String) = images.optJSONObject(name)?.optString("url").orEmpty()
            val small = url("fixed_width_small_still").ifEmpty { url("fixed_width_still") }
            val big = url("downsized").ifEmpty { url("fixed_width") }
            if (small.isEmpty() || big.isEmpty()) null else MediaItem(small, big, "image/gif")
        }
    }

    private fun openverse(root: JSONObject): List<MediaItem> {
        val arr = root.getJSONArray("results")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val thumb = o.optString("thumbnail")
            val full = o.optString("url")
            if (thumb.isEmpty() || !full.startsWith("https://")) null else MediaItem(thumb, full, mimeOf(full))
        }
    }

    private fun wikimedia(root: JSONObject): List<MediaItem> {
        val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        return pages.keys().asSequence().toList()
            .map { pages.getJSONObject(it) }
            .sortedBy { it.optInt("index") }
            .mapNotNull { p ->
                val info = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@mapNotNull null
                val thumb = info.optString("thumburl")
                val full = info.optString("url")
                val mime = info.optString("mime")
                if (thumb.isEmpty() || full.isEmpty() || !mime.startsWith("image/")) null else MediaItem(thumb, full, mime)
            }
    }

    private fun mimeOf(url: String): String = when (url.substringBefore('?').substringAfterLast('.').lowercase()) {
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        else -> "image/jpeg"
    }

    fun bytes(url: String, max: Int): ByteArray {
        require(url.startsWith("https://"))
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 10000
            c.setRequestProperty("User-Agent", "HyperBoard/1.9 (personal Android keyboard)")
            check(c.responseCode in 200..299)
            c.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16384)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    check(out.size() <= max)
                }
                return out.toByteArray()
            }
        } finally {
            c.disconnect()
        }
    }

    private fun json(url: String) = JSONObject(String(bytes(url, 3_000_000), Charsets.UTF_8))

    /** The thumbnail if it has arrived; otherwise starts loading it. GIFs show their first frame. */
    fun thumb(url: String): Bitmap? {
        thumbs.get(url)?.let { return it }
        if (url !in failed && pending.add(url)) pool.execute {
            val bmp = runCatching {
                val data = if (url.startsWith("/")) File(url).readBytes() else bytes(url, 3_000_000)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 300) sample *= 2
                BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
            main.post {
                pending.remove(url)
                if (bmp != null) thumbs.put(url, bmp) else failed.add(url)
                changed()
            }
        }
        return null
    }

    /**
     * A picture held on a web page: an https address, or the data itself written into the page. The type
     * comes from the file's first bytes. Gives null on failure.
     */
    fun grab(ctx: Context, src: String, done: (File?) -> Unit) {
        pool.execute {
            val file = runCatching {
                val data = if (src.startsWith("data:image/")) {
                    check(src.length < 16_000_000 && src.substringBefore(',').endsWith(";base64"))
                    android.util.Base64.decode(src.substringAfter(','), android.util.Base64.DEFAULT)
                } else bytes(src, 12_000_000)
                val ext = Stickers.extOf(data) ?: error("Not a picture")
                val dir = File(ctx.cacheDir, "media").apply { mkdirs() }
                dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(12)?.forEach { it.delete() }
                File(dir, "web-${System.currentTimeMillis()}.$ext").apply { writeBytes(data) }
            }.getOrNull()
            main.post { done(file) }
        }
    }

    /** Fetches the full file into the cache, for handing to the app being typed in. Null on failure. */
    fun download(ctx: Context, item: MediaItem, done: (File?) -> Unit) {
        if (item.full.startsWith("/")) { done(File(item.full).takeIf { it.isFile }); return }
        pool.execute {
            val file = runCatching {
                val dir = File(ctx.cacheDir, "media").apply { mkdirs() }
                dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(12)?.forEach { it.delete() }
                val ext = item.mime.substringAfter('/').let { if (it == "jpeg") "jpg" else it }
                File(dir, "${Integer.toHexString(item.full.hashCode())}.$ext").apply { writeBytes(bytes(item.full, 12_000_000)) }
            }.getOrNull()
            main.post { done(file) }
        }
    }
}
