package dev.retrodesk.keyboard

/**
 * Finds what a mistyped word was meant to be. A slip to a neighbouring key, a swapped pair, a missed
 * double letter or a missing accent cost less than other differences, and common words win.
 */
class Speller(private val words: List<String>, private val spanish: Boolean = false) {
    private val rank = HashMap<String, Int>(words.size * 2)
    private val folded = HashMap<String, String>()

    init {
        words.forEachIndexed { i, w ->
            if (w !in rank) rank[w] = i
            // The most common accented spelling of each plain form (the list is in order of use).
            if (spanish) { val plain = fold(w); if (plain != w && plain !in folded) folded[plain] = w }
        }
    }

    fun fold(c: Char): Char = when (c) { 'á' -> 'a'; 'é' -> 'e'; 'í' -> 'i'; 'ó' -> 'o'; 'ú', 'ü' -> 'u'; 'ñ' -> 'n'; else -> c }
    fun fold(s: String): String = String(CharArray(s.length) { fold(s[it]) })

    /** The accented spelling of [word], when that is clearly what is usually written. */
    fun accented(word: String): String? {
        if (!spanish || word.length < 3 || word != fold(word) || word in AMBIGUOUS) return null
        val best = folded[word] ?: return null
        val mine = rank[word] ?: return best
        return if ((rank[best] ?: return null) * 4 < mine) best else null
    }

    private fun near(a: Char, b: Char): Boolean {
        val p = KEYS[fold(a)] ?: return false
        val q = KEYS[fold(b)] ?: return false
        val dx = p.first - q.first
        val dy = p.second - q.second
        return dx * dx + dy * dy <= 1.4f
    }

    private fun swapCost(a: Char, b: Char): Float = when {
        a == b -> 0f
        fold(a) == fold(b) -> 0.15f
        near(a, b) -> 0.6f
        else -> 1.1f
    }

    /** Weighted edit distance from [typed] to [word], or more than [max] once it cannot be under it. */
    fun distance(typed: String, word: String, max: Float): Float {
        val n = typed.length; val m = word.length
        var two = FloatArray(m + 1)
        var one = FloatArray(m + 1) { it * 0.9f }
        var now = FloatArray(m + 1)
        for (i in 1..n) {
            val t = typed[i - 1]
            now[0] = i * 0.9f
            var low = now[0]
            for (j in 1..m) {
                val w = word[j - 1]
                var v = one[j - 1] + swapCost(t, w)
                // An extra letter typed; cheaper when it doubles the one before.
                val extra = if (i > 1 && typed[i - 2] == t) 0.5f else 0.9f
                if (one[j] + extra < v) v = one[j] + extra
                // A letter left out; apostrophes and double letters are the usual ones.
                val missing = if (w == '\'') 0.1f else if (j > 1 && word[j - 2] == w) 0.5f else 0.9f
                if (now[j - 1] + missing < v) v = now[j - 1] + missing
                if (i > 1 && j > 1 && t == word[j - 2] && typed[i - 2] == w && two[j - 2] + 0.6f < v) v = two[j - 2] + 0.6f
                now[j] = v
                if (v < low) low = v
            }
            if (low > max) return max + 1
            val spare = two; two = one; one = now; now = spare
        }
        return one[m]
    }

    /**
     * Likely meanings of [typed] (lower case), best first, with how far each is from what was typed.
     * [context] counts the words that tend to follow the one before.
     */
    fun closest(typed: String, context: Map<String, Int> = emptyMap(), extra: Collection<String> = emptyList()): List<Pair<String, Float>> {
        if (typed.length < 2) return emptyList()
        val max = when { typed.length <= 4 -> 1.0f; typed.length <= 7 -> 1.6f; else -> 2.1f }
        val found = ArrayList<Triple<String, Float, Float>>()
        fun consider(w: String, r: Int) {
            if (w.length < 2 || kotlin.math.abs(w.length - typed.length) > 2 || w == typed) return
            // The first letter is rarely wrong unless it is a neighbour or swapped with the second.
            val a = typed[0]; val b = w[0]
            if (a != b && fold(a) != fold(b) && !near(a, b) && !(w.length > 1 && a == w[1] && typed[1] == b)) return
            val d = distance(typed, w, max)
            if (d > max) return
            var score = d + 0.11f * kotlin.math.ln(r + 1f)
            if (a != b) score += 0.3f
            if ((context[w] ?: 0) > 0) score -= 0.35f
            found.add(Triple(w, d, score))
        }
        val limit = minOf(words.size, 25000)
        for (i in 0 until limit) consider(words[i], i)
        extra.forEach { consider(it, 200) }
        found.sortBy { it.third }
        return found.distinctBy { it.first }.take(3).map { it.first to it.second }
    }

    /** The one correction safe to make without asking, or null. */
    fun correction(typed: String, context: Map<String, Int> = emptyMap(), extra: Collection<String> = emptyList()): String? {
        accented(typed)?.let { return it }
        if (!spanish) CONTRACTIONS[typed]?.let { return it }
        if (typed.length < 3 || typed in rank) return null
        val best = closest(typed, context, extra).firstOrNull() ?: return null
        val sure = when { typed.length == 3 -> 0.65f; typed.length <= 4 -> 0.9f; typed.length <= 7 -> 1.3f; else -> 1.8f }
        return best.first.takeIf { best.second <= sure }
    }

    private companion object {
        /** Spanish words that are right both with and without the accent, depending on meaning. */
        val AMBIGUOUS = setOf(
            "que", "como", "esta", "este", "esa", "ese", "solo", "donde", "cuando", "quien", "cual", "cuanto", "mas", "aun",
            "si", "mi", "tu", "el", "se", "te", "de", "hablo", "llego", "paso", "tomo", "paro", "gusto", "practica", "publico",
        )
        /** Typed without the apostrophe. Left out are the ones that are words themselves, like "its" and "were". */
        val CONTRACTIONS = mapOf(
            "dont" to "don't", "cant" to "can't", "wont" to "won't", "didnt" to "didn't", "doesnt" to "doesn't", "isnt" to "isn't",
            "arent" to "aren't", "wasnt" to "wasn't", "havent" to "haven't", "hasnt" to "hasn't", "couldnt" to "couldn't",
            "shouldnt" to "shouldn't", "wouldnt" to "wouldn't", "im" to "I'm", "ive" to "I've", "thats" to "that's",
            "youre" to "you're", "theyre" to "they're", "whats" to "what's",
        )
        /** Where each letter sits on a QWERTY board, for telling neighbours apart. */
        val KEYS: Map<Char, Pair<Float, Float>> = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.3f, "zxcvbnm" to 0.8f)
            .flatMapIndexed { y, (row, shift) -> row.mapIndexed { x, c -> c to (x + shift to y.toFloat()) } }.toMap()
    }
}
