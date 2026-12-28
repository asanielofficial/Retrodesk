package dev.retrodesk.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import java.io.File
import java.security.MessageDigest

/**
 * Your own icons. An id is "g:" plus a built-in glyph's name (changes it everywhere) or "k:" plus
 * one desktop or menu entry. The value is "img:stamp" for a picture or "g:name" for another glyph.
 */
object IconStore {
    /** Read while drawing, so icons update as soon as one changes. */
    private val map = mutableStateMapOf<String, String>()
    private val bitmaps = HashMap<String, ImageBitmap?>()
    private lateinit var app: Context

    /** The entry the Icons tab is changing, or null for its overview. */
    var target by mutableStateOf<String?>(null)

    private fun prefs() = app.getSharedPreferences("icons", Context.MODE_PRIVATE)

    fun init(ctx: Context) {
        app = ctx.applicationContext ?: ctx
        map.clear()
        prefs().all.forEach { (k, v) -> if (v is String) map[k] = v }
    }

    fun value(id: String): String? = map[id]

    private fun file(id: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(app.filesDir, "icons").apply { mkdirs() }.resolve("$hash.png")
    }

    /** The picture chosen for [id], if that is what it has. */
    fun picture(id: String): ImageBitmap? {
        val v = map[id] ?: return null
        if (!v.startsWith("img:")) return null
        return bitmaps.getOrPut("$id $v") { BitmapFactory.decodeFile(file(id).path)?.asImageBitmap() }
    }

    /** The built-in glyph chosen in place of [id]'s own, if any. */
    fun swap(id: String): ImageVector? = map[id]?.takeIf { it.startsWith("g:") }?.let { Glyphs.byName(it.substring(2)) }

    fun useGlyph(id: String, name: String) {
        file(id).delete()
        map[id] = "g:$name"
        prefs().edit().putString(id, "g:$name").apply()
    }

    /** Saves a picked picture, scaled to fit a small square. Call off the main thread. */
    fun usePicture(id: String, uri: Uri): Boolean = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 192 || bounds.outHeight / (sample * 2) >= 192) sample *= 2
        val bmp = app.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })!! }
        val scale = 128f / maxOf(bmp.width, bmp.height)
        val w = (bmp.width * scale).toInt().coerceAtLeast(1); val h = (bmp.height * scale).toInt().coerceAtLeast(1)
        val square = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(square).drawBitmap(Bitmap.createScaledBitmap(bmp, w, h, true), (128 - w) / 2f, (128 - h) / 2f, null)
        file(id).outputStream().use { square.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val v = "img:${System.currentTimeMillis()}"
        prefs().edit().putString(id, v).apply()
        android.os.Handler(android.os.Looper.getMainLooper()).post { map[id] = v }
        true
    }.getOrDefault(false)

    fun reset(id: String) {
        file(id).delete()
        map.remove(id)
        prefs().edit().remove(id).apply()
    }

    fun resetAll() = map.keys.toList().forEach { reset(it) }

    val changed get() = map.size
}

/** A built-in glyph, or whatever you have put in its place. */
@Composable
fun GIcon(v: ImageVector, description: String?, modifier: Modifier = Modifier, alpha: Float = 1f) {
    val id = "g:" + v.name
    val own = IconStore.picture(id)
    if (own != null) Image(own, contentDescription = description, modifier = modifier, alpha = alpha)
    else Image(IconStore.swap(id) ?: v, contentDescription = description, modifier = modifier, alpha = alpha)
}
