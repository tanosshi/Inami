package com.tanos.inami.data

import java.nio.file.Files
import java.util.UUID
import java.util.prefs.Preferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class DesktopFavoritesRepositoryTest {
    private val directory = Files.createTempDirectory("inami-favorites-")
    private val file = directory.resolve("favorites.json")
    private val legacy = Preferences.userRoot().node("inami-favorites-test-" + UUID.randomUUID())

    @After fun cleanup() {
        legacy.removeNode()
        directory.toFile().deleteRecursively()
    }

    @Test fun favouritesMoveOverFromPreferencesOnce() = runBlocking<Unit> {
        legacy.put("favoriteSongIds", "1,2,3")
        legacy.put("favoriteAlbumIds", "7")
        val favorites = DesktopFavoritesRepository(file, legacy)
        assertEquals(setOf(1L, 2L, 3L), favorites.observeFavorites().first())
        assertEquals(setOf(7L), favorites.observeFavoriteAlbums().first())
        assertEquals("", legacy.get("favoriteSongIds", ""))

        favorites.setFavorite(2, false)
        // A later start reads the file; the emptied Preferences node changes nothing.
        val again = DesktopFavoritesRepository(file, legacy)
        assertEquals(setOf(1L, 3L), again.observeFavorites().first())
        assertTrue(again.isFavorite(1))
        assertFalse(again.isFavorite(2))
    }

    @Test fun concurrentChangesAreAllKeptWithoutASizeCap() = runBlocking<Unit> {
        val favorites = DesktopFavoritesRepository(file)
        (0 until 8).map { worker ->
            async(Dispatchers.IO) { (0 until 300).forEach { favorites.setFavorite(worker * 1_000L + it, true) } }
        }.awaitAll()
        assertEquals(2_400, favorites.observeFavorites().first().size)
        assertEquals(2_400, DesktopFavoritesRepository(file).observeFavorites().first().size)
    }

    @Test fun anUnreadableFileIsKeptAsideInsteadOfOverwritten() = runBlocking<Unit> {
        Files.writeString(file, "{ not json")
        val favorites = DesktopFavoritesRepository(file)
        assertEquals(emptySet<Long>(), favorites.observeFavorites().first())
        assertEquals("{ not json", Files.readString(directory.resolve("favorites.json.bad")))
        favorites.setPlaylistFavorite(5, true)
        assertEquals(setOf(5L), DesktopFavoritesRepository(file).observeFavoritePlaylists().first())
    }
}
