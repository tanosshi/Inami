package com.tanos.inami.data.internal

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommonsCreditsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `file names come from FilePath and upload urls`() {
        assertEquals(
            "Björk at Fuji Rock.jpg",
            CommonsCredits.fileName("https://commons.wikimedia.org/wiki/Special:FilePath/Bj%C3%B6rk%20at%20Fuji_Rock.jpg?width=500"),
        )
        assertEquals(
            "Radiohead live.jpg",
            CommonsCredits.fileName("https://upload.wikimedia.org/wikipedia/commons/a/ab/Radiohead_live.jpg"),
        )
        assertEquals(
            "Radiohead live.jpg",
            CommonsCredits.fileName(
                "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Radiohead_live.jpg/320px-Radiohead_live.jpg",
            ),
        )
        assertNull(CommonsCredits.fileName("https://e-cdns-images.dzcdn.net/images/artist/x/500x500.jpg"))
        assertNull(CommonsCredits.fileName("https://upload.wikimedia.org/wikipedia/en/a/ab/Local.jpg"))
    }

    @Test
    fun `parse follows normalisation and strips author html`() {
        val body = """
            {"query":{
              "normalized":[{"from":"File:radiohead live.jpg","to":"File:Radiohead live.jpg"}],
              "pages":[
                {"title":"File:Radiohead live.jpg","imageinfo":[{
                  "descriptionurl":"https://commons.wikimedia.org/wiki/File:Radiohead_live.jpg",
                  "extmetadata":{
                    "Artist":{"value":"<a href=\"//commons.wikimedia.org/wiki/User:Jo\">Jo &amp; Sam</a>"},
                    "LicenseShortName":{"value":"CC BY-SA 4.0"},
                    "LicenseUrl":{"value":"https://creativecommons.org/licenses/by-sa/4.0"}
                  }}]},
                {"title":"File:Gone.jpg","missing":true}
              ]}}
        """.trimIndent()

        val result = CommonsCredits.parse(body, listOf("radiohead live.jpg", "Gone.jpg"), json)

        assertEquals(setOf("radiohead live.jpg"), result.keys)
        val meta = result.getValue("radiohead live.jpg")
        assertEquals("Jo & Sam", meta.author)
        assertEquals("CC BY-SA 4.0", meta.license)
        assertEquals("https://creativecommons.org/licenses/by-sa/4.0", meta.licenseUrl)
        assertEquals("https://commons.wikimedia.org/wiki/File:Radiohead_live.jpg", meta.pageUrl)
    }

    @Test
    fun `file page uses underscores`() {
        assertEquals("https://commons.wikimedia.org/wiki/File:A_b.jpg", CommonsCredits.filePage("A b.jpg"))
    }
}
