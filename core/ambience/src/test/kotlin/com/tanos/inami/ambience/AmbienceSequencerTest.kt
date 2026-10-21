package com.tanos.inami.ambience

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AmbienceSequencerTest {

    private fun clips(vararg recordings: Pair<String, Int>): List<AmbienceClip> =
        recordings.flatMap { (name, count) -> List(count) { AmbienceClip("$name/$it.opus", name, it * 120.0) } }

    @Test
    fun `clips of one recording play back to back`() {
        val order = AmbienceSequencer(clips("a" to 4), Random(1))
        assertEquals(1, order.next(0))
        assertEquals(2, order.next(1))
        assertEquals(3, order.next(2))
    }

    @Test
    fun `after a recording ends another recording comes next`() {
        val all = clips("a" to 3, "b" to 3)
        repeat(20) { seed ->
            val next = AmbienceSequencer(all, Random(seed)).next(2)
            assertEquals("b", all[next].recording)
        }
    }

    @Test
    fun `a jump never repeats a recently played clip`() {
        val all = clips("a" to 6)
        repeat(50) { seed ->
            val order = AmbienceSequencer(all, Random(seed))
            var current = order.first()
            val played = ArrayDeque<Int>().apply { addLast(current) }
            repeat(30) {
                val next = order.next(current)
                assertNotEquals(current, next)
                if (next != current + 1) assertFalse(next in played.takeLast(3))
                played.addLast(next)
                current = next
            }
        }
    }

    @Test
    fun `a single clip repeats itself`() {
        val order = AmbienceSequencer(clips("noise" to 1), Random(3))
        assertEquals(0, order.first())
        assertEquals(0, order.next(0))
    }

    @Test
    fun `every clip of a sound gets played`() {
        val all = clips("a" to 3, "b" to 4, "c" to 2)
        val order = AmbienceSequencer(all, Random(7))
        var current = order.first()
        val seen = mutableSetOf(current)
        repeat(200) {
            current = order.next(current)
            seen += current
        }
        assertTrue(seen.size == all.size)
    }
}
