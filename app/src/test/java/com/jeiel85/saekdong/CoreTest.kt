package com.jeiel85.saekdong

import com.jeiel85.saekdong.core.Floor
import com.jeiel85.saekdong.core.Piling
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    private val floors = (1..40).map { Floor(it) }
    private fun Piling.picture() = floor.places.indices.map { pile(it) }
    private fun Piling.cushions() = floor.places.indices.sumOf { pile(it).size }
    /** After everything has come to rest: no two piles next to each other show the same colour, and no pile has enough of a colour on top to be carried off. */
    private fun Piling.settled() {
        for (p in floor.places.indices) {
            val pile = pile(p); if (pile.isEmpty()) continue
            for (n in floor.next[p]) assertNotEquals("floor ${floor.number}: places $p and $n both show ${pile.last()}", pile.last(), pile(n).lastOrNull())
            assertTrue(pile.takeLastWhile { it == pile.last() }.size < Floor.FULL); assertTrue(pile.all { it in 0 until floor.colours })
        }
    }

    @Test fun `a floor is the same every time, six-sided, and its piles are sound`() {
        for (n in listOf(1, 8, 21)) { assertEquals(Floor(n).start, Floor(n).start); assertEquals(Floor(n).piles(4), Floor(n).piles(4)); assertEquals(Floor(n).places, Floor(n).places) }
        assertEquals(19, floors[0].places.size); assertEquals(3, floors[0].colours); assertEquals(Floor.COLOURS, floors.last().colours); assertEquals(8, Floor.FULL); assertEquals(30, floors[0].goal); assertEquals(160, floors.last().goal)
        assertTrue(floors.zipWithNext().all { (a, b) -> a.goal <= b.goal && a.colours <= b.colours })
        for (f in floors) {
            assertTrue("floor ${f.number}: ${f.places.size} places", f.places.size in 15..19); assertTrue(0 to 0 in f.places); assertEquals(f.places.size, f.places.toSet().size)
            // What is missing on one side is missing on the other, and being next to each other goes both ways.
            for ((q, r) in f.places) assertTrue(-q - r to r in f.places)
            for (p in f.places.indices) { assertTrue("floor ${f.number}: place $p has ${f.next[p].size} beside it", f.next[p].size in 1..6); for (n in f.next[p]) assertTrue(p in f.next[n]) }
            assertTrue("floor ${f.number}: ${f.start.count { it.isNotEmpty() }} piles", f.start.count { it.isNotEmpty() } in 1..4); Piling(f).settled()
            for (batch in 0..30) for (pile in f.piles(batch)) {
                assertTrue("pile $pile", pile.size in 2..6); assertTrue(pile.all { it in 0 until f.colours })
                // Each colour lies together: a colour that has ended does not come again right above.
                val runs = pile.fold(ArrayList<Int>()) { acc, c -> if (acc.lastOrNull() != c) acc += c; acc }; assertTrue("pile $pile", runs.size <= 3)
            }
        }
        assertTrue(floors.drop(3).any { it.places.size < 19 })
    }

    @Test fun `a pile is set down only on an empty place, and three new piles come after the third`() {
        val t = Piling(floors[6]); val f = t.floor
        val taken = f.places.indices.first { t.pile(it).isNotEmpty() }; val free = f.places.indices.first { p -> t.pile(p).isEmpty() && f.next[p].all { t.pile(it).isEmpty() } }
        assertNull(t.place(0, taken)); assertNull(t.place(0, -1)); assertNull(t.place(0, f.places.size)); assertNull(t.place(3, free)); assertNull(t.place(-1, free)); assertEquals("", t.log)
        val pile = t.waiting[0]!!
        assertEquals(0, t.place(0, free)!!.size); assertEquals(pile, t.pile(free)); assertNull(t.waiting[0]); assertEquals("0@$free", t.log); assertNull(t.place(0, free)); assertNull(t.place(1, free))
        for (s in 1..2) assertNotNull(t.place(s, f.places.indices.first { t.pile(it).isEmpty() }))
        assertTrue(t.waiting.all { it != null }); assertEquals(f.piles(1), t.waiting.toList())
    }

    @Test fun `cushions of one colour on piles next to each other gather, enough of them are carried off, and none is lost`() {
        val random = kotlin.random.Random(5); var gathered = 0; var carriedOff = 0
        for (f in floors) {
            val t = Piling(f); var put = t.cushions(); var guard = 0
            while (!t.done && guard++ < 900) {
                if (t.full) { val p = t.clear()!!; assertTrue(t.pile(p).isEmpty()); put = t.cushions() + t.carried; continue }
                val slot = (0..2).filter { t.waiting[it] != null }.random(random); val place = f.places.indices.filter { t.pile(it).isEmpty() }.random(random)
                val pile = t.waiting[slot]!!; val had = t.carried; put += pile.size
                val steps = t.place(slot, place)!!
                for (s in steps) {
                    assertTrue(s.count > 0); assertTrue(s.colour in 0 until f.colours)
                    if (s.to < 0) { assertTrue(s.count >= Floor.FULL); carriedOff++ } else { assertTrue("floor ${f.number}: ${s.from} to ${s.to}", s.to in f.next[s.from]); gathered++ }
                }
                assertEquals(had + steps.filter { it.to < 0 }.sumOf { it.count }, t.carried); assertEquals(put, t.cushions() + t.carried); t.settled()
            }
            assertTrue("floor ${f.number} not done", t.done); assertNull(t.place(0, 0)); assertNull(t.clear()); assertNull(t.hint()); assertFalse(t.undo())
        }
        assertTrue(gathered > 500); assertTrue(carriedOff > 100)
    }

    @Test fun `a full floor takes nothing more until its highest pile is taken away`() {
        val random = kotlin.random.Random(8); var fulls = 0
        for (f in floors) {
            val t = Piling(f); var guard = 0
            while (!t.done && guard++ < 900) {
                assertEquals(f.places.indices.none { t.pile(it).isEmpty() }, t.full); assertEquals(t.full, t.hint() == null); t.settled()
                if (t.full) {
                    fulls++; val high = f.places.indices.maxOf { t.pile(it).size }
                    val p = t.clear()!!; assertTrue(t.pile(p).isEmpty()); assertFalse(t.full); assertNull(t.clear()); assertTrue(f.places.indices.all { t.pile(it).size <= high })
                } else {
                    assertNull(t.clear())
                    // A careless hand: any pile on a place away from its own colour when there is one.
                    val slot = (0..2).first { t.waiting[it] != null }; val free = f.places.indices.filter { t.pile(it).isEmpty() }
                    t.place(slot, free.firstOrNull { p -> f.next[p].none { t.pile(it).lastOrNull() == t.waiting[slot]!!.last() } } ?: free.random(random))
                }
            }
        }
        assertTrue("no floor was ever full", fulls > 0)
    }

    @Test fun `help sets piles down beside their own colour and finishes every floor`() = floors.forEach { f ->
        val t = Piling(f); var steps = 0; var cleared = 0
        while (!t.done) { val h = t.hint(); if (h == null) { assertNotNull(t.clear()); cleared++ } else { assertTrue(t.pile(h.second).isEmpty()); assertNotNull(t.place(h.first, h.second)) }; assertTrue("floor ${f.number}", ++steps < 600) }
        assertTrue(t.carried >= f.goal); println("floor ${f.number}: $steps steps, $cleared piles taken away"); assertTrue("floor ${f.number}: $cleared piles taken away in $steps steps", cleared <= steps / 8)
    }

    @Test fun `taking back undoes one step, whatever it set off`() {
        val t = Piling(floors[11]); val seen = ArrayList<Triple<List<List<Int>>, List<List<Int>?>, Int>>()
        fun now() = Triple(t.picture().map { it.toList() }, t.waiting.toList(), t.carried)
        assertFalse(t.undo())
        while (t.carried == 0 || seen.size < 12) { seen += now(); t.hint()?.let { (s, p) -> t.place(s, p) } ?: t.clear() }
        for (was in seen.reversed()) { assertTrue(t.undo()); assertEquals(was, now()) }
        assertFalse(t.undo()); assertEquals("", t.log)
    }

    @Test fun `a floor comes back from its log, and a log that could not have been played is not used`() {
        val f = floors[17]; val t = Piling(f)
        repeat(14) { t.hint()?.let { (s, p) -> t.place(s, p) } ?: t.clear() }
        val back = Piling(f, t.log)
        assertEquals(t.log, back.log); assertEquals(t.picture(), back.picture()); assertEquals(t.waiting.toList(), back.waiting.toList()); assertEquals(t.carried, back.carried)
        val taken = f.places.indices.first { f.start[it].isNotEmpty() }
        for (bad in listOf("x", "0", "0@", "0@$taken", "3@0", "0@999", "0@-1", "w", "0@1@2")) { val x = Piling(f, bad); assertEquals("log $bad", "", x.log); assertEquals(f.start, x.picture()); assertEquals(0, x.carried) }
        val whole = Piling(f); while (!whole.done) whole.hint()?.let { (s, p) -> whole.place(s, p) } ?: whole.clear()
        assertTrue(Piling(f, whole.log).done)
    }
}
