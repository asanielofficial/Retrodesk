package dev.retrodesk.launcher

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Process
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * Gives RetroDesk Keyboard the current look (the semantic tokens and derived roles from [Pal]) and the
 * keyboard settings, as key/value rows. Only the launcher itself and apps signed with the same key may ask.
 */
class ThemeProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor {
        val ctx = context ?: return MatrixCursor(arrayOf("k", "v"))
        val uid = Binder.getCallingUid()
        if (uid != Process.myUid() && ctx.packageManager.checkSignatures(Process.myUid(), uid) != PackageManager.SIGNATURE_MATCH) {
            return MatrixCursor(arrayOf("k", "v"))
        }
        val prefs = Prefs(ctx)
        Theme.apply(prefs.theme, prefs.darkMode, prefs.colour)
        val out = MatrixCursor(arrayOf("k", "v"))
        fun put(k: String, v: String) { out.addRow(arrayOf<Any>(k, v)) }
        fun col(n: String, c: Color) = put("c.$n", c.toArgb().toLong().and(0xFFFFFFFFL).toString())
        put("style", when (Pal.style) { SkinKind.CLASSIC -> "classic"; SkinKind.LUNA -> "luna"; SkinKind.AERO -> "aero" })
        put("dark", if (Pal.isDark) "1" else "0")
        col("face", Pal.face); col("window", Pal.window); col("text", Pal.text); col("light", Pal.light)
        col("shadow", Pal.shadow); col("dark", Pal.dark); col("edge", Pal.edge); col("border", Pal.border)
        col("selection", Pal.selection); col("selectionText", Pal.selectionText)
        col("buttonTop", Pal.buttonTop); col("buttonBottom", Pal.buttonBottom)
        col("pressedTop", Pal.pressedTop); col("pressedBottom", Pal.pressedBottom)
        col("lunaButtonLine", Pal.lunaButtonLine); col("aeroButtonLine", Pal.aeroButtonLine)
        col("muted", Pal.muted); col("disabled", Pal.disabled)
        put("height", prefs.kbHeight.toString())
        put("numbers", if (prefs.kbNumbers) "1" else "0")
        put("pc", if (prefs.kbPc) "1" else "0")
        put("haptic", if (prefs.kbHaptic) "1" else "0")
        put("suggest", if (prefs.kbSuggest) "1" else "0")
        put("secure", if (prefs.secureOn || SecureMode.on) "1" else "0")
        return out
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
