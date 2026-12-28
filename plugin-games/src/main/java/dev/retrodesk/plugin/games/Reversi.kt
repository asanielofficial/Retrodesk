package dev.retrodesk.plugin.games

/** Reversi on 8 by 8. 1 is dark (you), 2 is light (the phone). */
class Reversi(private val random: java.util.Random = java.util.Random()) {
    val cells = IntArray(64).also { it[27] = 2; it[36] = 2; it[28] = 1; it[35] = 1 }
    var turn = 1
        private set
    var over = false
        private set
    var last = -1
        private set
    /** True when the other side had no move, so the same side goes again. */
    var passed = false
        private set

    fun count(side: Int) = cells.count { it == side }

    private fun flips(g: IntArray, i: Int, side: Int): List<Int> {
        if (g[i] != 0) return emptyList()
        val out = ArrayList<Int>()
        for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            var x = i % 8 + dx; var y = i / 8 + dy
            val run = ArrayList<Int>()
            while (x in 0..7 && y in 0..7 && g[y * 8 + x] == 3 - side) { run.add(y * 8 + x); x += dx; y += dy }
            if (run.isNotEmpty() && x in 0..7 && y in 0..7 && g[y * 8 + x] == side) out.addAll(run)
        }
        return out
    }

    fun moves(side: Int = turn): List<Int> = moves(cells, side)
    private fun moves(g: IntArray, side: Int) = (0 until 64).filter { flips(g, it, side).isNotEmpty() }

    fun play(i: Int): Boolean {
        if (over || i !in 0..63) return false
        val f = flips(cells, i, turn)
        if (f.isEmpty()) return false
        cells[i] = turn
        for (j in f) cells[j] = turn
        last = i
        passed = false
        if (moves(3 - turn).isNotEmpty()) turn = 3 - turn
        else if (moves(turn).isNotEmpty()) passed = true
        else over = true
        return true
    }

    private fun after(g: IntArray, i: Int, side: Int): IntArray = g.copyOf().also { n -> for (j in flips(g, i, side)) n[j] = side; n[i] = side }

    private fun value(g: IntArray, side: Int): Int {
        var v = 0
        for (i in 0 until 64) if (g[i] != 0) v += if (g[i] == side) WEIGHTS[i] else -WEIGHTS[i]
        return v + 6 * (moves(g, side).size - moves(g, 3 - side).size)
    }

    private fun search(g: IntArray, side: Int, depth: Int, alpha: Int, beta: Int, exact: Boolean, passedOnce: Boolean): Int {
        if (!exact && depth == 0) return value(g, side)
        val m = moves(g, side)
        if (m.isEmpty()) {
            if (passedOnce) return (g.count { it == side } - g.count { it == 3 - side }) * 1000
            return -search(g, 3 - side, depth, -beta, -alpha, exact, true)
        }
        var a = alpha
        for (i in m) {
            val v = -search(after(g, i, side), 3 - side, depth - 1, -beta, -a, exact, false)
            if (v >= beta) return v
            if (v > a) a = v
        }
        return a
    }

    /** The phone's choice. Level 0 is careless, 1 looks ahead a little, 2 further and plays the end perfectly. */
    fun think(level: Int): Int {
        val m = moves()
        if (m.isEmpty()) return -1
        if (level == 0) return m[random.nextInt(m.size)]
        val exact = level == 2 && cells.count { it == 0 } <= 8
        val depth = if (level == 1) 2 else 4
        var best = Int.MIN_VALUE / 2
        var pick = m[0]
        for (i in m) {
            val v = -search(after(cells, i, turn), 3 - turn, depth - 1, Int.MIN_VALUE / 2, -best, exact, false)
            if (v > best) { best = v; pick = i }
        }
        return pick
    }

    private companion object {
        val WEIGHTS = run {
            val q = listOf(listOf(100, -25, 10, 5), listOf(-25, -40, 1, 1), listOf(10, 1, 5, 2), listOf(5, 1, 2, 1))
            IntArray(64) { q[minOf(it / 8, 7 - it / 8)][minOf(it % 8, 7 - it % 8)] }
        }
    }
}
