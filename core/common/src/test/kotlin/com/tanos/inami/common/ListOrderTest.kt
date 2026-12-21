package com.tanos.inami.common

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class ListOrderTest {
    @Test
    fun `moves reach any order`() {
        val random = Random(7)
        repeat(300) {
            val start = List(random.nextInt(12)) { it }
            val target = start.shuffled(random)
            val moved = start.movesTo(target).fold(start) { list, move ->
                val rest = list - move.item
                val at = move.before?.let(rest::indexOf) ?: rest.size
                rest.take(at) + move.item + rest.drop(at)
            }
            assertEquals(target, moved)
        }
    }

    @Test
    fun `what is in order already stays put`() {
        assertEquals(emptyList<ListMove<Int>>(), listOf(1, 2, 3).movesTo(listOf(1, 2, 3)))
        assertEquals(listOf(ListMove(1, null)), listOf(1, 2, 3, 4).movesTo(listOf(2, 3, 4, 1)))
        assertEquals(listOf(ListMove(4, 1)), listOf(1, 2, 3, 4).movesTo(listOf(4, 1, 2, 3)))
    }
}
