package com.tanos.inami.remote.host

import com.tanos.inami.data.PlayerController
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.createTestInamiDatabase
import com.tanos.inami.remote.server.RemoteServerException
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RoomRemoteFileActionsTest {
    private val directory = Files.createTempDirectory("inami-host-file-actions-")
    private val database = createTestInamiDatabase(directory.resolve(InamiDatabase.NAME).toString())
    private val removedFromQueue = mutableListOf<Set<Long>>()
    private val player = Proxy.newProxyInstance(PlayerController::class.java.classLoader, arrayOf(PlayerController::class.java)) { _, method, args ->
        @Suppress("UNCHECKED_CAST")
        if (method.name == "removeRecycledSongs") removedFromQueue += args!![0] as Set<Long>
        null
    } as PlayerController
    private val actions = RoomRemoteFileActions(database.songDao(), player, Dispatchers.Unconfined, nowSec = { 1_000 })

    @After fun cleanup() {
        database.close()
        directory.toFile().deleteRecursively()
    }

    private suspend fun song(title: String) = database.songDao().insert(
        SongEntity(mediaUri = "file:///C:/Music/$title.mp3", displayName = title, title = title, artist = "Air", album = "Moon Safari", durationMs = 1_000))

    @Test fun songsGoToTheHostsOwnRecycleBinAndBack() = runBlocking<Unit> {
        val first = song("One")
        val second = song("Two")

        // Unknown songs and repeats are skipped; only the songs that changed are reported.
        assertEquals(listOf(first.toString()), actions.recycle(listOf(first.toString(), first.toString(), "999")))
        assertEquals(listOf(setOf(first)), removedFromQueue)
        assertEquals(listOf(first), database.songDao().recycledIds(listOf(first, second)))
        assertEquals(emptyList<String>(), actions.recycle(listOf(first.toString())))

        // Restoring only touches songs in the bin.
        assertEquals(listOf(first.toString()), actions.restore(listOf(first.toString(), second.toString())))
        assertEquals(listOf(first, second), database.songDao().liveIds(listOf(first, second)).sorted())
        assertEquals(listOf(setOf(first)), removedFromQueue)
    }

    @Test fun malformedIdsAreRejected() = runBlocking<Unit> {
        assertThrows(RemoteServerException::class.java) { runBlocking { actions.recycle(listOf("../1")) } }
    }
}
