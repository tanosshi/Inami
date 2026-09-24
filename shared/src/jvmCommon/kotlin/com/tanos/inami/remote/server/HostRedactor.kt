package com.tanos.inami.remote.server

import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.protocol.*

/** Host DTO validation errors are server faults; request validation remains a 400. */
internal inline fun <T> hostData(block: () -> T): T = try { block() }
catch (_: IllegalArgumentException) { throw RemoteServerException(RemoteErrorCode.INTERNAL_ERROR) }

internal object HostRedactor {
    fun bootstrap(identity: RemoteDeviceInfo, version: String, access: RemoteEffectiveAccess, revisions: RemoteRevisions, playback: RemotePlaybackSnapshot) =
        hostData { RemoteRedactor.bootstrap(identity, version, access, revisions, playback) }
    fun playback(dto: RemotePlaybackSnapshot, access: RemoteEffectiveAccess) = hostData { RemoteRedactor.playback(dto, access) }
    fun queue(dto: RemoteQueueSnapshot, access: RemoteEffectiveAccess) = hostData { RemoteRedactor.queue(dto, access) }
    fun song(dto: RemoteSongDto, access: RemoteEffectiveAccess) = hostData { RemoteRedactor.song(dto, access) }
    fun album(dto: RemoteAlbumDto, access: RemoteEffectiveAccess) = hostData { RemoteRedactor.album(dto, access) }
    fun artist(dto: RemoteArtistDto, access: RemoteEffectiveAccess) = hostData { RemoteRedactor.artist(dto, access) }
    fun genre(dto: RemoteGenreDto, access: RemoteEffectiveAccess) = hostData { RemoteRedactor.genre(dto, access) }
    fun folder(dto: RemoteFolderDto, access: RemoteEffectiveAccess) = hostData { RemoteRedactor.folder(dto, access) }
    fun playlist(dto: RemotePlaylistDto, access: RemoteEffectiveAccess) = hostData { RemoteRedactor.playlist(dto, access) }
    fun favorite(dto: RemoteFavoriteDto, access: RemoteEffectiveAccess) = hostData { RemoteRedactor.favorite(dto, access) }
    fun history(dto: RemoteHistoryEntryDto, access: RemoteEffectiveAccess) = hostData { RemoteRedactor.history(dto, access) }
    fun stats(dto: RemoteStatsDto, access: RemoteEffectiveAccess) = hostData { RemoteRedactor.stats(dto, access) }
    fun lyrics(dto: RemoteLyricsDto, access: RemoteEffectiveAccess) = hostData { RemoteRedactor.lyrics(dto, access) }
    fun playlistItem(dto: RemotePlaylistItemDto) = hostData { RemoteRedactor.playlistItem(dto) }
}
