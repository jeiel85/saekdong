package com.jeiel85.saekdong.core

/** What happened after a pile was set down, in order: [count] cushions of [colour] went from place [from] to the place [to] beside it, or, where [to] is -1, were carried off from [from]. */
class Step(val from: Int, val to: Int, val colour: Int, val count: Int)

/** One floor being played: the piles set down so far. [log] is an earlier [Piling.log]. */
class Piling(val floor: Floor, log: String = "") {
    private val lying = floor.start.map { ArrayList(it) }
    private val moves = ArrayList<String>()
    private var batch = 0
    /** The three piles to set down, null where one has been. */
    val waiting = arrayOfNulls<List<Int>>(3)
    /** How many cushions have been carried off. */
    var carried = 0; private set

    init {
        deal()
        // A log is used only when every step in it could have been taken.
        val old = log.split(",").filter { it.isNotEmpty() }
        if (!old.all { step -> if (step == "w") clear() != null else step.split("@").map { it.toIntOrNull() }.let { it.size == 2 && it[0] != null && it[1] != null && place(it[0]!!, it[1]!!) != null } }) reset()
    }

    /** The pile on [place], bottom first. */
    fun pile(place: Int): List<Int> = lying[place]
    val log get() = moves.joinToString(",")
    val done get() = carried >= floor.goal
    /** Every place holds a pile: nothing can be set down until one is taken away. */
    val full get() = !done && lying.none { it.isEmpty() }

    private fun deal() { val three = floor.piles(batch); for (i in 0..2) waiting[i] = three[i] }

    /** Sets the pile of [slot] down on the empty [place]. Returns what happened then, or null when it cannot be set down there. */
    fun place(slot: Int, place: Int): List<Step>? {
        val pile = waiting.getOrNull(slot) ?: return null
        if (done || place !in lying.indices || lying[place].isNotEmpty()) return null
        lying[place] += pile; waiting[slot] = null; moves += "$slot@$place"
        val steps = settle(lying, place); carried += steps.sumOf { if (it.to < 0) it.count else 0 }
        if (waiting.all { it == null }) { batch++; deal() }
        return steps
    }

    private fun top(piles: List<List<Int>>, p: Int) = piles[p].lastOrNull() ?: -1
    /** How many cushions of one colour lie on top of the pile at [p]. */
    private fun run(piles: List<List<Int>>, p: Int): Int { val pile = piles[p]; var n = 0; while (n < pile.size && pile[pile.size - 1 - n] == pile.last()) n++; return n }
    private fun move(piles: List<ArrayList<Int>>, from: Int, to: Int, steps: MutableList<Step>) {
        val colour = piles[from].last(); val n = run(piles, from)
        repeat(n) { piles[from].removeAt(piles[from].lastIndex) }; if (to >= 0) repeat(n) { piles[to] += colour }
        steps += Step(from, to, colour, n)
    }

    /**
     * Lets [piles] come to rest after the pile at [from] has changed: cushions of one colour on top of piles that lie beside each other gather on the pile
     * that has most of them, and a pile with enough of one colour on top gives them up. Every pile whose top changes is looked at again.
     */
    private fun settle(piles: List<ArrayList<Int>>, from: Int): List<Step> {
        val steps = ArrayList<Step>(); val queue = ArrayDeque(listOf(from)); var guard = 0
        while (queue.isNotEmpty() && guard++ < 600) {
            val p = queue.removeFirst(); val colour = top(piles, p); if (colour < 0) continue
            val same = floor.next[p].filter { top(piles, it) == colour }
            if (same.isNotEmpty()) {
                // Where two piles have as many, they gather on the one looked at; the others around it send theirs by way of it.
                val to = (listOf(p) + same).maxByOrNull { run(piles, it) * 2 + (if (it == p) 1 else 0) }!!
                for (giver in same) if (giver != to) { move(piles, giver, p, steps); queue += giver }
                if (to != p) { move(piles, p, to, steps); queue += p }
                queue += to
            } else if (run(piles, p) >= Floor.FULL) { move(piles, p, -1, steps); queue += p }
        }
        return steps
    }

    /** Takes the highest pile off a full floor, so that the game can go on; returns its place, or null when the floor is not full. */
    fun clear(): Int? {
        if (!full) return null
        val place = lying.indices.maxByOrNull { lying[it].size * 100 - it }!!
        lying[place].clear(); moves += "w"
        return place
    }

    /** Takes the last step back; false when there is none, or the floor is done. */
    fun undo(): Boolean {
        if (moves.isEmpty() || done) return false
        val keep = moves.dropLast(1); reset()
        for (step in keep) if (step == "w") clear() else step.split("@").let { place(it[0].toInt(), it[1].toInt()) }
        return true
    }

    fun reset() { for (i in lying.indices) { lying[i].clear(); lying[i] += floor.start[i] }; moves.clear(); batch = 0; carried = 0; deal() }

    /** A good place for one of the waiting piles, as slot and place, found by trying each: null when the floor is full or done. */
    fun hint(): Pair<Int, Int>? {
        if (done) return null
        var best: Pair<Int, Int>? = null; var worth = Int.MIN_VALUE
        for (slot in 0..2) { val pile = waiting[slot] ?: continue
            for (place in lying.indices) if (lying[place].isEmpty()) {
                val after = lying.map { ArrayList(it) }; after[place] += pile
                val steps = settle(after, place)
                // Worth most: cushions carried off, then places left free, then cushions gathered; and the fewer layers of colour lie on the floor the better.
                val layers = after.sumOf { p -> p.indices.count { it == 0 || p[it] != p[it - 1] } }
                val w = steps.sumOf { if (it.to < 0) it.count * 1000 else it.count * 10 } + after.count { it.isEmpty() } * 100 - layers * 20
                if (w > worth) { worth = w; best = slot to place }
            }
        }
        return best
    }
}
