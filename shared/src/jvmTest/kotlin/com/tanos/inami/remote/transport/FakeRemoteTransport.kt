package com.tanos.inami.remote.transport

import com.tanos.inami.remote.protocol.RemoteAudioMode
import com.tanos.inami.remote.protocol.RemoteDiagnosticsDto
import com.tanos.inami.remote.protocol.RemoteDownloadStartResult
import com.tanos.inami.remote.protocol.RemoteDownloadsDto
import com.tanos.inami.remote.protocol.RemoteMetadataEditRequest
import com.tanos.inami.remote.protocol.RemoteMetadataEditResult
import com.tanos.inami.remote.protocol.RemoteFileActionResult
import com.tanos.inami.remote.protocol.RemoteProviderDto
import com.tanos.inami.remote.protocol.RemoteSongIdsRequest
import com.tanos.inami.remote.protocol.RemoteAudioSessionDto
import com.tanos.inami.remote.protocol.RemotePlayReport
import com.tanos.inami.remote.protocol.RemotePlayReportResult
import com.tanos.inami.remote.protocol.RemoteAlbumDto
import com.tanos.inami.remote.protocol.RemoteArtistDto
import com.tanos.inami.remote.protocol.RemoteIdentityProof
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.protocol.RemoteBootstrap
import com.tanos.inami.remote.protocol.RemoteChanges
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteEventEnvelope
import com.tanos.inami.remote.protocol.RemoteEventTypes
import com.tanos.inami.remote.protocol.RemoteFavoriteDto
import com.tanos.inami.remote.protocol.RemoteFolderDto
import com.tanos.inami.remote.protocol.RemoteGenreDto
import com.tanos.inami.remote.protocol.RemoteHistoryEntryDto
import com.tanos.inami.remote.protocol.RemoteLyricsDto
import com.tanos.inami.remote.protocol.RemotePage
import com.tanos.inami.remote.protocol.RemotePairingChallenge
import com.tanos.inami.remote.protocol.RemotePairingRequest
import com.tanos.inami.remote.protocol.RemotePairingResult
import com.tanos.inami.remote.protocol.RemotePlaybackSnapshot
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemotePlaylistItemDto
import com.tanos.inami.remote.protocol.RemoteProtocol
import com.tanos.inami.remote.protocol.RemoteProtocolException
import com.tanos.inami.remote.protocol.RemoteQueueSnapshot
import com.tanos.inami.remote.protocol.RemoteRepeatMode
import com.tanos.inami.remote.protocol.RemoteSongDto
import com.tanos.inami.remote.protocol.RemoteStatsDto
import com.tanos.inami.remote.session.RemoteTarget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/**
 * [RemoteTransport] backed by a [FakeRemoteHost] (FOCUS §84). Every successful DTO is round-tripped
 * through the shared protocol JSON so serialization problems surface in tests, and bootstrap goes
 * through [RemoteProtocol.decodeBootstrap] exactly like a real transport.
 *
 * [calls] records every operation requested by client code; [receivedEvents] records every event
 * delivered while connected.
 */
class FakeRemoteTransport(private val host: FakeRemoteHost) : RemoteTransport {
    private val state = MutableStateFlow<RemoteConnectionState>(RemoteConnectionState.Disconnected)
    override val connectionState: StateFlow<RemoteConnectionState> = state.asStateFlow()

    private val eventFlow = MutableSharedFlow<RemoteEventEnvelope>(extraBufferCapacity = 256)
    override val events: Flow<RemoteEventEnvelope> = eventFlow.asSharedFlow()

    val calls = mutableListOf<String>()
    val receivedEvents = mutableListOf<RemoteEventEnvelope>()

    private var target: RemoteTarget? = null
    private var credential: RemoteCredential? = null

    internal fun usesCredential(candidate: RemoteCredential): Boolean = credential == candidate

    internal fun hostEvent(event: RemoteEventEnvelope) {
        receivedEvents += event
        eventFlow.tryEmit(event)
    }

    internal fun hostLost(code: RemoteErrorCode) {
        val current = target ?: return
        host.detach(this)
        state.value = RemoteConnectionState.Lost(current, code)
    }

    override suspend fun startPairing(target: RemoteTarget, request: RemotePairingRequest): RemoteResult<RemotePairingChallenge> {
        calls += "startPairing"
        return host.startPairing(wire(request)).map { wire(it) }
    }

    override suspend fun pollPairing(target: RemoteTarget, requestId: String, clientSecret: String): RemoteResult<RemotePairingResult> {
        calls += "pollPairing"
        val body = wire(RemotePairingStatusRequest(clientSecret))
        return host.pollPairing(requestId, body.clientSecret).map { wire(it) }
    }

    override suspend fun identify(target: RemoteTarget, deviceId: String, pinnedKey: String?): RemoteResult<String> {
        calls += "identify"
        val challenge = com.tanos.inami.remote.auth.RemoteHostKey.newChallenge()
        val proof: RemoteIdentityProof = when (val result = host.identify(challenge)) {
            is RemoteResult.Failure -> return result
            is RemoteResult.Success -> wire<RemoteIdentityProof>(result.value)
        }
        val trusted = (pinnedKey == null || proof.identityKey == pinnedKey) &&
            com.tanos.inami.remote.auth.RemoteHostKey.verify(proof, challenge, deviceId)
        return if (trusted) RemoteResult.Success(proof.identityKey) else RemoteResult.Failure(RemoteErrorCode.IDENTITY_MISMATCH)
    }

    override suspend fun connect(target: RemoteTarget, credential: RemoteCredential): RemoteResult<RemoteBootstrap> {
        calls += "connect"
        host.detach(this)
        this.target = target
        this.credential = null
        state.value = RemoteConnectionState.Connecting(target)

        val result = host.bootstrap(credential)
        if (result is RemoteResult.Failure) {
            state.value = RemoteConnectionState.Lost(target, result.code)
            return result
        }
        val bootstrap = (result as RemoteResult.Success).value
        val decoded = try {
            RemoteProtocol.decodeBootstrap(RemoteProtocol.json.encodeToString(RemoteBootstrap.serializer(), bootstrap))
        } catch (error: RemoteProtocolException) {
            state.value = RemoteConnectionState.Lost(target, error.code)
            return RemoteResult.Failure(error.code, compatibility = error.compatibility)
        }
        this.credential = credential
        host.attach(this)
        state.value = RemoteConnectionState.Connected(target)
        hostEvent(RemoteEventEnvelope(RemoteEventTypes.CONNECTION_READY))
        return RemoteResult.Success(decoded)
    }

    override suspend fun disconnect() {
        calls += "disconnect"
        host.detach(this)
        credential = null
        target = null
        state.value = RemoteConnectionState.Disconnected
    }

    override suspend fun bootstrap(): RemoteResult<RemoteBootstrap> =
        connected("bootstrap") { host.bootstrap(it) }.map { wire(it) }

    override suspend fun songs(request: RemotePageRequest): RemoteResult<RemotePage<RemoteSongDto>> =
        connected("songs") { host.songs(it, request) }.map { wire(it) }

    override suspend fun albums(request: RemotePageRequest): RemoteResult<RemotePage<RemoteAlbumDto>> =
        connected("albums") { host.albums(it, request) }.map { wire(it) }

    override suspend fun artists(request: RemotePageRequest): RemoteResult<RemotePage<RemoteArtistDto>> =
        connected("artists") { host.artists(it, request) }.map { wire(it) }

    override suspend fun genres(request: RemotePageRequest): RemoteResult<RemotePage<RemoteGenreDto>> =
        connected("genres") { host.genres(it, request) }.map { wire(it) }

    override suspend fun folders(request: RemotePageRequest): RemoteResult<RemotePage<RemoteFolderDto>> =
        connected("folders") { host.folders(it, request) }.map { wire(it) }

    override suspend fun playlists(request: RemotePageRequest): RemoteResult<RemotePage<RemotePlaylistDto>> =
        connected("playlists") { host.playlists(it, request) }.map { wire(it) }

    override suspend fun playlistItems(
        playlistId: String,
        request: RemotePageRequest,
    ): RemoteResult<RemotePage<RemotePlaylistItemDto>> =
        connected("playlistItems") { host.playlistItems(it, playlistId, request) }.map { wire(it) }

    override suspend fun favorites(request: RemotePageRequest): RemoteResult<RemotePage<RemoteFavoriteDto>> =
        connected("favorites") { host.favorites(it, request) }.map { wire(it) }

    override suspend fun history(request: RemotePageRequest): RemoteResult<RemotePage<RemoteHistoryEntryDto>> =
        connected("history") { host.history(it, request) }.map { wire(it) }

    override suspend fun stats(): RemoteResult<RemoteStatsDto> =
        connected("stats") { host.stats(it) }.map { wire(it) }

    override suspend fun changes(afterRevision: Long, limit: Int): RemoteResult<RemoteChanges> =
        connected("changes") { host.changes(it, afterRevision, limit) }.map { wire(it) }

    override suspend fun lyrics(songId: String): RemoteResult<RemoteLyricsDto> =
        connected("lyrics") { host.lyrics(it, songId) }.map { wire(it) }

    override suspend fun artwork(
        ref: RemoteArtworkRef,
        maxDimensionPx: Int,
        ifNoneMatch: String?,
    ): RemoteResult<RemoteArtworkResponse> =
        connected("artwork") { host.artwork(it, ref, maxDimensionPx, ifNoneMatch) }

    override suspend fun playback(): RemoteResult<RemotePlaybackSnapshot> =
        connected("playback") { host.playback(it) }.map { wire(it) }

    override suspend fun createAudioSession(songId: String, mode: RemoteAudioMode): RemoteResult<RemoteAudioSessionDto> =
        connected("createAudioSession") { host.createAudioSession(it, songId, mode) }.map { wire(it) }

    override fun audioUrl(sessionId: String): String? =
        target?.takeIf { state.value is RemoteConnectionState.Connected }?.let { "http://${it.host}:${it.port}/api/v1/audio/sessions/$sessionId" }

    override suspend fun reportPlay(report: RemotePlayReport): RemoteResult<RemotePlayReportResult> =
        connected("reportPlay") { host.reportPlay(it, wire(report)) }.map { wire(it) }

    override suspend fun peekPlayback(target: RemoteTarget, credential: RemoteCredential, pinnedKey: String):
        RemoteResult<RemotePlaybackSnapshot> {
        calls += "peekPlayback"
        val verified = identify(target, credential.deviceId, pinnedKey)
        if (verified is RemoteResult.Failure) return verified
        return host.playback(credential).map { wire(it) }
    }

    override suspend fun play() = player("play") { host.play(); null }

    override suspend fun pause() = player("pause") { host.pause(); null }

    override suspend fun togglePlayPause() = player("toggle") { host.toggle(); null }

    override suspend fun next() = player("next") { host.next(); null }

    override suspend fun previous() = player("previous") { host.previous(); null }

    override suspend fun seek(positionMs: Long): RemoteResult<RemotePlaybackSnapshot> {
        val body = wire(RemoteSeekRequest(positionMs))
        return player("seek") { host.seek(body.positionMs); null }
    }

    override suspend fun setShuffle(enabled: Boolean): RemoteResult<RemotePlaybackSnapshot> {
        val body = wire(RemoteShuffleRequest(enabled))
        return player("shuffle") { host.setShuffle(body.enabled); null }
    }

    override suspend fun setRepeat(mode: RemoteRepeatMode): RemoteResult<RemotePlaybackSnapshot> {
        val body = wire(RemoteRepeatRequest(mode))
        return player("repeat") { host.setRepeat(body.mode); null }
    }

    override suspend fun playItem(request: RemotePlayItemRequest): RemoteResult<RemotePlaybackSnapshot> {
        val body = wire(request)
        return player("playItem") { host.playItem(body) }
    }

    override suspend fun queue(): RemoteResult<RemoteQueueSnapshot> =
        connected("queue") { host.queue(it) }.map { wire(it) }

    override suspend fun addToQueue(songIds: List<String>, expectedRevision: Long): RemoteResult<RemoteQueueSnapshot> {
        val body = wire(RemoteQueueAddRequest(songIds, expectedRevision))
        return connected("addToQueue") {
            host.queueMutation(it, "addToQueue", body.expectedRevision) { host.addToQueue(body.songIds, next = false) }
        }.map { wire(it) }
    }

    override suspend fun playNext(songIds: List<String>, expectedRevision: Long): RemoteResult<RemoteQueueSnapshot> {
        val body = wire(RemoteQueueAddRequest(songIds, expectedRevision))
        return connected("playNext") {
            host.queueMutation(it, "playNext", body.expectedRevision) { host.addToQueue(body.songIds, next = true) }
        }.map { wire(it) }
    }

    override suspend fun removeFromQueue(itemIds: List<String>, expectedRevision: Long): RemoteResult<RemoteQueueSnapshot> {
        val body = wire(RemoteQueueRemoveRequest(itemIds, expectedRevision))
        return connected("removeFromQueue") {
            host.queueMutation(it, "removeFromQueue", body.expectedRevision) { host.removeFromQueue(body.itemIds) }
        }.map { wire(it) }
    }

    override suspend fun moveQueueItem(itemId: String, toIndex: Int, expectedRevision: Long): RemoteResult<RemoteQueueSnapshot> {
        val body = wire(RemoteQueueMoveRequest(itemId, toIndex, expectedRevision))
        return connected("moveQueueItem") {
            host.queueMutation(it, "moveQueueItem", body.expectedRevision) { host.moveQueueItem(body.itemId, body.toIndex) }
        }.map { wire(it) }
    }

    override suspend fun createPlaylist(name: String, description: String?): RemoteResult<RemotePlaylistMutationResult> {
        val body = wire(RemotePlaylistCreateRequest(name, description))
        return connected("createPlaylist") { host.createPlaylist(it, body) }.map { wire(it) }
    }

    override suspend fun updatePlaylist(
        playlistId: String,
        request: RemotePlaylistUpdateRequest,
    ): RemoteResult<RemotePlaylistMutationResult> {
        val body = wire(request)
        return connected("updatePlaylist") {
            host.playlistMutation(
                it,
                "updatePlaylist",
                playlistId,
                body.expectedRevision,
                mutate = { null to emptyList() },
                update = { playlist ->
                    playlist.copy(name = body.name ?: playlist.name, description = body.description ?: playlist.description)
                },
            )
        }.map { wire(it) }
    }

    override suspend fun deletePlaylist(playlistId: String, expectedRevision: Long): RemoteResult<Unit> =
        connected("deletePlaylist") { host.deletePlaylist(it, playlistId, expectedRevision) }

    override suspend fun addPlaylistItems(
        playlistId: String,
        songIds: List<String>,
        expectedRevision: Long,
    ): RemoteResult<RemotePlaylistMutationResult> {
        val body = wire(RemotePlaylistItemsAddRequest(songIds, expectedRevision))
        return connected("addPlaylistItems") {
            host.playlistMutation(it, "addPlaylistItems", playlistId, body.expectedRevision, mutate = { items ->
                val added = host.newPlaylistItems(playlistId, body.songIds)
                    ?: return@playlistMutation RemoteResult.Failure(RemoteErrorCode.NOT_FOUND, 404) to emptyList()
                val startPosition = items.size
                items += added
                null to added.mapIndexed { offset, item -> item.copy(position = startPosition + offset) }
            })
        }.map { wire(it) }
    }

    override suspend fun removePlaylistItems(
        playlistId: String,
        itemIds: List<String>,
        expectedRevision: Long,
    ): RemoteResult<RemotePlaylistMutationResult> {
        val body = wire(RemotePlaylistItemsRemoveRequest(itemIds, expectedRevision))
        return connected("removePlaylistItems") {
            host.playlistMutation(it, "removePlaylistItems", playlistId, body.expectedRevision, mutate = { items ->
                if (body.itemIds.any { id -> items.none { item -> item.itemId == id } }) {
                    RemoteResult.Failure(RemoteErrorCode.NOT_FOUND, 404) to emptyList()
                } else {
                    items.removeAll { item -> item.itemId in body.itemIds }
                    null to emptyList()
                }
            })
        }.map { wire(it) }
    }

    override suspend fun movePlaylistItem(
        playlistId: String,
        itemId: String,
        toIndex: Int,
        expectedRevision: Long,
    ): RemoteResult<RemotePlaylistMutationResult> {
        val body = wire(RemotePlaylistItemMoveRequest(itemId, toIndex, expectedRevision))
        return connected("movePlaylistItem") {
            host.playlistMutation(it, "movePlaylistItem", playlistId, body.expectedRevision, mutate = { items ->
                val from = items.indexOfFirst { item -> item.itemId == body.itemId }
                when {
                    from < 0 -> RemoteResult.Failure(RemoteErrorCode.NOT_FOUND, 404) to emptyList()
                    body.toIndex !in items.indices -> RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST, 400) to emptyList()
                    else -> {
                        items.add(body.toIndex, items.removeAt(from))
                        null to emptyList()
                    }
                }
            })
        }.map { wire(it) }
    }

    override suspend fun setFavorite(entity: RemoteFavoriteEntity, id: String, favorite: Boolean): RemoteResult<RemoteFavoriteDto> {
        val body = wire(RemoteFavoriteRequest(favorite))
        return connected("setFavorite") { host.setFavorite(it, entity, id, body.favorite) }.map { wire(it) }
    }

    override suspend fun diagnostics(): RemoteResult<RemoteDiagnosticsDto> =
        connected("diagnostics") { host.diagnostics(it) }.map { wire(it) }

    override suspend fun providers(): RemoteResult<List<RemoteProviderDto>> =
        connected("providers") { host.providers(it) }.map { wire(it) }

    override suspend fun recycleSongs(songIds: List<String>): RemoteResult<List<String>> {
        val body = wire(RemoteSongIdsRequest(songIds))
        return connected("recycleSongs") { host.recycleSongs(it, body.songIds) }.map { wire(RemoteFileActionResult(it)).songIds }
    }

    override suspend fun restoreSongs(songIds: List<String>): RemoteResult<List<String>> {
        val body = wire(RemoteSongIdsRequest(songIds))
        return connected("restoreSongs") { host.restoreSongs(it, body.songIds) }.map { wire(RemoteFileActionResult(it)).songIds }
    }

    override suspend fun editSongMetadata(songId: String, request: RemoteMetadataEditRequest): RemoteResult<RemoteMetadataEditResult> {
        val body = wire(request)
        return connected("editSongMetadata") { host.editSongMetadata(it, songId, body) }.map { wire(it) }
    }

    override suspend fun downloads(): RemoteResult<RemoteDownloadsDto> =
        connected("downloads") { host.downloads(it) }.map { wire(it) }

    override suspend fun startDownloads(songIds: List<String>): RemoteResult<RemoteDownloadStartResult> {
        val body = wire(RemoteSongIdsRequest(songIds))
        return connected("startDownloads") { host.startDownloads(it, body.songIds) }.map { wire(it) }
    }

    private fun player(name: String, command: () -> RemoteResult.Failure?): RemoteResult<RemotePlaybackSnapshot> =
        connected(name) { host.playerCommand(it, name, command) }.map { wire(it) }

    /**
     * Requires an established connection: AUTH_REQUIRED before connect, the loss code after the
     * connection dropped. Offline/revoked responses from the host drop the connection.
     */
    private fun <T> connected(name: String, block: (RemoteCredential) -> RemoteResult<T>): RemoteResult<T> {
        calls += name
        val current = state.value
        val activeCredential = credential
        if (current is RemoteConnectionState.Lost) return RemoteResult.Failure(current.code)
        if (current !is RemoteConnectionState.Connected || activeCredential == null) {
            return RemoteResult.Failure(RemoteErrorCode.AUTH_REQUIRED, 401)
        }
        val result = block(activeCredential)
        if (result is RemoteResult.Failure &&
            (result.code == RemoteErrorCode.HOST_OFFLINE || result.code == RemoteErrorCode.AUTH_REVOKED)
        ) {
            hostLost(result.code)
        }
        return result
    }

    private inline fun <reified T> wire(value: T): T =
        RemoteProtocol.json.decodeFromString<T>(RemoteProtocol.json.encodeToString<T>(value))
}

/** Test credential store; production stores live in platform source sets. */
class InMemoryRemoteCredentialStore : RemoteCredentialStore {
    private val credentials = LinkedHashMap<String, RemoteCredential>()

    val size: Int get() = credentials.size

    override suspend fun load(deviceId: String): RemoteCredential? = credentials[deviceId]

    override suspend fun save(credential: RemoteCredential) {
        credentials[credential.deviceId] = credential
    }

    override suspend fun delete(deviceId: String) {
        credentials.remove(deviceId)
    }
}
