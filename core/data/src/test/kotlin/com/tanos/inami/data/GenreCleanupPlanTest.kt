package com.tanos.inami.data

import com.tanos.inami.database.GenreEntity
import com.tanos.inami.model.GenreRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreCleanupPlanTest {
    private fun plan(vararg names: Pair<Long, String>) =
        planGenreCleanup(names.map { (id, name) -> GenreEntity(id, name) to GenreRules.canonical(name) })

    @Test
    fun spellingBeforeCanonicalRowNeverMergesKeeperIntoItself() {
        val result = plan(12L to "Électronique", 13L to "Electronic", 18L to "Alternatif et Indé", 20L to "Alternative & Indie", 5L to "Alternative")
        assertEquals(listOf(12L to 13L, 18L to 5L, 20L to 5L), result.merges)
        assertTrue(result.merges.none { (from, to) -> from == to })
        assertTrue(result.renames.isEmpty())
        assertTrue(result.removals.isEmpty())
    }

    @Test
    fun groupWithoutCanonicalRowRenamesFirstMember() {
        val result = plan(20L to "Alternative & Indie", 43L to "Alternative en Indie")
        assertEquals(listOf(43L to 20L), result.merges)
        assertEquals(listOf(GenreEntity(20L, "Alternative")), result.renames)
    }

    @Test
    fun brokenGenresAreRemoved() {
        val result = plan(41L to "eak It Off\u001a\" �y�", 35L to "People & Blogs", 6L to "Rock")
        assertEquals(listOf(41L, 35L), result.removals)
        assertTrue(result.merges.isEmpty() && result.renames.isEmpty())
    }
}
