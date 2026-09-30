package com.tanos.inami.remote.host

import java.io.InputStream

/**
 * A song's audio as the host stores it: the original bytes, never transcoded (D2). [open] starts a fresh
 * read each time, so every range request gets its own stream. [audioRevision] changes whenever the file
 * does (database revision, size and modification time), never a hash of the file.
 */
class RemoteHostAudioFile(
    val sizeBytes: Long,
    val mimeType: String,
    val audioRevision: String,
    private val opener: () -> InputStream,
) {
    init {
        require(sizeBytes >= 0) { "Audio size must not be negative" }
        require(mimeType.isNotBlank() && audioRevision.isNotBlank())
    }

    fun open(): InputStream = opener()

    override fun toString() = "RemoteHostAudioFile(size=$sizeBytes, mime=$mimeType)"
}

interface RemoteHostAudioSource {
    /** The readable file for a host song ID, or null when it is missing or unreadable. */
    suspend fun open(songId: String): RemoteHostAudioFile?

    /** Writes a play another device reported through the host's normal play statistics. */
    suspend fun recordPlay(songId: String, startedAtMs: Long, playedMs: Long, completed: Boolean): Boolean
}

/** A host that can share audio; hosts without it answer audio requests as unavailable. */
interface RemoteHostAudioBackend : RemoteHostBackend {
    val audio: RemoteHostAudioSource
}
