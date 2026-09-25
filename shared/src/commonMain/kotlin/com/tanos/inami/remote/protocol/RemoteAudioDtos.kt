package com.tanos.inami.remote.protocol

import kotlinx.serialization.Serializable

/** STREAM plays while it downloads; SAVE keeps a copy on the client (D2, D7). */
@Serializable
enum class RemoteAudioMode { STREAM, SAVE }

@Serializable
data class RemoteAudioSessionRequest(val songId: String, val mode: RemoteAudioMode = RemoteAudioMode.STREAM) {
    init {
        require(songId.isNotBlank() && songId.length <= 256) { "Song ID must be 1-256 characters" }
    }
}

/**
 * A readable audio session. [sessionId] goes into the read URL `/api/v1/audio/sessions/{sessionId}`; it is
 * not the pairing token and works only for this song until [expiresAtMs] (renewed while reading).
 */
@Serializable
data class RemoteAudioSessionDto(
    val sessionId: String,
    val songId: String,
    val mode: RemoteAudioMode,
    val mimeType: String,
    val sizeBytes: Long,
    val audioRevision: String,
    val seekable: Boolean = true,
    val expiresAtMs: Long,
)

/** One finished or skipped play of a host song on this device (D8). [eventId] makes retries safe. */
@Serializable
data class RemotePlayReport(
    val eventId: String,
    val songId: String,
    val startedAtMs: Long,
    val playedMs: Long,
    val completed: Boolean,
) {
    init {
        require(eventId.length in 8..64 && eventId.all { it.isLetterOrDigit() || it == '-' }) { "Invalid event ID" }
        require(songId.isNotBlank() && songId.length <= 256) { "Song ID must be 1-256 characters" }
        require(startedAtMs >= 0 && playedMs >= 0) { "Times must not be negative" }
    }
}

@Serializable
data class RemotePlayReportResult(val accepted: Boolean, val duplicate: Boolean = false)
