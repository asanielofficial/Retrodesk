package dev.retrodesk.plugin.games

import kotlin.random.Random

/** A piece is a list of filled cells (column, row) from its top left corner. */
class Piece(val cells: List<Pair<Int, Int>>, val colour: Int) {
    val w = cells.maxOf { it.first } + 1
    val h = cells.maxOf { it.second } + 1
}

/** Place pieces on an 8 by 8 board; full rows and columns clear. No Android here, so it can be tested. */
class Blocks(private val random: Random = Random.Default) {
    /** 0 is empty, otherwise the colour number plus one. */
    val cells = IntArray(64)
    val tray = arrayOfNulls<Piece>(3)
    var score = 0
        private set
    /** How many moves in a row have cleared something. */
    var combo = 0
        private set

    init { deal() }

    fun fits(p: Piece, x: Int, y: Int): Boolean = p.cells.all { (dx, dy) -> x + dx in 0..7 && y + dy in 0..7 && cells[(y + dy) * 8 + x + dx] == 0 }

    fun fitsSomewhere(p: Piece): Boolean = (0..7).any { y -> (0..7).any { x -> fits(p, x, y) } }

    val over: Boolean get() = tray.filterNotNull().none { fitsSomewhere(it) }

    /** The cells that would clear if [p] went at (x, y). */
    fun wouldClear(p: Piece, x: Int, y: Int): Set<Int> {
        if (!fits(p, x, y)) return emptySet()
        val added = p.cells.map { (dx, dy) -> (y + dy) * 8 + x + dx }.toHashSet()
        fun full(i: Int) = cells[i] != 0 || i in added
        val out = HashSet<Int>()
        for (r in 0..7) if ((0..7).all { full(r * 8 + it) }) for (c in 0..7) out.add(r * 8 + c)
        for (c in 0..7) if ((0..7).all { full(it * 8 + c) }) for (r in 0..7) out.add(r * 8 + c)
        return out
    }

    private fun lines(set: Set<Int>): Int = (0..7).count { r -> (0..7).all { r * 8 + it in set } } + (0..7).count { c -> (0..7).all { it * 8 + c in set } }

    /** Puts tray piece [slot] down. Returns the cells cleared, or null if it doesn't fit. */
    fun place(slot: Int, x: Int, y: Int): Set<Int>? {
        val p = tray.getOrNull(slot) ?: return null
        if (!fits(p, x, y)) return null
        val gone = wouldClear(p, x, y)
        for ((dx, dy) in p.cells) cells[(y + dy) * 8 + x + dx] = p.colour + 1
        score += p.cells.size
        val n = lines(gone)
        if (n > 0) { score += 10 * n * n + 10 * n * combo; combo++ } else combo = 0
        for (i in gone) cells[i] = 0
        tray[slot] = null
        if (tray.all { it == null }) deal()
        return gone
    }

    /** Three new pieces, at least one of which fits if any shape at all does. */
    private fun deal() {
        repeat(30) {
            for (i in 0..2) tray[i] = make(random.nextInt(SHAPES.size), random.nextInt(COLOURS))
            if (!over) return
        }
        val fitting = SHAPES.indices.filter { fitsSomewhere(make(it, 0)) }
        if (fitting.isNotEmpty()) tray[0] = make(fitting[random.nextInt(fitting.size)], random.nextInt(COLOURS))
    }

    fun save(): String = cells.joinToString("") + ";" + tray.joinToString(",") { p -> if (p == null) "-" else "${SHAPES.indexOf(p.cells)}.${p.colour}" } + ";$score;$combo"

    fun load(text: String): Boolean = runCatching {
        val (board, pieces, s, c) = text.split(';')
        require(board.length == 64 && board.all { it.digitToInt() in 0..COLOURS })
        val t = pieces.split(',').map { if (it == "-") null else it.split('.').let { (a, b) -> make(a.toInt(), b.toInt()) } }
        require(t.size == 3 && t.any { it != null })
        val points = s.toInt(); val run = c.toInt()
        for (i in 0..63) cells[i] = board[i].digitToInt()
        for (i in 0..2) tray[i] = t[i]
        score = points; combo = run
    }.isSuccess

    companion object {
        const val COLOURS = 6
        private fun shape(vararg rows: String): List<Pair<Int, Int>> = rows.flatMapIndexed { y, r -> r.indices.filter { r[it] == '#' }.map { it to y } }
        val SHAPES: List<List<Pair<Int, Int>>> = listOf(
            shape("#"), shape("##"), shape("#", "#"), shape("###"), shape("#", "#", "#"), shape("####"), shape("#", "#", "#", "#"),
            shape("#####"), shape("#", "#", "#", "#", "#"), shape("##", "##"), shape("###", "###"), shape("##", "##", "##"), shape("###", "###", "###"),
            shape("##", "#."), shape("##", ".#"), shape("#.", "##"), shape(".#", "##"),
            shape("#..", "###"), shape("..#", "###"), shape("###", "#.."), shape("###", "..#"),
            shape("#.", "#.", "##"), shape(".#", ".#", "##"), shape("##", "#.", "#."), shape("##", ".#", ".#"),
            shape("###", "#..", "#.."), shape("###", "..#", "..#"), shape("#..", "#..", "###"), shape("..#", "..#", "###"),
            shape("###", ".#."), shape(".#.", "###"), shape("#.", "##", "#."), shape(".#", "##", ".#"),
            shape("##.", ".##"), shape(".##", "##."), shape("#.", "##", ".#"), shape(".#", "##", "#."),
        )
        fun make(shape: Int, colour: Int) = Piece(SHAPES[shape], colour.coerceIn(0, COLOURS - 1))
    }
}
