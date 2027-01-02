package dev.retrodesk.keyboard

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Adds and edits snippets. Opened with a "clip" extra, it edits that clipboard entry instead. */
class SnippetsActivity : Activity() {
    private lateinit var list: LinearLayout
    private val pad get() = (12 * resources.displayMetrics.density).toInt()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        column.addView(Button(this).apply { text = "New snippet"; setAllCaps(false); setOnClickListener { edit(-1) } })
        column.addView(TextView(this).apply { text = "{date}, {time}, {clip} and {cursor} are filled in as you use a snippet." })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(list)
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(column) })
        fill()
        intent.getStringExtra("clip")?.let { editClip(it) }
    }

    private fun fill() {
        list.removeAllViews()
        Snippets.all(this).forEachIndexed { i, s ->
            list.addView(Button(this).apply {
                text = s.name.ifEmpty { s.text.replace('\n', ' ').take(40) }
                setAllCaps(false)
                setOnClickListener { edit(i) }
            })
        }
    }

    private fun field(value: String, label: String, lines: Int) = EditText(this).apply {
        setText(value); hint = label
        if (lines > 1) { minLines = lines; maxLines = 8 } else setSingleLine()
    }

    /** [index] -1 makes a new one, starting from [start]. */
    private fun edit(index: Int, start: String = "") {
        val all = Snippets.all(this)
        val old = all.getOrNull(index)
        val name = field(old?.name ?: "", "Name (optional)", 1)
        val body = field(old?.text ?: start, "Text", 3)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, 0); addView(name); addView(body) }
        val dialog = AlertDialog.Builder(this).setView(box)
            .setPositiveButton("Save") { _, _ ->
                val made = Snippets.Snippet(name.text.toString().trim(), body.text.toString())
                if (made.text.isNotEmpty()) Snippets.save(this, if (old == null) all + made else all.mapIndexed { i, s -> if (i == index) made else s })
                fill()
            }
            .setNegativeButton("Cancel", null)
        if (old != null) dialog.setNeutralButton("Delete") { _, _ -> Snippets.save(this, all.filterIndexed { i, _ -> i != index }); fill() }
        dialog.show()
    }

    private fun editClip(clip: String) {
        val body = field(clip, "Text", 3)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, 0); addView(body) }
        AlertDialog.Builder(this).setTitle("Clipboard entry").setView(box)
            .setPositiveButton("Save") { _, _ -> Clips.replace(clip, body.text.toString()); finish() }
            .setNeutralButton("Delete") { _, _ -> Clips.remove(clip); finish() }
            .setNegativeButton("Make snippet") { _, _ -> edit(-1, body.text.toString()) }
            .show()
    }
}
