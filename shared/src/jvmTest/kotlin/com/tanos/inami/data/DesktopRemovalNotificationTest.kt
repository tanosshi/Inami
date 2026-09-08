package com.tanos.inami.data

import com.tanos.inami.database.*
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DesktopRemovalNotificationTest {
    private inline fun <reified T> stub(noinline action: (String, Array<out Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            action(method.name, args ?: emptyArray())
        } as T

    @Test fun removalNotifiesOnlyAfterSuccessfulStorage() = runBlocking {
        var stored = false
        var fail = true
        val notifications = mutableListOf<Set<Long>>()
        val songs = stub<SongDao> { name, _ ->
            check(name == "recycle")
            if (fail) error("Database is read-only")
            stored = true
            Unit
        }
        val repository = DesktopMusicRepository(songs,
            stub<AlbumDao> { _, _ -> error("unused") }, stub<ArtistDao> { _, _ -> error("unused") },
            stub<GenreDao> { _, _ -> error("unused") }, onSongsRemoved = {
                assertTrue(stored)
                notifications += it
            })
        assertTrue(runCatching { repository.recycleSongs(listOf(1, 2)) }.isFailure)
        assertTrue(notifications.isEmpty())
        assertFalse(repository.recycleSongs(emptyList()))
        fail = false
        assertTrue(repository.recycleSongs(listOf(1, 2, 1)))
        assertEquals(listOf(setOf(1L, 2L)), notifications)
    }
}
