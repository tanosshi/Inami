package com.tanos.inami.database

import androidx.room.RoomRawQuery
import androidx.sqlite.SQLiteStatement
import com.tanos.inami.model.RuleCombine
import com.tanos.inami.model.RuleField
import com.tanos.inami.model.RuleOp
import com.tanos.inami.model.SmartPlaylistRule
import com.tanos.inami.model.SmartPlaylistRuleSet
import com.tanos.inami.model.SortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartQueryCompilerTest {

    @Test
    fun `operator field combine sort and limit matrix produces bound safe SQL`() {
        val rules = listOf(
            rule(RuleField.GENRE, RuleOp.CONTAINS, "rock"),
            rule(RuleField.ARTIST, RuleOp.EQ, "Muse"),
            rule(RuleField.YEAR, RuleOp.BETWEEN, "1990", "2000"),
            rule(RuleField.PLAY_COUNT, RuleOp.GT, "3"),
            rule(RuleField.LAST_PLAYED, RuleOp.GT, "100"),
        )
        val (sql, args) = capture(
            SmartQueryCompiler.compile(SmartPlaylistRuleSet(RuleCombine.ANY, rules, 12, SortOrder.LAST_PLAYED_DESC)),
        )

        assertTrue(sql.contains(" OR "))
        assertTrue(sql.endsWith("LIMIT ?"))
        assertEquals(listOf("%rock%", "Muse", 1990L, 2000L, 3L), args.take(5))
        assertCutoff(daysAgo = 100, actual = args[5])
        assertEquals(12L, args[6])
        assertFalse(sql.contains("Muse"))

        SortOrder.entries.forEach { order ->
            assertTrue(
                "order=$order",
                SmartQueryCompiler.compile(SmartPlaylistRuleSet(RuleCombine.ALL, emptyList(), sortOrder = order))
                    .sql.contains("ORDER BY"),
            )
        }
    }

    @Test
    fun `malformed and unsupported combinations are ignored without leaking values`() {
        val rules = listOf(
            rule(RuleField.YEAR, RuleOp.EQ, "invalid"),
            rule(RuleField.YEAR, RuleOp.BETWEEN, "1"),
            rule(RuleField.ARTIST, RuleOp.GT, "unused"),
            SmartPlaylistRule(RuleField.GENRE, RuleOp.EQ, emptyList()),
        )
        val (sql, args) = capture(SmartQueryCompiler.compile(SmartPlaylistRuleSet(RuleCombine.ALL, rules)))
        assertTrue(sql.contains("WHERE songs.isDeleted = 0 AND songs.isUnavailable = 0 AND (1 = 1)"))
        assertTrue(args.isEmpty())

        val negative = capture(SmartQueryCompiler.compile(SmartPlaylistRuleSet(RuleCombine.ALL, emptyList(), -2)))
        assertEquals(listOf(0L), negative.second)
    }

    @Test
    fun `genre rule matches curated library genres`() {
        val (sql, args) = capture(
            SmartQueryCompiler.compile(
                SmartPlaylistRuleSet(RuleCombine.ALL, listOf(rule(RuleField.GENRE, RuleOp.EQ, "J-Pop"))),
            ),
        )
        assertTrue(sql.contains("FROM song_genres sg JOIN genres g"))
        assertTrue(sql.contains("g.name = ? COLLATE NOCASE"))
        assertFalse(sql.contains("metadata_cache"))
        assertEquals(listOf("J-Pop"), args)
    }

    @Test
    fun `date added filters by age and rating never matches every song`() {
        val recent = capture(
            SmartQueryCompiler.compile(
                SmartPlaylistRuleSet(RuleCombine.ALL, listOf(rule(RuleField.DATE_ADDED, RuleOp.IN_LAST_DAYS, "7"))),
            ),
        )
        assertTrue(recent.first.contains("songs.dateAddedSec >= ?"))
        assertCutoff(daysAgo = 7, actual = recent.second.single())

        val old = capture(
            SmartQueryCompiler.compile(
                SmartPlaylistRuleSet(RuleCombine.ALL, listOf(rule(RuleField.DATE_ADDED, RuleOp.GT, "30"))),
            ),
        )
        assertTrue(old.first.contains("songs.dateAddedSec < ?"))
        assertCutoff(daysAgo = 30, actual = old.second.single())

        val (ratingSql, ratingArgs) = capture(
            SmartQueryCompiler.compile(
                SmartPlaylistRuleSet(RuleCombine.ALL, listOf(rule(RuleField.RATING, RuleOp.EQ, "5"))),
            ),
        )
        assertTrue(ratingSql.contains("AND ((0))"))
        assertTrue(ratingArgs.isEmpty())
    }

    private fun assertCutoff(daysAgo: Long, actual: Any?) {
        val expected = System.currentTimeMillis() / 1000L - daysAgo * 86_400L
        assertTrue("cutoff=$actual expected~$expected", kotlin.math.abs((actual as Long) - expected) <= 5L)
    }

    private fun rule(field: RuleField, op: RuleOp, vararg values: String) =
        SmartPlaylistRule(field, op, values.toList())

    private fun capture(query: RoomRawQuery): Pair<String, List<Any?>> {
        val statement = CapturingStatement()
        query.getBindingFunction()(statement)
        return query.sql to statement.values.toSortedMap().values.toList()
    }

    private class CapturingStatement : SQLiteStatement {
        val values = mutableMapOf<Int, Any?>()
        override fun bindNull(index: Int) { values[index] = null }
        override fun bindLong(index: Int, value: Long) { values[index] = value }
        override fun bindDouble(index: Int, value: Double) { values[index] = value }
        override fun bindText(index: Int, value: String) { values[index] = value }
        override fun bindBlob(index: Int, value: ByteArray) { values[index] = value }
        override fun getBlob(index: Int): ByteArray = unavailable()
        override fun getDouble(index: Int): Double = unavailable()
        override fun getLong(index: Int): Long = unavailable()
        override fun getText(index: Int): String = unavailable()
        override fun isNull(index: Int): Boolean = unavailable()
        override fun getColumnCount(): Int = unavailable()
        override fun getColumnName(index: Int): String = unavailable()
        override fun getColumnType(index: Int): Int = unavailable()
        override fun step(): Boolean = unavailable()
        override fun reset() = Unit
        override fun clearBindings() = values.clear()
        override fun close() = Unit

        private fun unavailable(): Nothing = error("Read operation is unavailable in a binding test")
    }
}
