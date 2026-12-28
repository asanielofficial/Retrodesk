package dev.retrodesk.keyboard

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Paint
import org.json.JSONArray
import org.json.JSONObject

/** Word list, learned words, suggestions and auto-correct. */
class Dict(ctx: Context, val lang: String = "en") {
    private val suffix = if (lang == "es") "_es" else ""
    @Volatile private var speller: Speller? = null
    @Volatile private var ready = false
    private val words = ArrayList<String>()
    private val rank = HashMap<String, Int>()
    private val sp = ctx.getSharedPreferences("learn$suffix", Context.MODE_PRIVATE)
    private val learned = HashMap<String, Int>()

    init {
        (sp.getString("w", "") ?: "").lines().forEach { l ->
            val i = l.lastIndexOf(':')
            if (i > 0) l.substring(i + 1).toIntOrNull()?.let { learned[l.substring(0, i)] = it }
        }
        Thread {
            val tmp = ArrayList<String>(26000)
            runCatching { ctx.assets.open("words$suffix.txt").bufferedReader().useLines { s -> s.forEach { if (it.isNotEmpty()) tmp.add(it) } } }
            synchronized(this) {
                words.addAll(tmp)
                tmp.forEachIndexed { i, w -> if (!rank.containsKey(w)) rank[w] = i }
            }
            speller = Speller(tmp, lang == "es")
            ready = true
        }.start()
    }

    // ---- Your own words and shortcuts (from Control Panel) ---------------------------------
    @Volatile private var shortcuts: Map<String, String> = emptyMap()
    @Volatile private var mine: List<String> = emptyList()
    private var mineSig: String? = null

    /** Lines of "word", or "shortcut = what it expands to". */
    @Synchronized fun setCustom(text: String) {
        if (text == mineSig) return
        mineSig = text
        val sc = HashMap<String, String>(); val ws = ArrayList<String>()
        text.lines().forEach { l ->
            val i = l.indexOf('=')
            if (i > 0) { val k = l.substring(0, i).trim().lowercase(); val v = l.substring(i + 1).trim(); if (k.isNotEmpty() && v.isNotEmpty()) sc[k] = v }
            else if (l.isNotBlank()) ws.add(l.trim())
        }
        shortcuts = sc; mine = ws
    }

    fun expansion(w: String): String? = shortcuts[w.lowercase()]

    @Synchronized fun known(w: String): Boolean {
        val l = w.lowercase()
        return rank.containsKey(l) || (learned[l] ?: 0) >= 2 || shortcuts.containsKey(l) || mine.any { it.equals(w, true) }
    }

    /** Counts a word the user typed. Two uses make it known. */
    @Synchronized fun learn(w: String, now: Boolean = false) {
        val l = w.lowercase()
        if (l.length < 2 || rank.containsKey(l)) return
        learned[l] = if (now) 2 else (learned[l] ?: 0) + 1
        if (learned.size > 3000) learned.keys.take(500).forEach { learned.remove(it) }
        sp.edit().putString("w", learned.entries.joinToString("\n") { it.key + ":" + it.value }).apply()
    }

    @Synchronized fun forgetAll() { learned.clear(); userPairs.clear(); sp.edit().clear().apply(); bsp.edit().clear().apply() }

    // ---- Context: which word tends to follow which ----------------------------------------
    private val seedPairs = HashMap<String, HashMap<String, Int>>()
    private val userPairs = HashMap<String, HashMap<String, Int>>()
    private val bsp = ctx.getSharedPreferences("pairs$suffix", Context.MODE_PRIVATE)
    private var pending = 0
    init { loadPairs(ctx) }

    private fun loadPairs(ctx: Context) {
        runCatching {
            ctx.assets.open("bigrams$suffix.txt").bufferedReader().useLines { ls ->
                ls.forEach { l ->
                    val p = l.trim().split(' ')
                    if (p.size >= 3 && p[0] == "~") {
                        for (i in 1 until p.size - 1) seedPairs.getOrPut(p[i]) { HashMap() }.let { m -> if (!m.containsKey(p[i + 1])) m[p[i + 1]] = 3 }
                    } else if (p.size >= 2) { val m = seedPairs.getOrPut(p[0]) { HashMap() }; for (i in 1 until p.size) m[p[i]] = p.size - i }
                }
            }
        }
        (bsp.getString("p", "") ?: "").lines().forEach { l ->
            val a = l.split(' ')
            if (a.size == 3) a[2].toIntOrNull()?.let { userPairs.getOrPut(a[0]) { HashMap() }[a[1]] = it }
        }
    }

    private fun counts(prev: String): Map<String, Int> {
        val u = userPairs[prev]; val s = seedPairs[prev]
        if (u == null) return s ?: emptyMap()
        if (s == null) return u
        val m = HashMap(s); u.forEach { (k, v) -> m[k] = (m[k] ?: 0) + v * 2 }
        return m
    }

    /** Remembers that [next] followed [prev]. */
    @Synchronized fun notePair(prev: String, next: String) {
        val p = prev.lowercase(); val n = next.lowercase()
        if (p.isEmpty() || n.isEmpty() || p == n && p.length < 2) return
        val m = userPairs.getOrPut(p) { HashMap() }
        m[n] = (m[n] ?: 0) + 1
        if (userPairs.size > 2500) userPairs.keys.take(300).forEach { userPairs.remove(it) }
        if (++pending >= 12) flush()
    }

    @Synchronized fun flush() {
        if (pending == 0) return
        pending = 0
        val sb = StringBuilder()
        userPairs.forEach { (p, m) -> m.forEach { (n, c) -> sb.append(p).append(' ').append(n).append(' ').append(c).append('\n') } }
        bsp.edit().putString("p", sb.toString()).apply()
    }

    /** Words that most often follow [prev]. */
    @Synchronized fun next(prev: String): List<String> =
        counts(prev.lowercase()).entries.sortedByDescending { it.value }.take(3).map { it.key }

    /**
     * The typed text first, then your shortcut's expansion, then up to two completions: your words,
     * learned words, words that follow [prev], then the list by rank.
     */
    @Synchronized fun suggest(typed: String, prev: String = ""): List<String> {
        val lower = typed.lowercase()
        val out = ArrayList<String>(3)
        out.add(typed)
        shortcuts[lower]?.let { out.add(if (typed[0].isUpperCase()) it.replaceFirstChar { c -> c.uppercase() } else it) }
        fun add(w: String) {
            if (out.size >= 3 || w == lower || w.length <= lower.length || !w.startsWith(lower, true)) return
            val c = matchCase(typed, w)
            if (!out.contains(c)) out.add(c)
        }
        // What a mistyped word was probably meant to be comes first.
        if (lower.length >= 3 && (!known(lower) || speller?.accented(lower) != null))
            speller?.closest(lower, if (prev.isEmpty()) emptyMap() else counts(prev.lowercase()), mine.map { it.lowercase() })
                .orEmpty().let { near -> listOfNotNull(speller?.accented(lower) ?: near.firstOrNull()?.first) }
                .forEach { val c = matchCase(typed, it); if (out.size < 3 && c !in out) out.add(c) }
        mine.forEach { add(it.lowercase()) }
        for ((w, n) in learned) if (n >= 2) add(w)
        if (prev.isNotEmpty()) counts(prev.lowercase()).entries.sortedByDescending { it.value }.forEach { add(it.key) }
        if (ready) { var i = 0; while (i < words.size && out.size < 3) add(words[i++]) }
        return out
    }

    private fun resample(p: List<Float>, n: Int): FloatArray {
        val m = p.size / 2
        val out = FloatArray(n * 2)
        val cum = FloatArray(m)
        for (i in 1 until m) cum[i] = cum[i - 1] + Math.hypot((p[2 * i] - p[2 * i - 2]).toDouble(), (p[2 * i + 1] - p[2 * i - 1]).toDouble()).toFloat()
        val total = cum[m - 1]
        var j = 1
        for (i in 0 until n) {
            val t = if (n == 1) 0f else total * i / (n - 1)
            while (j < m - 1 && cum[j] < t) j++
            val seg = cum[j] - cum[j - 1]
            val f = if (seg <= 0f) 0f else ((t - cum[j - 1]) / seg).coerceIn(0f, 1f)
            out[2 * i] = p[2 * j - 2] + (p[2 * j] - p[2 * j - 2]) * f
            out[2 * i + 1] = p[2 * j - 1] + (p[2 * j + 1] - p[2 * j - 1]) * f
        }
        return out
    }

    /**
     * Words whose key-to-key path looks most like the swipe, best first. [path] is x,y pairs; [centers] gives each
     * letter key's centre; [kw] is a key's width. Words start and end near where the finger did, and common words win ties.
     */
    @Synchronized fun swipe(path: List<Float>, centers: Map<Char, Pair<Float, Float>>, kw: Float, prev: String = ""): List<String> {
        if (!ready || path.size < 6 || kw <= 0f) return emptyList()
        val n = 24
        val user = resample(path, n)
        val sx = path[0]; val sy = path[1]; val ex = path[path.size - 2]; val ey = path[path.size - 1]
        val r = kw * 1.6f
        fun near(ch: Char, x: Float, y: Float): Boolean {
            val c = centers[ch] ?: centers[speller?.fold(ch) ?: ch] ?: return false
            val dx = c.first - x; val dy = c.second - y
            return dx * dx + dy * dy <= r * r
        }
        val ctxWords = if (prev.isEmpty()) emptyMap() else counts(prev.lowercase())
        val best = ArrayList<Pair<Float, String>>()
        val pts = ArrayList<Float>(64)
        // The third-best score so far: a word that can't beat it needn't have its path measured.
        val top = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
        fun consider(w: String, i: Int) {
            if (w.length < 2 || !near(w[0], sx, sy) || !near(w[w.length - 1], ex, ey)) return
            val bonus = if ((ctxWords[w] ?: 0) > 0) 0.3f else 0f
            val prior = 0.1f * Math.log(1.0 + i).toFloat() - bonus
            if (prior >= top[2]) return
            pts.clear()
            var prevCh = ' '
            for (ch in w) {
                if (ch == prevCh || ch == '\'') continue
                prevCh = ch
                val c = centers[ch] ?: centers[speller?.fold(ch) ?: ch] ?: continue
                pts.add(c.first); pts.add(c.second)
            }
            if (pts.size < 4) return
            val ideal = resample(pts, n)
            var d = 0f
            val stop = (top[2] - prior) * n * kw
            for (k in 0 until n) {
                val dx = user[2 * k] - ideal[2 * k]; val dy = user[2 * k + 1] - ideal[2 * k + 1]
                d += kotlin.math.sqrt(dx * dx + dy * dy)
                if (d >= stop) return
            }
            val score = d / (n * kw) + prior
            // The same word can come from your own list and the dictionary; keep one, or it would fill two places.
            val same = best.indexOfFirst { it.second == w }
            if (same >= 0) { if (best[same].first <= score) return; best.removeAt(same) }
            var at = 0
            while (at < best.size && best[at].first <= score) at++
            best.add(at, score to w)
            if (best.size > 3) best.removeAt(3)
            if (best.size == 3) top[2] = best[2].first
        }
        mine.forEach { consider(it.lowercase(), 0) }
        for ((w, c) in learned) if (c >= 2) consider(w, 50)
        val limit = minOf(words.size, 20000)
        for (i in 0 until limit) consider(words[i], i)
        return best.map { it.second }
    }

    /** A near-certain fix for a word, or null. */
    @Synchronized fun correct(word: String, prev: String = ""): String? {
        val sp = speller ?: return null
        if (word.length < 2 || word.any { !it.isLetter() && it != '\'' }) return null
        // All capitals are left alone: usually an initialism.
        if (word.length > 1 && word.drop(1).any { it.isUpperCase() }) return null
        val lower = word.lowercase()
        if (shortcuts.containsKey(lower) || mine.any { it.equals(word, true) } || (learned[lower] ?: 0) >= 2) return null
        val context = if (prev.isEmpty()) emptyMap() else counts(prev.lowercase())
        val fix = sp.correction(lower, context, mine.map { it.lowercase() }) ?: return null
        // A capital may mean a name, so only the smallest slips are changed there.
        if (word[0].isUpperCase() && sp.accented(lower) == null && (lower.length < 4 || sp.distance(lower, fix, 2f) > 0.7f)) return null
        return matchCase(word, fix)
    }

    companion object {
        private val made = HashMap<String, Dict>()
        fun get(ctx: Context, lang: String = "en"): Dict = synchronized(made) { made.getOrPut(lang) { Dict(ctx.applicationContext, lang) } }

        fun matchCase(orig: String, cand: String): String = when {
            orig.length > 1 && orig.all { !it.isLetter() || it.isUpperCase() } -> cand.uppercase()
            orig.isNotEmpty() && orig[0].isUpperCase() -> cand.replaceFirstChar { it.uppercase() }
            else -> cand
        }
    }
}

/** Clipboard history: newest first, pinned items stay. Kept in memory only while Secure Mode is on. */
object Clips {
    class Clip(var text: String, var pinned: Boolean, val time: Long)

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
    fun replace(old: String, new: String) { items.firstOrNull { it.text == old }?.let { it.text = new; save() } }
    fun remove(text: String) { items.removeAll { it.text == text }; save() }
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
