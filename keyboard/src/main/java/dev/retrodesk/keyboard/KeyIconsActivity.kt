package dev.retrodesk.keyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** An icon's id, its name here, and the characters it shows when the keyboard has no drawing for it. */
private val ICONS = listOf(
    Triple("shift", "Shift", ""), Triple("back", "Delete", ""), Triple("enter", "Enter", ""), Triple("go", "Go", ""),
    Triple("check", "Done", ""), Triple("search", "Search", ""), Triple("smile", "Emoji", ""), Triple("kaomoji", "Kaomoji", "^_^"),
    Triple("clip", "Clipboard", ""), Triple("gif", "GIFs", ""), Triple("sticker", "Stickers", ""), Triple("image", "Images", ""),
    Triple("edit", "Editing", ""), Triple("gear", "Settings", ""), Triple("kit", "Tools", ""), Triple("palette", "Themes", ""),
    Triple("incognito", "Incognito", ""), Triple("mic", "Voice typing", ""), Triple("hide", "Hide", ""), Triple("expand", "Full width", ""), Triple("tools", "Toolbar", ""),
    Triple("star", "Symbols", ""), Triple("trash", "Clear", ""),
    Triple("numpad", "Number pad", "123"), Triple("upper", "UPPER", "AA"), Triple("lower", "lower", "aa"), Triple("title", "Title", "Aa"),
    Triple("quote", "Quote", "\"\""), Triple("bracket", "Bracket", "( )"), Triple("reverse", "Reverse", "⇄"), Triple("sort", "Sort", "A↓"),
    Triple("unique", "No repeats", "1×"), Triple("trim", "Trim", "Trim"), Triple("date", "Date", "Date"), Triple("time", "Time", "Time"),
    Triple("datetime", "Date + time", "D+T"), Triple("password", "Password", "***"), Triple("uuid", "UUID", "ID"),
    Triple("random", "Random", "1-99"), Triple("count", "Count", "#w"), Triple("layout", "Layout", "Keys"), Triple("packs", "Sticker packs", "Pks"),
)

/** Every key and toolbar icon: tap one to give it characters or a picture of your own. */
class KeyIconsActivity : Activity() {
    private var d = 1f
    private lateinit var column: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var icons: IconPainter
    private var picking: String? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        d = resources.displayMetrics.density
        picking = state?.getString("picking")
        icons = IconPainter(this)
        val pad = (8 * d).toInt()
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        scroll = ScrollView(this).apply { fitsSystemWindows = true; addView(column) }
        setContentView(scroll)
        build()
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putString("picking", picking) }

    private inner class Face(ctx: Context, private val id: String, private val fallback: String) : View(ctx) {
        private val text = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER }
        override fun onDraw(c: Canvas) {
            val ink = if (resources.configuration.uiMode and 0x30 == 0x20) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
            val cx = width / 2f; val cy = height / 2f; val s = 12 * d
            if (icons.own(c, id, cx, cy, s, ink)) return
            if (fallback.isEmpty()) icons.draw(c, id, cx, cy, s, ink, id == "left" || id == "right", false)
            else {
                text.color = ink; text.textSize = s * 1.6f
                c.drawText(fallback, cx, cy - (text.ascent() + text.descent()) / 2f, text)
            }
        }
    }

    private fun build() {
        val at = scroll.scrollY
        icons.reload()
        column.removeAllViews()
        val changed = IconChoices.all(this)
        ICONS.chunked(4).forEach { chunk ->
            val row = LinearLayout(this)
            chunk.forEach { (id, name, fallback) ->
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt())
                    if (id in changed) setBackgroundColor(0x333D7BFF)
                    addView(Face(this@KeyIconsActivity, id, fallback), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (40 * d).toInt()))
                    addView(TextView(this@KeyIconsActivity).apply { text = name; textSize = 11f; textAlignment = View.TEXT_ALIGNMENT_CENTER })
                    setOnClickListener { change(id, name) }
                }
                row.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            repeat(4 - chunk.size) { row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
            column.addView(row)
        }
        column.addView(android.widget.Button(this).apply {
            text = "Reset all icons"
            setAllCaps(false)
            setOnClickListener { IconChoices.resetAll(this@KeyIconsActivity); build() }
        })
        scroll.post { scroll.scrollTo(0, at) }
    }

    private fun change(id: String, name: String) {
        val field = EditText(this).apply { hint = "Characters or an emoji"; setSingleLine() }
        AlertDialog.Builder(this).setTitle(name).setView(field)
            .setPositiveButton("Use text") { _, _ ->
                val t = field.text.toString().trim().take(6)
                if (t.isNotEmpty()) { IconChoices.useText(this, id, t); build() }
            }
            .setNeutralButton("Picture…") { _, _ ->
                picking = id
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 1)
            }
            .setNegativeButton("Reset") { _, _ -> IconChoices.reset(this, id); build() }
            .show()
    }

    @Deprecated("Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        val id = picking ?: return
        picking = null
        if (requestCode == 1 && resultCode == RESULT_OK && uri != null) {
            if (IconChoices.usePicture(this, id, uri)) build() else Toast.makeText(this, "Could not read that picture", Toast.LENGTH_SHORT).show()
        }
    }
}
