package com.tanos.inami.remote.transport

import com.tanos.inami.remote.protocol.RemoteAlbumDto
import com.tanos.inami.remote.protocol.RemoteArtistDto
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.protocol.RemoteAudioMode
import com.tanos.inami.remote.protocol.RemoteAudioSessionDto
import com.tanos.inami.remote.protocol.RemotePlayReport
import com.tanos.inami.remote.protocol.RemotePlayReportResult
import com.tanos.inami.remote.protocol.RemoteBootstrap
import com.tanos.inami.remote.protocol.RemoteChanges
import com.tanos.inami.remote.protocol.RemoteDiagnosticsDto
import com.tanos.inami.remote.protocol.RemoteDownloadStartResult
import com.tanos.inami.remote.protocol.RemoteDownloadsDto
import com.tanos.inami.remote.protocol.RemoteMetadataEditRequest
import com.tanos.inami.remote.protocol.RemoteMetadataEditResult
import com.tanos.inami.remote.protocol.RemoteEventEnvelope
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
import com.tanos.inami.remote.protocol.RemoteProviderDto
import com.tanos.inami.remote.protocol.RemoteQueueSnapshot
import com.tanos.inami.remote.protocol.RemoteRepeatMode
import com.tanos.inami.remote.protocol.RemoteSongDto
import com.tanos.inami.remote.protocol.RemoteStatsDto
import com.tanos.inami.remote.session.RemoteTarget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Typed boundary between the shared Remote client and one concrete network stack (FOCUS §19).
 * Callers never build URLs, headers or JSON; implementations own endpoint layout, authentication and
 * serialization.
 *
 * Implementation rules:
 * - Every call returns [RemoteResult]; implementations never throw for network or protocol errors
 *   and never surface raw exception text.
 * - The credential travels only in the `Authorization` header of HTTP requests and of the WebSocket
 *   upgrade: never in a URL, query string or log line (FOCUS §64-65).
 * - Calls that need a connection fail with `AUTH_REQUIRED` before [connect] succeeds and with
 *   `HOST_OFFLINE` after the connection is lost. Mutations are never queued for later (FOCUS §138).
 * - Work runs off the UI thread (FOCUS §89).
 */
interface RemoteTransport {
    val connectionState: StateFlow<RemoteConnectionState>

    /**
     * Live host events for the current connection (FOCUS §68). Position updates may be conflated;
     * structural events are preserved, or replaced by a `sync.required` event after overflow (FOCUS §69).
     */
    val events: Flow<RemoteEventEnvelope>

    // Pairing: public host endpoints, usable without a connection or credential (FOCUS §58).

    suspend fun startPairing(target: RemoteTarget, request: RemotePairingRequest): RemoteResult<RemotePairingChallenge>

    /** Polls a pairing request. [clientSecret] is the possession proof sent with [startPairing]. */
    suspend fun pollPairing(
        target: RemoteTarget,
        requestId: String,
        clientSecret: String,
    ): RemoteResult<RemotePairingResult>

    // Connection.

    /**
     * Asks the host at [target] to sign a fresh challenge and checks that it is [deviceId] holding
     * [pinnedKey] (any valid key when null). Sends no credential. Returns the verified public key, or
     * `IDENTITY_MISMATCH` when another device answers at that address.
     */
    suspend fun identify(target: RemoteTarget, deviceId: String, pinnedKey: String?): RemoteResult<String>

    /**
     * One-shot read of a paired host's playback, outside any session, for the device selector's playing
     * indicator. The credential is sent only after the host proves it holds [pinnedKey].
     */
    suspend fun peekPlayback(target: RemoteTarget, credential: RemoteCredential, pinnedKey: String): RemoteResult<RemotePlaybackSnapshot>

    /**
     * Authenticates against [target], validates the protocol through bootstrap and opens the live
     * event stream. Replaces any previous connection. Incompatible hosts fail with
     * `PROTOCOL_UNSUPPORTED` without interpreting their payload (FOCUS §14).
     */
    suspend fun connect(target: RemoteTarget, credential: RemoteCredential): RemoteResult<RemoteBootstrap>

    /** Closes the connection and event stream. Idempotent. Never pauses host playback. */
    suspend fun disconnect()

    suspend fun bootstrap(): RemoteResult<RemoteBootstrap>

    // Catalog: paged snapshots and revision deltas (FOCUS §35-37).

    suspend fun songs(request: RemotePageRequest): RemoteResult<RemotePage<RemoteSongDto>>

    suspend fun albums(request: RemotePageRequest): RemoteResult<RemotePage<RemoteAlbumDto>>

    suspend fun artists(request: RemotePageRequest): RemoteResult<RemotePage<RemoteArtistDto>>

    suspend fun genres(request: RemotePageRequest): RemoteResult<RemotePage<RemoteGenreDto>>

    suspend fun folders(request: RemotePageRequest): RemoteResult<RemotePage<RemoteFolderDto>>

    suspend fun playlists(request: RemotePageRequest): RemoteResult<RemotePage<RemotePlaylistDto>>

    suspend fun playlistItems(playlistId: String, request: RemotePageRequest): RemoteResult<RemotePage<RemotePlaylistItemDto>>

    suspend fun favorites(request: RemotePageRequest): RemoteResult<RemotePage<RemoteFavoriteDto>>

    suspend fun history(request: RemotePageRequest): RemoteResult<RemotePage<RemoteHistoryEntryDto>>

    suspend fun stats(): RemoteResult<RemoteStatsDto>

    /** Library changes after [afterRevision]; a stale revision fails with `FULL_RESYNC_REQUIRED`. */
    suspend fun changes(
        afterRevision: Long,
        limit: Int = RemoteRequestLimits.DEFAULT_CHANGES_LIMIT,
    ): RemoteResult<RemoteChanges>

    suspend fun lyrics(songId: String): RemoteResult<RemoteLyricsDto>

    /**
     * Artwork by logical reference only (FOCUS §41-42). [maxDimensionPx] selects the host size bucket;
     * [ifNoneMatch] is the cached revision/ETag.
     */
    suspend fun artwork(
        ref: RemoteArtworkRef,
        maxDimensionPx: Int,
        ifNoneMatch: String? = null,
    ): RemoteResult<RemoteArtworkResponse>

    // Playback commands: executed on the host player, never locally (FOCUS §11, §32).

    suspend fun playback(): RemoteResult<RemotePlaybackSnapshot>

    // Audio on this device (D2, D8): sessions, their read URL and play reports.

    suspend fun createAudioSession(songId: String, mode: RemoteAudioMode): RemoteResult<RemoteAudioSessionDto>

    /**
     * The URL a player reads a session from. It carries only the session ID, never the pairing token, so
     * handing it to VLC or Media3 is safe. Null while not connected.
     */
    fun audioUrl(sessionId: String): String?

    suspend fun reportPlay(report: RemotePlayReport): RemoteResult<RemotePlayReportResult>

    suspend fun play(): RemoteResult<RemotePlaybackSnapshot>

    suspend fun pause(): RemoteResult<RemotePlaybackSnapshot>

    suspend fun togglePlayPause(): RemoteResult<RemotePlaybackSnapshot>

    suspend fun next(): RemoteResult<RemotePlaybackSnapshot>

    suspend fun previous(): RemoteResult<RemotePlaybackSnapshot>

    suspend fun seek(positionMs: Long): RemoteResult<RemotePlaybackSnapshot>

    suspend fun setShuffle(enabled: Boolean): RemoteResult<RemotePlaybackSnapshot>

    suspend fun setRepeat(mode: RemoteRepeatMode): RemoteResult<RemotePlaybackSnapshot>

    suspend fun playItem(request: RemotePlayItemRequest): RemoteResult<RemotePlaybackSnapshot>

    // Queue: host queue with revision-checked mutations; stale revisions fail with `CONFLICT` (FOCUS §34).

    suspend fun queue(): RemoteResult<RemoteQueueSnapshot>

    suspend fun addToQueue(songIds: List<String>, expectedRevision: Long): RemoteResult<RemoteQueueSnapshot>

    suspend fun playNext(songIds: List<String>, expectedRevision: Long): RemoteResult<RemoteQueueSnapshot>

    suspend fun removeFromQueue(itemIds: List<String>, expectedRevision: Long): RemoteResult<RemoteQueueSnapshot>

    suspend fun moveQueueItem(itemId: String, toIndex: Int, expectedRevision: Long): RemoteResult<RemoteQueueSnapshot>

    // Playlists: host-authoritative mutations with per-playlist revisions (FOCUS §44, §110).

    suspend fun createPlaylist(name: String, description: String? = null): RemoteResult<RemotePlaylistMutationResult>

    suspend fun updatePlaylist(
        playlistId: String,
        request: RemotePlaylistUpdateRequest,
    ): RemoteResult<RemotePlaylistMutationResult>

    suspend fun deletePlaylist(playlistId: String, expectedRevision: Long): RemoteResult<Unit>

    suspend fun addPlaylistItems(
        playlistId: String,
        songIds: List<String>,
        expectedRevision: Long,
    ): RemoteResult<RemotePlaylistMutationResult>

    suspend fun removePlaylistItems(
        playlistId: String,
        itemIds: List<String>,
        expectedRevision: Long,
    ): RemoteResult<RemotePlaylistMutationResult>

    suspend fun movePlaylistItem(
        playlistId: String,
        itemId: String,
        toIndex: Int,
        expectedRevision: Long,
    ): RemoteResult<RemotePlaylistMutationResult>

    // Favourites belong to the host (FOCUS §45).

    suspend fun setFavorite(entity: RemoteFavoriteEntity, id: String, favorite: Boolean): RemoteResult<RemoteFavoriteDto>

    // What the host tells devices about itself (G07, G12).

    suspend fun diagnostics(): RemoteResult<RemoteDiagnosticsDto>

    suspend fun providers(): RemoteResult<List<RemoteProviderDto>>

    // File actions on the host (G08); each returns the songs the host changed.

    suspend fun recycleSongs(songIds: List<String>): RemoteResult<List<String>>

    suspend fun restoreSongs(songIds: List<String>): RemoteResult<List<String>>

    // Song info edits and downloads on the host (G11, G02).

    suspend fun editSongMetadata(songId: String, request: RemoteMetadataEditRequest): RemoteResult<RemoteMetadataEditResult>

    suspend fun downloads(): RemoteResult<RemoteDownloadsDto>

    suspend fun startDownloads(songIds: List<String>): RemoteResult<RemoteDownloadStartResult>
}
