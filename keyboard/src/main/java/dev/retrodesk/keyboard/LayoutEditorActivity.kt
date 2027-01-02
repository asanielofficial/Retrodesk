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

/** Actions drawn with an icon rather than a word. */
private val ACTION_ICONS = mapOf(
    "shift" to "shift", "back" to "back", "enter" to "enter", "emoji" to "smile", "clip" to "clip", "tools" to "kit",
    "settings" to "gear", "edit" to "edit", "gif" to "gif", "sticker" to "sticker", "image" to "image",
    "left" to "left", "right" to "right", "up" to "up", "down" to "down",
)

/** A picture of the keyboard: drag keys around it, drag new ones up from the tray, tap to change. */
class LayoutEditorActivity : Activity() {
    private var extra = false
    private var rows = ArrayList<ArrayList<KeyDef>>()
    private val history = ArrayList<String>()
    private val future = ArrayList<String>()
    /** The key the buttons under the board act on. */
    private var selected: KeyDef? = null
    private lateinit var board: Board
    private lateinit var use: CheckBox
    private lateinit var warn: TextView
    private lateinit var tabs: List<Button>
    private lateinit var keyButtons: List<Button>
    private lateinit var undo: Button
    private lateinit var redo: Button

    private val maxRows get() = if (extra) 1 else 6
    private val prefKey get() = if (extra) "extrarow" else "layout"

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val pad = (8 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, 0, pad, 0); fitsSystemWindows = true }
        fun bar(vararg b: View) = LinearLayout(this).also { row -> b.forEach { row.addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)) } }
        fun button(s: String, on: () -> Unit) = Button(this).apply { text = s; setAllCaps(false); minWidth = 0; minimumWidth = 0; setOnClickListener { on() } }

        tabs = listOf(button("Letters") { show(false) }, button("Extra row") { show(true) })
        undo = button("Undo") { step(history, future) }
        redo = button("Redo") { step(future, history) }
        val templates = button("Templates") {
            if (extra) change { load("@ # {tab} {left} {right} {copy} {paste}") }
            else AlertDialog.Builder(this).setTitle("Start from")
                .setItems(TEMPLATES.map { it.first }.toTypedArray()) { _, i -> change { load(TEMPLATES[i].second) } }
                .show()
        }
        column.addView(bar(tabs[0], tabs[1], templates))
        use = CheckBox(this).apply {
            text = "Use this layout"
            setOnClickListener { KbSkin.setLocal(this@LayoutEditorActivity, "layout", if (isChecked) "custom" else "qwerty") }
        }
        column.addView(bar(use, undo, redo))
        board = Board(this)
        column.addView(board, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        keyButtons = listOf(
            button("Narrower") { resize(-0.25f) },
            button("Wider") { resize(0.25f) },
            button("Copy") {
                val at = find(selected) ?: return@button
                if (rows[at.first].size < 14) change {
                    val twin = KeyDef.parse(rows[at.first][at.second].code())
                    rows[at.first].add(at.second + 1, twin); selected = twin
                }
            },
            button("Delete") { val at = find(selected) ?: return@button; change { rows[at.first].removeAt(at.second); selected = null } },
            button("Edit") { val at = find(selected) ?: return@button; edit(rows[at.first][at.second]) },
        )
        column.addView(bar(*keyButtons.toTypedArray()))
        warn = TextView(this).apply { textSize = 12f; alpha = 0.7f }
        column.addView(warn)
        setContentView(column)
        show(false)
    }

    private fun show(extraRow: Boolean) {
        extra = extraRow
        history.clear(); future.clear()
        selected = null
        tabs[0].isEnabled = extra; tabs[1].isEnabled = !extra
        use.visibility = if (extra) View.INVISIBLE else View.VISIBLE
        use.isChecked = KbSkin.cached(this).layout == "custom"
        var text = Custom.prefs(this).getString(prefKey, "").orEmpty()
        if (text.isBlank() && !extra) text = TEMPLATES[0].second
        load(text)
        refresh()
    }

    private fun load(text: String) {
        selected = null
        rows = ArrayList(text.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(maxRows)
            .map { line -> ArrayList(line.split(Regex("\\s+")).take(14).map { KeyDef.parse(it) }) })
    }

    private fun asText() = rows.filter { it.isNotEmpty() }.joinToString("\n") { r -> r.joinToString(" ") { it.code() } }

    /** Every edit goes through here, so it can be undone. */
    private fun change(edit: () -> Unit) {
        history.add(asText()); if (history.size > 60) history.removeAt(0)
        future.clear()
        edit()
        save()
    }

    private fun step(from: ArrayList<String>, to: ArrayList<String>) {
        if (from.isEmpty()) return
        to.add(asText())
        load(from.removeAt(from.size - 1))
        save()
    }

    private fun save() {
        rows.removeAll { it.isEmpty() }
        Custom.prefs(this).edit().putString(prefKey, asText()).apply()
        if (!extra) { use.isChecked = true; KbSkin.setLocal(this, "layout", "custom") }
        refresh()
    }

    private fun find(k: KeyDef?): Pair<Int, Int>? {
        rows.forEachIndexed { ri, r -> r.forEachIndexed { i, key -> if (key === k) return ri to i } }
        return null
    }

    private fun resize(by: Float) {
        val at = find(selected) ?: return
        val k = rows[at.first][at.second]
        change { k.width = (k.width + by).coerceIn(0.5f, 10f) }
    }

    private fun refresh() {
        val have = rows.flatten().filter { it.type == ACTION }.map { it.value }
        val missing = listOf("space" to "Space", "back" to "Delete", "enter" to "Enter").filter { it.first !in have }.map { it.second }
        warn.text = if (extra || missing.isEmpty()) "Drag keys to move them. Drag new ones up from the tray. Tap twice to edit."
        else "No ${missing.joinToString(", ")} key, so the keyboard adds a bottom row."
        keyButtons.forEach { it.isEnabled = find(selected) != null }
        undo.isEnabled = history.isNotEmpty(); redo.isEnabled = future.isNotEmpty()
        board.invalidate()
    }

    /** Puts [k] into a row at [index]; a row number past the end starts a new row. */
    private fun place(k: KeyDef, row: Int, index: Int) {
        if (row >= rows.size) { if (rows.size < maxRows) rows.add(arrayListOf(k)) else rows.last().add(k) }
        else if (rows[row].size < 14) rows[row].add(index.coerceIn(0, rows[row].size), k)
        selected = k
    }

    private fun edit(k: KeyDef, onDone: (() -> Unit)? = null) {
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
        listOf(type, label, hold, saved, action).forEach { box.addView(it) }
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
        AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("OK") { _, _ ->
                val t = type.selectedItemPosition
                val l = label.text.toString().filter { !it.isWhitespace() }
                val v = when (t) {
                    ACTION -> ACTIONS[action.selectedItemPosition].first
                    SAVED -> saved.text.toString().take(300)
                    else -> hold.text.toString().filter { !it.isWhitespace() }
                }
                if ((t == LETTER && l.isEmpty()) || (t == SAVED && v.isEmpty())) return@setPositiveButton
                val apply = { k.type = t; k.label = l; k.value = v }
                if (onDone == null) change { apply() } else { apply(); onDone() }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** The keys as the keyboard draws them, a strip for a new row, and a tray of keys to add. */
    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    private inner class Board(ctx: Context) : View(ctx) {
        private val d = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private val painter = KeyPainter()
        private val icons = IconPainter(ctx)
        private val skin = KbSkin.cached(ctx)
        private val tray = listOf("" to "Letter", "=" to "Text") + ACTIONS
        private val trayCols = 7
        private val trayRows get() = (tray.size + trayCols - 1) / trayCols
        /** The key being held: from the board, or a new one from the tray. */
        private var held: KeyDef? = null
        private var fromTray = false
        private var x0 = 0f
        private var y0 = 0f
        private var x = 0f
        private var y = 0f
        private var dragging = false

        private val trayH get() = minOf(34 * d * trayRows, height * 0.42f)
        private val trayTop get() = height - trayH
        /** Height of one key row, leaving one spare for starting a new row. */
        private val rowH get() = minOf(56 * d, trayTop / (maxRows.coerceAtMost(rows.size + 1) + 0.2f))

        private fun rects(): List<List<RectF>> = rows.mapIndexed { ri, r ->
            val total = r.sumOf { it.width.toDouble() }.toFloat()
            var at = 0f
            r.map { k -> val w = width * k.width / total; RectF(at, ri * rowH, at + w, (ri + 1) * rowH).also { at += w } }
        }

        private fun trayRect(i: Int): RectF {
            val w = width / trayCols.toFloat(); val h = trayH / trayRows
            val left = (i % trayCols) * w; val top = trayTop + (i / trayCols) * h
            return RectF(left, top, left + w, top + h)
        }

        private fun trayKey(i: Int): KeyDef = when (i) {
            0 -> KeyDef(LETTER, "?", "", 1f)
            1 -> KeyDef(SAVED, "text", "text", 1.5f)
            else -> KeyDef(ACTION, "", tray[i].first, if (tray[i].first == "space") 4f else 1f)
        }

        private fun words(c: Canvas, t: String, r: RectF, colour: Int, size: Float) {
            paint.style = Paint.Style.FILL; paint.color = colour; paint.textSize = size
            val wide = paint.measureText(t)
            if (wide > r.width() - 6 * d) paint.textSize *= maxOf(0.5f, (r.width() - 6 * d) / wide)
            c.drawText(t, r.centerX(), r.centerY() - (paint.ascent() + paint.descent()) / 2, paint)
        }

        private fun key(c: Canvas, k: KeyDef, r: RectF, marked: Boolean, faint: Boolean) {
            val inner = RectF(r.left + 2 * d, r.top + 2 * d, r.right - 2 * d, r.bottom - 2 * d)
            if (faint || (k.type == ACTION && k.value == "gap")) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = d; paint.color = skin.c("muted")
                c.drawRect(inner, paint)
                if (!faint) words(c, "Gap", inner, skin.c("muted"), 12 * d)
                return
            }
            painter.key(c, inner, skin, d, pressed = false, on = marked)
            val ink = if (marked) skin.c("selectionText") else skin.c("text")
            val icon = if (k.type == ACTION) ACTION_ICONS[k.value] else null
            if (icon != null) icons.draw(c, icon, inner.centerX(), inner.centerY(), minOf(inner.width(), inner.height()) * 0.24f, ink, false, false)
            else if (k.type == ACTION && k.value == "space") {
                paint.style = Paint.Style.FILL; paint.color = skin.c("muted")
                c.drawRect(inner.centerX() - inner.width() * 0.2f, inner.centerY() - d, inner.centerX() + inner.width() * 0.2f, inner.centerY() + d, paint)
            } else words(c, k.shown, inner, ink, minOf(18 * d, inner.height() * 0.45f))
        }

        override fun onDraw(c: Canvas) {
            c.drawColor(skin.cOr("kbBack", "face"))
            val all = rects()
            all.forEachIndexed { ri, rs ->
                rs.forEachIndexed { i, r ->
                    val k = rows[ri][i]
                    key(c, k, r, marked = k === selected, faint = dragging && k === held)
                }
            }
            if (rows.size < maxRows) {
                val zone = RectF(4 * d, rows.size * rowH + 3 * d, width - 4 * d, (rows.size + 1) * rowH - 3 * d)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = d; paint.color = skin.c("muted")
                c.drawRect(zone, paint)
                words(c, "Drag a key here for a new row", zone, skin.c("muted"), 12 * d)
            }
            paint.style = Paint.Style.FILL; paint.color = skin.c("window")
            c.drawRect(0f, trayTop, width.toFloat(), height.toFloat(), paint)
            tray.forEachIndexed { i, entry ->
                val r = trayRect(i)
                val inner = RectF(r.left + 2 * d, r.top + 2 * d, r.right - 2 * d, r.bottom - 2 * d)
                painter.key(c, inner, skin, d, pressed = false, on = false)
                val icon = ACTION_ICONS[entry.first]
                if (icon != null) icons.draw(c, icon, r.centerX(), r.centerY(), minOf(r.width(), r.height()) * 0.24f, skin.c("text"), false, false)
                else words(c, entry.second, inner, skin.c("text"), 12 * d)
            }
            val k = held
            if (dragging && k != null) {
                val overTray = y >= trayTop
                if (!overTray) marker(c)
                val w = 52 * d
                val ghost = RectF(x - w / 2, y - rowH - 8 * d, x + w / 2, y - 8 * d)
                key(c, k, ghost, marked = true, faint = false)
                if (overTray && !fromTray) {
                    paint.style = Paint.Style.FILL; paint.color = 0x99D32F2F.toInt()
                    c.drawRect(0f, trayTop, width.toFloat(), height.toFloat(), paint)
                    words(c, "Drop to delete", RectF(0f, trayTop, width.toFloat(), height.toFloat()), 0xFFFFFFFF.toInt(), 18 * d)
                }
            }
        }

        /** The row and position a key dropped here would take. */
        private fun target(): Pair<Int, Int> {
            val row = (y / rowH).toInt().coerceIn(0, rows.size)
            if (row >= rows.size) return rows.size to 0
            val at = rects()[row].indexOfFirst { it.centerX() > x }
            return row to if (at < 0) rows[row].size else at
        }

        private fun marker(c: Canvas) {
            val (row, at) = target()
            val rs = rects()
            paint.style = Paint.Style.FILL; paint.color = skin.c("selection")
            if (row >= rows.size) { c.drawRect(8 * d, row * rowH, width - 8 * d, row * rowH + 4 * d, paint); return }
            val mx = if (at < rs[row].size) rs[row][at].left else rs[row].last().right
            c.drawRect(mx - 2 * d, row * rowH, mx + 2 * d, (row + 1) * rowH, paint)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            x = e.x; y = e.y
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x0 = x; y0 = y; dragging = false
                    fromTray = y >= trayTop
                    held = if (fromTray) tray.indices.firstOrNull { trayRect(it).contains(x, y) }?.let { trayKey(it) }
                    else rects().withIndex().firstNotNullOfOrNull { (ri, rs) -> rs.indexOfFirst { it.contains(x, y) }.takeIf { it >= 0 }?.let { rows[ri][it] } }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && held != null && (abs(x - x0) > 10 * d || abs(y - y0) > 10 * d)) dragging = true
                    invalidate()
                }
                MotionEvent.ACTION_UP -> {
                    val k = held
                    if (k != null) { if (dragging) drop(k) else tap(k) }
                    else if (!fromTray) { selected = null; refresh() }
                    held = null; dragging = false; invalidate()
                }
                MotionEvent.ACTION_CANCEL -> { held = null; dragging = false; invalidate() }
            }
            return true
        }

        private fun tap(k: KeyDef) {
            if (fromTray) add(k, selected?.let { find(it) }?.let { it.first to it.second + 1 } ?: (maxOf(0, rows.size - 1) to 99))
            else if (selected === k) edit(k)
            else { selected = k; refresh() }
        }

        /** Adds a key from the tray; a letter or saved text is filled in first. */
        private fun add(k: KeyDef, at: Pair<Int, Int>) {
            if (k.type == ACTION) change { place(k, at.first, at.second) }
            else {
                if (k.label == "?") k.label = ""
                if (k.type == SAVED) { k.label = ""; k.value = "" }
                edit(k) { change { place(k, at.first, at.second) } }
            }
        }

        private fun drop(k: KeyDef) {
            if (y >= trayTop) {
                if (!fromTray) find(k)?.let { at -> change { rows[at.first].removeAt(at.second); selected = null } }
                return
            }
            val (row, index) = target()
            if (fromTray) { add(k, row to index); return }
            val from = find(k) ?: return
            val source = rows[from.first]
            val same = row == from.first
            if (!same && row < rows.size && rows[row].size >= 14) return
            if (row >= rows.size && (rows.size >= maxRows || source.size == 1)) return
            change {
                source.removeAt(from.second)
                place(k, row, if (same && from.second < index) index - 1 else index)
            }
        }
    }
}
