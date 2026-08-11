package com.tanos.inami.remote.audio

import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

enum class RemoteAudioSessionMode {
    STREAM,
    DOWNLOAD,
}

data class RemoteAudioSession(
    val id: String,
    val clientId: String,
    val songId: String,
    val audioRevision: String,
    val mode: RemoteAudioSessionMode,
    val createdAtMs: Long,
    val lastAccessAtMs: Long,
)

sealed interface RemoteAudioSessionAccess {
    data class Granted(val session: RemoteAudioSession) : RemoteAudioSessionAccess
    data object NotFound : RemoteAudioSessionAccess
    data object WrongClient : RemoteAudioSessionAccess
    data object Expired : RemoteAudioSessionAccess
}

class RemoteAudioSessionManager(
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
    private val maximumLifetimeMs: Long = DEFAULT_MAXIMUM_LIFETIME_MS,
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    private val sessions = ConcurrentHashMap<String, RemoteAudioSession>()

    init {
        require(idleTimeoutMs > 0L) { "Idle timeout must be positive" }
        require(maximumLifetimeMs >= idleTimeoutMs) {
            "Maximum lifetime must not be shorter than idle timeout"
        }
    }

    fun create(
        clientId: String,
        songId: String,
        audioRevision: String,
        mode: RemoteAudioSessionMode,
    ): RemoteAudioSession {
        require(clientId.isNotBlank()) { "Client ID must not be blank" }
        require(songId.isNotBlank()) { "Song ID must not be blank" }
        require(audioRevision.isNotBlank()) { "Audio revision must not be blank" }

        val now = clockMs()
        val session = RemoteAudioSession(
            id = generateSessionId(),
            clientId = clientId,
            songId = songId,
            audioRevision = audioRevision,
            mode = mode,
            createdAtMs = now,
            lastAccessAtMs = now,
        )
        sessions[session.id] = session
        return session
    }

    fun authorize(sessionId: String, clientId: String): RemoteAudioSessionAccess {
        val now = clockMs()
        var access: RemoteAudioSessionAccess = RemoteAudioSessionAccess.NotFound
        sessions.computeIfPresent(sessionId) { _, session ->
            when {
                session.isExpiredAt(now) -> {
                    access = RemoteAudioSessionAccess.Expired
                    null
                }
                session.clientId != clientId -> {
                    access = RemoteAudioSessionAccess.WrongClient
                    session
                }
                else -> {
                    val touched = session.copy(lastAccessAtMs = now)
                    access = RemoteAudioSessionAccess.Granted(touched)
                    touched
                }
            }
        }
        return access
    }

    fun revoke(sessionId: String): Boolean = sessions.remove(sessionId) != null

    fun revokeClient(clientId: String): Int {
        val ids = sessions.values
            .asSequence()
            .filter { it.clientId == clientId }
            .map(RemoteAudioSession::id)
            .toList()
        ids.forEach(sessions::remove)
        return ids.size
    }

    fun removeExpired(): Int {
        val now = clockMs()
        val expiredIds = sessions.values
            .asSequence()
            .filter { it.isExpiredAt(now) }
            .map(RemoteAudioSession::id)
            .toList()
        expiredIds.forEach(sessions::remove)
        return expiredIds.size
    }

    fun activeSessionCount(): Int = sessions.size

    private fun RemoteAudioSession.isExpiredAt(now: Long): Boolean =
        now - lastAccessAtMs >= idleTimeoutMs || now - createdAtMs >= maximumLifetimeMs

    private fun generateSessionId(): String {
        val bytes = ByteArray(SESSION_ID_BYTES)
        do {
            secureRandom.nextBytes(bytes)
            val candidate = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
            if (!sessions.containsKey(candidate)) return candidate
        } while (true)
    }

    companion object {
        const val DEFAULT_IDLE_TIMEOUT_MS = 2 * 60 * 1000L
        const val DEFAULT_MAXIMUM_LIFETIME_MS = 4 * 60 * 60 * 1000L
        private const val SESSION_ID_BYTES = 24
    }
}
