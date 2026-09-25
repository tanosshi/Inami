package com.tanos.inami.remote.desktop

import com.tanos.inami.data.WindowsCredentialStore
import com.tanos.inami.remote.backend.FileRemoteArtworkStore
import com.tanos.inami.remote.cache.InamiRemoteCacheDatabase
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createDesktopRemoteCacheDatabase
import com.tanos.inami.remote.okhttp.OkHttpRemoteTransport
import com.tanos.inami.remote.protocol.RemoteClientInfo
import com.tanos.inami.remote.protocol.RemotePlatform
import com.tanos.inami.remote.session.DefaultInamiSessionManager
import com.tanos.inami.remote.session.LocalBackendServices
import com.tanos.inami.remote.session.RemoteDiscovery
import java.nio.file.Path
import java.security.SecureRandom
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
        private const val CLOSE_TIMEOUT_MS = 3_000L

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
        ): DesktopRemoteClient {
            val database = createDesktopRemoteCacheDatabase(appDataDirectory)
            val random = SecureRandom()
            val sessions = DefaultInamiSessionManager(
                local = local,
                client = RemoteClientInfo(id = installationId, name = deviceName, platform = RemotePlatform.WINDOWS),
                cache = RoomRemoteCacheStore(database.remoteDao()),
                credentials = DesktopRemoteCredentialStore(credentials),
                deviceStore = DesktopRemoteDeviceStore(appDataDirectory.resolve(DEVICES_FILE)),
                artworkFiles = FileRemoteArtworkStore(appDataDirectory.resolve(ARTWORK_DIRECTORY)),
                transportFactory = { OkHttpRemoteTransport() },
                newClientSecret = { newClientSecret(random) },
                wallClockMs = { System.currentTimeMillis() },
                monotonicClockMs = { System.nanoTime() / 1_000_000L },
                discovery = discovery,
                targetLanguage = targetLanguage,
            )
            return DesktopRemoteClient(sessions, database)
        }

        private fun newClientSecret(random: SecureRandom): String {
            val bytes = ByteArray(CLIENT_SECRET_BYTES)
            random.nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        private const val CLIENT_SECRET_BYTES = 32
    }
}
