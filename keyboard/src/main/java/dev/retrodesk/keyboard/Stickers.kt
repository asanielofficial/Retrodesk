package dev.retrodesk.keyboard

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class StickerPack(val id: String, val title: String, val from: String, val files: List<File>, private val tags: JSONObject) {
    fun tag(f: File): String = tags.optString(f.name)
}

/**
 * Sticker packs kept on the phone: Signal packs (from their share link), Telegram packs (through your
 * own bot token) and files or .wasticker / .zip packs picked from storage, which covers WhatsApp.
 * The import functions block, so call them off the main thread.
 */
object Stickers {
    private const val MAX_FILE = 2_000_000
    private const val MAX_COUNT = 200

    private fun root(ctx: Context) = File(ctx.filesDir, "stickers")

    fun packs(ctx: Context): List<StickerPack> = root(ctx).listFiles().orEmpty()
        .filter { it.isDirectory }
        .mapNotNull { dir ->
            val meta = runCatching { JSONObject(File(dir, "pack.json").readText()) }.getOrNull() ?: return@mapNotNull null
            val files = dir.listFiles().orEmpty().filter { it.name != "pack.json" }.sortedBy { it.name }
            if (files.isEmpty()) null
            else StickerPack(dir.name, meta.optString("title"), meta.optString("from"), files, meta.optJSONObject("tags") ?: JSONObject())
        }
        .sortedBy { it.title.lowercase() }

    private fun recentPaths(ctx: Context) =
        ctx.getSharedPreferences("stickers", Context.MODE_PRIVATE).getString("recent", "").orEmpty().lines().filter { it.isNotEmpty() }

    fun used(ctx: Context, path: String) {
        val all = (listOf(path) + recentPaths(ctx)).distinct().take(32)
        ctx.getSharedPreferences("stickers", Context.MODE_PRIVATE).edit().putString("recent", all.joinToString("\n")).apply()
    }

    /** The saved stickers sent lately, as a pack of their own. Null when there are none. */
    fun recent(ctx: Context): StickerPack? {
        val files = recentPaths(ctx).map { File(it) }.filter { it.isFile }
        return if (files.isEmpty()) null else StickerPack("recent", "Recent", "", files, JSONObject())
    }

    fun delete(ctx: Context, id: String) { File(root(ctx), id).deleteRecursively() }

    fun mimeOf(f: File) = when (f.extension) { "png" -> "image/png"; "gif" -> "image/gif"; "jpg" -> "image/jpeg"; else -> "image/webp" }

    /** The file type from its first bytes; null when it is not a picture. */
    fun extOf(b: ByteArray): String? {
        fun at(i: Int, s: String) = b.size >= i + s.length && s.indices.all { b[i + it] == s[it].code.toByte() }
        return when {
            at(1, "PNG") -> "png"
            at(0, "RIFF") && at(8, "WEBP") -> "webp"
            at(0, "GIF8") -> "gif"
            b.size > 2 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "jpg"
            else -> null
        }
    }

    /** Writes into a temporary folder and swaps it in only if at least one sticker arrived. */
    private fun build(ctx: Context, id: String, from: String, fill: (add: (ByteArray, String) -> Unit) -> String): String {
        val tmp = File(ctx.cacheDir, "pack-$id")
        tmp.deleteRecursively(); tmp.mkdirs()
        try {
            val tags = JSONObject()
            var n = 0
            // New names on every save, so cached thumbnails of a rebuilt pack are never reused.
            val stamp = System.currentTimeMillis()
            val title = fill { data, tag ->
                val ext = extOf(data)
                if (ext != null && n < MAX_COUNT) {
                    val name = "%d-%03d.%s".format(java.util.Locale.ROOT, stamp, n++, ext)
                    File(tmp, name).writeBytes(data)
                    if (tag.isNotEmpty()) tags.put(name, tag)
                }
            }
            check(n > 0) { "No still stickers found" }
            File(tmp, "pack.json").writeText(JSONObject().put("title", title).put("from", from).put("tags", tags).toString())
            val dir = File(root(ctx), id)
            root(ctx).mkdirs(); dir.deleteRecursively()
            check(tmp.renameTo(dir)) { "Could not save the pack" }
            return "$title: $n stickers"
        } finally {
            tmp.deleteRecursively()
        }
    }

    // ---- Signal -----------------------------------------------------------------------------

    private val SIGNAL = Regex("pack_id=([0-9a-fA-F]{32}).*?pack_key=([0-9a-fA-F]{64})")

    fun isSignal(link: String) = SIGNAL.containsMatchIn(link)

    fun signal(ctx: Context, link: String, progress: (String) -> Unit): String {
        val m = SIGNAL.find(link) ?: error("Not a Signal sticker link")
        val id = m.groupValues[1].lowercase()
        val keys = derive(hex(m.groupValues[2]))
        val base = "https://cdn.signal.org/stickers/$id"
        val manifest = fields(open(keys, Media.bytes("$base/manifest.proto", MAX_FILE)))
        val title = manifest.firstOrNull { it.first == 1 }?.second?.let { String(it as ByteArray) } ?: "Signal pack"
        val stickers = manifest.filter { it.first == 4 }.map { fields(it.second as ByteArray) }
        return build(ctx, "signal-$id", "Signal") { add ->
            stickers.take(MAX_COUNT).forEachIndexed { i, s ->
                val n = s.firstOrNull { it.first == 1 }?.second as? Long ?: 0L
                val emoji = s.firstOrNull { it.first == 2 }?.second?.let { String(it as ByteArray) }.orEmpty()
                progress("${i + 1} of ${stickers.size}")
                runCatching { add(open(keys, Media.bytes("$base/full/$n", MAX_FILE)), emoji) }
            }
            title
        }
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

    /** HKDF-SHA256 of the pack key: 32 bytes to decrypt with, then 32 to check with. */
    private fun derive(packKey: ByteArray): Pair<ByteArray, ByteArray> {
        val prk = hmac(ByteArray(32), packKey)
        val info = "Sticker Pack".toByteArray()
        val a = hmac(prk, info + 1.toByte())
        val b = hmac(prk, a + info + 2.toByte())
        return a to b
    }

    /** Layout: 16 byte IV, ciphertext, 32 byte HMAC over both. */
    private fun open(keys: Pair<ByteArray, ByteArray>, blob: ByteArray): ByteArray {
        check(blob.size > 48) { "Damaged download" }
        val body = blob.copyOfRange(0, blob.size - 32)
        check(java.security.MessageDigest.isEqual(hmac(keys.second, body), blob.copyOfRange(blob.size - 32, blob.size))) { "Wrong pack key" }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keys.first, "AES"), IvParameterSpec(body.copyOfRange(0, 16)))
        return cipher.doFinal(body, 16, body.size - 16)
    }

    /** Just enough protobuf: (field number, Long or ByteArray). */
    private fun fields(b: ByteArray): List<Pair<Int, Any>> {
        val out = ArrayList<Pair<Int, Any>>()
        var i = 0
        fun varint(): Long {
            var v = 0L; var shift = 0
            while (i < b.size) {
                val x = b[i++].toInt()
                v = v or ((x and 0x7F).toLong() shl shift)
                if (x and 0x80 == 0) break
                shift += 7
            }
            return v
        }
        while (i < b.size) {
            val tag = varint()
            val num = (tag shr 3).toInt()
            when ((tag and 7).toInt()) {
                0 -> out.add(num to varint())
                2 -> {
                    val len = varint().toInt()
                    check(len >= 0 && len <= b.size - i) { "Damaged manifest" }
                    out.add(num to b.copyOfRange(i, i + len)); i += len
                }
                else -> error("Damaged manifest")
            }
        }
        return out
    }

    // ---- Telegram ---------------------------------------------------------------------------

    private val TELEGRAM = Regex("(?:t\\.me/addstickers/|addstickers\\?set=)([A-Za-z0-9_]+)")

    /** Animated and video stickers are saved as their still preview. */
    fun telegram(ctx: Context, link: String, token: String, progress: (String) -> Unit): String {
        val name = TELEGRAM.find(link)?.groupValues?.get(1) ?: link.trim().takeIf { it.matches(Regex("[A-Za-z0-9_]+")) }
            ?: error("Not a Telegram sticker link")
        require(token.matches(Regex("\\d+:[A-Za-z0-9_-]+"))) { "Add your Telegram bot token first" }
        // Errors must not repeat the address: it carries the token.
        fun call(method: String): JSONObject = runCatching {
            JSONObject(String(Media.bytes("https://api.telegram.org/bot$token/$method", 3_000_000))).getJSONObject("result")
        }.getOrNull() ?: error("Telegram refused. Check the token and the pack name.")
        val set = call("getStickerSet?name=$name")
        val list = set.getJSONArray("stickers")
        return build(ctx, "telegram-${name.lowercase()}", "Telegram") { add ->
            for (i in 0 until minOf(list.length(), MAX_COUNT)) {
                val s = list.getJSONObject(i)
                val moving = s.optBoolean("is_animated") || s.optBoolean("is_video")
                val fileId = if (moving) (s.optJSONObject("thumbnail") ?: s.optJSONObject("thumb"))?.optString("file_id").orEmpty() else s.optString("file_id")
                progress("${i + 1} of ${list.length()}")
                if (fileId.isEmpty()) continue
                runCatching {
                    val path = call("getFile?file_id=${Uri.encode(fileId)}").getString("file_path")
                    add(Media.bytes("https://api.telegram.org/file/bot$token/$path", MAX_FILE), s.optString("emoji"))
                }
            }
            set.optString("title", name)
        }
    }

    // ---- Files (WhatsApp and anything else) -------------------------------------------------

    private fun read(input: InputStream, max: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16384)
        while (true) {
            val n = input.read(buf)
            if (n < 0) return out.toByteArray()
            out.write(buf, 0, n)
            if (out.size() > max) return null
        }
    }

    /** Pack files carry a small tray icon; anything that small is not a sticker. */
    private fun bigEnough(data: ByteArray): Boolean {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, o)
        return o.outWidth >= 128 && o.outHeight >= 128
    }

    /** Each .wasticker or .zip becomes its own pack; loose pictures go into "My stickers". */
    fun files(ctx: Context, uris: List<Uri>): String {
        val results = ArrayList<String>()
        val loose = ArrayList<ByteArray>()
        for (uri in uris) {
            val head = ctx.contentResolver.openInputStream(uri)?.use { s -> ByteArray(4).also { s.read(it) } } ?: continue
            val zip = head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
            if (!zip) {
                ctx.contentResolver.openInputStream(uri)?.use { s -> read(s, MAX_FILE) }?.let { loose.add(it) }
                continue
            }
            val pictures = ArrayList<ByteArray>()
            var title = ""
            ctx.contentResolver.openInputStream(uri)?.use { s ->
                ZipInputStream(s).use { z ->
                    var entries = 0
                    while (entries++ < 400) {
                        val e = z.nextEntry ?: break
                        if (e.isDirectory) continue
                        val data = read(z, MAX_FILE) ?: continue
                        if (e.name.substringAfterLast('/') == "title.txt") title = String(data).trim().take(60)
                        else if (extOf(data) != null && bigEnough(data)) pictures.add(data)
                    }
                }
            }
            if (pictures.isEmpty()) continue
            val id = "file-" + System.currentTimeMillis() + "-" + results.size
            results.add(build(ctx, id, "File") { add -> pictures.forEach { add(it, "") }; title.ifEmpty { "Imported pack" } })
        }
        if (loose.isNotEmpty()) {
            val old = File(root(ctx), "mine").listFiles().orEmpty().filter { it.name != "pack.json" }.sortedBy { it.name }.map { it.readBytes() }
            results.add(build(ctx, "mine", "File") { add -> (loose + old).forEach { add(it, "") }; "My stickers" })
        }
        check(results.isNotEmpty()) { "No stickers in those files" }
        return results.joinToString("\n")
    }
}
