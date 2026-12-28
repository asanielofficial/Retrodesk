package dev.retrodesk.plugin.games

/** Minesweeper's rules. Mines are laid on the first dig, never on or beside it. */
class Mines(val w: Int, val h: Int, val count: Int, private val random: java.util.Random = java.util.Random()) {
    val mine = BooleanArray(w * h)
    val open = BooleanArray(w * h)
    val flag = BooleanArray(w * h)
    var laid = false; private set
    var lost = false; private set
    var won = false; private set
    val over get() = lost || won
    val flags get() = flag.count { it }

    fun around(i: Int): List<Int> {
        val x = i % w; val y = i / w
        val out = ArrayList<Int>(8)
        for (dy in -1..1) for (dx in -1..1) if ((dx != 0 || dy != 0) && x + dx in 0 until w && y + dy in 0 until h) out.add((y + dy) * w + x + dx)
        return out
    }

    fun near(i: Int) = around(i).count { mine[it] }

    private fun lay(first: Int) {
        val safe = around(first).toHashSet().also { it.add(first) }
        val free = (0 until w * h).filter { it !in safe }.toMutableList()
        repeat(minOf(count, free.size)) { mine[free.removeAt(random.nextInt(free.size))] = true }
        laid = true
    }

    fun toggleFlag(i: Int) { if (!over && !open[i]) flag[i] = !flag[i] }

    /** Digging a number whose flags are all placed clears the rest of its neighbours. */
    fun dig(i: Int) {
        if (over || flag[i]) return
        if (!laid) lay(i)
        if (open[i]) {
            val n = around(i)
            if (near(i) > 0 && n.count { flag[it] } == near(i)) n.filter { !open[it] && !flag[it] }.forEach { reveal(it) }
        } else reveal(i)
        if (!lost && (0 until w * h).all { open[it] || mine[it] }) { won = true; for (j in mine.indices) if (mine[j]) flag[j] = true }
    }

    private fun reveal(start: Int) {
        if (mine[start]) { open[start] = true; lost = true; return }
        val todo = ArrayList<Int>().apply { add(start) }
        while (todo.isNotEmpty()) {
            val i = todo.removeAt(todo.size - 1)
            if (open[i] || flag[i]) continue
            open[i] = true
            if (near(i) == 0) todo.addAll(around(i).filter { !open[it] })
        }
    }
}
