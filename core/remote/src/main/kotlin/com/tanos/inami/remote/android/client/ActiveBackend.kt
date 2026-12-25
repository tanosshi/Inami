package com.tanos.inami.remote.android.client

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.DistributionFeatures
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayStatsHomeStats
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.feature.shell.settings.remote.RemoteClientSettingsController
import com.tanos.inami.remote.android.RemoteSettingsStore
import com.tanos.inami.remote.backend.FileRemoteArtworkStore
import com.tanos.inami.remote.backend.playhere.PlaybackSource
import com.tanos.inami.remote.backend.playhere.RemoteAudioCache
import com.tanos.inami.remote.backend.playhere.ThisDeviceCopyProvider
import com.tanos.inami.remote.backend.playhere.OnlineProvider
import com.tanos.inami.remote.backend.playhere.OnlineTrackSearch
import com.tanos.inami.remote.backend.playhere.PlayHereSettingsController
import com.tanos.inami.remote.backend.playhere.StoredPlayHereSettings
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import kotlinx.coroutines.flow.first
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.okhttp.OkHttpRemoteTransport
import com.tanos.inami.remote.protocol.RemoteClientInfo
import com.tanos.inami.remote.protocol.RemotePlatform
import com.tanos.inami.remote.session.BackendKey
import com.tanos.inami.remote.session.DefaultInamiSessionManager
import com.tanos.inami.remote.session.FileRemoteDeviceStore
import com.tanos.inami.remote.session.InamiBackendServices
import com.tanos.inami.remote.session.LocalBackendServices
import com.tanos.inami.remote.session.SwitchingBackend
import com.tanos.inami.remote.transport.SecretBoxRemoteCredentialStore
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Which library the phone's screens show: its own, or another device's (D12). Screens get [switching]; this
 * phone's host, player and library maintenance keep using the `@LocalBackend` implementations. Nothing of
 * Remote runs until [start], after the first frame.
 */
@Singleton
class ActiveBackend @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @LocalBackend player: PlayerController,
    @LocalBackend music: MusicRepository,
    @LocalBackend playlists: PlaylistRepository,
    @LocalBackend favorites: FavoritesRepository,
    @LocalBackend lyrics: LyricsRepository,
    playStats: PlayStatsRepository,
    private val streaming: StreamingRepository,
    @param:ApplicationScope private val scope: CoroutineScope,
    private val hostSettings: Lazy<RemoteSettingsStore>,
    private val features: DistributionFeatures,
) {
    val local = LocalBackendServices(BackendKey.Local(LOCAL_KEY), player, music, playlists, favorites, lyrics,
        PlayStatsHomeStats(playStats, scope))
    private val current = MutableStateFlow<InamiBackendServices>(local)
    val services: StateFlow<InamiBackendServices> = current.asStateFlow()
    val switching = SwitchingBackend(services, scope)
    val history: com.tanos.inami.data.ListeningHistorySource =
        com.tanos.inami.remote.session.SwitchingListeningHistory(services, com.tanos.inami.data.LocalListeningHistory(playStats))

    private val controller = MutableStateFlow<AndroidRemoteClientSettings?>(null)
    /** The device selector's and Remote settings' client side, once Remote has started. */
    val clientSettings: StateFlow<RemoteClientSettingsController?> = controller.asStateFlow()
    private val started = AtomicBoolean(false)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            val (manager, settings) = withContext(Dispatchers.IO) { createManager() }
            controller.value = settings
            launch { manager.activeServices.collect { current.value = it } }
            manager.start(settings.restoreLastDevice.value)
        }
    }

    private fun createManager(): Pair<DefaultInamiSessionManager, AndroidRemoteClientSettings> {
        val store = hostSettings.get()
        val files = context.noBackupFilesDir.toPath()
        val database = createAndroidRemoteCacheDatabase(context)
        val random = SecureRandom()
        // The host's name, which is this phone's model until the user renames it.
        val name = store.settings.value.deviceName
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        lateinit var playHere: StoredPlayHereSettings
        val savedCopies = RemoteAudioCache(files.resolve(AUDIO_DIRECTORY), database.remoteDao(), { playHere.savedAudioMaxBytes })
        playHere = StoredPlayHereSettings(
            load = { preferences.getString(PLAY_HERE, null) },
            save = { value -> preferences.edit().putString(PLAY_HERE, value).apply() },
            savedCopies = savedCopies,
            defaultSavedAudioBytes = SAVED_AUDIO_MAX_BYTES,
            supportsOnline = features.onlineMusic,
        )
        val manager = DefaultInamiSessionManager(
            local = local,
            // The same ID as this phone's host, so it never lists itself as a nearby device.
            client = RemoteClientInfo(id = store.deviceId, name = name, platform = RemotePlatform.ANDROID),
            cache = RoomRemoteCacheStore(database.remoteDao()),
            credentials = SecretBoxRemoteCredentialStore(EncryptedRemoteSecretBox(context)),
            deviceStore = FileRemoteDeviceStore(files.resolve(DEVICES_FILE)),
            artworkFiles = FileRemoteArtworkStore(files.resolve(ARTWORK_DIRECTORY)),
            transportFactory = { OkHttpRemoteTransport() },
            newClientSecret = {
                val bytes = ByteArray(CLIENT_SECRET_BYTES).also(random::nextBytes)
                Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
            },
            wallClockMs = System::currentTimeMillis,
            // The clock Media3 position samples use.
            monotonicClockMs = SystemClock::elapsedRealtime,
            discovery = AndroidRemoteDiscovery(context),
            targetLanguage = local.lyrics.observeTargetLanguage(),
            playHereProviders = { remote, deviceName ->
                mapOf(
                    PlaybackSource.THIS_DEVICE_COPY to ThisDeviceCopyProvider(remote, local.music),
                    // This phone's own online search and providers (D6), never the other device's.
                    PlaybackSource.ONLINE to OnlineProvider(remote, onlineSearch(), ::openOnline, deviceName,
                        minimumConfidence = { playHere.settings.value.minimumConfidence.threshold }),
                )
            },
            playHereSettings = { playHere.settings.value },
            savedCopies = savedCopies,
        )
        return manager to AndroidRemoteClientSettings(manager, name, preferences, playHere)
    }

    private fun onlineSearch() = OnlineTrackSearch { query, limit ->
        when (val result = streaming.search(query, limit).first { it is InamiResult.Success || it is InamiResult.Error }) {
            is InamiResult.Success -> result.data
            else -> error("Online search failed")
        }
    }

    private suspend fun openOnline(track: RemoteTrack): MediaItemSpec =
        (streaming.resolveToSpec(track) as? InamiResult.Success)?.data ?: error("This match couldn't be opened")

    private companion object {
        const val LOCAL_KEY = "this-device"
        const val PLAY_HERE = "play-here"
        const val PREFERENCES = "inami_remote_client"
        const val DEVICES_FILE = "remote_devices.json"
        const val ARTWORK_DIRECTORY = "remote_artwork"
        const val AUDIO_DIRECTORY = "remote-audio"
        const val CLIENT_SECRET_BYTES = 32
        /** Q5 default for saved audio on Android: 2 GB. */
        const val SAVED_AUDIO_MAX_BYTES = 2L * 1024 * 1024 * 1024
    }
}

/** This phone's own Remote client preferences, never the controlled device's. */
class AndroidRemoteClientSettings(
    override val sessionManager: DefaultInamiSessionManager,
    override val thisDeviceName: String,
    private val preferences: SharedPreferences,
    override val playHere: PlayHereSettingsController? = null,
) : RemoteClientSettingsController {
    private val restore = MutableStateFlow(preferences.getBoolean(RESTORE, true))
    override val restoreLastDevice: StateFlow<Boolean> = restore.asStateFlow()
    override val reconnectAutomatically get() = sessionManager.reconnectAutomatically
    private var discoveryUsers = 0

    init {
        sessionManager.setReconnectAutomatically(preferences.getBoolean(RECONNECT, true))
    }

    override fun setRestoreLastDevice(enabled: Boolean) {
        preferences.edit().putBoolean(RESTORE, enabled).apply()
        restore.value = enabled
    }

    override fun setReconnectAutomatically(enabled: Boolean) {
        preferences.edit().putBoolean(RECONNECT, enabled).apply()
        sessionManager.setReconnectAutomatically(enabled)
    }

    @Synchronized
    override fun setDiscoveryActive(active: Boolean) {
        val wasActive = discoveryUsers > 0
        discoveryUsers = (discoveryUsers + if (active) 1 else -1).coerceAtLeast(0)
        // Only the first user starts discovery and the last one stops it; a second screen never restarts it.
        if (wasActive != discoveryUsers > 0) sessionManager.setDiscoveryActive(discoveryUsers > 0)
    }

    private companion object {
        const val RESTORE = "restore-last-device"
        const val RECONNECT = "reconnect-automatically"
    }
}
