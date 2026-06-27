package com.tanos.inami.database

import androidx.sqlite.db.SupportSQLiteProgram
import com.tanos.inami.model.RuleCombine
import com.tanos.inami.model.RuleField
import com.tanos.inami.model.RuleOp
import com.tanos.inami.model.SmartPlaylistRule
import com.tanos.inami.model.SmartPlaylistRuleSet
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseLogicTest {

    @Test
    fun `type converters cover null empty multiline enum and unknown values`() {
        val converters = InamiTypeConverters()
        listOf(null, emptyList(), listOf("rock"), listOf("rock", "alt pop")).forEach { value ->
            assertEquals(value.orEmpty(), converters.stringToStringList(converters.stringListToString(value)))
        }
        SongSource.entries.forEach { source ->
            assertEquals(source, converters.stringToSongSource(converters.songSourceToString(source)))
        }
        assertNull(converters.stringToSongSource(null))
        assertNull(converters.stringToSongSource("FUTURE_SOURCE"))
    }

    @Test
    fun `smart query compiler covers every field operator combine sort and limit`() {
        val rules = listOf(
            rule(RuleField.GENRE, RuleOp.CONTAINS, "rock"),
            rule(RuleField.ARTIST, RuleOp.NEQ, "Muse"),
            rule(RuleField.YEAR, RuleOp.BETWEEN, "1990", "2000"),
            rule(RuleField.DATE_ADDED, RuleOp.IN_LAST_DAYS, "7"),
            rule(RuleField.PLAY_COUNT, RuleOp.GT, "4"),
            rule(RuleField.LAST_PLAYED, RuleOp.IN_LAST_DAYS, "30"),
            rule(RuleField.RATING, RuleOp.EQ, "5"),
        )
        val any = SmartQueryCompiler.compile(SmartPlaylistRuleSet(RuleCombine.ANY, rules, 25, SortOrder.PLAY_COUNT_DESC))
        val (sql, args) = capture(any)
        assertTrue(sql.startsWith("SELECT songs.* FROM songs WHERE songs.isDeleted = 0"))
        assertTrue(sql.contains(" OR "))
        assertTrue(sql.contains("LIMIT 25"))
        assertFalse(sql.contains("rating", ignoreCase = true))
        assertEquals(listOf("%rock%", "Muse", 1990L, 2000L, 604800L, 4L, 2592000L), args)

        SortOrder.entries.forEach { sort ->
            val query = SmartQueryCompiler.compile(SmartPlaylistRuleSet(RuleCombine.ALL, emptyList(), sortOrder = sort))
            assertTrue("sort=$sort", query.sql.contains("ORDER BY"))
        }
    }

    @Test
    fun `smart query compiler skips malformed rules and clamps negative limits`() {
        val malformed = listOf(
            rule(RuleField.YEAR, RuleOp.EQ, "nope"),
            rule(RuleField.YEAR, RuleOp.BETWEEN, "1"),
            SmartPlaylistRule(RuleField.ARTIST, RuleOp.EQ, emptyList()),
        )
        val (sql, args) = capture(SmartQueryCompiler.compile(SmartPlaylistRuleSet(RuleCombine.ALL, malformed, -2)))
        assertTrue(sql.contains("LIMIT 0"))
        assertTrue(args.isEmpty())
    }

    private fun rule(field: RuleField, op: RuleOp, vararg values: String) =
        SmartPlaylistRule(field, op, values.toList())

    private fun capture(query: androidx.sqlite.db.SupportSQLiteQuery): Pair<String, List<Any?>> {
        val program = CapturingProgram()
        query.bindTo(program)
        return query.sql to program.values.toSortedMap().values.toList()
    }

    private class CapturingProgram : SupportSQLiteProgram {
        val values = mutableMapOf<Int, Any?>()
        override fun bindNull(index: Int) { values[index] = null }
        override fun bindLong(index: Int, value: Long) { values[index] = value }
        override fun bindDouble(index: Int, value: Double) { values[index] = value }
        override fun bindString(index: Int, value: String) { values[index] = value }
        override fun bindBlob(index: Int, value: ByteArray) { values[index] = value }
        override fun clearBindings() = values.clear()
        override fun close() = Unit
    }
}
