package dev.retrodesk.plugin.games

/** A card is 0..51: suit = card / 13 (♠ ♥ ♣ ♦), rank = card % 13 (ace is 0). */
object Cards {
    val SUITS = listOf("♠", "♥", "♣", "♦")
    val RANKS = listOf("A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K")
    fun rank(c: Int) = c % 13
    fun red(c: Int) = c / 13 % 2 == 1
    fun name(c: Int) = RANKS[rank(c)] + SUITS[c / 13]
}

/**
 * Klondike solitaire. Piles: 0 stock, 1 waste, 2..5 foundations, 6..12 columns.
 * The last card of a pile is the one on top.
 */
class Klondike(val draw: Int = 1, random: java.util.Random = java.util.Random()) {
    var piles: List<MutableList<Int>> = List(13) { ArrayList<Int>() }
        private set
    /** For each column, how many cards at the bottom are still face down. */
    var down = IntArray(7)
        private set
    var moves = 0
        private set
    private val history = ArrayList<Pair<List<List<Int>>, IntArray>>()
    val canUndo get() = history.isNotEmpty()
    val won get() = (2..5).sumOf { piles[it].size } == 52

    init {
        val deck = (0 until 52).toMutableList()
        for (i in deck.indices.reversed()) { val j = random.nextInt(i + 1); val t = deck[i]; deck[i] = deck[j]; deck[j] = t }
        for (col in 0 until 7) { repeat(col + 1) { piles[6 + col].add(deck.removeAt(deck.size - 1)) }; down[col] = col }
        piles[0].addAll(deck)
    }

    private fun keep() { history.add(piles.map { it.toList() } to down.copyOf()); moves++ }

    fun undo() {
        if (history.isEmpty()) return
        val (p, d) = history.removeAt(history.size - 1)
        piles = p.map { it.toMutableList() }; down = d; moves++
    }

    fun drawCards() {
        if (piles[0].isEmpty() && piles[1].isEmpty()) return
        keep()
        if (piles[0].isEmpty()) { piles[0].addAll(piles[1].reversed()); piles[1].clear() }
        else repeat(minOf(draw, piles[0].size)) { piles[1].add(piles[0].removeAt(piles[0].size - 1)) }
    }

    /** Whether the cards of [from] starting at [index] may be picked up. */
    fun movable(from: Int, index: Int): Boolean {
        val p = piles[from]
        if (from == 0 || index !in p.indices) return false
        if (from < 6) return index == p.size - 1
        if (index < down[from - 6]) return false
        for (i in index + 1 until p.size) if (Cards.red(p[i]) == Cards.red(p[i - 1]) || Cards.rank(p[i]) != Cards.rank(p[i - 1]) - 1) return false
        return true
    }

    fun allowed(from: Int, index: Int, to: Int): Boolean {
        if (from == to || to < 2 || !movable(from, index)) return false
        val card = piles[from][index]
        val top = piles[to].lastOrNull()
        return if (to < 6) {
            index == piles[from].size - 1 && if (top == null) Cards.rank(card) == 0 else card == top + 1 && card / 13 == top / 13
        } else if (top == null) Cards.rank(card) == 12
        else Cards.red(card) != Cards.red(top) && Cards.rank(card) == Cards.rank(top) - 1
    }

    fun move(from: Int, index: Int, to: Int): Boolean {
        if (!allowed(from, index, to)) return false
        keep()
        val run = piles[from].subList(index, piles[from].size)
        piles[to].addAll(run); run.clear()
        if (from >= 6 && down[from - 6] >= piles[from].size) down[from - 6] = maxOf(0, piles[from].size - 1)
        return true
    }

    /** The obvious move for a card: up to a foundation if it can, otherwise onto a column. */
    fun auto(from: Int, index: Int): Boolean {
        for (to in 2..5) if (move(from, index, to)) return true
        for (to in 6..12) {
            // Sliding a king from one empty spot to another does nothing.
            if (piles[to].isEmpty() && from >= 6 && index == 0) continue
            if (move(from, index, to)) return true
        }
        return false
    }

    /** Sends every card that can go up to the foundations. */
    fun finish() {
        var moved = true
        while (moved) {
            moved = false
            for (from in listOf(1) + (6..12)) if (piles[from].isNotEmpty()) for (to in 2..5) if (move(from, piles[from].size - 1, to)) { moved = true; break }
        }
    }
}
