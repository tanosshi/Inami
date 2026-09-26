package com.tanos.inami.remote.host.desktop

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.model.AppSettings
import com.tanos.inami.remote.host.RemoteHostAudioBackend
import com.tanos.inami.remote.host.RemoteHostDownloads
import com.tanos.inami.remote.host.RemoteHostSmartPlaylists
import com.tanos.inami.remote.host.RemoteHostTransactions
import com.tanos.inami.remote.host.RemoteHostProviderSource
import com.tanos.inami.remote.host.RemotePlaylistRevisions
import com.tanos.inami.remote.host.RoomRemoteCommandGateway
import com.tanos.inami.remote.host.RoomRemoteFileActions
import com.tanos.inami.remote.host.RoomRemoteLibrarySource
import com.tanos.inami.remote.host.remoteProviders
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteDeviceInfo
import com.tanos.inami.remote.protocol.RemotePlatform
import com.tanos.inami.remote.server.routes.RemoteHostCommandBackend
import java.nio.file.Path
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient

/**
 * This PC as a Remote host (D9): the app's own player, repositories and library database, shared with
 * paired devices. It never owns or releases the player.
 */
class DesktopRemoteHostBackend(
    database: InamiDatabase,
    private val settings: DesktopRemoteHostSettingsStore,
    private val deviceId: String,
    private val appVersion: String,
    override val playback: PlayerController,
    override val playlists: PlaylistRepository,
    override val favorites: FavoritesRepository,
    override val lyrics: LyricsRepository,
    music: MusicRepository,
    folderKeyFile: Path,
    http: OkHttpClient? = null,
    /** The app's current settings, read when a device asks which providers this PC uses (G07). */
    appSettings: suspend () -> AppSettings = { AppSettings() },
    /** This PC's download pipeline (G02); song info can't be edited here yet, as Windows has no tag writer. */
    override val downloads: RemoteHostDownloads? = null,
    /** The desktop player takes calls from any thread; one at a time keeps commands in order. */
    playerDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
) : RemoteHostCommandBackend, RemoteHostAudioBackend {
    override val identity: RemoteDeviceInfo
        get() = RemoteDeviceInfo(deviceId, settings.settings.value.deviceName, RemotePlatform.WINDOWS, appVersion)
    override val sharing = settings.sharing
    override val platformCapabilities = MutableStateFlow(RemoteCapabilities(
        playback = true, queueEditing = true, stagedQueue = true, libraryBrowsing = true, playlistBrowsing = true,
        playlistEditing = true, favoritesEditing = true, metadata = true, history = true,
        lyrics = true, artwork = true, streamAudio = true, saveAudio = true, fileActions = true, diagnostics = true,
        downloads = downloads != null,
    ))

    override val providers = RemoteHostProviderSource { appSettings().remoteProviders() }

    override val fileActions = RoomRemoteFileActions(database.songDao(), playback, playerDispatcher)

    override val library = RoomRemoteLibrarySource(database, database.songDao(), database.albumDao(), database.artistDao(),
        database.genreDao(), database.playlistDao(), database.playStatsDao(), database.metadataCacheDao(), favorites,
        RemotePlaylistRevisions(database.playlistDao()), RemoteHostSmartPlaylists.NONE, DesktopRemoteFolderResolver(folderKeyFile))

    override val artwork = DesktopRemoteArtworkSource(database.songDao(), database.albumDao(), database.artistDao(),
        database.playlistDao(), playback, http)

    override val audio = DesktopRemoteAudioSource(database.songDao(), database.playStatsDao())

    override val commands = RoomRemoteCommandGateway(
        transactions = object : RemoteHostTransactions {
            override suspend fun <T> transaction(block: suspend () -> T): T =
                database.useWriterConnection { connection -> connection.immediateTransaction { block() } }
        },
        database.songDao(), database.albumDao(), database.playlistDao(), music, playlists, favorites, lyrics, library,
        playback, RemoteHostSmartPlaylists.NONE, playerDispatcher,
    )
}
