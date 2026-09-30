package com.tanos.inami.remote.transport

import com.tanos.inami.remote.protocol.RemoteAudioMode
import com.tanos.inami.remote.protocol.RemoteAudioSessionDto
import com.tanos.inami.remote.protocol.RemotePlayReport
import com.tanos.inami.remote.protocol.RemotePlayReportResult
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.remote.protocol.INAMI_REMOTE_PROTOCOL_VERSION
import com.tanos.inami.remote.protocol.RemoteAlbumDto
import com.tanos.inami.remote.protocol.RemoteArtistDto
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.protocol.RemoteBootstrap
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteChange
import com.tanos.inami.remote.protocol.RemoteChangeOperation
import com.tanos.inami.remote.protocol.RemoteChanges
import com.tanos.inami.remote.protocol.RemoteArtistRef
import com.tanos.inami.remote.protocol.RemoteDiagnosticsDto
import com.tanos.inami.remote.protocol.RemoteDownloadDto
import com.tanos.inami.remote.protocol.RemoteDownloadStartResult
import com.tanos.inami.remote.protocol.RemoteDownloadStatus
import com.tanos.inami.remote.protocol.RemoteDownloadsDto
import com.tanos.inami.remote.protocol.RemoteMetadataEditOutcome
import com.tanos.inami.remote.protocol.RemoteMetadataEditRequest
import com.tanos.inami.remote.protocol.RemoteMetadataEditResult
import com.tanos.inami.remote.protocol.RemoteProviderDto
import com.tanos.inami.remote.protocol.RemoteClientPermissions
import com.tanos.inami.remote.protocol.RemoteDeviceInfo
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteEventEnvelope
import com.tanos.inami.remote.protocol.RemoteEventTypes
import com.tanos.inami.remote.protocol.RemoteFavoriteDto
import com.tanos.inami.remote.protocol.RemoteFolderDto
import com.tanos.inami.remote.protocol.RemoteGenreDto
import com.tanos.inami.remote.protocol.RemoteHistoryEntryDto
import com.tanos.inami.remote.protocol.RemoteIdentityProof
import com.tanos.inami.remote.protocol.RemoteLyricsDto
import com.tanos.inami.remote.protocol.RemoteLyricsKind
import com.tanos.inami.remote.protocol.RemotePage
import com.tanos.inami.remote.protocol.RemotePairingChallenge
import com.tanos.inami.remote.protocol.RemotePairingRequest
import com.tanos.inami.remote.protocol.RemotePairingResult
import com.tanos.inami.remote.protocol.RemotePairingStatus
import com.tanos.inami.remote.protocol.RemotePlatform
import com.tanos.inami.remote.protocol.RemotePlaybackSnapshot
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemotePlaylistItemDto
import com.tanos.inami.remote.protocol.RemoteProtocol
import com.tanos.inami.remote.protocol.RemoteQueueItemDto
import com.tanos.inami.remote.protocol.RemoteQueueSnapshot
import com.tanos.inami.remote.protocol.RemoteRepeatMode
import com.tanos.inami.remote.protocol.RemoteRevisions
import com.tanos.inami.remote.protocol.RemoteSongDto
import com.tanos.inami.remote.protocol.RemoteStatsDto
import java.util.TreeMap
import kotlinx.serialization.json.JsonElement

/**
 * In-memory Remote host for tests (FOCUS §84, §141). Enforces what the real host must enforce:
 * authentication, revocation, offline state, permissions, revision conflicts, pinned paged snapshots
 * and a bounded change journal. It never touches a network stack or the local player.
 *
 * Not thread-safe; drive it from one test coroutine.
 */
class FakeRemoteHost(
    library: RemoteFixtureLibrary = RemoteFixtureLibrary.generate(),
    val device: RemoteDeviceInfo = RemoteDeviceInfo("host-galaxy-s24", "Galaxy S24+", RemotePlatform.ANDROID, appVersion = "test"),
    private val journalCapacity: Int = 1_000,
) {
    var protocolVersion: Int = INAMI_REMOTE_PROTOCOL_VERSION
    /** False acts like a host from before identity keys, which answers the identity route with 404. */
    var identityRoute: Boolean = true
    var permissions: Set<RemotePermission> = DEFAULT_PERMISSIONS

    /** The key this host proves its identity with; replace it to simulate an impostor. */
    var hostKey: com.tanos.inami.remote.auth.RemoteHostKey = com.tanos.inami.remote.auth.RemoteHostKey.generate()
    var capabilities: RemoteCapabilities = DEFAULT_CAPABILITIES

    /** Going offline drops every connected transport with HOST_OFFLINE. */
    var online: Boolean = true
        set(value) {
            field = value
            if (!value) listeners.toList().forEach { it.hostLost(RemoteErrorCode.HOST_OFFLINE) }
        }

    /** Every request the host received, by operation name. */
    val requestLog = mutableListOf<String>()

    private val songs = TreeMap<String, RemoteSongDto>().apply { library.songs.forEach { put(it.id, it) } }
    private val albums: List<RemoteAlbumDto> = library.albums
    private val artists: List<RemoteArtistDto> = library.artists
    private val genres: List<RemoteGenreDto> = library.genres
    private val folders: List<RemoteFolderDto> = library.folders
    private val lyrics: Map<String, RemoteLyricsDto> = library.lyrics
    private val history: List<RemoteHistoryEntryDto> = library.history
    private val playlists = LinkedHashMap<String, RemotePlaylistDto>().apply { library.playlists.forEach { put(it.id, it) } }
    private val playlistItems = HashMap<String, MutableList<RemotePlaylistItemDto>>().apply {
        library.playlistItems.forEach { (id, items) -> put(id, items.toMutableList()) }
    }
    private val favoriteKeys = LinkedHashSet<String>().apply {
        library.songs.filter { it.favourite == true }.forEach { add(favoriteKey(RemoteFavoriteEntity.SONG.wireName, it.id)) }
    }

    var libraryRevision: Long = library.revision
        private set
    var playlistsRevision: Long = library.revision
        private set
    var favoritesRevision: Long = library.revision
        private set
    var historyRevision: Long = library.revision
        private set
    var queueRevision: Long = 1
        private set
    /** Settable to simulate a host restart whose counters start lower (for example after a clock change). */
    var playbackRevision: Long = 1

    private val journal = ArrayDeque<RemoteChange>()
    private var journalFloor: Long = library.revision
    private val pinnedSnapshots = HashMap<Pair<String, Long>, List<Any>>()

    private val queueItems = mutableListOf<RemoteQueueItemDto>()
    private var nextQueueItem = 0
    private var currentIndex = 0
    private var playing = false
    private var positionMs = 0L
    private var shuffle = false
    private var repeat = RemoteRepeatMode.OFF

    private val tokens = HashMap<String, Boolean>()
    private var nextToken = 0
    private val pairings = LinkedHashMap<String, PendingPairing>()
    private var nextPairing = 0
    private var nextPlaylist = 100
    private var nextPlaylistItem = 0

    private val listeners = mutableListOf<FakeRemoteTransport>()

    init {
        songs.values.take(10).forEach { queueItems += RemoteQueueItemDto(newQueueItemId(), it.id) }
    }

    // Test controls.

    fun issueCredential(): RemoteCredential {
        val token = "fake-token-${++nextToken}"
        tokens[token] = false
        return RemoteCredential(device.id, token)
    }

    fun revoke(credential: RemoteCredential) {
        if (tokens.containsKey(credential.token)) tokens[credential.token] = true
        listeners.filter { it.usesCredential(credential) }.forEach {
            it.hostEvent(RemoteEventEnvelope(RemoteEventTypes.AUTH_REVOKED))
            it.hostLost(RemoteErrorCode.AUTH_REVOKED)
        }
    }

    fun upsertSong(song: RemoteSongDto) {
        libraryRevision++
        val stored = song.copy(revision = libraryRevision)
        songs[stored.id] = stored
        record(RemoteEntityType.SONG, RemoteChangeOperation.UPSERT, stored.id, RemoteProtocol.json.encodeToJsonElement(RemoteSongDto.serializer(), stored))
        broadcast(RemoteEventTypes.LIBRARY_REVISION, libraryRevision)
    }

    fun deleteSong(id: String) {
        songs.remove(id) ?: return
        libraryRevision++
        record(RemoteEntityType.SONG, RemoteChangeOperation.DELETE, id, payload = null)
        broadcast(RemoteEventTypes.LIBRARY_REVISION, libraryRevision)
    }

    fun song(id: String): RemoteSongDto? = songs[id]

    /** What the providers route answers with (G07). */
    var providers: List<RemoteProviderDto> = emptyList()

    /** Songs in this host's recycle bin (G08). */
    private val recycled = LinkedHashMap<String, RemoteSongDto>()

    fun isRecycled(id: String): Boolean = id in recycled

    /** What the host's tag writer answers (G11). */
    var metadataOutcome: RemoteMetadataEditOutcome = RemoteMetadataEditOutcome.SAVED

    /** The host's own downloads (G02) and whether it has a download folder. */
    val hostDownloads = mutableListOf<RemoteDownloadDto>()
    var downloadFolderChosen: Boolean = true

    fun songCount(): Int = songs.size

    /** Simulates a host restart that forgets pinned snapshots. */
    fun dropPinnedSnapshots() = pinnedSnapshots.clear()

    fun pendingPairingIds(): List<String> = pairings.filterValues { it.status == RemotePairingStatus.PENDING }.keys.toList()

    fun approvePairing(requestId: String) {
        pairings[requestId]?.status = RemotePairingStatus.APPROVED
    }

    fun denyPairing(requestId: String) {
        pairings[requestId]?.status = RemotePairingStatus.DENIED
    }

    fun broadcast(type: String, revision: Long? = null) {
        listeners.toList().forEach { it.hostEvent(RemoteEventEnvelope(type, revision)) }
    }

    // Transport-facing operations.

    internal fun attach(transport: FakeRemoteTransport) {
        if (transport !in listeners) listeners += transport
    }

    internal fun detach(transport: FakeRemoteTransport) {
        listeners -= transport
    }

    internal fun startPairing(request: RemotePairingRequest): RemoteResult<RemotePairingChallenge> {
        requestLog += "startPairing"
        if (!online) return offline()
        val id = "req-${++nextPairing}"
        val code = (100_000 + (nextPairing * 7_919) % 900_000).toString()
        pairings[id] = PendingPairing(request.clientSecret)
        return RemoteResult.Success(RemotePairingChallenge(id, code, expiresAtEpochMs = 120_000L))
    }

    internal fun pollPairing(requestId: String, clientSecret: String): RemoteResult<RemotePairingResult> {
        requestLog += "pollPairing"
        if (!online) return offline()
        val pairing = pairings[requestId] ?: return RemoteResult.Failure(RemoteErrorCode.NOT_FOUND, 404)
        if (pairing.clientSecret != clientSecret) return RemoteResult.Failure(RemoteErrorCode.AUTH_DENIED, 403)
        return when (pairing.status) {
            RemotePairingStatus.APPROVED -> {
                if (pairing.claimed) return RemoteResult.Failure(RemoteErrorCode.NOT_FOUND, 404)
                pairing.claimed = true
                val credential = issueCredential()
                RemoteResult.Success(
                    RemotePairingResult(
                        requestId = requestId,
                        status = RemotePairingStatus.APPROVED,
                        device = device.copy(identityKey = hostKey.publicKey),
                        token = credential.token,
                        permissions = RemoteClientPermissions(permissions),
                    ),
                )
            }
            else -> RemoteResult.Success(RemotePairingResult(requestId, pairing.status))
        }
    }

    internal fun identify(challenge: String): RemoteResult<RemoteIdentityProof> {
        requestLog += "identify"
        if (!online) return offline()
        if (!identityRoute) return RemoteResult.Failure(RemoteErrorCode.PROTOCOL_UNSUPPORTED, 404,
            compatibility = com.tanos.inami.remote.protocol.RemoteProtocolCompatibility.HostTooOld)
        return RemoteResult.Success(hostKey.prove(challenge, device.id, protocolVersion))
    }

    internal fun bootstrap(credential: RemoteCredential?): RemoteResult<RemoteBootstrap> = authorized(credential, "bootstrap", null) {
        RemoteResult.Success(
            RemoteBootstrap(
                protocolVersion = protocolVersion,
                serverVersion = "fake",
                deviceId = device.id,
                deviceName = device.name,
                platform = device.platform,
                capabilities = capabilities,
                permissions = RemoteClientPermissions(permissions),
                revisions = RemoteRevisions(
                    library = libraryRevision,
                    playlists = playlistsRevision,
                    favorites = favoritesRevision,
                    history = historyRevision,
                    queue = queueRevision,
                ),
                playback = playbackSnapshot(),
            ),
        )
    }

    internal fun songs(credential: RemoteCredential?, request: RemotePageRequest) =
        authorized(credential, "songs", RemotePermission.LIBRARY_BROWSE) { page("songs", libraryRevision, request) { songs.values.toList() } }

    internal fun albums(credential: RemoteCredential?, request: RemotePageRequest) =
        authorized(credential, "albums", RemotePermission.LIBRARY_BROWSE) { page("albums", libraryRevision, request) { albums } }

    internal fun artists(credential: RemoteCredential?, request: RemotePageRequest) =
        authorized(credential, "artists", RemotePermission.LIBRARY_BROWSE) { page("artists", libraryRevision, request) { artists } }

    internal fun genres(credential: RemoteCredential?, request: RemotePageRequest) =
        authorized(credential, "genres", RemotePermission.LIBRARY_BROWSE) { page("genres", libraryRevision, request) { genres } }

    internal fun folders(credential: RemoteCredential?, request: RemotePageRequest) =
        authorized(credential, "folders", RemotePermission.LIBRARY_BROWSE) { page("folders", libraryRevision, request) { folders } }

    internal fun playlists(credential: RemoteCredential?, request: RemotePageRequest) =
        authorized(credential, "playlists", RemotePermission.LIBRARY_BROWSE) {
            page("playlists", playlistsRevision, request) { playlists.values.toList() }
        }

    internal fun playlistItems(credential: RemoteCredential?, playlistId: String, request: RemotePageRequest) =
        authorized(credential, "playlistItems", RemotePermission.LIBRARY_BROWSE) {
            val playlist = playlists[playlistId] ?: return@authorized notFound()
            page("items:$playlistId", playlist.revision, request) { playlistItems.getValue(playlistId).toList() }
        }

    internal fun favorites(credential: RemoteCredential?, request: RemotePageRequest) =
        authorized(credential, "favorites", RemotePermission.LIBRARY_BROWSE) {
            page("favorites", favoritesRevision, request) {
                favoriteKeys.map { key ->
                    RemoteFavoriteDto(key.substringBefore(':'), key.substringAfter(':'), favorite = true, revision = favoritesRevision)
                }
            }
        }

    internal fun history(credential: RemoteCredential?, request: RemotePageRequest) =
        authorized(credential, "history", RemotePermission.LISTENING_HISTORY) { page("history", historyRevision, request) { history } }

    internal fun stats(credential: RemoteCredential?) = authorized(credential, "stats", RemotePermission.LISTENING_HISTORY) {
        RemoteResult.Success(
            RemoteStatsDto(
                recentSongIds = history.take(25).map { it.songId },
                topSongIds = songs.values.sortedByDescending { it.playCount ?: 0L }.take(25).map { it.id },
                revision = historyRevision,
            ),
        )
    }

    internal fun changes(credential: RemoteCredential?, afterRevision: Long, limit: Int) =
        authorized(credential, "changes", RemotePermission.LIBRARY_BROWSE) {
            if (afterRevision > libraryRevision || afterRevision < journalFloor) {
                return@authorized RemoteResult.Failure(RemoteErrorCode.FULL_RESYNC_REQUIRED, 410)
            }
            val pending = journal.filter { it.revision > afterRevision }
            val taken = pending.take(limit.coerceIn(1, RemoteRequestLimits.DEFAULT_CHANGES_LIMIT))
            val truncated = taken.size < pending.size
            val toRevision = if (truncated) taken.last().revision else libraryRevision
            RemoteResult.Success(
                RemoteChanges(
                    fromRevision = afterRevision,
                    toRevision = toRevision,
                    changes = taken,
                    nextCursor = if (truncated) toRevision.toString() else null,
                ),
            )
        }

    internal fun lyrics(credential: RemoteCredential?, songId: String) = authorized(credential, "lyrics", null) {
        if (songId !in songs) return@authorized notFound()
        RemoteResult.Success(lyrics[songId] ?: RemoteLyricsDto(songId, RemoteLyricsKind.NONE, revision = libraryRevision))
    }

    internal fun artwork(
        credential: RemoteCredential?,
        ref: RemoteArtworkRef,
        maxDimensionPx: Int,
        ifNoneMatch: String?,
    ): RemoteResult<RemoteArtworkResponse> = authorized(credential, "artwork", null) {
        val current = when (ref.entity) {
            "song" -> songs[ref.id]?.artwork
            "album" -> albums.firstOrNull { it.id == ref.id }?.artwork
            "artist" -> artists.firstOrNull { it.id == ref.id }?.artwork
            "playlist" -> playlists[ref.id]?.artwork
            else -> null
        } ?: return@authorized notFound()
        if (ifNoneMatch == current.revision) return@authorized RemoteResult.Success(RemoteArtworkResponse.NotModified)
        RemoteResult.Success(
            RemoteArtworkResponse.Image(
                bytes = "${current.entity}:${current.id}:${current.revision}:$maxDimensionPx".encodeToByteArray(),
                mimeType = "image/jpeg",
                etag = current.revision,
            ),
        )
    }

    /** Songs this fake host shares audio for, and every session and report it saw. */
    var audioMimeType = "audio/flac"
    val audioSessions = mutableListOf<RemoteAudioSessionDto>()
    val playReports = mutableListOf<RemotePlayReport>()

    internal fun createAudioSession(credential: RemoteCredential?, songId: String, mode: RemoteAudioMode) =
        authorized(credential, "createAudioSession", null) {
            if (!songs.containsKey(songId)) RemoteResult.Failure(RemoteErrorCode.AUDIO_SOURCE_UNAVAILABLE, 404)
            else RemoteResult.Success(RemoteAudioSessionDto("s" + (audioSessions.size + 1).toString().padStart(31, '0'), songId, mode,
                audioMimeType, 1_000, "r1", expiresAtMs = 1_800_000L).also { audioSessions += it })
        }

    internal fun reportPlay(credential: RemoteCredential?, report: RemotePlayReport) =
        authorized(credential, "reportPlay", null) {
            val duplicate = playReports.any { it.eventId == report.eventId }
            if (!duplicate) playReports += report
            RemoteResult.Success(RemotePlayReportResult(accepted = true, duplicate = duplicate))
        }

    internal fun playback(credential: RemoteCredential?) =
        authorized(credential, "playback", RemotePermission.PLAYBACK_CONTROL) { RemoteResult.Success(playbackSnapshot()) }

    internal fun playerCommand(
        credential: RemoteCredential?,
        name: String,
        command: () -> RemoteResult.Failure?,
    ): RemoteResult<RemotePlaybackSnapshot> = authorized(credential, name, RemotePermission.PLAYBACK_CONTROL) {
        command()?.let { return@authorized it }
        playbackRevision++
        broadcast(RemoteEventTypes.PLAYBACK_STATE, playbackRevision)
        RemoteResult.Success(playbackSnapshot())
    }

    internal fun play() {
        playing = true
    }

    internal fun pause() {
        playing = false
    }

    internal fun toggle() {
        playing = !playing
    }

    internal fun next() {
        if (currentIndex < queueItems.lastIndex) {
            currentIndex++
            positionMs = 0
        }
    }

    internal fun previous() {
        if (positionMs > 3_000) positionMs = 0 else if (currentIndex > 0) currentIndex--
    }

    internal fun seek(position: Long) {
        val duration = currentSong()?.durationMs ?: 0L
        positionMs = if (duration > 0) position.coerceIn(0, duration) else position.coerceAtLeast(0)
    }

    internal fun setShuffle(enabled: Boolean) {
        shuffle = enabled
    }

    internal fun setRepeat(mode: RemoteRepeatMode) {
        repeat = mode
    }

    private val queueBuilds = com.tanos.inami.remote.server.routes.RemoteQueueStager()
    internal fun playItem(request: RemotePlayItemRequest): RemoteResult.Failure? {
        if (request.expectedQueueRevision != null && request.expectedQueueRevision != queueRevision) return conflict()
        val queueItemId = request.queueItemId
        if (queueItemId != null) {
            val index = queueItems.indexOfFirst { it.itemId == queueItemId }
            if (index < 0) return notFound()
            currentIndex = index
        } else {
            val ids = if (request.stage == null) request.songIds else try {
                queueBuilds.append("fake-client", request, queueRevision) ?: return null
            } catch (e: com.tanos.inami.remote.server.RemoteServerException) {
                return RemoteResult.Failure(e.code)
            }
            if (ids.any { it !in songs }) return notFound()
            queueItems.clear()
            ids.forEach { queueItems += RemoteQueueItemDto(newQueueItemId(), it) }
            queueRevision++
            broadcast(RemoteEventTypes.QUEUE_CHANGED, queueRevision)
            currentIndex = request.startIndex
        }
        positionMs = 0
        playing = true
        return null
    }

    internal fun queue(credential: RemoteCredential?) =
        authorized(credential, "queue", RemotePermission.PLAYBACK_CONTROL) { RemoteResult.Success(queueSnapshot()) }

    internal fun queueMutation(
        credential: RemoteCredential?,
        name: String,
        expectedRevision: Long,
        mutate: () -> RemoteResult.Failure?,
    ): RemoteResult<RemoteQueueSnapshot> = authorized(credential, name, RemotePermission.QUEUE_EDIT) {
        if (expectedRevision != queueRevision) return@authorized conflict()
        mutate()?.let { return@authorized it }
        queueRevision++
        broadcast(RemoteEventTypes.QUEUE_CHANGED, queueRevision)
        RemoteResult.Success(queueSnapshot())
    }

    internal fun addToQueue(songIds: List<String>, next: Boolean): RemoteResult.Failure? {
        if (songIds.any { it !in songs }) return notFound()
        val insertAt = if (next && queueItems.isNotEmpty()) currentIndex + 1 else queueItems.size
        queueItems.addAll(insertAt, songIds.map { RemoteQueueItemDto(newQueueItemId(), it) })
        return null
    }

    internal fun removeFromQueue(itemIds: List<String>): RemoteResult.Failure? {
        if (itemIds.any { id -> queueItems.none { it.itemId == id } }) return notFound()
        val currentItem = queueItems.getOrNull(currentIndex)?.itemId
        queueItems.removeAll { it.itemId in itemIds }
        currentIndex = queueItems.indexOfFirst { it.itemId == currentItem }.takeIf { it >= 0 }
            ?: currentIndex.coerceAtMost(queueItems.lastIndex).coerceAtLeast(0)
        return null
    }

    internal fun moveQueueItem(itemId: String, toIndex: Int): RemoteResult.Failure? {
        val from = queueItems.indexOfFirst { it.itemId == itemId }
        if (from < 0) return notFound()
        if (toIndex !in queueItems.indices) return invalid()
        val currentItem = queueItems[currentIndex].itemId
        queueItems.add(toIndex, queueItems.removeAt(from))
        currentIndex = queueItems.indexOfFirst { it.itemId == currentItem }
        return null
    }

    internal fun createPlaylist(credential: RemoteCredential?, request: RemotePlaylistCreateRequest) =
        authorized(credential, "createPlaylist", RemotePermission.PLAYLIST_EDIT) {
            val id = "p" + (nextPlaylist++).toString().padStart(4, '0')
            val playlist = RemotePlaylistDto(id = id, name = request.name, description = request.description, revision = 1)
            playlists[id] = playlist
            playlistItems[id] = mutableListOf()
            playlistsChanged(RemoteEventTypes.PLAYLIST_CHANGED)
            RemoteResult.Success(RemotePlaylistMutationResult(playlist))
        }

    internal fun playlistMutation(
        credential: RemoteCredential?,
        name: String,
        playlistId: String,
        expectedRevision: Long,
        mutate: (MutableList<RemotePlaylistItemDto>) -> Pair<RemoteResult.Failure?, List<RemotePlaylistItemDto>>,
        update: (RemotePlaylistDto) -> RemotePlaylistDto = { it },
    ): RemoteResult<RemotePlaylistMutationResult> = authorized(credential, name, RemotePermission.PLAYLIST_EDIT) {
        val playlist = playlists[playlistId] ?: return@authorized notFound()
        if (playlist.revision != expectedRevision) return@authorized conflict()
        val items = playlistItems.getValue(playlistId)
        val (failure, added) = mutate(items)
        if (failure != null) return@authorized failure
        items.indices.forEach { items[it] = items[it].copy(position = it) }
        val updated = update(playlist).copy(
            songCount = items.size,
            durationMs = items.sumOf { songs[it.songId]?.durationMs ?: 0L },
            revision = playlist.revision + 1,
        )
        playlists[playlistId] = updated
        playlistsChanged(RemoteEventTypes.PLAYLIST_CHANGED)
        RemoteResult.Success(RemotePlaylistMutationResult(updated, added))
    }

    internal fun deletePlaylist(credential: RemoteCredential?, playlistId: String, expectedRevision: Long) =
        authorized(credential, "deletePlaylist", RemotePermission.PLAYLIST_EDIT) {
            val playlist = playlists[playlistId] ?: return@authorized notFound()
            if (playlist.revision != expectedRevision) return@authorized conflict()
            playlists.remove(playlistId)
            playlistItems.remove(playlistId)
            playlistsChanged(RemoteEventTypes.PLAYLIST_DELETED)
            RemoteResult.Success(Unit)
        }

    internal fun newPlaylistItems(playlistId: String, songIds: List<String>): List<RemotePlaylistItemDto>? {
        if (songIds.any { it !in songs }) return null
        return songIds.map { RemotePlaylistItemDto("$playlistId-n${++nextPlaylistItem}", it, position = 0) }
    }

    internal fun setFavorite(credential: RemoteCredential?, entity: RemoteFavoriteEntity, id: String, favorite: Boolean) =
        authorized(credential, "setFavorite", RemotePermission.FAVOURITES_EDIT) {
            val exists = when (entity) {
                RemoteFavoriteEntity.SONG -> id in songs
                RemoteFavoriteEntity.ALBUM -> albums.any { it.id == id }
                RemoteFavoriteEntity.PLAYLIST -> id in playlists
            }
            if (!exists) return@authorized notFound()
            val key = favoriteKey(entity.wireName, id)
            if (favorite) favoriteKeys += key else favoriteKeys -= key
            favoritesRevision++
            broadcast(RemoteEventTypes.FAVOURITES_CHANGED, favoritesRevision)
            RemoteResult.Success(RemoteFavoriteDto(entity.wireName, id, favorite, favoritesRevision))
        }

    internal fun diagnostics(credential: RemoteCredential?) =
        authorized(credential, "diagnostics", RemotePermission.DIAGNOSTICS) {
            RemoteResult.Success(RemoteDiagnosticsDto(protocolVersion, device.appVersion, libraryRevision,
                connectedDevices = listeners.size, activeTransfers = 0, audioSessions = 0))
        }

    internal fun providers(credential: RemoteCredential?) = authorized(credential, "providers", null) { RemoteResult.Success(providers) }

    internal fun recycleSongs(credential: RemoteCredential?, ids: List<String>) =
        authorized(credential, "recycleSongs", RemotePermission.FILE_ACTIONS) {
            if (RemotePermission.LIBRARY_BROWSE !in permissions) return@authorized RemoteResult.Failure(RemoteErrorCode.PERMISSION_DENIED, 403)
            val done = ids.distinct().filter { it in songs }
            done.forEach { id -> recycled[id] = songs.getValue(id); deleteSong(id) }
            RemoteResult.Success(done)
        }

    internal fun restoreSongs(credential: RemoteCredential?, ids: List<String>) =
        authorized(credential, "restoreSongs", RemotePermission.FILE_ACTIONS) {
            if (RemotePermission.LIBRARY_BROWSE !in permissions) return@authorized RemoteResult.Failure(RemoteErrorCode.PERMISSION_DENIED, 403)
            val done = ids.distinct().filter { it in recycled }
            done.forEach { id -> upsertSong(recycled.remove(id)!!) }
            RemoteResult.Success(done)
        }

    internal fun editSongMetadata(credential: RemoteCredential?, songId: String, request: RemoteMetadataEditRequest) =
        authorized(credential, "editSongMetadata", RemotePermission.METADATA_EDIT) {
            if (RemotePermission.LIBRARY_BROWSE !in permissions) return@authorized RemoteResult.Failure(RemoteErrorCode.PERMISSION_DENIED, 403)
            val song = songs[songId] ?: return@authorized notFound()
            if (metadataOutcome != RemoteMetadataEditOutcome.SAVED) return@authorized RemoteResult.Success(RemoteMetadataEditResult(metadataOutcome))
            upsertSong(song.copy(
                title = request.title ?: song.title,
                artists = request.artist?.let { listOf(RemoteArtistRef(song.artists.firstOrNull()?.id ?: "artist-$songId", it)) } ?: song.artists,
                year = request.year ?: song.year,
                trackNumber = request.trackNumber ?: song.trackNumber,
            ))
            RemoteResult.Success(RemoteMetadataEditResult(RemoteMetadataEditOutcome.SAVED, songs.getValue(songId)))
        }

    internal fun downloads(credential: RemoteCredential?) =
        authorized(credential, "downloads", RemotePermission.DOWNLOADS) { RemoteResult.Success(RemoteDownloadsDto(hostDownloads.toList())) }

    internal fun startDownloads(credential: RemoteCredential?, ids: List<String>) =
        authorized(credential, "startDownloads", RemotePermission.DOWNLOADS) {
            if (RemotePermission.LIBRARY_BROWSE !in permissions) return@authorized RemoteResult.Failure(RemoteErrorCode.PERMISSION_DENIED, 403)
            if (!downloadFolderChosen) return@authorized RemoteResult.Success(RemoteDownloadStartResult(destinationMissing = true))
            val started = ids.distinct().filter { songs[it]?.downloaded == false }
            started.forEach { hostDownloads += RemoteDownloadDto("d-$it", songs.getValue(it).title.orEmpty(), RemoteDownloadStatus.QUEUED) }
            RemoteResult.Success(RemoteDownloadStartResult(started))
        }

    // Internals.

    private fun <T> authorized(
        credential: RemoteCredential?,
        name: String,
        required: RemotePermission?,
        block: () -> RemoteResult<T>,
    ): RemoteResult<T> {
        requestLog += name
        if (!online) return offline()
        val revoked = credential?.let { tokens[it.token] } ?: return RemoteResult.Failure(RemoteErrorCode.AUTH_REQUIRED, 401)
        if (revoked) return RemoteResult.Failure(RemoteErrorCode.AUTH_REVOKED, 403)
        if (required != null && required !in permissions) return RemoteResult.Failure(RemoteErrorCode.PERMISSION_DENIED, 403)
        return block()
    }

    /** Pages are served from a copy pinned at the first page's revision (FOCUS §36). */
    private fun <T : Any> page(
        kind: String,
        revision: Long,
        request: RemotePageRequest,
        current: () -> List<T>,
    ): RemoteResult<RemotePage<T>> {
        val pinned = request.snapshotRevision ?: revision
        val key = kind to pinned

        @Suppress("UNCHECKED_CAST")
        val cached = pinnedSnapshots[key] as List<T>?
        val rows = when {
            cached != null -> cached
            pinned == revision -> current().toList().also { pinnedSnapshots[key] = it }
            else -> return RemoteResult.Failure(RemoteErrorCode.FULL_RESYNC_REQUIRED, 410)
        }
        val start = request.cursor?.toIntOrNull() ?: 0
        if (start !in 0..rows.size) return invalid()
        val end = minOf(rows.size, start + request.limit)
        return RemoteResult.Success(
            RemotePage(
                items = rows.subList(start, end).toList(),
                snapshotRevision = pinned,
                nextCursor = if (end < rows.size) end.toString() else null,
                total = rows.size.toLong(),
            ),
        )
    }

    private fun record(entity: RemoteEntityType, operation: RemoteChangeOperation, id: String, payload: JsonElement?) {
        journal.addLast(RemoteChange(libraryRevision, entity, operation, id, payload))
        while (journal.size > journalCapacity) {
            journalFloor = journal.removeFirst().revision
        }
    }

    private fun playlistsChanged(type: String) {
        playlistsRevision++
        broadcast(type, playlistsRevision)
    }

    private fun currentSong(): RemoteSongDto? = queueItems.getOrNull(currentIndex)?.let { songs[it.songId] }

    private fun playbackSnapshot(): RemotePlaybackSnapshot {
        val item = queueItems.getOrNull(currentIndex)
        val song = item?.let { songs[it.songId] }
        return RemotePlaybackSnapshot(
            playing = playing,
            currentMediaId = song?.id,
            currentSong = song,
            currentQueueItemId = item?.itemId,
            positionMs = positionMs,
            durationMs = song?.durationMs ?: 0L,
            shuffle = shuffle,
            repeat = repeat,
            queueRevision = queueRevision,
            revision = playbackRevision,
        )
    }

    private fun queueSnapshot() = RemoteQueueSnapshot(
        revision = queueRevision,
        currentIndex = if (queueItems.isEmpty()) -1 else currentIndex,
        items = queueItems.toList(),
    )

    private fun newQueueItemId(): String = "qi${++nextQueueItem}"

    private fun favoriteKey(entity: String, id: String) = "$entity:$id"

    private fun offline() = RemoteResult.Failure(RemoteErrorCode.HOST_OFFLINE, retryable = true)

    private fun conflict() = RemoteResult.Failure(RemoteErrorCode.CONFLICT, 409)

    private fun notFound() = RemoteResult.Failure(RemoteErrorCode.NOT_FOUND, 404)

    private fun invalid() = RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST, 400)

    private class PendingPairing(val clientSecret: String) {
        var status: RemotePairingStatus = RemotePairingStatus.PENDING
        var claimed: Boolean = false
    }

    companion object {
        val DEFAULT_PERMISSIONS: Set<RemotePermission> = setOf(
            RemotePermission.PLAYBACK_CONTROL,
            RemotePermission.QUEUE_EDIT,
            RemotePermission.LIBRARY_BROWSE,
            RemotePermission.PLAYLIST_EDIT,
            RemotePermission.FAVOURITES_EDIT,
            RemotePermission.LISTENING_HISTORY,
        )

        val DEFAULT_CAPABILITIES = RemoteCapabilities(
            stagedQueue = true,
            playback = true,
            queueEditing = true,
            libraryBrowsing = true,
            playlistBrowsing = true,
            playlistEditing = true,
            favoritesEditing = true,
            metadata = true,
            history = true,
            lyrics = true,
            artwork = true,
        )
    }
}
