package dev.retrodesk.plugin.games

/** The growing snake. Ways: 0 left, 1 right, 2 up, 3 down. */
class Snake(val w: Int = 15, val h: Int = 18, private val random: java.util.Random = java.util.Random()) {
    /** Squares it covers, head first. */
    val body = ArrayDeque<Int>().apply { val mid = h / 2 * w + w / 2; add(mid); add(mid - 1); add(mid - 2) }
    var way = 1
        private set
    var food = -1
        private set
    var dead = false
        private set
    var score = 0
        private set
    private val turns = ArrayList<Int>()

    init { drop() }

    private fun drop() {
        val free = (0 until w * h).filter { it !in body }
        food = if (free.isEmpty()) -1 else free[random.nextInt(free.size)]
    }

    /** Remembers up to two turns, so a quick corner isn't lost between steps. It can't reverse into itself. */
    fun turn(to: Int) {
        val from = turns.lastOrNull() ?: way
        if (turns.size < 2 && to / 2 != from / 2) turns.add(to)
    }

    fun step() {
        if (dead) return
        if (turns.isNotEmpty()) way = turns.removeAt(0)
        val head = body.first()
        val x = head % w + when (way) { 0 -> -1; 1 -> 1; else -> 0 }
        val y = head / w + when (way) { 2 -> -1; 3 -> 1; else -> 0 }
        val next = y * w + x
        val eats = next == food
        // The tail moves out of the way on the same step, unless it is growing.
        if (x !in 0 until w || y !in 0 until h || (next in body && (eats || next != body.last()))) { dead = true; return }
        body.addFirst(next)
        if (eats) { score++; drop() } else body.removeLast()
    }

    /** Milliseconds between steps. */
    val pace: Long get() = maxOf(80L, 200L - score * 4)
}
