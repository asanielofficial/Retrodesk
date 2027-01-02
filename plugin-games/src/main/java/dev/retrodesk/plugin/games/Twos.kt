package dev.retrodesk.plugin.games

import kotlin.random.Random

/** The sliding number game on a 4 by 4 board. No Android here, so it can be tested on its own. */
class Twos(private val random: Random = Random.Default) {
    val cells = IntArray(16)
    var score = 0
        private set
    private var before: Pair<IntArray, Int>? = null
    val canUndo get() = before != null

    init { add(); add() }

    private fun add() {
        val free = cells.indices.filter { cells[it] == 0 }
        if (free.isNotEmpty()) cells[free[random.nextInt(free.size)]] = if (random.nextInt(10) == 0) 4 else 2
    }

    /** Puts a saved game back; false if the text isn't one. */
    fun load(text: String): Boolean {
        val n = text.split(',').mapNotNull { it.toIntOrNull() }
        if (n.size != 17) return false
        for (i in 0 until 16) cells[i] = n[i]
        score = n[16]; before = null
        return true
    }

    fun save(): String = (cells.toList() + score).joinToString(",")

    /** Slides every tile one way: 0 left, 1 right, 2 up, 3 down. False if nothing could move. */
    fun move(way: Int): Boolean {
        val old = cells.copyOf()
        val oldScore = score
        for (line in 0 until 4) {
            val at = IntArray(4) { k ->
                val n = if (way == 1 || way == 3) 3 - k else k
                if (way < 2) line * 4 + n else n * 4 + line
            }
            val tiles = at.map { cells[it] }.filter { it != 0 }
            val out = ArrayList<Int>()
            var i = 0
            while (i < tiles.size) {
                if (i + 1 < tiles.size && tiles[i] == tiles[i + 1]) { out.add(tiles[i] * 2); score += tiles[i] * 2; i += 2 } else { out.add(tiles[i]); i++ }
            }
            for (k in 0 until 4) cells[at[k]] = out.getOrElse(k) { 0 }
        }
        if (cells.contentEquals(old)) return false
        before = old to oldScore
        add()
        return true
    }

    fun undo() {
        val (c, s) = before ?: return
        c.copyInto(cells); score = s; before = null
    }

    val stuck: Boolean get() = (0 until 16).none { i -> cells[i] == 0 || (i % 4 < 3 && cells[i] == cells[i + 1]) || (i < 12 && cells[i] == cells[i + 4]) }
    val best: Int get() = cells.maxOrNull() ?: 0
}
