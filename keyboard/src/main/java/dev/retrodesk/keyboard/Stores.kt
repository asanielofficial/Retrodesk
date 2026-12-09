package dev.retrodesk.keyboard

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Paint
import org.json.JSONArray
import org.json.JSONObject

/** Word list, learned words, suggestions and auto-correct. */
class Dict(ctx: Context) {
    @Volatile private var ready = false
    private val words = ArrayList<String>()
    private val rank = HashMap<String, Int>()
    private val sp = ctx.getSharedPreferences("learn", Context.MODE_PRIVATE)
    private val learned = HashMap<String, Int>()

    init {
        (sp.getString("w", "") ?: "").lines().forEach { l ->
            val i = l.lastIndexOf(':')
            if (i > 0) l.substring(i + 1).toIntOrNull()?.let { learned[l.substring(0, i)] = it }
        }
        Thread {
            val tmp = ArrayList<String>(26000)
            runCatching { ctx.assets.open("words.txt").bufferedReader().useLines { s -> s.forEach { if (it.isNotEmpty()) tmp.add(it) } } }
            synchronized(this) {
                words.addAll(tmp)
                tmp.forEachIndexed { i, w -> if (!rank.containsKey(w)) rank[w] = i }
            }
            ready = true
        }.start()
    }

    fun known(w: String): Boolean = rank.containsKey(w.lowercase()) || (learned[w.lowercase()] ?: 0) >= 2

    /** Counts a word the user typed. Two uses make it known. */
    fun learn(w: String, now: Boolean = false) {
        val l = w.lowercase()
        if (l.length < 2 || rank.containsKey(l)) return
        learned[l] = if (now) 2 else (learned[l] ?: 0) + 1
        if (learned.size > 3000) learned.keys.take(500).forEach { learned.remove(it) }
        sp.edit().putString("w", learned.entries.joinToString("\n") { it.key + ":" + it.value }).apply()
    }

    fun forgetAll() { learned.clear(); sp.edit().clear().apply() }

    /** The typed text first, then up to two completions, learned words ahead of the list. */
    fun suggest(typed: String): List<String> {
        val lower = typed.lowercase()
        val out = ArrayList<String>(3)
        out.add(typed)
        for ((w, n) in learned) { if (out.size >= 3) break; if (n >= 2 && w != lower && w.startsWith(lower)) out.add(matchCase(typed, w)) }
        if (ready) {
            var i = 0
            while (i < words.size && out.size < 3) {
                val w = words[i++]
                if (w.length > lower.length && w.startsWith(lower)) out.add(matchCase(typed, w))
            }
        }
        return out
    }

    /** A near-certain fix for a word that is not in the list, or null. */
    fun correct(word: String): String? {
        if (!ready || word.length < 3 || word[0].isUpperCase()) return null
        if (word.any { !it.isLetter() && it != '\'' }) return null
        val lower = word.lowercase()
        if (known(lower)) return null
        val first = lower[0]
        val limit = minOf(words.size, 18000)
        for (i in 0 until limit) {
            val w = words[i]
            if (w[0] != first || kotlin.math.abs(w.length - lower.length) > 1 || w.length < 3) continue
            if (editsOne(lower, w)) return matchCase(word, w)
        }
        return null
    }

    companion object {
        @Volatile private var inst: Dict? = null
        fun get(ctx: Context): Dict = inst ?: synchronized(this) { inst ?: Dict(ctx.applicationContext).also { inst = it } }

        fun matchCase(orig: String, cand: String): String = when {
            orig.length > 1 && orig.all { !it.isLetter() || it.isUpperCase() } -> cand.uppercase()
            orig.isNotEmpty() && orig[0].isUpperCase() -> cand.replaceFirstChar { it.uppercase() }
            else -> cand
        }

        private fun ins(shorter: String, longer: String): Boolean {
            var i = 0
            while (i < shorter.length && shorter[i] == longer[i]) i++
            return shorter.substring(i) == longer.substring(i + 1)
        }

        /** True when [a] and [b] differ by one substitution, insertion, deletion or swap of neighbours. */
        fun editsOne(a: String, b: String): Boolean {
            val la = a.length; val lb = b.length
            if (la == lb) {
                var i = 0
                while (i < la && a[i] == b[i]) i++
                if (i == la) return false
                if (a.substring(i + 1) == b.substring(i + 1)) return true
                return i + 1 < la && a[i] == b[i + 1] && a[i + 1] == b[i] && a.substring(i + 2) == b.substring(i + 2)
            }
            if (la + 1 == lb) return ins(a, b)
            if (lb + 1 == la) return ins(b, a)
            return false
        }
    }
}

/** Clipboard history: newest first, pinned items stay. Kept in memory only while Secure Mode is on. */
object Clips {
    class Clip(val text: String, var pinned: Boolean, val time: Long)

    private val items = ArrayList<Clip>()
    private var sp: android.content.SharedPreferences? = null
    private var cm: ClipboardManager? = null
    private var listener: ClipboardManager.OnPrimaryClipChangedListener? = null
    var secure = false
    /** Set by the keyboard while a password field is focused. */
    var blocked = false

    fun visible(): List<Clip> = if (secure) emptyList() else items.toList()

    fun newest(maxAgeMs: Long): Clip? =
        if (secure) null else items.firstOrNull()?.takeIf { System.currentTimeMillis() - it.time < maxAgeMs }

    fun start(ctx: Context) {
        if (listener != null) return
        val prefs = ctx.getSharedPreferences("clips", Context.MODE_PRIVATE)
        sp = prefs
        items.clear()
        runCatching {
            val a = JSONArray(prefs.getString("items", "[]"))
            for (i in 0 until a.length()) { val o = a.getJSONObject(i); items.add(Clip(o.getString("t"), o.optBoolean("p"), o.optLong("m"))) }
        }
        val m = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm = m
        val l = ClipboardManager.OnPrimaryClipChangedListener { capture(ctx) }
        listener = l
        m.addPrimaryClipChangedListener(l)
    }

    fun stop() { listener?.let { cm?.removePrimaryClipChangedListener(it) }; listener = null }

    private fun capture(ctx: Context) {
        if (secure || blocked) return
        val clip = runCatching { cm?.primaryClip }.getOrNull() ?: return
        if (clip.itemCount == 0) return
        val sensitive = clip.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) ?: false
        if (sensitive) return
        val t = runCatching { clip.getItemAt(0).coerceToText(ctx).toString() }.getOrNull() ?: return
        if (t.isBlank() || t.length > 3000) return
        val old = items.indexOfFirst { it.text == t }
        val pinned = old >= 0 && items[old].pinned
        if (old >= 0) items.removeAt(old)
        items.add(0, Clip(t, pinned, System.currentTimeMillis()))
        while (items.size > 30) { val i = items.indexOfLast { !it.pinned }; if (i < 0) break; items.removeAt(i) }
        save()
    }

    fun togglePin(c: Clip) { c.pinned = !c.pinned; save() }
    fun clearUnpinned() { items.removeAll { !it.pinned }; save() }
    fun wipeMemory() { items.clear() }

    private fun save() {
        if (secure) return
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("t", it.text).put("p", it.pinned).put("m", it.time)) }
        sp?.edit()?.putString("items", a.toString())?.apply()
    }
}

/** Emoji by category, built from code point ranges and filtered to what this phone's font can draw. */
object Emoji {
    class Cat(val icon: String, val list: List<String>)

    private var built: List<Cat>? = null
    private var sp: android.content.SharedPreferences? = null
    val recents = ArrayList<String>()

    fun recentsInit(ctx: Context) {
        if (sp != null) return
        val p = ctx.getSharedPreferences("emoji", Context.MODE_PRIVATE)
        sp = p
        recents.clear()
        recents.addAll((p.getString("r", "") ?: "").split('\n').filter { it.isNotEmpty() })
    }

    fun used(e: String) {
        recents.remove(e); recents.add(0, e)
        while (recents.size > 32) recents.removeAt(recents.size - 1)
        sp?.edit()?.putString("r", recents.joinToString("\n"))?.apply()
    }

    fun cats(): List<Cat> = built ?: build().also { built = it }

    private fun build(): List<Cat> {
        val paint = Paint()
        fun range(vararg r: Pair<Int, Int>): List<String> {
            val out = ArrayList<String>()
            for ((a, b) in r) for (cp in a..b) {
                val s = String(Character.toChars(cp))
                if (paint.hasGlyph(s)) out.add(s)
            }
            return out
        }
        fun extra(vararg cps: Int): List<String> = cps.map { String(Character.toChars(it)) + "️" }.filter { paint.hasGlyph(it) }
        return listOf(
            Cat("😀", range(0x1F600 to 0x1F64F, 0x1F910 to 0x1F93A, 0x1F970 to 0x1F97A, 0x1F9D0 to 0x1F9D0)),
            Cat("👍", range(0x1F446 to 0x1F450, 0x1F466 to 0x1F46F, 0x1F471 to 0x1F47F, 0x1F4AA to 0x1F4AA, 0x270A to 0x270D, 0x1F9D1 to 0x1F9DF)),
            Cat("🐻", range(0x1F400 to 0x1F43E, 0x1F980 to 0x1F9AE, 0x1F330 to 0x1F344)),
            Cat("🍔", range(0x1F345 to 0x1F37F, 0x1F32D to 0x1F32F, 0x1F950 to 0x1F96B)),
            Cat("⚽", extra(0x26BD, 0x26BE) + range(0x1F3A0 to 0x1F3CA, 0x1F947 to 0x1F94F)),
            Cat("✈️", range(0x1F680 to 0x1F6C5, 0x1F30D to 0x1F320, 0x1F3E0 to 0x1F3F0)),
            Cat("💡", range(0x1F4A1 to 0x1F4FC, 0x1F50B to 0x1F52E)),
            Cat("❤️", extra(0x2764, 0x2705, 0x274C, 0x2757, 0x2753, 0x2B50, 0x2728) + range(0x1F493 to 0x1F49F, 0x1F525 to 0x1F525, 0x1F4A5 to 0x1F4AF)),
        ).filter { it.list.isNotEmpty() }
    }
}
