package dev.retrodesk.keyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Saved pieces of text. {date}, {time} and {clip} are filled in when typed; {cursor} is where the cursor ends up. */
object Snippets {
    class Snippet(val name: String, val text: String)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("snippets", Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Snippet> = runCatching {
        val a = JSONArray(prefs(ctx).getString("items", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Snippet(it.getString("n"), it.getString("t")) }
    }.getOrDefault(emptyList())

    fun save(ctx: Context, list: List<Snippet>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("n", it.name).put("t", it.text)) }
        prefs(ctx).edit().putString("items", a.toString()).apply()
    }

    /** The text before and after the cursor. */
    fun fill(text: String, clip: String): Pair<String, String> {
        val now = java.util.Date()
        val t = text
            .replace("{date}", java.text.DateFormat.getDateInstance().format(now))
            .replace("{time}", java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(now))
            .replace("{clip}", clip)
        val at = t.indexOf("{cursor}")
        return if (at < 0) t to "" else t.substring(0, at) to t.substring(at + 8)
    }
}
