package com.tanos.inami.data.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySearchSqlTest {

    private fun build(query: String) = buildLibrarySearchSql(parseSearchQuery(query))

    @Test
    fun `blank query builds nothing`() {
        assertNull(build("   "))
        assertNull(build("!!! ---"))
    }

    @Test
    fun `free text becomes quoted prefix terms in one MATCH`() {
        val statement = build("Night  dancer")!!
        assertTrue("songs_fts MATCH ?" in statement.sql)
        assertEquals(listOf("\"Night*\" \"dancer*\""), statement.args)
    }

    @Test
    fun `FTS operators and punctuation never reach MATCH unquoted`() {
        val statement = build("AC/DC OR \"NOT\" -live")!!
        assertEquals(listOf("\"AC*\" \"DC*\" \"OR*\" \"NOT*\" \"live*\""), statement.args)
    }

    @Test
    fun `field filters match their own FTS column`() {
        val statement = build("artist:the who album:tommy")!!
        assertEquals(listOf("artist:\"the*\" artist:\"who*\" album:\"tommy*\""), statement.args)
    }

    @Test
    fun `genre filter is an EXISTS on the genre link table`() {
        val statement = build("genre:rock")!!
        assertTrue("song_genres" in statement.sql)
        assertFalse("songs_fts" in statement.sql)
        assertEquals(listOf("%rock%"), statement.args)
    }

    @Test
    fun `language filter checks both detected lyric languages`() {
        val statement = build("lang:ja love")!!
        assertTrue("lyrics_index_state" in statement.sql)
        assertEquals(listOf("\"love*\"", "ja", "ja"), statement.args)
    }

    @Test
    fun `CJK terms fall back to a substring LIKE`() {
        val statement = build("玄師 lemon")!!
        assertEquals(listOf("\"lemon*\"", "%玄師%"), statement.args)
        assertTrue("LIKE ? ESCAPE" in statement.sql)
    }

    @Test
    fun `LIKE wildcards in values are escaped`() {
        assertEquals(listOf("%100\\%\\_pop%"), build("genre:100%_pop")!!.args)
    }

    @Test
    fun `year filter is a prefix on the year`() {
        val statement = build("year:20")!!
        assertTrue("CAST(s.year AS TEXT) LIKE ?" in statement.sql)
        assertEquals(listOf("20%"), statement.args)
    }

    @Test
    fun `placeholders and arguments line up`() {
        val statement = build("artist:米津 genre:j-pop lang:ja year:2018 lemon")!!
        assertEquals(statement.sql.count { it == '?' }, statement.args.size)
    }
}
