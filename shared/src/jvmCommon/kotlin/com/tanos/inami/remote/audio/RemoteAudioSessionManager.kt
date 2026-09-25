package com.tanos.inami.remote.audio

import com.tanos.inami.remote.protocol.RemoteAudioMode
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * One song, readable by one paired client for a while (D2). The ID is the capability for the read URL, so
 * players that cannot send headers can stream without ever seeing the bearer token.
 */
data class RemoteAudioSession(
    val id: String,
    val clientId: String,
    val songId: String,
    val audioRevision: String,
    val mode: RemoteAudioMode,
    val createdAtMs: Long,
    val lastAccessAtMs: Long,
) {
    override fun toString() = "RemoteAudioSession(client=${clientId.take(8)}, song=$songId, mode=$mode)"
}

sealed interface RemoteAudioSessionAccess {
    data class Granted(val session: RemoteAudioSession) : RemoteAudioSessionAccess
    data object NotFound : RemoteAudioSessionAccess
    data object Expired : RemoteAudioSessionAccess
}

/**
 * Sessions survive pauses: the idle timeout (30 min) is long enough for a paused song or a prepared next
 * song, and each read renews it; a session never lives past [maximumLifetimeMs]. Expired sessions are swept
 * every minute while the host runs (I04).
 */
class RemoteAudioSessionManager(
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
    private val maximumLifetimeMs: Long = DEFAULT_MAXIMUM_LIFETIME_MS,
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    private val sessions = ConcurrentHashMap<String, RemoteAudioSession>()

    init {
        require(idleTimeoutMs > 0L) { "Idle timeout must be positive" }
        require(maximumLifetimeMs >= idleTimeoutMs) { "Maximum lifetime must not be shorter than idle timeout" }
    }

    fun create(clientId: String, songId: String, audioRevision: String, mode: RemoteAudioMode): RemoteAudioSession {
        require(clientId.isNotBlank()) { "Client ID must not be blank" }
        require(songId.isNotBlank()) { "Song ID must not be blank" }
        require(audioRevision.isNotBlank()) { "Audio revision must not be blank" }
        val now = clockMs()
        val session = RemoteAudioSession(generateSessionId(), clientId, songId, audioRevision, mode, now, now)
        sessions[session.id] = session
        return session
    }

    /** Renews and returns the session for a read, or why it cannot be read. */
    fun authorize(sessionId: String): RemoteAudioSessionAccess {
        val now = clockMs()
        var access: RemoteAudioSessionAccess = RemoteAudioSessionAccess.NotFound
        sessions.computeIfPresent(sessionId) { _, session ->
            if (session.isExpiredAt(now)) {
                access = RemoteAudioSessionAccess.Expired
                null
            } else {
                val touched = session.copy(lastAccessAtMs = now)
                access = RemoteAudioSessionAccess.Granted(touched)
                touched
            }
        }
        return access
    }

    /** True while the session exists and has not expired; transfers check it between chunks. */
    fun isLive(sessionId: String): Boolean = sessions[sessionId]?.let { !it.isExpiredAt(clockMs()) } == true

    fun expiresAtMs(session: RemoteAudioSession): Long =
        minOf(session.lastAccessAtMs + idleTimeoutMs, session.createdAtMs + maximumLifetimeMs)

    fun revoke(sessionId: String): Boolean = sessions.remove(sessionId) != null

    fun revokeClient(clientId: String): Int = revokeWhere { it.clientId == clientId }

    fun revokeWhere(predicate: (RemoteAudioSession) -> Boolean): Int {
        val ids = sessions.values.filter(predicate).map(RemoteAudioSession::id)
        ids.forEach(sessions::remove)
        return ids.size
    }

    fun revokeAll() = sessions.clear()

    fun removeExpired(): Int {
        val now = clockMs()
        return revokeWhere { it.isExpiredAt(now) }
    }

    fun activeSessionCount(): Int = sessions.size

    /** Sweeps expired sessions until [scope] ends. */
    fun startSweeping(scope: CoroutineScope, intervalMs: Long = SWEEP_INTERVAL_MS): Job = scope.launch {
        while (isActive) {
            delay(intervalMs)
            removeExpired()
        }
    }

    private fun RemoteAudioSession.isExpiredAt(now: Long): Boolean =
        now - lastAccessAtMs >= idleTimeoutMs || now - createdAtMs >= maximumLifetimeMs

    private fun generateSessionId(): String {
        val bytes = ByteArray(SESSION_ID_BYTES)
        while (true) {
            secureRandom.nextBytes(bytes)
            val candidate = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
            if (!sessions.containsKey(candidate)) return candidate
        }
    }

    companion object {
        const val DEFAULT_IDLE_TIMEOUT_MS = 30 * 60 * 1000L
        const val DEFAULT_MAXIMUM_LIFETIME_MS = 4 * 60 * 60 * 1000L
        const val SWEEP_INTERVAL_MS = 60_000L
        private const val SESSION_ID_BYTES = 24

        fun isSessionId(value: String): Boolean = value.length == 32 && value.all { it.isLetterOrDigit() || it == '-' || it == '_' }
    }
}
