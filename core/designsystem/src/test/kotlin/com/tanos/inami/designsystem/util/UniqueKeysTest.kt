package com.tanos.inami.designsystem.util

import org.junit.Assert.assertEquals
import org.junit.Test

class UniqueKeysTest {
    @Test
    fun `equal items get different keys that stay when more arrive`() {
        val first = listOf("fire", "nice", "fire").keyedUniquely { it }
        assertEquals(listOf("fire", "nice", "fire#1"), first.map { it.key })
        assertEquals(first, listOf("fire", "nice", "fire", "fire").keyedUniquely { it }.take(3))
    }
}
