package com.tanos.inami.data

import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.createDesktopInamiDatabase
import com.tanos.inami.model.NavMode
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import java.nio.file.Files
import java.util.UUID
import java.util.prefs.Preferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopRepositoriesTest {
    @Test
    fun `desktop playlists persist through shared dao`() {
        val directory = Files.createTempDirectory("inami-playlist-")
        val database = createDesktopInamiDatabase(directory.resolve(InamiDatabase.NAME).toString())
        try {
            runBlocking {
                val songId = database.songDao().insert(
                    SongEntity(
                        mediaUri = "file:///music/track.flac",
                        displayName = "track.flac",
                        title = "Track",
                        artist = "Artist",
                        album = "Album",
                        durationMs = 12_000,
                    ),
                )
                val repository = DesktopPlaylistRepository(database.playlistDao(), database.songDao())
                val playlistId = repository.createPlaylist("Windows")
                repository.addToPlaylist(playlistId, listOf(songId))

                assertEquals("Windows", repository.observePlaylist(playlistId).first { it != null }?.name)
                assertEquals(listOf(songId), repository.observePlaylistTracks(playlistId).first().map { it.id })
            }
        } finally {
            database.close()
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `desktop appearance defaults to icon navigation and persists theme`() {
        val preferences = Preferences.userRoot().node("com/tanos/inami/tests/${UUID.randomUUID()}")
        try {
            runBlocking {
                val repository = DesktopAppearanceSettingsStore(preferences)
                assertEquals(NavMode.BOTTOM, repository.observeSettings().first().navMode)
                repository.setThemeMode(ThemeMode.DARK)
                repository.setThemePreset(ThemePresetId.SPOTIFY_REPLICA)
                repository.setAmoledDark(false)

                val restored = DesktopAppearanceSettingsStore(preferences).observeSettings().first()
                assertEquals(ThemeMode.DARK, restored.themeMode)
                assertEquals(ThemePresetId.SPOTIFY_REPLICA, restored.themePresetId)
                assertEquals(false, restored.amoledDark)
            }
        } finally {
            preferences.removeNode()
        }
    }
}
