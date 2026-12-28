package dev.retrodesk.plugin.games

/** A puzzle with exactly one answer. 0 is an empty square. */
class Sudoku(random: java.util.Random = java.util.Random(), clues: Int = 36) {
    val answer = IntArray(81)
    val given = BooleanArray(81)
    val cells = IntArray(81)
    /** Pencil marks, one bit per digit 1..9. */
    val notes = IntArray(81)
    private val history = ArrayList<Pair<IntArray, IntArray>>()
    val canUndo get() = history.isNotEmpty()
    val solved get() = cells.contentEquals(answer)

    init {
        solve(answer, random, IntArray(1), 1)
        answer.copyInto(cells)
        var left = 81
        for (i in (0 until 81).shuffled(random)) {
            if (left <= clues) break
            val was = cells[i]
            cells[i] = 0
            val found = IntArray(1)
            solve(cells.copyOf(), null, found, 2)
            if (found[0] == 1) left-- else cells[i] = was
        }
        for (i in 0 until 81) given[i] = cells[i] != 0
    }

    private fun free(g: IntArray, i: Int): Int {
        var used = 0
        val r = i / 9; val c = i % 9
        for (k in 0 until 9) used = used or (1 shl g[r * 9 + k]) or (1 shl g[k * 9 + c]) or (1 shl g[(r / 3 * 3 + k / 3) * 9 + c / 3 * 3 + k % 3])
        return used.inv() and 0x3FE
    }

    /** Counts solutions up to [limit], trying the tightest square first. With one wanted, [g] is left filled in. */
    private fun solve(g: IntArray, random: java.util.Random?, found: IntArray, limit: Int): Boolean {
        var at = -1; var options = 0; var fewest = 10
        for (i in 0 until 81) if (g[i] == 0) {
            val f = free(g, i)
            val n = Integer.bitCount(f)
            if (n < fewest) { fewest = n; at = i; options = f; if (n <= 1) break }
        }
        if (at < 0) { found[0]++; return found[0] >= limit }
        var digits = (1..9).filter { options and (1 shl it) != 0 }
        if (random != null) digits = digits.shuffled(random)
        for (d in digits) { g[at] = d; if (solve(g, random, found, limit)) return true }
        g[at] = 0
        return false
    }

    /** A square that repeats a digit in its row, column or box. */
    fun clashes(i: Int): Boolean {
        val v = cells[i]
        if (v == 0) return false
        return (0 until 81).any { j -> j != i && cells[j] == v && (j / 9 == i / 9 || j % 9 == i % 9 || (j / 27 == i / 27 && j % 9 / 3 == i % 9 / 3)) }
    }

    private fun keep() { history.add(cells.copyOf() to notes.copyOf()); if (history.size > 200) history.removeAt(0) }

    /** Writes a digit, or toggles it as a pencil mark. The same digit again, or 0, rubs out. */
    fun enter(i: Int, d: Int, pencil: Boolean) {
        if (given[i] || solved) return
        keep()
        if (d == 0) { cells[i] = 0; notes[i] = 0; return }
        if (pencil) { cells[i] = 0; notes[i] = notes[i] xor (1 shl d); return }
        cells[i] = if (cells[i] == d) 0 else d
        // A placed digit is no longer a candidate anywhere it can see.
        if (cells[i] == d) for (j in 0 until 81) if (j / 9 == i / 9 || j % 9 == i % 9 || (j / 27 == i / 27 && j % 9 / 3 == i % 9 / 3)) notes[j] = notes[j] and (1 shl d).inv()
    }

    fun hint(i: Int) { if (!given[i] && !solved && cells[i] != answer[i]) { keep(); cells[i] = answer[i]; notes[i] = 0 } }

    fun undo() {
        if (history.isEmpty()) return
        val (c, n) = history.removeAt(history.size - 1)
        c.copyInto(cells); n.copyInto(notes)
    }
}
