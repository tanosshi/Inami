package com.tanos.inami.remote.session

import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.HomeStatsRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class SwitchingBackendTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val calls = CopyOnWriteArrayList<String>()

    @After fun cleanup() = scope.cancel()

    private class Fake(val name: String, calls: MutableList<String>) {
        val state = MutableStateFlow(PlaybackState(currentSong = Song(1, name, "A", "", 1_000, sourceUri = "x")))
        val player: PlayerController = proxy(calls, name) { method ->
            when (method) {
                "getState", "getStructuralState" -> state
                "getPositionState" -> MutableStateFlow(PlaybackPositionState())
                else -> Unit
            }
        }
        val music: MusicRepository = proxy(calls, name) { method ->
            when (method) {
                "observeSongs" -> flowOf(listOf(Song(2, "$name song", "A", "", 1_000, sourceUri = "x")))
                "getSong" -> Song(3, "$name got", "A", "", 1_000, sourceUri = "x")
                else -> null
            }
        }
        val services = LocalBackendServices(BackendKey.Local(name), player, music, proxy<PlaylistRepository>(calls, name) { null },
            proxy<FavoritesRepository>(calls, name) { null },
            proxy<LyricsRepository>(calls, name) { if (it == "getLastSourceReport") MutableStateFlow(null) else null },
            proxy<HomeStatsRepository>(calls, name) { if (it == "getState") MutableStateFlow(com.tanos.inami.data.HomeStats()) else null })
    }

    /** A call with a default body that isn't passed on compiles, and then does nothing. */
    @Test fun everyRepositoryCallIsPassedOn() {
        listOf(
            PlaylistRepository::class.java to SwitchingPlaylistRepository::class.java,
            MusicRepository::class.java to SwitchingMusicRepository::class.java,
            FavoritesRepository::class.java to SwitchingFavoritesRepository::class.java,
        ).forEach { (repository, switching) ->
            val source = java.io.File("src/main/kotlin/com/tanos/inami/remote/session/SwitchingBackend.kt").readText()
                .substringAfter("class ${switching.simpleName}(").substringBefore("\nclass ")
            val missing = repository.methods.map { it.name }.filterNot { '$' in it }.distinct().filterNot { "fun $it(" in source }
            assertEquals(repository.simpleName, emptyList<String>(), missing)
        }
    }

    @Test fun screensFollowTheActiveBackendWithoutEverOwningAPlayer() = runBlocking<Unit> {
        val phone = Fake("phone", calls)
        val pc = Fake("pc", calls)
        val active = MutableStateFlow<InamiBackendServices>(phone.services)
        val switching = SwitchingBackend(active, scope)

        val songs = CopyOnWriteArrayList<String>()
        val collector = scope.launch { switching.music.observeSongs().collect { list -> songs += list.single().title } }
        withTimeout(2_000) { while (songs.isEmpty()) kotlinx.coroutines.delay(10) }
        assertEquals("phone got", switching.music.getSong(3)?.title)
        assertEquals("phone", switching.playback.state.value.currentSong?.title)

        active.value = pc.services
        withTimeout(2_000) { while (songs.size < 2) kotlinx.coroutines.delay(10) }
        assertEquals(listOf("phone song", "pc song"), songs.toList())
        assertEquals("pc got", switching.music.getSong(3)?.title)
        withTimeout(2_000) { switching.playback.state.first { it.currentSong?.title == "pc" } }
        pc.state.value = PlaybackState(currentSong = Song(1, "pc next", "A", "", 1_000, sourceUri = "x"))
        withTimeout(2_000) { switching.playback.state.first { it.currentSong?.title == "pc next" } }

        switching.playback.play()
        switching.playback.release()
        switching.playback.setRemoteSourceResolver(null)
        assertEquals(listOf("pc.play"), calls.filter { it.endsWith(".play") || it.endsWith(".release") || it.endsWith("Resolver") })
        collector.cancel()
    }
}

private inline fun <reified T> proxy(calls: MutableList<String>, name: String, crossinline answer: (String) -> Any?): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        when (method.name) {
            "hashCode" -> name.hashCode()
            "toString" -> name
            "equals" -> false
            else -> {
                if (!method.name.startsWith("get") && !method.name.startsWith("observe")) calls += "$name.${method.name}"
                answer(method.name)
            }
        }
    } as T
