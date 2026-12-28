package dev.retrodesk.keyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/** The theme editor: a keyboard that stays on top while everything under it changes it. */
class CustomizeActivity : Activity() {
    private var d = 1f
    private var pad = 0
    private lateinit var preview: ThemePreview
    private lateinit var column: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var undo: Button
    private var picker: ColourPicker? = null
    private var hexButton: Button? = null
    private val swatches = HashMap<String, View>()
    private var part = ""
    private val history = ArrayList<Pair<String, Map<String, String>>>()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        d = resources.displayMetrics.density
        pad = (12 * d).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        val top = LinearLayout(this).apply { setPadding(pad, 0, pad, 0); setGravity(Gravity.CENTER_VERTICAL) }
        top.addView(EditText(this).apply { hint = "Try it here"; setSingleLine() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        undo = button("Undo") {
            if (history.isNotEmpty()) {
                val (look, quick) = history.removeAt(history.size - 1)
                KbSkin.restoreLocal(this, quick)
                Custom.import(this, look)
                build()
            }
        }
        top.addView(undo)
        root.addView(top)
        preview = ThemePreview(this, big = true) { openColour(it) }
        root.addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (190 * d).toInt()))
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, 0, pad, pad * 2) }
        scroll = ScrollView(this).apply { addView(column) }
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    override fun onResume() { super.onResume(); preview.loadPicture(); build() }

    private fun remember() {
        history.add(Custom.export(this) to KbSkin.localValues(this))
        if (history.size > 30) history.removeAt(0)
        undo.isEnabled = true
    }

    private fun refresh() { preview.skin = KbSkin.cached(this) }

    private fun heading(s: String) = TextView(this).apply { text = s; textSize = 15f; setTypeface(typeface, Typeface.BOLD); setPadding(0, pad, 0, pad / 2) }
    private fun button(s: String, on: () -> Unit) = Button(this).apply { text = s; setAllCaps(false); minWidth = 0; setOnClickListener { on() } }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun weight() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    private fun rowOf(vararg v: View) = LinearLayout(this).also { row -> v.forEach { row.addView(it, weight()) } }

    private fun framed(chosen: Boolean, child: View, w: Int, h: Int, label: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setGravity(Gravity.CENTER_HORIZONTAL)
        val frame = LinearLayout(this@CustomizeActivity).apply {
            val line = (3 * d).toInt()
            setPadding(line, line, line, line)
            background = GradientDrawable().apply { setColor(if (chosen) 0xFF3D7BFF.toInt() else 0x22888888); setCornerRadius(8 * d) }
            addView(child, LinearLayout.LayoutParams((w * d).toInt(), (h * d).toInt()))
        }
        addView(frame)
        addView(TextView(this@CustomizeActivity).apply { text = label; textSize = 12f; gravity = Gravity.CENTER })
        setPadding(0, 0, pad / 2, 0)
    }

    private fun build() {
        val p = Custom.prefs(this)
        val at = scroll.scrollY
        column.removeAllViews()
        swatches.clear()
        picker = null; hexButton = null
        undo.isEnabled = history.isNotEmpty()
        refresh()

        // ---- Themes, as pictures of themselves
        column.addView(heading("Themes"))
        val own = p.getBoolean("owntheme", false)
        val strip = LinearLayout(this)
        fun card(name: String, skin: KbSkin, chosen: Boolean, tap: () -> Unit, hold: (() -> Unit)? = null) {
            val thumb = ThemePreview(this, big = false).also { it.skin = skin }
            val card = framed(chosen, thumb, 96, 66, name)
            thumb.setOnClickListener { tap() }
            if (hold != null) thumb.setOnLongClickListener { hold(); true }
            strip.addView(card)
        }
        fun matches(t: Custom.Theme) = own && p.getString("style", "") == t.style &&
            Custom.PARTS.indices.all { p.getString("c_${Custom.PARTS[it].first}", "").equals(t.colours[it], true) }
        card("RetroDesk", KbSkin.launcher(this), !own, { remember(); p.edit().putBoolean("owntheme", false).apply(); build() })
        Custom.saved(this).forEach { t ->
            card(t.name, Custom.sample(t), matches(t), { remember(); Custom.usePreset(this, t); build() }) {
                AlertDialog.Builder(this).setMessage("Delete ${t.name}?")
                    .setPositiveButton("Delete") { _, _ -> Custom.deleteSaved(this, t.name); build() }
                    .setNegativeButton("Cancel", null).show()
            }
        }
        Custom.PRESETS.forEach { t -> card(t.name, Custom.sample(t), matches(t), { remember(); Custom.usePreset(this, t); build() }) }
        column.addView(HorizontalScrollView(this).apply { addView(strip) })
        column.addView(button("+ Save current as my theme") { remember(); Custom.saveCurrent(this); build() })

        // ---- Colours
        column.addView(heading("Colours  (or tap the preview)"))
        val now = KbSkin.cached(this)
        val shown = mapOf("back" to now.cOr("kbBack", "face"), "key" to now.c("face"), "text" to now.c("text"), "accent" to now.c("selection"), "field" to now.c("window"))
        val names = mapOf("back" to "Back", "key" to "Keys", "text" to "Text", "accent" to "Accent", "field" to "Top")
        val row = LinearLayout(this)
        Custom.PARTS.forEach { (id, _) ->
            val dot = View(this).apply { background = dot(shown.getValue(id), id == part); setOnClickListener { openColour(if (part == id) "" else id) } }
            swatches[id] = dot
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setGravity(Gravity.CENTER_HORIZONTAL)
                addView(dot, LinearLayout.LayoutParams((48 * d).toInt(), (48 * d).toInt()))
                addView(TextView(this@CustomizeActivity).apply { text = names[id]; textSize = 12f })
            }
            row.addView(cell, weight())
        }
        column.addView(row)
        if (part.isNotEmpty()) addPicker(shown.getValue(part))

        // ---- Key style, as sample keys
        column.addView(heading("Key style"))
        val styles = LinearLayout(this)
        Custom.STYLES.forEach { (id, name) ->
            val colours = Custom.PARTS.map { (pid, _) -> Custom.hex(shown.getValue(pid)) }
            val sample = ThemePreview(this, big = false).also { it.skin = Custom.sample(Custom.Theme(name, id, colours)) }
            sample.setOnClickListener { remember(); Custom.ownFromCurrent(this); p.edit().putString("style", id).apply(); build() }
            styles.addView(framed(own && p.getString("style", "") == id, sample, 70, 50, name), weight())
        }
        column.addView(styles)

        // ---- Shape and size
        column.addView(heading("Shape and size"))
        slider("Corners", -1, 24, now.corner, { if (it < 0) "Theme" else "$it" }) { KbSkin.setLocal(this, "corner", "$it"); refresh() }
        slider("Spacing", 1, 8, now.gap.toInt(), { "$it" }) { KbSkin.setLocal(this, "gap", "$it"); refresh() }
        slider("Height", 70, 140, Math.round(now.scale * 100), { "$it%" }) { KbSkin.setLocal(this, "height", "$it") }

        // ---- Picture
        column.addView(heading("Picture behind the keys"))
        column.addView(
            rowOf(
                button("Choose picture…") {
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 1)
                },
                button("Remove") { Custom.backgroundFile(this).delete(); preview.loadPicture() },
            ),
        )
        slider("Key opacity", 30, 100, now.keyAlpha, { "$it%" }) { p.edit().putInt("keyalpha", it).apply(); refresh() }

        // ---- Motion
        column.addView(button("Motion and feel…") { startActivity(Intent(this, MotionActivity::class.java)) })

        // ---- Everything else
        column.addView(heading("Keys and extras"))
        column.addView(
            rowOf(
                button("Key layout") { startActivity(Intent(this, LayoutEditorActivity::class.java)) },
                button("Kaomoji") { startActivity(Intent(this, KaomojiActivity::class.java)) },
                button("Stickers") { startActivity(Intent(this, StickerActivity::class.java)) },
                button("Icons") { startActivity(Intent(this, KeyIconsActivity::class.java)) },
            ),
        )
        column.addView(
            rowOf(
                button("Copy as text") {
                    (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("HyperBoard", Custom.export(this)))
                    toast("Copied")
                },
                button("Paste from text") {
                    val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    val s = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
                    remember()
                    if (Custom.import(this, s)) build() else toast("No HyperBoard settings on the clipboard")
                },
            ),
        )
        scroll.post { scroll.scrollTo(0, at) }
    }

    private fun dot(colour: Int, chosen: Boolean) = GradientDrawable().apply {
        setShape(GradientDrawable.OVAL)
        setColor(colour)
        setStroke(((if (chosen) 4 else 1) * d).toInt(), if (chosen) 0xFF3D7BFF.toInt() else 0xFF888888.toInt())
    }

    private fun openColour(id: String) {
        part = id
        build()
        if (id.isNotEmpty()) scroll.post { picker?.let { scroll.smoothScrollTo(0, maxOf(0, it.top - (110 * d).toInt())) } }
    }

    private fun setColour(colour: Int) {
        Custom.ownFromCurrent(this)
        Custom.prefs(this).edit().putString("c_$part", Custom.hex(colour)).apply()
        swatches[part]?.background = dot(colour, true)
        hexButton?.text = Custom.hex(colour)
        refresh()
    }

    private fun addPicker(start: Int) {
        val view = ColourPicker(this, { remember() }) { setColour(it) }
        view.colour = start
        picker = view
        column.addView(view)
        val quick = LinearLayout(this)
        listOf("#000000", "#FFFFFF", "#C0C0C0", "#D32F2F", "#F57C00", "#FBC02D", "#388E3C", "#00897B", "#1976D2", "#3949AB", "#7B1FA2", "#C2185B").forEach { h ->
            quick.addView(
                View(this).apply {
                    background = dot(Color.parseColor(h), false)
                    setOnClickListener { remember(); view.colour = Color.parseColor(h); setColour(view.colour) }
                },
                LinearLayout.LayoutParams((36 * d).toInt(), (36 * d).toInt()).apply { setMargins(0, pad / 2, pad / 2, 0) },
            )
        }
        column.addView(HorizontalScrollView(this).apply { addView(quick) })
        hexButton = button(Custom.hex(start)) {
            val field = EditText(this).apply { setSingleLine(); setText(hexButton?.text) }
            AlertDialog.Builder(this).setTitle("Colour code").setView(field)
                .setPositiveButton("Use") { _, _ ->
                    val c = runCatching { Color.parseColor(field.text.toString().trim()) }.getOrNull()
                    if (c == null) toast("Not a colour") else { remember(); view.colour = c; setColour(c) }
                }
                .setNegativeButton("Cancel", null).show()
        }
        column.addView(hexButton)
    }

    private fun slider(name: String, lo: Int, hi: Int, value: Int, show: (Int) -> String, set: (Int) -> Unit) {
        val label = TextView(this).apply { text = "$name  ${show(value)}" }
        column.addView(label)
        column.addView(SeekBar(this).apply {
            max = hi - lo
            progress = (value - lo).coerceIn(0, hi - lo)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    label.text = "$name  ${show(lo + v)}"
                    set(lo + v)
                }
                override fun onStartTrackingTouch(s: SeekBar) { remember() }
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        })
    }

    @Deprecated("Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (requestCode == 1 && resultCode == RESULT_OK && uri != null) {
            if (Custom.setBackground(this, uri)) preview.loadPicture() else toast("Could not read that picture")
        }
    }
}
