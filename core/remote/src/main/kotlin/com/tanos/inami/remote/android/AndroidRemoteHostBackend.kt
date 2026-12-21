package com.tanos.inami.remote.android

import com.tanos.inami.common.LocalBackend
import android.content.Context
import androidx.room.withTransaction
import com.tanos.inami.data.*
import com.tanos.inami.database.*
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.routes.*
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.remote.server.RemoteServerException

/** Uses the application's existing player and repositories. Never owns or releases the local player. */
@Singleton
class AndroidRemoteHostBackend @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: RemoteSettingsStore,
    @param:LocalBackend override val playback: PlayerController,
    @param:LocalBackend override val playlists: PlaylistRepository,
    @param:LocalBackend override val favorites: FavoritesRepository,
    @param:LocalBackend override val lyrics: LyricsRepository,
    override val library: AndroidRemoteLibrarySource,
    override val artwork: AndroidRemoteArtworkSource,
    override val commands: AndroidRemoteCommandGateway,
    override val audio: AndroidRemoteAudioSource,
    appSettings: SettingsRepository,
    songs: SongDao,
    tagEdits: TagEditRepository,
    downloadRepository: DownloadRepository,
    downloadFolder: com.tanos.inami.data.DownloadFolderAccess,
) : RemoteHostCommandBackend, com.tanos.inami.remote.host.RemoteHostAudioBackend {
    @Suppress("DEPRECATION")
    override val identity: RemoteDeviceInfo get() = RemoteDeviceInfo(settings.deviceId,
        settings.settings.value.deviceName, RemotePlatform.ANDROID,
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "Inami")
    override val sharing = settings.sharing
    override val platformCapabilities = MutableStateFlow(RemoteCapabilities(
        playback = true, queueEditing = true, stagedQueue = true, libraryBrowsing = true, playlistBrowsing = true,
        playlistEditing = true, favoritesEditing = true, metadata = true, history = true,
        lyrics = true, artwork = true, streamAudio = true, saveAudio = true, fileActions = true, diagnostics = true,
        metadataEditing = true, downloads = true,
    ))

    override val providers = RemoteHostProviderSource { appSettings.observeSettings().first().remoteProviders() }

    /** Media3 wants the queue cleanup on the main thread. */
    override val fileActions = RoomRemoteFileActions(songs, playback, Dispatchers.Main.immediate)

    /** The phone's own tag editor, as used from its song screens (G11). */
    override val metadataEditor = RemoteHostMetadataEditor { songId, request ->
        val id = remoteId(songId)
        if (songs.liveIds(listOf(id)).isEmpty()) throw RemoteServerException(RemoteErrorCode.NOT_FOUND)
        val result = tagEdits.write(TagEditRequest(id, newTitle = request.title, newArtist = request.artist,
            newAlbum = request.album, newGenre = request.genre, newYear = request.year, newTrackNumber = request.trackNumber))
        when (result) {
            TagWriteResult.Success -> RemoteMetadataEditOutcome.SAVED
            is TagWriteResult.NeedsSafGrant -> RemoteMetadataEditOutcome.NEEDS_HOST_ACCESS
            is TagWriteResult.Failed -> RemoteMetadataEditOutcome.FAILED
        }
    }

    /** The phone's own download queue (G02, FOCUS §50). */
    override val downloads = RoomRemoteDownloads(songs,
        settings = { appSettings.observeSettings().first().let { it.copy(downloadTreeUri = downloadFolder.usableFolder(it.downloadTreeUri)) } },
        start = { track, current ->
            downloadRepository.enqueue(DownloadRequest(track, current.defaultDownloadFormat, requireNotNull(current.downloadTreeUri)))
        },
        current = { downloadRepository.observeAllDownloads().first().map { RoomRemoteDownloads.HostDownload(it.id, it.title, it.state) } },
    )
}

/** The shared host mutations; Media3 wants its commands on the main thread. */
@Singleton
class AndroidRemoteCommandGateway @Inject constructor(
    database: InamiDatabase,
    songs: SongDao,
    albumDao: AlbumDao,
    playlistDao: PlaylistDao,
    @LocalBackend music: MusicRepository,
    @LocalBackend playlists: PlaylistRepository,
    @LocalBackend favorites: FavoritesRepository,
    @LocalBackend lyricsRepository: LyricsRepository,
    library: AndroidRemoteLibrarySource,
    @LocalBackend player: PlayerController,
    smart: AndroidRemoteSmartPlaylists,
) : RoomRemoteCommandGateway(
    transactions = object : RemoteHostTransactions {
        override suspend fun <T> transaction(block: suspend () -> T): T = database.withTransaction { block() }
    },
    songs, albumDao, playlistDao, music, playlists, favorites, lyricsRepository, library, player, smart,
    playerDispatcher = Dispatchers.Main.immediate,
)
