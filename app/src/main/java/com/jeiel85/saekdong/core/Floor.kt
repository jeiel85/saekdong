package com.jeiel85.saekdong.core

import kotlin.math.abs
import kotlin.random.Random

/**
 * Floor [number]: a six-sided floor of six-sided places on which piles of coloured cushions are set down. The piles to set down come three at a time.
 * Cushions of one colour that lie on top of piles next to each other gather on one pile, and [Floor.FULL] of a colour on top of a pile are carried off;
 * the floor is done when [goal] cushions have been carried off. The number seeds the floor and its piles, so they are the same for everyone.
 */
class Floor(val number: Int) {
    /** The places of the floor, as steps along two of its three directions; a place has up to six neighbours. */
    val places: List<Pair<Int, Int>>
    /** For every place, the places next to it. */
    val next: List<List<Int>>
    val colours = if (number <= 4) 3 else if (number <= 12) 4 else COLOURS
    val goal = (20 + 10 * number).coerceAtMost(160)
    /** The piles that lie on the floor at the start, bottom first; empty where none does. */
    val start: List<List<Int>>

    init {
        val random = Random(number * 7919L + 71)
        val all = (-2..2).flatMap { q -> (-2..2).filter { r -> abs(q + r) <= 2 }.map { r -> q to r } }
        // Later floors have a few places missing, the same on both sides.
        val holes = HashSet<Pair<Int, Int>>()
        repeat(if (number < 4) 0 else 1 + (number % 2)) {
            val p = all[random.nextInt(all.size)]; val pair = setOf(p, -p.first - p.second to p.second)
            // A place is left out only when every other place can still be walked to from the middle.
            val rest = all.filter { it !in holes && it !in pair }; val reached = HashSet<Pair<Int, Int>>(); val walk = ArrayDeque(listOf(0 to 0))
            while (walk.isNotEmpty()) { val at = walk.removeFirst(); if (at in rest && reached.add(at)) for ((dq, dr) in SIX) walk += at.first + dq to at.second + dr }
            if (0 to 0 !in pair && reached.size == rest.size) holes += pair
        }
        places = all.filter { it !in holes }
        next = places.map { (q, r) -> SIX.mapNotNull { (dq, dr) -> places.indexOf(q + dq to r + dr).takeIf { it >= 0 } } }
        // A few piles lie there already, never two with the same colour on top next to each other.
        val lying = MutableList(places.size) { emptyList<Int>() }
        for (p in places.indices.shuffled(random).take(2 + number % 3)) {
            val pile = pile(random)
            if (next[p].none { lying[it].lastOrNull() == pile.last() }) lying[p] = pile
        }
        start = lying
    }

    /** A pile of two to six cushions in one to three colours, each colour together. */
    private fun pile(random: Random): List<Int> {
        val out = ArrayList<Int>(); var last = -1
        repeat(1 + random.nextInt(if (number < 9) 2 else 3)) {
            var c = random.nextInt(colours); if (c == last) c = (c + 1) % colours
            repeat(1 + random.nextInt(3)) { if (out.size < 6) out += c }; last = c
        }
        if (out.size < 2) out += out[0]
        return out
    }

    /** The three piles that come as the [batch]th. */
    fun piles(batch: Int): List<List<Int>> = Random(number * 7919L + 73 + batch * 104729L).let { r -> List(3) { pile(r) } }

    companion object {
        const val COLOURS = 5
        /** So many cushions of one colour on top of a pile are carried off. */
        const val FULL = 8
        private val SIX = listOf(1 to 0, 1 to -1, 0 to -1, -1 to 0, -1 to 1, 0 to 1)
    }
}
