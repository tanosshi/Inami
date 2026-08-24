package com.tanos.inami.data.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryParserTest {

    @Test
    fun `plain text has no filters`() {
        val parsed = parseSearchQuery("night dancer")
        assertEquals("night dancer", parsed.text)
        assertTrue(parsed.filters.isEmpty())
    }

    @Test
    fun `artist filter without space`() {
        val parsed = parseSearchQuery("artist:hi")
        assertEquals("", parsed.text)
        assertEquals("hi", parsed.filters[SearchField.ARTIST])
    }

    @Test
    fun `artist filter with space after the colon`() {
        val parsed = parseSearchQuery("artist: hi")
        assertEquals("hi", parsed.filters[SearchField.ARTIST])
        assertEquals("", parsed.text)
    }

    @Test
    fun `filter value runs until the next recognized filter`() {
        val parsed = parseSearchQuery("artist:daft punk album:discovery")
        assertEquals("daft punk", parsed.filters[SearchField.ARTIST])
        assertEquals("discovery", parsed.filters[SearchField.ALBUM])
    }

    @Test
    fun `free text before a filter is preserved`() {
        val parsed = parseSearchQuery("one more time artist:daft punk")
        assertEquals("one more time", parsed.text)
        assertEquals("daft punk", parsed.filters[SearchField.ARTIST])
    }

    @Test
    fun `quoted values keep their spaces`() {
        val parsed = parseSearchQuery("artist:\"the who\" title:baba")
        assertEquals("the who", parsed.filters[SearchField.ARTIST])
        assertEquals("baba", parsed.filters[SearchField.TITLE])
    }

    @Test
    fun `unknown prefixes stay plain text`() {
        val parsed = parseSearchQuery("foo:bar artist:x")
        assertEquals("foo:bar", parsed.text)
        assertEquals("x", parsed.filters[SearchField.ARTIST])
    }

    @Test
    fun `tag aliases map to genre`() {
        assertEquals("rock", parseSearchQuery("tag:rock").filters[SearchField.GENRE])
        assertEquals("rock", parseSearchQuery("tags:rock").filters[SearchField.GENRE])
        assertEquals("rock", parseSearchQuery("genre:rock").filters[SearchField.GENRE])
    }

    @Test
    fun `field alias is case-insensitive`() {
        assertEquals("x", parseSearchQuery("ARTIST:x").filters[SearchField.ARTIST])
    }

    @Test
    fun `year filter matches exact and prefix`() {
        assertTrue(matchesSearchField(SearchField.YEAR, "2020", "t", "a", "al", 2020, emptyList()))
        assertTrue(matchesSearchField(SearchField.YEAR, "20", "t", "a", "al", 2020, emptyList()))
        assertFalse(matchesSearchField(SearchField.YEAR, "2021", "t", "a", "al", 2020, emptyList()))
        assertFalse(matchesSearchField(SearchField.YEAR, "2020", "t", "a", "al", null, emptyList()))
    }

    @Test
    fun `field matching is contains and case-insensitive`() {
        assertTrue(matchesSearchField(SearchField.ARTIST, "yoa", "t", "YOASOBI", "al", null, emptyList()))
        assertTrue(matchesSearchField(SearchField.ALBUM, "book", "t", "a", "The Book", null, emptyList()))
        assertTrue(matchesSearchField(SearchField.TITLE, "night", "Racing into the Night", "a", "al", null, emptyList()))
        assertFalse(matchesSearchField(SearchField.ARTIST, "ado", "t", "YOASOBI", "al", null, emptyList()))
    }

    @Test
    fun `genre matches any linked genre`() {
        assertTrue(matchesSearchField(SearchField.GENRE, "pop", "t", "a", "al", null, listOf("J-Pop", "Rock")))
        assertFalse(matchesSearchField(SearchField.GENRE, "jazz", "t", "a", "al", null, listOf("Rock")))
    }

    @Test
    fun `filter only query keeps empty text`() {
        val parsed = parseSearchQuery("year:1999")
        assertTrue(parsed.hasFilters)
        assertEquals("", parsed.text)
    }

    @Test
    fun `language Russian normalizes to ru`() {
        assertEquals("ru", parseSearchQuery("language:Russian").language)
        assertEquals("", parseSearchQuery("language:Russian").text)
    }

    @Test
    fun `language tag is case-insensitive`() {
        assertEquals("ru", parseSearchQuery("language:russian").language)
        assertEquals("ru", parseSearchQuery("language:RUSSIAN").language)
        assertEquals("ru", parseSearchQuery("LANGUAGE:Russian").language)
    }

    @Test
    fun `language value is only the first token remaining text stays free`() {
        val parsed = parseSearchQuery("language:Russian rock")
        assertEquals("ru", parsed.language)
        assertEquals("rock", parsed.text)
    }

    @Test
    fun `language accepts iso codes`() {
        assertEquals("es", parseSearchQuery("language:es").language)
        assertEquals("ja", parseSearchQuery("lang:ja").language)
    }

    @Test
    fun `unknown language tag is dropped from filters`() {
        val parsed = parseSearchQuery("language:Klingon rock")
        assertEquals(null, parsed.language)
        assertEquals("rock", parsed.text)
    }
}
