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
    ))

    override val providers = RemoteHostProviderSource { appSettings.observeSettings().first().remoteProviders() }

    /** Media3 wants the queue cleanup on the main thread. */
    override val fileActions = RoomRemoteFileActions(songs, playback, Dispatchers.Main.immediate)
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
