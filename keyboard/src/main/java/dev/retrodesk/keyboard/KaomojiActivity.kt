package dev.retrodesk.keyboard

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView

/** Adds and removes your own kaomoji. */
class KaomojiActivity : Activity() {
    private lateinit var list: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val pad = (12 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        val face = EditText(this).apply { hint = "Kaomoji"; setSingleLine() }
        val words = EditText(this).apply { hint = "Search words (optional)"; setSingleLine() }
        column.addView(face)
        column.addView(words)
        column.addView(Button(this).apply {
            text = "Add"
            setOnClickListener {
                Kaomoji.add(this@KaomojiActivity, face.text.toString(), words.text.toString())
                face.setText(""); words.setText(""); fill()
            }
        })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(list)
        column.addView(Button(this).apply { text = "Clear recents"; setAllCaps(false); setOnClickListener { Kaomoji.clearRecents(this@KaomojiActivity) } })
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(column) })
        fill()
    }

    private fun fill() {
        list.removeAllViews()
        Kaomoji.mine(this).forEach { (f, w) ->
            list.addView(Button(this).apply {
                text = "✕  $f" + if (w.isEmpty()) "" else "   $w"
                setAllCaps(false)
                setOnClickListener { Kaomoji.remove(this@KaomojiActivity, f); fill() }
            })
        }
    }
}
