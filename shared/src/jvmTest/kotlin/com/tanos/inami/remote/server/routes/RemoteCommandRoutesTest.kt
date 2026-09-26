package com.tanos.inami.remote.server.routes

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.remote.host.RemoteArtworkSize
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.installRemoteHost
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

class RemoteCommandRoutesTest {
    private suspend fun ApplicationTestBuilder.post(f: CommandFixture, path: String, body: String = "{}"): HttpResponse =
        client.post("/api/v1/$path") { bearerAuth(f.base.token); contentType(ContentType.Application.Json); setBody(body) }
    private suspend fun ApplicationTestBuilder.queue(f: CommandFixture): RemoteQueueSnapshot =
        RemoteProtocol.json.decodeFromString(client.get("/api/v1/queue") { bearerAuth(f.base.token) }.bodyAsText())

    @Test fun stagedQueueChangesPlaybackExactlyOnceAtTheChosenOccurrence() = testApplication {
        val f = CommandFixture()
        application { installRemoteHost(f.server) }
        val original = queue(f)
        val songs = List(1200) { (it % 3 + 1).toString() }
        for ((number, batch) in songs.chunked(500).withIndex()) {
            val request = com.tanos.inami.remote.transport.RemotePlayItemRequest(
                songIds = batch, startIndex = 700, expectedQueueRevision = original.revision,
                stage = com.tanos.inami.remote.transport.RemoteQueueStage("build", number * 500, songs.size),
            )
            val wire = RemoteProtocol.json.encodeToString(com.tanos.inami.remote.transport.RemotePlayItemRequest.serializer(), request)
            val response = post(f, "player/play-item", wire)
            assertEquals(response.bodyAsText(), HttpStatusCode.OK, response.status)
            if (number < 2) {
                assertTrue(f.calls.isEmpty())
                assertEquals(original, queue(f))
            }
        }
        assertEquals(listOf("setQueue"), f.calls)
        assertEquals(songs, f.state.value.queue.map { it.id.toString() })
        assertEquals(700, f.state.value.currentIndex)
        assertEquals(1200, queue(f).items.map { it.itemId }.distinct().size)
    }

    @Test fun orderOnlyChangesAdvanceTheQueueRevisionAndPreserveOccurrences() = testApplication {
        val f = CommandFixture()
        application { installRemoteHost(f.server) }
        val original = queue(f)
        f.state.value = f.state.value.copy(shuffleEnabled = true, playOrder = listOf(2, 0, 1))
        val updated = queue(f)
        assertTrue(updated.revision > original.revision)
        assertEquals(original.items, updated.items)
        assertEquals(listOf(2, 0, 1), updated.playOrder)
    }

    @Test fun playbackChangeDuringTargetLookupReportsConflictWithoutMutating() = testApplication {
        val f = CommandFixture()
        f.base.registry.changeAccess("pc", RemoteAccessLevel.CUSTOM, RemoteClientPermissions(setOf(
            com.tanos.inami.model.RemotePermission.PLAYLIST_EDIT,
            com.tanos.inami.model.RemotePermission.FAVOURITES_EDIT,
        )))
        f.items.add(RemotePlaylistItemDto("extra", "3", 2))
        f.onAccessibleCheck = { f.state.value = f.state.value.copy(isPlaying = !f.state.value.isPlaying) }
        application { installRemoteHost(f.server) }
        val response = client.put("/api/v1/favorites/song/3") {
            bearerAuth(f.base.token); contentType(ContentType.Application.Json); setBody("""{"favorite":true}""")
        }
        assertEquals(response.bodyAsText(), HttpStatusCode.Conflict, response.status)
        assertTrue(f.calls.isEmpty())
    }

    @Test fun playbackCommandsReachExistingHostPlayer() = testApplication {
        val f = CommandFixture()
        application { installRemoteHost(f.server) }
        for (command in listOf("play", "pause", "toggle", "next", "previous")) {
            assertEquals(command, HttpStatusCode.OK, post(f, "player/$command").status)
        }
        assertEquals(HttpStatusCode.OK, post(f, "player/seek", """{"positionMs":5000}""").status)
        assertEquals(5000L, f.position.value.positionMs)
        f.state.value = f.state.value.copy(durationMs = 0)
        assertEquals(HttpStatusCode.OK, post(f, "player/seek", """{"positionMs":7000}""").status)
        assertEquals(7000L, f.position.value.positionMs)
        assertEquals(HttpStatusCode.OK, post(f, "player/shuffle", """{"enabled":true}""").status)
        assertEquals(HttpStatusCode.OK, post(f, "player/repeat", """{"mode":"ALL"}""").status)
        val current = queue(f)
        assertEquals(HttpStatusCode.OK, post(f, "player/play-item",
            """{"queueItemId":"${current.items.last().itemId}","expectedQueueRevision":${current.revision}}""").status)
        assertEquals(2, f.state.value.currentIndex)
        assertTrue(f.calls.containsAll(listOf("play", "pause", "skipToNext", "skipToPrevious", "seek", "shuffle", "repeat", "index")))
        val fresh = post(f, "player/play-item", """{"songIds":["2","1"],"startIndex":1}""")
        assertEquals(HttpStatusCode.OK, fresh.status)
        assertEquals(listOf(2L, 1L), f.state.value.queue.map { it.id })
        assertFalse(fresh.bodyAsText().contains("/private/"))
    }

    @Test fun twoDevicesSeekingTogetherLeaveOnePositionTheyBothSee() = testApplication {
        // G25: a phone and a PC both drag the seek bar of the same host at once.
        val f = CommandFixture()
        val second = f.base.registry.issue(
            com.tanos.inami.remote.protocol.RemoteClientInfo("tablet", "Tablet", platform = com.tanos.inami.remote.protocol.RemotePlatform.ANDROID),
            com.tanos.inami.model.RemoteAccessLevel.LIBRARY_AND_PLAYLISTS,
            com.tanos.inami.remote.protocol.RemoteClientPermissions(
                com.tanos.inami.remote.host.RemoteAccessPolicy.permissionsFor(com.tanos.inami.model.RemoteAccessLevel.LIBRARY_AND_PLAYLISTS)),
        ).token
        application { installRemoteHost(f.server) }
        suspend fun seek(token: String, positionMs: Long): RemotePlaybackSnapshot {
            val response = client.post("/api/v1/player/seek") {
                bearerAuth(token); contentType(ContentType.Application.Json); setBody("""{"positionMs":$positionMs}""")
            }
            assertEquals(response.bodyAsText(), HttpStatusCode.OK, response.status)
            return RemoteProtocol.json.decodeFromString(response.bodyAsText())
        }
        val requested = (1..20).map { it * 1_000L }
        val answers = kotlinx.coroutines.coroutineScope {
            requested.mapIndexed { index, positionMs ->
                async { seek(if (index % 2 == 0) f.base.token else second, positionMs) }
            }.awaitAll()
        }
        // Every seek was applied once, in some order; nobody saw a position nobody asked for.
        assertEquals(requested.size, f.calls.count { it == "seek" })
        assertTrue(answers.all { it.positionMs in requested })
        assertTrue(f.position.value.positionMs in requested)
        // Both devices then read the same position and revision.
        val first = RemoteProtocol.json.decodeFromString<RemotePlaybackSnapshot>(
            client.get("/api/v1/player") { bearerAuth(f.base.token) }.bodyAsText())
        val other = RemoteProtocol.json.decodeFromString<RemotePlaybackSnapshot>(
            client.get("/api/v1/player") { bearerAuth(second) }.bodyAsText())
        assertEquals(f.position.value.positionMs, first.positionMs)
        assertEquals(first.positionMs, other.positionMs)
        assertEquals(first.revision, other.revision)
        assertTrue(answers.all { it.revision <= first.revision })
    }

    @Test fun queueMutationsKeepDuplicateOccurrenceIdentityAndRejectStaleEdits() = testApplication {
        val f = CommandFixture()
        application { installRemoteHost(f.server) }
        val first = queue(f)
        assertEquals(3, first.items.map { it.itemId }.distinct().size)
        val secondDuplicate = first.items[1].itemId
        val moved = post(f, "queue/move", """{"itemId":"$secondDuplicate","toIndex":2,"expectedRevision":${first.revision}}""")
        assertEquals(HttpStatusCode.OK, moved.status)
        val afterMove = RemoteProtocol.json.decodeFromString<RemoteQueueSnapshot>(moved.bodyAsText())
        assertEquals(secondDuplicate, afterMove.items.last().itemId)
        assertEquals(first.items.first().itemId, afterMove.items.first().itemId)
        assertEquals(HttpStatusCode.Conflict, post(f, "queue/remove",
            """{"itemIds":["$secondDuplicate"],"expectedRevision":${first.revision}}""").status)
        assertEquals(HttpStatusCode.OK, post(f, "queue/remove",
            """{"itemIds":["$secondDuplicate"],"expectedRevision":${afterMove.revision}}""").status)
        var q = queue(f)
        assertEquals(listOf("1", "2"), q.items.map { it.songId })
        assertEquals(HttpStatusCode.OK, post(f, "queue/add", """{"songIds":["3"],"expectedRevision":${q.revision}}""").status)
        q = queue(f)
        assertEquals(HttpStatusCode.OK, post(f, "queue/play-next", """{"songIds":["2","1"],"expectedRevision":${q.revision}}""").status)
        assertEquals(listOf("1", "2", "1", "2", "3"), queue(f).items.map { it.songId })
        assertTrue(f.calls.containsAll(listOf("move", "remove", "add", "playNext")))
    }

    @Test fun largeQueueEditsWaitLongerForTheHostPlayer() = testApplication {
        val f = CommandFixture()
        application { installRemoteHost(f.server) }
        assertTrue(RemoteHostCommandHandler.queueApplyBudgetMs(5_000) > RemoteHostCommandHandler.queueApplyBudgetMs(3))
        assertEquals(15_000L, RemoteHostCommandHandler.queueApplyBudgetMs(1_000_000))
        f.server.commandHandler.queueWaitMs = { size -> if (size >= 5) 3_000L else 100L }
        f.queueApplyDelayMs = 600
        var q = queue(f)
        assertEquals(HttpStatusCode.ServiceUnavailable, post(f, "queue/remove",
            """{"itemIds":["${q.items.last().itemId}"],"expectedRevision":${q.revision}}""").status)
        kotlinx.coroutines.withTimeout(3_000) { while (f.state.value.queue.size != 2) kotlinx.coroutines.delay(10) }
        q = queue(f)
        assertEquals(listOf("1", "1"), q.items.map { it.songId })
        val replaced = post(f, "player/play-item", """{"songIds":["3","3","3","2","1"],"startIndex":0,"expectedQueueRevision":${q.revision}}""")
        assertEquals(replaced.bodyAsText(), HttpStatusCode.OK, replaced.status)
        assertEquals(listOf("3", "3", "3", "2", "1"), queue(f).items.map { it.songId })
    }

    @Test fun playlistMutationContractsPreserveDuplicatesAndRejectConflicts() = testApplication {
        val f = CommandFixture()
        application { installRemoteHost(f.server) }
        assertEquals(HttpStatusCode.OK, post(f, "playlists", """{"name":"Created"}""").status)
        var revision = f.playlist.revision
        val renamed = client.patch("/api/v1/playlists/p") {
            bearerAuth(f.base.token); contentType(ContentType.Application.Json)
            setBody("""{"name":"Renamed","expectedRevision":$revision}""")
        }
        assertEquals(HttpStatusCode.OK, renamed.status)
        assertEquals("Renamed", f.playlist.name)
        assertEquals(HttpStatusCode.Conflict, post(f, "playlists/p/items",
            """{"songIds":["1"],"expectedRevision":$revision}""").status)
        revision = f.playlist.revision
        assertEquals(HttpStatusCode.OK, post(f, "playlists/p/items",
            """{"songIds":["1"],"expectedRevision":$revision}""").status)
        revision = f.playlist.revision
        assertEquals(HttpStatusCode.OK, post(f, "playlists/p/items/move",
            """{"itemId":"p-b","toIndex":0,"expectedRevision":$revision}""").status)
        assertEquals("p-b", f.items.first().itemId)
        revision = f.playlist.revision
        assertEquals(HttpStatusCode.OK, post(f, "playlists/p/items/remove",
            """{"itemIds":["p-a"],"expectedRevision":$revision}""").status)
        assertEquals(listOf("p-b", "new-0"), f.items.map { it.itemId })
        val deleted = client.delete("/api/v1/playlists/p?expectedRevision=${f.playlist.revision}") { bearerAuth(f.base.token) }
        assertEquals(HttpStatusCode.OK, deleted.status)
        assertTrue(f.calls.containsAll(listOf("create", "rename", "playlistAdd", "playlistMove", "playlistRemove", "delete")))
    }

    @Test fun lyricsArtworkEtagAndSharingAreEnforced() = testApplication {
        val f = CommandFixture()
        application { installRemoteHost(f.server) }
        val lyrics = client.get("/api/v1/lyrics/1") { bearerAuth(f.base.token) }
        assertEquals(HttpStatusCode.OK, lyrics.status)
        assertTrue(lyrics.bodyAsText().contains("Hello"))
        val art = client.get("/api/v1/artwork/song/1?size=small") { bearerAuth(f.base.token) }
        assertEquals(HttpStatusCode.OK, art.status)
        val cached = client.get("/api/v1/artwork/song/1?size=small") {
            bearerAuth(f.base.token); header(HttpHeaders.IfNoneMatch, art.headers[HttpHeaders.ETag]!!)
        }
        assertEquals(HttpStatusCode.NotModified, cached.status)
        assertEquals("", cached.bodyAsText())
        f.base.sharing.value = f.base.sharing.value.copy(sendLyrics = false, sendArtwork = false)
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/lyrics/1") { bearerAuth(f.base.token) }.status)
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/artwork/song/1") { bearerAuth(f.base.token) }.status)
    }

    @Test fun largeArtworkFollowsTheHostQualitySetting() = testApplication {
        val f = CommandFixture()
        application { installRemoteHost(f.server) }
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/artwork/song/1?size=large") { bearerAuth(f.base.token) }.status)
        f.base.sharing.value = f.base.sharing.value.copy(fullSizeArtwork = false)
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/artwork/song/1?size=large") { bearerAuth(f.base.token) }.status)
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/artwork/song/1?size=small") { bearerAuth(f.base.token) }.status)
        assertEquals(listOf("artwork:large", "artwork:medium", "artwork:small"), f.calls.filter { it.startsWith("artwork") })
        // Clients ask for the smallest size covering what they draw.
        assertEquals(RemoteArtworkSize.SMALL, RemoteArtworkSize.forDisplay(96))
        assertEquals(RemoteArtworkSize.MEDIUM, RemoteArtworkSize.forDisplay(300))
        assertEquals(RemoteArtworkSize.LARGE, RemoteArtworkSize.forDisplay(900))
        assertEquals(RemoteArtworkSize.MEDIUM, RemoteArtworkSize.forDisplay(null))
    }

    @Test fun bulkLimitsScopesAndRevocationPreventBackendCalls() = testApplication {
        val f = CommandFixture()
        application { installRemoteHost(f.server) }
        val q = queue(f)
        val huge = "[" + List(501) { "\"1\"" }.joinToString(",") + "]"
        assertEquals(HttpStatusCode.BadRequest, post(f, "queue/add",
            """{"songIds":$huge,"expectedRevision":${q.revision}}""").status)
        assertFalse("add" in f.calls)
        val favorite = client.put("/api/v1/favorites/song/1") {
            bearerAuth(f.base.token); contentType(ContentType.Application.Json); setBody("""{"favorite":true}""")
        }
        assertEquals(HttpStatusCode.OK, favorite.status)
        assertTrue("favorite" in f.calls)
        f.base.registry.changeAccess("pc", RemoteAccessLevel.PLAYBACK_ONLY, RemoteClientPermissions())
        assertEquals(HttpStatusCode.Forbidden, post(f, "player/play-item", """{"songIds":["3"]}""").status)
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/lyrics/1") { bearerAuth(f.base.token) }.status)
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/lyrics/3") { bearerAuth(f.base.token) }.status)
        f.base.registry.revoke("pc")
        f.calls.clear()
        assertEquals(HttpStatusCode.Forbidden, post(f, "player/play").status)
        assertTrue(f.calls.isEmpty())
    }

    @Test fun intermediateBatchUpdatesPreserveSurvivingDuplicateId() = testApplication {
        val f = CommandFixture()
        application { installRemoteHost(f.server) }
        val before = queue(f)
        f.onQueueChange = { f.server.commandHandler.queueSnapshot() }
        val response = post(f, "queue/remove",
            """{"itemIds":["${before.items[0].itemId}","${before.items[2].itemId}"],"expectedRevision":${before.revision}}""")
        assertEquals(HttpStatusCode.OK, response.status)
        val after = RemoteProtocol.json.decodeFromString<RemoteQueueSnapshot>(response.bodyAsText())
        assertEquals(before.items[1].itemId, after.items.single().itemId)
    }

    @Test fun revokeDuringSongResolutionPreventsQueueMutation() = testApplication {
        val f = CommandFixture()
        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        f.onResolve = { entered.complete(Unit); release.await() }
        application { installRemoteHost(f.server) }
        kotlinx.coroutines.coroutineScope {
            val response = async { post(f, "player/play-item", """{"songIds":["1","2"]}""") }
            entered.await()
            f.base.registry.revoke("pc")
            release.complete(Unit)
            assertEquals(HttpStatusCode.Forbidden, response.await().status)
            assertTrue(f.calls.isEmpty())
        }
    }

    @Test fun targetRemovedWhileDispatchingCannotBePlayedWithOldVisibility() = testApplication {
        val f = CommandFixture()
        f.base.registry.changeAccess("pc", RemoteAccessLevel.PLAYBACK_ONLY, RemoteClientPermissions())
        application { installRemoteHost(f.server) }
        queue(f)
        f.commandDispatcher = object : kotlinx.coroutines.CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
                f.state.value = f.state.value.copy(queue = emptyList(), currentSong = null, currentIndex = -1)
                block.run()
            }
        }
        val response = post(f, "player/play-item", """{"songIds":["1"]}""")
        assertEquals(HttpStatusCode.Forbidden, response.status)
        assertTrue(f.calls.isEmpty())
    }

    @Test fun playItemRechecksRevisionAfterPlayerDispatch() = testApplication {
        val f = CommandFixture()
        application { installRemoteHost(f.server) }
        val before = queue(f)
        f.commandDispatcher = object : kotlinx.coroutines.CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
                f.state.value = f.state.value.copy(queue = f.state.value.queue + f.song("3"))
                block.run()
            }
        }
        val response = post(f, "player/play-item",
            """{"queueItemId":"${before.items.first().itemId}","expectedQueueRevision":${before.revision}}""")
        assertEquals(HttpStatusCode.Conflict, response.status)
        assertFalse("index" in f.calls)
        assertFalse("play" in f.calls)
    }

    @Test fun localQueueChangesInvalidatePreviouslyFetchedRevision() = testApplication {
        val f = CommandFixture()
        application { installRemoteHost(f.server) }
        val before = queue(f)
        f.state.value = f.state.value.copy(queue = f.state.value.queue + f.song("3"))
        assertEquals(HttpStatusCode.Conflict, post(f, "queue/move",
            """{"itemId":"${before.items.first().itemId}","toIndex":1,"expectedRevision":${before.revision}}""").status)
        assertFalse("move" in f.calls)
    }
}
