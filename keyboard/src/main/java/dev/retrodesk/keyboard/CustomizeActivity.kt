package dev.retrodesk.keyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/** Themes, the picture behind the keys, your own layout and extra row. */
class CustomizeActivity : Activity() {
    private var pad = 0
    private lateinit var column: LinearLayout
    private lateinit var scroll: ScrollView
    private var layoutField: EditText? = null
    private var rowField: EditText? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        pad = (12 * resources.displayMetrics.density).toInt()
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        scroll = ScrollView(this).apply { fitsSystemWindows = true; addView(column) }
        setContentView(scroll)
        build()
    }

    override fun onPause() { saveText(); super.onPause() }

    private fun saveText() {
        val e = Custom.prefs(this).edit()
        layoutField?.let { e.putString("layout", it.text.toString().take(4000)) }
        rowField?.let { e.putString("extrarow", it.text.toString().take(600)) }
        e.apply()
    }

    private fun heading(s: String) = TextView(this).apply { text = s; textSize = 16f; setTypeface(typeface, Typeface.BOLD); setPadding(0, pad, 0, pad / 2) }
    private fun note(s: String) = TextView(this).apply { text = s; textSize = 12f; alpha = 0.7f }
    private fun button(s: String, on: () -> Unit) = Button(this).apply { text = s; setAllCaps(false); setOnClickListener { on() } }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun flow(items: List<View>, perRow: Int) {
        items.chunked(perRow).forEach { chunk ->
            val row = LinearLayout(this)
            chunk.forEach { row.addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)) }
            column.addView(row)
        }
    }

    private fun build() {
        val p = Custom.prefs(this)
        val at = scroll.scrollY
        column.removeAllViews()

        column.addView(EditText(this).apply { hint = "Tap here to try the keyboard"; setSingleLine() })

        column.addView(heading("Theme"))
        column.addView(CheckBox(this).apply {
            text = "Use my own theme instead of RetroDesk's"
            isChecked = p.getBoolean("owntheme", false)
            setOnClickListener { p.edit().putBoolean("owntheme", isChecked).apply(); rebuild() }
        })
        flow(Custom.PRESETS.map { t -> button(t.name) { Custom.usePreset(this, t); rebuild() } }, 3)

        val style = p.getString("style", "flat")
        flow(Custom.STYLES.map { (id, name) ->
            button(if (style == id) "• $name" else name) { p.edit().putString("style", id).putBoolean("owntheme", true).apply(); rebuild() }
        }, 4)
        Custom.PARTS.forEachIndexed { i, (id, name) ->
            val hex = p.getString("c_$id", Custom.PRESETS[0].colours[i]) ?: "#808080"
            val colour = runCatching { Color.parseColor(hex) }.getOrDefault(Color.GRAY)
            column.addView(button("$name   $hex") { pickColour(id, name, colour) }.apply {
                setBackgroundColor(colour)
                setTextColor(if (Color.red(colour) + Color.green(colour) * 2 + Color.blue(colour) > 500) Color.BLACK else Color.WHITE)
            })
        }

        column.addView(heading("Picture behind the keys"))
        flow(listOf(
            button("Choose picture…") {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 1)
            },
            button("Remove") { Custom.backgroundFile(this).delete(); toast("Removed") },
        ), 2)
        val alpha = p.getInt("keyalpha", 100)
        val label = note("Key opacity over a picture: $alpha%")
        column.addView(label)
        column.addView(SeekBar(this).apply {
            max = 70
            progress = alpha - 30
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, fromUser: Boolean) {
                    label.text = "Key opacity over a picture: ${v + 30}%"
                    p.edit().putInt("keyalpha", v + 30).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        })

        column.addView(heading("My layout"))
        column.addView(note(
            "One row per line, keys separated by spaces.\n" +
                "a|àá = a with long-press letters.   sig=Best,\\nSam = a key that types text (\\s is a space, \\n a new line).\n" +
                "Add *2 for a wider key. {shift} {back} {enter} {space} {sym} {gap} {emoji} {clip} {tools} {settings} {edit} {gif} {sticker} {image} " +
                "{left} {right} {up} {down} {home} {end} {tab} {esc} {del} {ctrl} {alt} {win} {copy} {cut} {paste} {undo} {all}\n" +
                "Then set Layout to Custom in quick settings or Control Panel.",
        ))
        layoutField = EditText(this).apply { setText(p.getString("layout", "").orEmpty()); typeface = Typeface.MONOSPACE; textSize = 13f; minLines = 4 }
        column.addView(layoutField)
        flow(listOf(
            button("Start from QWERTY") { layoutField?.setText(Custom.SAMPLE_LAYOUT) },
            button("Use my layout") {
                saveText()
                KbSkin.setLocal(this, "layout", "custom")
                toast("Layout set to Custom")
            },
        ), 2)

        column.addView(heading("Extra row above the letters"))
        column.addView(note("Same format, one row. Example: @ # {tab} thx=Thanks! {left} {right} {paste}"))
        rowField = EditText(this).apply { setText(p.getString("extrarow", "").orEmpty()); typeface = Typeface.MONOSPACE; textSize = 13f }
        column.addView(rowField)

        column.addView(heading("Keep or move"))
        flow(listOf(
            button("Copy as text") {
                saveText()
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("HyperBoard", Custom.export(this)))
                toast("Copied")
            },
            button("Paste from text") {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                val s = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
                if (Custom.import(this, s)) { layoutField = null; rowField = null; build() } else toast("No HyperBoard settings on the clipboard")
            },
        ), 2)
        column.addView(button("Sticker packs…") { startActivity(Intent(this, StickerActivity::class.java)) })
        column.addView(note("Changes show the next time the keyboard opens."))
        scroll.post { scroll.scrollTo(0, at) }
    }

    private fun rebuild() { saveText(); layoutField = null; rowField = null; build() }

    private fun pickColour(id: String, name: String, start: Int) {
        val hsv = FloatArray(3)
        Color.colorToHSV(start, hsv)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        val hex = EditText(this).apply { setSingleLine() }
        val swatch = View(this)
        fun show() {
            val c = Color.HSVToColor(hsv)
            swatch.setBackgroundColor(c)
            hex.setText(String.format(java.util.Locale.ROOT, "#%06X", c and 0xFFFFFF))
        }
        box.addView(swatch, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, pad * 4))
        listOf("Hue" to 360f, "Strength" to 1f, "Brightness" to 1f).forEachIndexed { i, (label, top) ->
            box.addView(note(label))
            box.addView(SeekBar(this).apply {
                max = 360
                progress = (hsv[i] / top * 360).toInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, v: Int, fromUser: Boolean) { if (fromUser) { hsv[i] = v / 360f * top; show() } }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {}
                })
            })
        }
        box.addView(hex)
        show()
        AlertDialog.Builder(this).setTitle(name).setView(box)
            .setPositiveButton("Use") { _, _ ->
                val typed = hex.text.toString().trim()
                if (runCatching { Color.parseColor(typed) }.isSuccess) {
                    Custom.prefs(this).edit().putString("c_$id", typed).putBoolean("owntheme", true).apply()
                    rebuild()
                } else toast("Not a colour")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    @Deprecated("Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (requestCode == 1 && resultCode == RESULT_OK && uri != null) toast(if (Custom.setBackground(this, uri)) "Picture set" else "Could not read that picture")
    }
}
