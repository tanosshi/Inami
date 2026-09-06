package com.tanos.inami.data

import com.tanos.inami.model.MediaItemSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class DesktopPlaybackLifetimeTest {
    @Test
    fun `applying settings to an idle controller does not start VLC`() {
        val application = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val controller = DesktopPlaybackController(scope = application)
        try {
            val settings = com.tanos.inami.model.AppSettings()
            controller.applySettings(settings)
            controller.applySettings(settings.copy(crossfadeEnabled = true))
            controller.applySettings(settings.copy(crossfadeEnabled = false, gaplessPlaybackEnabled = false))
            assertFalse(field(controller, "engineInitialized") as Boolean)
            assertNull(field(controller, "engineInstance"))
        } finally {
            controller.release()
            application.cancel()
        }
    }

    @Test
    fun `release cancels controller work without cancelling the application or starting VLC`() {
        val application = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val controller = DesktopPlaybackController(scope = application)
            val child = application.coroutineContext[Job]!!.children.single()
            assertTrue(child.isActive)
            controller.release()
            controller.release()
            assertFalse(child.isActive)
            assertTrue(application.isActive)
            assertFalse(field(controller, "engineInitialized") as Boolean)
            assertNull(field(controller, "engineInstance"))
        } finally {
            application.cancel()
        }
    }

    @Test
    fun `resolved streams have a bounded LRU cache which is cleared on release`() {
        val application = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val controller = DesktopPlaybackController(scope = application)
        try {
            @Suppress("UNCHECKED_CAST")
            val cache = field(controller, "resolvedSpecs") as MutableMap<String, MediaItemSpec>
            repeat(10_000) { index ->
                cache[index.toString()] = MediaItemSpec(
                    id = index.toString(),
                    uri = "https://example.com/$index",
                    title = "Track $index",
                    artist = "Test",
                )
            }
            assertEquals(64, cache.size)
            assertFalse(cache.containsKey("0"))
            assertNotNull(cache["9936"])
            cache["next"] = cache.getValue("9999").copy(id = "next")
            assertTrue(cache.containsKey("9936"))
            assertFalse(cache.containsKey("9937"))
            controller.release()
            assertTrue(cache.isEmpty())
        } finally {
            controller.release()
            application.cancel()
        }
    }

    @Test
    fun `release unsubscribes favorites from a surviving application scope`() = runBlocking {
        val favorites = MutableStateFlow(emptySet<Long>())
        val repository = object : FavoritesRepository {
            override fun observeFavorites() = favorites
            override suspend fun setFavorite(songId: Long, favorite: Boolean) = Unit
            override suspend fun isFavorite(songId: Long) = false
            override fun observeFavoriteAlbums() = flowOf(emptySet<Long>())
            override suspend fun setAlbumFavorite(albumId: Long, favorite: Boolean) = Unit
            override fun observeFavoritePlaylists() = flowOf(emptySet<Long>())
            override suspend fun setPlaylistFavorite(playlistId: Long, favorite: Boolean) = Unit
        }
        val application = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val controller = DesktopPlaybackController(favoritesRepository = repository, scope = application)
        try {
            withTimeout(5_000) { favorites.subscriptionCount.first { it == 1 } }
            controller.release()
            withTimeout(5_000) { favorites.subscriptionCount.first { it == 0 } }
            assertTrue(application.isActive)
        } finally {
            controller.release()
            application.cancel()
        }
    }

    private fun field(instance: Any, name: String): Any? =
        instance.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(instance)
}
