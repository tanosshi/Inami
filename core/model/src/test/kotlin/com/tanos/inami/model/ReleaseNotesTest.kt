package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReleaseNotesTest {
    @Test
    fun `highlights keep their icon and place, and sections come in reading order`() {
        val notes = ReleaseNotes.parse(
            """
            <!-- version=1.2 important="Downloads work again" -->
            ## Highlights

            - **Search finds every setting.** Also by the [old](https://example.org) names. <!-- icon=search open=settings:PLAYER/LIKE_DOWNLOADS -->
            - A line without a bold part

            ## Fixed
            - Skipping songs no longer stutters.
            ## New
            - Notes with `code` read as text.
            ## Known problems
            - Not shown.
            """.trimIndent(),
        )!!
        assertEquals("1.2", notes.version)
        assertEquals("Downloads work again", notes.important)
        assertEquals(
            listOf(
                ReleaseHighlight("Search finds every setting", "Also by the old names.", "search", "settings:PLAYER/LIKE_DOWNLOADS"),
                ReleaseHighlight("A line without a bold part"),
            ),
            notes.highlights,
        )
        assertEquals(listOf(ReleaseSectionKind.NEW, ReleaseSectionKind.FIXED), notes.sections.map { it.kind })
        assertEquals("Notes with code read as text.", notes.sections.first().lines.single())
    }

    @Test
    fun `text by hand gives no notes and the tag names the version`() {
        assertNull(ReleaseNotes.parse("Inami full build, all ABIs.", version = "1.1"))
        assertEquals("1.1", ReleaseNotes.parse("## Fixed\r\n- One thing.\r\n", version = "1.1")?.version)
        assertNull(ReleaseNotes.parse("## Fixed\n- One thing."))
    }

    @Test
    fun `a build without online music leaves out what it can't do`() {
        val markdown = "<!-- version=1.2 -->\n## New\n- Playlists come over. <!-- needs=online -->\n- A new widget."
        fun lines(online: Boolean) = ReleaseNotes.parse(markdown, onlineMusic = online)!!.sections.single().lines
        assertEquals(listOf("Playlists come over.", "A new widget."), lines(online = true))
        assertEquals(listOf("A new widget."), lines(online = false))
    }

    @Test
    fun `every notes file of this repository can be shown`() {
        val files = File("../../release-notes").listFiles { file -> file.extension == "md" }.orEmpty()
        assertTrue(files.isNotEmpty())
        files.forEach { file ->
            val notes = ReleaseNotes.parse(file.readText())
            assertTrue(file.name, notes != null && notes.highlights.size in 1..3)
            assertTrue(file.name, notes!!.highlights.all { it.text.isNotEmpty() })
            assertTrue(file.name, ReleaseNotes.parse(file.readText(), onlineMusic = false) != null)
        }
    }
}
