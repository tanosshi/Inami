package com.tanos.inami.data.internal

import com.tanos.inami.model.SoulseekSearchItem
import org.junit.Assert.assertEquals
import org.junit.Test

class SoulseekNameOrientationTest {

    private fun item(user: String, fileName: String) = SoulseekSearchItem(username = user, fileName = fileName, sizeBytes = 1L)

    @Test
    fun `a playlist folder naming files title first is read title first`() {
        val folder = "music\\Playlist de fou malade 🤯\\"
        val items = listOf(
            item("uZLaXe", folder + "Tonight - PinkPantheress.flac"),
            item("uZLaXe", folder + "Pain - PinkPantheress.flac"),
            item("uZLaXe", folder + "Picture in My Mind - PinkPantheress; Sam Gellaitry.flac"),
        )
        val infos = SoulseekNameOrientation.parseAll(items)
        assertEquals(listOf("PinkPantheress", "PinkPantheress", "PinkPantheress; Sam Gellaitry"), infos.map { it.artist })
        assertEquals(listOf("Tonight", "Pain", "Picture in My Mind"), infos.map { it.title })
    }

    @Test
    fun `a lone title first file is read by the artist other results name`() {
        val items = listOf(
            item("a", "Music\\PinkPantheress - Stateside.flac"),
            item("b", "Downloads\\PinkPantheress - Illegal.mp3"),
            item("c", "Playlist\\Pain - PinkPantheress.flac"),
        )
        val pain = SoulseekNameOrientation.parseAll(items).last()
        assertEquals("PinkPantheress", pain.artist)
        assertEquals("Pain", pain.title)
    }

    @Test
    fun `artist first names stay as they are`() {
        val folder = "@@x\\Music\\Singles\\"
        val items = listOf(
            item("u", folder + "PinkPantheress - Tonight.flac"),
            item("u", folder + "PinkPantheress - Pain.flac"),
            item("v", "Music\\Nena - 99 Luftballons.mp3"),
        )
        val infos = SoulseekNameOrientation.parseAll(items)
        assertEquals(listOf("PinkPantheress", "PinkPantheress", "Nena"), infos.map { it.artist })
        assertEquals(listOf("Tonight", "Pain", "99 Luftballons"), infos.map { it.title })
    }

    @Test
    fun `credits and name lists mark the sides of a single file`() {
        assertEquals(
            SoulseekTrackInfo("PinkPantheress; Rema", "Another life (feat. Rema)", "Playlist"),
            SoulseekMatching.parseTrackInfo("Music\\Playlist\\Another life (feat. Rema) - PinkPantheress; Rema.flac"),
        )
        assertEquals(
            SoulseekTrackInfo("PinkPantheress", "Pain", "Fancy That"),
            SoulseekMatching.parseTrackInfo("Music\\PinkPantheress\\Fancy That\\Pain - PinkPantheress.flac"),
        )
    }
}
