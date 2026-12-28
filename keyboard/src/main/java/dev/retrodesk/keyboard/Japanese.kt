package dev.retrodesk.keyboard

import java.io.DataInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Kana to kanji, using a trimmed copy of Mozc's open source dictionary (assets/ja_LICENSE.txt).
 * A sentence is split into words by the cheapest path through them: each word has a cost, and so does
 * each pair of neighbouring word kinds.
 */
class KanaKanji(dict: InputStream, conn: InputStream) {
    private val readings: Array<String>
    /** Entries of reading i are first[i] until first[i + 1]. */
    private val first: IntArray
    private val left: ShortArray
    private val right: ShortArray
    private val cost: ShortArray
    private val surface: Array<String>
    private val matrix: ShortArray
    private val size: Int

    /** A candidate: [text] replaces the first [used] kana. */
    class Candidate(val text: String, val used: Int)

    init {
        val d = DataInputStream(GZIPInputStream(dict, 65536).buffered(65536))
        val count = d.readInt(); val entries = d.readInt()
        var buf = CharArray(32)
        fun str(len: Int): String {
            if (len > buf.size) buf = CharArray(len)
            for (i in 0 until len) buf[i] = d.readChar()
            return String(buf, 0, len)
        }
        readings = Array(count) { "" }
        first = IntArray(count + 1)
        left = ShortArray(entries); right = ShortArray(entries); cost = ShortArray(entries)
        val words = Array(entries) { "" }
        var e = 0
        for (i in 0 until count) {
            val r = str(d.readUnsignedByte())
            readings[i] = r
            first[i] = e
            repeat(d.readUnsignedByte()) {
                left[e] = d.readShort(); right[e] = d.readShort(); cost[e] = d.readShort()
                words[e] = when (val n = d.readUnsignedByte()) { 0 -> r; 255 -> katakana(r); else -> str(n) }
                e++
            }
        }
        first[count] = e
        surface = words
        d.close()
        val m = DataInputStream(GZIPInputStream(conn, 65536))
        size = m.readInt()
        val bytes = ByteArray(size * size * 2)
        m.readFully(bytes)
        matrix = ShortArray(size * size) { ((bytes[it * 2].toInt() shl 8) or (bytes[it * 2 + 1].toInt() and 255)).toShort() }
        m.close()
    }

    private fun find(r: String): Int = readings.binarySearch(r)

    private class Node(val start: Int, val end: Int, val left: Int, val right: Int, val cost: Int, val text: String) {
        var total = Int.MAX_VALUE
        var back: Node? = null
    }

    /** The most likely way to write all of [kana]. */
    fun sentence(kana: String): String {
        val n = kana.length
        if (n == 0) return ""
        val ending = Array(n + 1) { ArrayList<Node>() }
        ending[0].add(Node(0, 0, 0, 0, 0, "").also { it.total = 0 })
        for (start in 0 until n) {
            if (ending[start].isEmpty()) continue
            val here = ArrayList<Node>()
            for (end in start + 1..minOf(n, start + 12)) {
                val i = find(kana.substring(start, end))
                if (i >= 0) for (e in first[i] until first[i + 1]) here.add(Node(start, end, left[e].toInt(), right[e].toInt(), cost[e].toInt(), surface[e]))
            }
            // Something the dictionary lacks can still be passed through, at a price.
            here.add(Node(start, start + 1, UNKNOWN, UNKNOWN, 12000, kana.substring(start, start + 1)))
            for (node in here) {
                for (p in ending[start]) {
                    val t = p.total + matrix[p.right * size + node.left] + node.cost
                    if (t < node.total) { node.total = t; node.back = p }
                }
                ending[node.end].add(node)
            }
        }
        var best: Node? = null
        var score = Int.MAX_VALUE
        for (p in ending[n]) {
            val t = p.total + matrix[p.right * size]
            if (t < score) { score = t; best = p }
        }
        val out = ArrayList<String>()
        var at = best
        while (at != null) { out.add(at.text); at = at.back }
        out.reverse()
        return out.joinToString("")
    }

    /** The written forms of reading [i], cheapest first. */
    private fun distinct(i: Int): List<Int> = (first[i] until first[i + 1]).sortedBy { cost[it] }.distinctBy { surface[it] }

    /** Longer words that start with [kana], cheapest first. */
    private fun predict(kana: String, max: Int): List<String> {
        if (kana.length < 2) return emptyList()
        var i = find(kana)
        i = if (i >= 0) i + 1 else -i - 1
        val found = ArrayList<Int>()
        var seen = 0
        while (i < readings.size && seen < 1500 && readings[i].startsWith(kana)) {
            for (e in first[i] until first[i + 1]) found.add(e)
            i++; seen++
        }
        return found.sortedBy { cost[it] }.take(max).map { surface[it] }
    }

    /** What the strip offers for [kana], best first. */
    fun candidates(kana: String, limit: Int = 60): List<Candidate> {
        val out = LinkedHashMap<String, Candidate>()
        fun add(t: String, used: Int) { if (t.isNotEmpty() && t !in out) out[t] = Candidate(t, used) }
        val n = kana.length
        add(sentence(kana), n)
        find(kana).let { i -> if (i >= 0) distinct(i).take(8).forEach { add(surface[it], n) } }
        predict(kana, 4).forEach { add(it, n) }
        add(kana, n)
        add(katakana(kana), n)
        find(kana).let { i -> if (i >= 0) distinct(i).drop(8).forEach { add(surface[it], n) } }
        // Shorter beginnings, so a long run can be converted a word at a time.
        for (len in minOf(n - 1, 12) downTo 1) {
            val i = find(kana.substring(0, len))
            if (i >= 0) distinct(i).take(if (len == 1) 20 else 5).forEach { add(surface[it], len) }
        }
        return out.values.take(limit)
    }

    companion object {
        /** A general noun, standing in for words that are not in the dictionary. */
        private const val UNKNOWN = 1851

        fun katakana(s: String): String = String(CharArray(s.length) { val c = s[it]; if (c in 'ぁ'..'ゖ') c + 0x60 else c })
    }
}

/** The flick board's keys and the small/voiced mark key. */
object Kana {
    /** Centre, left, up, right, down; a space means nothing that way. */
    val FLICK = mapOf(
        "あ" to "あいうえお", "か" to "かきくけこ", "さ" to "さしすせそ",
        "た" to "たちつてと", "な" to "なにぬねの", "は" to "はひふへほ",
        "ま" to "まみむめも", "や" to "や「ゆ」よ", "ら" to "らりるれろ",
        "わ" to "わをんー〜", "、" to "、。？！…",
    )

    private val CYCLES = listOf(
        "あぁ", "いぃ", "うぅゔ", "えぇ", "おぉ", "かが", "きぎ", "くぐ", "けげ", "こご", "さざ", "しじ", "すず", "せぜ", "そぞ",
        "ただ", "ちぢ", "つっづ", "てで", "とど", "はばぱ", "ひびぴ", "ふぶぷ", "へべぺ", "ほぼぽ", "やゃ", "ゆゅ", "よょ", "わゎ",
    )

    /** The next small or voiced form of [c], or [c] itself if it has none. */
    fun mark(c: Char): Char {
        val set = CYCLES.firstOrNull { c in it } ?: return c
        return set[(set.indexOf(c) + 1) % set.length]
    }
}
