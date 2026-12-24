package dev.retrodesk.keyboard

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

private const val LETTER = 0
private const val SAVED = 1
private const val ACTION = 2

/** One key of a custom layout; [code] is its text form, the same one the keyboard reads. */
private class KeyDef(var type: Int, var label: String, var value: String, var width: Float) {
    fun code(): String {
        val body = when (type) {
            SAVED -> label.filter { !it.isWhitespace() && it != '=' && it != '|' }.ifEmpty { value.filter { !it.isWhitespace() && it != '=' && it != '|' }.take(6).ifEmpty { "text" } } +
                "=" + value.replace(" ", "\\s").replace("\n", "\\n")
            ACTION -> "{$value}"
            else -> label + if (value.isNotEmpty()) "|$value" else ""
        }
        val w = if (width == width.roundToInt().toFloat()) width.roundToInt().toString() else width.toString()
        // A width is always written when the key itself would look like it ends in one.
        return if (width != 1f || WIDTH_END.matches(body)) "$body*$w" else body
    }

    val shown: String get() = if (type == ACTION) ACTIONS.firstOrNull { it.first == value }?.second ?: value else label

    companion object {
        private val WIDTH_END = Regex("^(.+)\\*(\\d+(?:\\.\\d+)?)$")

        fun parse(token: String): KeyDef {
            val m = WIDTH_END.find(token)
            val body = m?.groupValues?.get(1) ?: token
            val w = (m?.groupValues?.get(2)?.toFloatOrNull() ?: 1f).coerceIn(0.3f, 10f)
            if (body.length > 2 && body.startsWith("{") && body.endsWith("}")) return KeyDef(ACTION, "", body.substring(1, body.length - 1).lowercase(), w)
            val eq = body.indexOf('=')
            if (eq > 0 && eq < body.length - 1) return KeyDef(SAVED, body.substring(0, eq), body.substring(eq + 1).replace("\\s", " ").replace("\\n", "\n"), w)
            val bar = body.indexOf('|')
            if (bar > 0 && bar < body.length - 1) return KeyDef(LETTER, body.substring(0, bar), body.substring(bar + 1), w)
            return KeyDef(LETTER, body, "", w)
        }
    }
}

private val ACTIONS = listOf(
    "shift" to "Shift", "back" to "Delete", "enter" to "Enter", "space" to "Space", "sym" to "?123", "gap" to "Gap",
    "emoji" to "Emoji", "kaomoji" to "Kaomoji", "clip" to "Clipboard", "tools" to "Tools", "settings" to "Settings", "edit" to "Editing",
    "gif" to "GIF", "sticker" to "Stickers", "image" to "Images",
    "left" to "←", "right" to "→", "up" to "↑", "down" to "↓", "home" to "Home", "end" to "End",
    "tab" to "Tab", "esc" to "Esc", "del" to "Del", "ctrl" to "Ctrl", "alt" to "Alt", "win" to "Win",
    "copy" to "Copy", "cut" to "Cut", "paste" to "Paste", "undo" to "Undo", "redo" to "Redo", "all" to "Select all",
)

private fun letters(vararg rows: String): String {
    val r = rows.map { it.toList().joinToString(" ") }
    return r.dropLast(1).joinToString("\n") + "\n{shift}*1.5 " + r.last() + " {back}*1.5\n{sym}*1.4 {emoji} , {space}*4 . {enter}*1.4"
}

private val TEMPLATES = listOf(
    "QWERTY" to letters("qwertyuiop", "asdfghjkl", "zxcvbnm"),
    "QWERTY with numbers" to "1 2 3 4 5 6 7 8 9 0\n" + letters("qwertyuiop", "asdfghjkl", "zxcvbnm"),
    "QWERTZ" to letters("qwertzuiop", "asdfghjkl", "yxcvbnm"),
    "AZERTY" to letters("azertyuiop", "qsdfghjklm", "wxcvbn"),
    "Dvorak" to letters("pyfgcrl", "aoeuidhtns", "qjkxbmwvz"),
    "Colemak" to letters("qwfpgjluy", "arstdhneio", "zxcvbkm"),
    "Coding" to "{esc} {tab} {ctrl} { } [ ] ( ) ;\n" + letters("qwertyuiop", "asdfghjkl", "zxcvbnm"),
)

/** A picture of the keyboard: tap a key to change it, drag it to move it. */
class LayoutEditorActivity : Activity() {
    private var extra = false
    private var rows = ArrayList<ArrayList<KeyDef>>()
    private val history = ArrayList<String>()
    private lateinit var board: Board
    private lateinit var use: CheckBox
    private lateinit var warn: TextView
    private lateinit var tabs: List<Button>

    private val maxRows get() = if (extra) 1 else 6
    private val prefKey get() = if (extra) "extrarow" else "layout"

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val pad = (8 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad); fitsSystemWindows = true }
        fun bar(vararg b: Button) = LinearLayout(this).also { row -> b.forEach { row.addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)) } }
        fun button(s: String, on: () -> Unit) = Button(this).apply { text = s; setAllCaps(false); setOnClickListener { on() } }

        tabs = listOf(button("Letters") { show(false) }, button("Extra row") { show(true) })
        column.addView(bar(*tabs.toTypedArray()))
        use = CheckBox(this).apply {
            text = "Use this layout"
            setOnClickListener { KbSkin.setLocal(this@LayoutEditorActivity, "layout", if (isChecked) "custom" else "qwerty") }
        }
        column.addView(use)
        board = Board(this)
        column.addView(ScrollView(this).apply { addView(board) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        warn = TextView(this).apply { textSize = 12f; alpha = 0.7f }
        column.addView(warn)
        column.addView(bar(
            button("Add row") {
                if (rows.size < maxRows) { snapshot(); rows.add(arrayListOf(KeyDef(LETTER, "a", "", 1f))); save() }
            },
            button("Start from…") {
                if (extra) { snapshot(); load("@ # {tab} {left} {right} {copy} {paste}"); save() }
                else AlertDialog.Builder(this).setTitle("Start from")
                    .setItems(TEMPLATES.map { it.first }.toTypedArray()) { _, i -> snapshot(); load(TEMPLATES[i].second); save() }
                    .show()
            },
            button("Undo") {
                if (history.isNotEmpty()) { load(history.removeAt(history.size - 1)); save() }
            },
        ))
        setContentView(column)
        show(false)
    }

    private fun show(extraRow: Boolean) {
        extra = extraRow
        history.clear()
        tabs[0].isEnabled = extra; tabs[1].isEnabled = !extra
        use.visibility = if (extra) View.GONE else View.VISIBLE
        use.isChecked = KbSkin.cached(this).layout == "custom"
        var text = Custom.prefs(this).getString(prefKey, "").orEmpty()
        if (text.isBlank() && !extra) text = TEMPLATES[0].second
        load(text)
        refresh()
    }

    private fun load(text: String) {
        rows = ArrayList(text.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(maxRows)
            .map { line -> ArrayList(line.split(Regex("\\s+")).take(14).map { KeyDef.parse(it) }) })
    }

    private fun asText() = rows.filter { it.isNotEmpty() }.joinToString("\n") { r -> r.joinToString(" ") { it.code() } }

    private fun snapshot() { history.add(asText()); if (history.size > 40) history.removeAt(0) }

    private fun save() {
        rows.removeAll { it.isEmpty() }
        Custom.prefs(this).edit().putString(prefKey, asText()).apply()
        if (!extra) { use.isChecked = true; KbSkin.setLocal(this, "layout", "custom") }
        refresh()
    }

    private fun refresh() {
        val have = rows.flatten().filter { it.type == ACTION }.map { it.value }
        val missing = listOf("space" to "Space", "back" to "Delete", "enter" to "Enter").filter { it.first !in have }.map { it.second }
        warn.text = if (extra || missing.isEmpty()) "Tap a key to change it. Drag to move it."
        else "No ${missing.joinToString(", ")} key, so the keyboard adds a bottom row."
        board.requestLayout(); board.invalidate()
    }

    private fun edit(row: Int, index: Int, fresh: Boolean) {
        val k = if (fresh) KeyDef(LETTER, "", "", 1f) else rows[row][index]
        val pad = (16 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, 0) }
        fun field(hintText: String, v: String) = EditText(this).apply { hint = hintText; setText(v) }
        val type = Spinner(this).apply {
            adapter = ArrayAdapter(this@LayoutEditorActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Letter or symbol", "Saved text", "Action"))
            setSelection(k.type)
        }
        val label = field("On the key", if (k.type == ACTION) "" else k.label)
        val hold = field("Letters shown when held (optional)", if (k.type == LETTER) k.value else "")
        val saved = field("Text it types", if (k.type == SAVED) k.value else "")
        val action = Spinner(this).apply {
            adapter = ArrayAdapter(this@LayoutEditorActivity, android.R.layout.simple_spinner_dropdown_item, ACTIONS.map { it.second })
            setSelection(ACTIONS.indexOfFirst { it.first == k.value }.coerceAtLeast(0))
        }
        val widthLabel = TextView(this)
        var width = k.width
        val widthBar = SeekBar(this).apply {
            max = 38
            progress = ((width - 0.5f) / 0.25f).roundToInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, fromUser: Boolean) { if (fromUser) width = 0.5f + v * 0.25f; widthLabel.text = "Width $width" }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        widthLabel.text = "Width $width"
        listOf(type, label, hold, saved, action, widthLabel, widthBar).forEach { box.addView(it) }
        fun visible(t: Int) {
            label.visibility = if (t != ACTION) View.VISIBLE else View.GONE
            hold.visibility = if (t == LETTER) View.VISIBLE else View.GONE
            saved.visibility = if (t == SAVED) View.VISIBLE else View.GONE
            action.visibility = if (t == ACTION) View.VISIBLE else View.GONE
        }
        visible(k.type)
        type.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) = visible(position)
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        val dialog = AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("OK") { _, _ ->
                val t = type.selectedItemPosition
                val l = label.text.toString().filter { !it.isWhitespace() }
                val v = when (t) {
                    ACTION -> ACTIONS[action.selectedItemPosition].first
                    SAVED -> saved.text.toString().take(300)
                    else -> hold.text.toString().filter { !it.isWhitespace() }
                }
                if ((t == LETTER && l.isEmpty()) || (t == SAVED && v.isEmpty())) return@setPositiveButton
                snapshot()
                val new = KeyDef(t, l, v, width)
                if (fresh) rows[row].add(new) else rows[row][index] = new
                save()
            }
            .setNegativeButton("Cancel", null)
        if (!fresh) dialog.setNeutralButton("Delete key") { _, _ -> snapshot(); rows[row].removeAt(index); save() }
        dialog.show()
    }

    /** The keys as drawn. The "+" at the end of a row adds one. */
    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    private inner class Board(ctx: Context) : View(ctx) {
        private val d = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private val rowH = 56 * d
        private var from: Pair<Int, Int>? = null
        private var x0 = 0f
        private var y0 = 0f
        private var x = 0f
        private var y = 0f
        private var dragging = false

        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (rowH * (rows.size + 1)).toInt())

        /** Rectangles for each row; the last one of each is the "+". */
        private fun rects(): List<List<RectF>> = rows.mapIndexed { ri, r ->
            val plus = if (r.size < 14) 0.7f else 0f
            val total = r.sumOf { it.width.toDouble() }.toFloat() + plus
            var at = 0f
            val out = r.map { k -> val w = width * k.width / total; RectF(at, ri * rowH, at + w, (ri + 1) * rowH).also { at += w } }
            if (plus > 0f) out + RectF(at, ri * rowH, width.toFloat(), (ri + 1) * rowH) else out
        }

        private fun binTop() = rows.size * rowH

        override fun onDraw(c: Canvas) {
            val dark = resources.configuration.uiMode and 0x30 == 0x20
            val ink = if (dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
            val key = if (dark) 0xFF3A3F47.toInt() else 0xFFDDDDDD.toInt()
            val all = rects()
            fun tile(r: RectF, text: String, fill: Int, dim: Boolean) {
                paint.color = fill
                val inner = RectF(r.left + 2 * d, r.top + 3 * d, r.right - 2 * d, r.bottom - 3 * d)
                c.drawRoundRect(inner, 4 * d, 4 * d, paint)
                paint.color = ink; paint.alpha = if (dim) 100 else 255
                paint.textSize = 14 * d
                val wide = paint.measureText(text)
                if (wide > inner.width() - 4 * d) paint.textSize *= maxOf(0.55f, (inner.width() - 4 * d) / wide)
                c.drawText(text, r.centerX(), r.centerY() - (paint.ascent() + paint.descent()) / 2, paint)
                paint.alpha = 255
            }
            all.forEachIndexed { ri, rs ->
                rs.forEachIndexed { i, r ->
                    val k = rows[ri].getOrNull(i)
                    if (k == null) tile(r, "+", 0x22888888, false)
                    else tile(r, k.shown, if (dragging && from == ri to i) 0x22888888 else key, k.type == ACTION && k.value == "gap")
                }
            }
            val f = from
            if (dragging && f != null) {
                val bin = RectF(0f, binTop(), width.toFloat(), binTop() + rowH)
                tile(bin, "Drop here to delete", if (y >= binTop()) 0x88D32F2F.toInt() else 0x33D32F2F, false)
                val src = all[f.first][f.second]
                val ghost = RectF(x - src.width() / 2, y - rowH, x + src.width() / 2, y)
                tile(ghost, rows[f.first][f.second].shown, 0xCC3D7BFF.toInt(), false)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            x = e.x; y = e.y
            val hit = rects().withIndex().firstNotNullOfOrNull { (ri, rs) -> rs.indexOfFirst { it.contains(e.x, e.y) }.takeIf { it >= 0 }?.let { ri to it } }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { from = hit; x0 = x; y0 = y; dragging = false }
                MotionEvent.ACTION_MOVE -> {
                    val f = from
                    if (!dragging && f != null && f.second < rows[f.first].size && (abs(x - x0) > 10 * d || abs(y - y0) > 10 * d)) {
                        dragging = true
                        parent.requestDisallowInterceptTouchEvent(true)
                    }
                    invalidate()
                }
                MotionEvent.ACTION_UP -> {
                    val f = from
                    if (f != null && dragging) drop(f)
                    else if (f != null && f == hit) edit(f.first, f.second, f.second >= rows[f.first].size)
                    from = null; dragging = false; invalidate()
                }
                MotionEvent.ACTION_CANCEL -> { from = null; dragging = false; invalidate() }
            }
            return true
        }

        private fun drop(f: Pair<Int, Int>) {
            snapshot()
            val source = rows[f.first]
            if (y >= binTop()) { source.removeAt(f.second); save(); return }
            val ri = (y / rowH).toInt().coerceIn(0, rows.size - 1)
            val target = rows[ri]
            if (target !== source && target.size >= 14) return
            // Before the first key whose middle is right of the finger.
            var at = rects()[ri].take(target.size).indexOfFirst { it.centerX() > x }.let { if (it < 0) target.size else it }
            val k = source.removeAt(f.second)
            if (target === source && f.second < at) at--
            target.add(at.coerceIn(0, target.size), k)
            save()
        }
    }
}
