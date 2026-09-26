package com.tanos.inami.remote.desktop

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.remote.backend.playhere.OnlineProvider
import com.tanos.inami.remote.backend.playhere.OnlineTrackSearch
import com.tanos.inami.remote.backend.playhere.PlaybackSource
import com.tanos.inami.remote.backend.playhere.RemoteAudioCache
import com.tanos.inami.remote.backend.playhere.StoredPlayHereSettings
import com.tanos.inami.remote.backend.playhere.ThisDeviceCopyProvider
import com.tanos.inami.data.WindowsCredentialStore
import com.tanos.inami.remote.backend.FileRemoteArtworkStore
import com.tanos.inami.remote.cache.InamiRemoteCacheDatabase
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createDesktopRemoteCacheDatabase
import com.tanos.inami.remote.okhttp.OkHttpRemoteTransport
import com.tanos.inami.remote.protocol.RemoteClientInfo
import com.tanos.inami.remote.protocol.RemotePlatform
import com.tanos.inami.remote.session.DefaultInamiSessionManager
import com.tanos.inami.remote.session.FileRemoteDeviceStore
import com.tanos.inami.remote.session.LocalBackendServices
import com.tanos.inami.remote.session.RemoteDiscovery
import java.nio.file.Path
import java.security.SecureRandom
import java.util.prefs.Preferences
import java.util.Base64
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.flowOf

/**
 * Desktop Remote client wiring: OkHttp transport per session, the Remote cache database and artwork
 * files under app data (separate from the local library database), DPAPI-protected tokens and the
 * device registry file. Closing stops every Remote job and then the cache database.
 */
class DesktopRemoteClient(
    val sessions: DefaultInamiSessionManager,
    private val database: InamiRemoteCacheDatabase,
    /** "Playing other libraries here" (D13), kept in this installation's preferences. */
    val playHere: StoredPlayHereSettings,
) : AutoCloseable {
    /** Blocks briefly at exit so no sync or player work is still inside a cache transaction. */
    override fun close() {
        sessions.close()
        runBlocking { withTimeoutOrNull(CLOSE_TIMEOUT_MS) { sessions.awaitClosed() } }
        database.close()
    }

    companion object {
        const val DEVICES_FILE = "remote_devices.json"
        const val ARTWORK_DIRECTORY = "remote_artwork"
        const val AUDIO_DIRECTORY = "remote-audio"
        /** Q5 default for saved audio on desktop: 10 GB. */
        const val SAVED_AUDIO_MAX_BYTES = 10L * 1024 * 1024 * 1024
        private const val CLOSE_TIMEOUT_MS = 3_000L
        private const val PLAY_HERE_KEY = "play-here"

        /**
         * [installationId] and [deviceName] identify this desktop to hosts during pairing. The
         * monotonic clock matches the desktop player's `System.nanoTime` position samples.
         */
        fun create(
            appDataDirectory: Path,
            local: LocalBackendServices,
            credentials: WindowsCredentialStore,
            installationId: String,
            deviceName: String,
            discovery: RemoteDiscovery? = null,
            targetLanguage: Flow<String> = flowOf(""),
            /** This PC's online search and resolver, for Play here's online source (D6); null turns it off. */
            online: Pair<OnlineTrackSearch, suspend (RemoteTrack) -> MediaItemSpec>? = null,
            /** This installation's Remote preferences; Play here's settings live there. */
            preferences: Preferences? = null,
        ): DesktopRemoteClient {
            val database = createDesktopRemoteCacheDatabase(appDataDirectory)
            lateinit var playHere: StoredPlayHereSettings
            val savedCopies = RemoteAudioCache(appDataDirectory.resolve(AUDIO_DIRECTORY), database.remoteDao(), { playHere.savedAudioMaxBytes })
            playHere = StoredPlayHereSettings(
                load = { preferences?.get(PLAY_HERE_KEY, null) },
                save = { value -> preferences?.put(PLAY_HERE_KEY, value) },
                savedCopies = savedCopies,
                defaultSavedAudioBytes = SAVED_AUDIO_MAX_BYTES,
                supportsOnline = online != null,
            )
            val random = SecureRandom()
            val sessions = DefaultInamiSessionManager(
                local = local,
                client = RemoteClientInfo(id = installationId, name = deviceName, platform = RemotePlatform.WINDOWS),
                cache = RoomRemoteCacheStore(database.remoteDao()),
                credentials = DesktopRemoteCredentialStore(credentials),
                deviceStore = FileRemoteDeviceStore(appDataDirectory.resolve(DEVICES_FILE)),
                artworkFiles = FileRemoteArtworkStore(appDataDirectory.resolve(ARTWORK_DIRECTORY)),
                transportFactory = { OkHttpRemoteTransport() },
                newClientSecret = { newClientSecret(random) },
                wallClockMs = { System.currentTimeMillis() },
                monotonicClockMs = { System.nanoTime() / 1_000_000L },
                discovery = discovery,
                targetLanguage = targetLanguage,
                playHereProviders = { context, deviceName ->
                    buildMap {
                        put(PlaybackSource.THIS_DEVICE_COPY, ThisDeviceCopyProvider(context, local.music))
                        if (online != null) put(PlaybackSource.ONLINE, OnlineProvider(context, online.first, online.second, deviceName,
                            minimumConfidence = { playHere.settings.value.minimumConfidence.threshold }))
                    }
                },
                playHereSettings = { playHere.settings.value },
                savedCopies = savedCopies,
            )
            return DesktopRemoteClient(sessions, database, playHere)
        }

        private fun newClientSecret(random: SecureRandom): String {
            val bytes = ByteArray(CLIENT_SECRET_BYTES)
            random.nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        private const val CLIENT_SECRET_BYTES = 32
    }
}
