package dev.retrodesk.keyboard

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Adding and removing sticker packs. Opened from the keyboard, from Control Panel, or by sharing a pack link. */
class StickerActivity : Activity() {
    private lateinit var skin: KbSkin
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private var busy = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        skin = KbSkin.cached(this)
        val pad = (12 * resources.displayMetrics.density).toInt()
        val prefs = getSharedPreferences("stickers", MODE_PRIVATE)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }

        fun note(s: String) = TextView(this).apply { text = s; setTextColor(skin.c("muted")); textSize = 12f; setPadding(0, pad, 0, 0) }
        fun field(hintText: String) = EditText(this).apply {
            hint = hintText; setSingleLine(); textSize = 14f
            setTextColor(skin.c("text")); setHintTextColor(skin.c("muted")); setBackgroundColor(skin.c("window"))
            setPadding(pad, pad, pad, pad)
        }
        fun button(s: String, on: () -> Unit) = Button(this).apply { text = s; isAllCaps = false; setOnClickListener { on() } }

        column.addView(note("Signal or Telegram pack link"))
        val link = field("https://signal.art/addstickers/…  or  https://t.me/addstickers/…")
        column.addView(link)
        val token = field("Telegram bot token (from @BotFather)")
        token.setText(prefs.getString("telegram", ""))
        column.addView(button("Add pack") {
            val l = link.text.toString().trim()
            val t = token.text.toString().trim()
            prefs.edit().putString("telegram", t).apply()
            run(true) { progress -> if (Stickers.isSignal(l)) Stickers.signal(this, l, progress) else Stickers.telegram(this, l, t, progress) }
        })
        column.addView(note("Only Telegram needs this. Animated stickers are saved as stills."))
        column.addView(token)

        column.addView(note("WhatsApp and others: pick .wasticker or .zip packs, or the pictures themselves. WhatsApp keeps received stickers in Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Stickers."))
        column.addView(button("Import files…") {
            startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true),
                1,
            )
        })

        status = TextView(this).apply { setTextColor(skin.c("text")); textSize = 14f; setPadding(0, pad, 0, pad) }
        column.addView(status)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(list)
        setContentView(ScrollView(this).apply { setBackgroundColor(skin.c("face")); fitsSystemWindows = true; addView(column) })
        shared(intent)?.let { link.setText(it) }
        refresh()
    }

    private fun shared(i: Intent?) = if (i?.action == Intent.ACTION_SEND) i.getStringExtra(Intent.EXTRA_TEXT) else null

    private fun refresh() {
        list.removeAllViews()
        Stickers.packs(this).forEach { p ->
            val row = LinearLayout(this)
            row.addView(
                TextView(this).apply { text = "${p.title}  (${p.files.size}, ${p.from})"; setTextColor(skin.c("text")); textSize = 14f },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            row.addView(Button(this).apply { text = "Remove"; isAllCaps = false; setOnClickListener { Stickers.delete(context, p.id); refresh() } })
            list.addView(row)
        }
    }

    private fun run(online: Boolean, job: ((String) -> Unit) -> String) {
        if (busy) return
        busy = true
        status.text = "Working…"
        Thread {
            val s = KbSkin.fetch(this) ?: KbSkin.cached(this)
            val result = if (online && s.secure) "Off in Secure Mode" else try {
                job { p -> runOnUiThread { status.text = p } }
            } catch (e: IllegalStateException) { e.message ?: "Failed" }
            catch (e: IllegalArgumentException) { e.message ?: "Failed" }
            catch (e: Exception) { "Failed. Check the link and the connection." }
            runOnUiThread { busy = false; status.text = result; refresh() }
        }.start()
    }

    @Deprecated("Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != 1 || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        else data.data?.let { uris.add(it) }
        run(false) { Stickers.files(this, uris) }
    }
}
