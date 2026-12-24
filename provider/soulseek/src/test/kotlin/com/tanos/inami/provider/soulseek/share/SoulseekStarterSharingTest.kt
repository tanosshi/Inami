package com.tanos.inami.provider.soulseek.share

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SoulseekStarterSharingTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun entry(name: String) = ShareEntry("Music\\$name.flac", "/music/$name.flac", 1_000)

    private fun saved(name: String, good: Boolean = true) =
        ShareCandidate(ShareEntry("Inami Downloads\\$name.flac", "/downloads/$name.flac", 1_000), good)

    private fun names(own: Int, saved: List<ShareCandidate>, excluded: Set<String> = emptySet()) =
        starterSongs(List(own) { entry("own$it") }, saved, excluded).map { it.location.substringAfterLast('/').removeSuffix(".flac") }

    @Test
    fun `good downloads fill the share up to five, oldest first`() {
        val downloads = List(7) { saved("d$it") }
        assertEquals(listOf("d0", "d1", "d2", "d3", "d4"), names(own = 0, downloads))
        assertEquals(listOf("d0", "d1"), names(own = 3, downloads))
        assertEquals(emptyList<String>(), names(own = 5, downloads))
    }

    @Test
    fun `poor, left out and already shared downloads are skipped`() {
        val downloads = listOf(saved("poor", good = false), saved("out"), saved("good"), saved("good"))
        assertEquals(listOf("good"), names(own = 0, downloads, excluded = setOf("/downloads/out.flac")))
        val own = ShareCandidate(entry("own0"), true)
        assertEquals(listOf("good"), names(own = 1, listOf(own, saved("good"))))
    }

    @Test
    fun `saved songs survive a restart and a torn line`() {
        val file = File(folder.root, "saved")
        val first = SavedSong("/a.flac", "a.flac", meetsBar = true)
        val second = SavedSong("content://b", "b.mp3", meetsBar = false, kbps = 128, seconds = 200)
        SoulseekSavedSongs(file).apply {
            add(first)
            add(second)
            add(first)
        }
        file.appendText("true\t0\t")
        assertEquals(listOf(first, second), SoulseekSavedSongs(file).all())

        SoulseekSavedSongs(file).forget(setOf("/a.flac"))
        assertEquals(listOf(second), SoulseekSavedSongs(file).all())
    }

    @Test
    fun `a song downloaded again keeps one line with its new quality`() {
        val songs = SoulseekSavedSongs(File(folder.root, "saved"))
        songs.add(SavedSong("/a.mp3", "a.mp3", meetsBar = false, kbps = 128))
        songs.add(SavedSong("/a.mp3", "a.mp3", meetsBar = true, kbps = 320))
        assertEquals(listOf(320), songs.all().map(SavedSong::kbps))
    }
}
