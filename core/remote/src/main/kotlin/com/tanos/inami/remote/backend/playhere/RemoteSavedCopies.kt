package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.remote.backend.RemoteBackendContext

/** A song saved from another device into this app's own folder (D5). */
data class SavedCopy(val uri: String, val mimeType: String, val sizeBytes: Long)

/**
 * Saved copies of other devices' songs (D5). They live in this app's private folder, never in the music
 * library or music folders, and go away with the device, with "Clear saved audio" or when the size cap needs
 * room (least recently played first).
 */
interface RemoteSavedCopies {
    /** The saved copy of a host song, or null. Marks it as recently played. */
    suspend fun find(deviceId: String, songId: String): SavedCopy?

    /**
     * Saves the song's original file. Needs the other device's save permission; cancelling stops the
     * download, and a later save resumes it. Nothing half-written is ever played.
     */
    suspend fun save(context: RemoteBackendContext, songId: String, deviceName: String): SavedCopy

    /** Removes the saved copies of [deviceId], or of every device; never touches any other file. */
    suspend fun clear(deviceId: String? = null)

    suspend fun usedBytes(): Long
}

/** Plays a saved copy when there is one, even while the other device is away. */
class SavedCopyProvider(
    private val context: RemoteBackendContext,
    private val copies: RemoteSavedCopies,
    private val enabled: () -> Boolean = { true },
) : PlaybackSourceProvider {
    override suspend fun open(spec: MediaItemSpec, hostSongId: String): MediaItemSpec? {
        if (!enabled()) return null
        return copies.find(context.deviceId, hostSongId)?.let(spec::playing)
    }
}

/** "Save from device, then play": downloads the whole song, then plays the saved copy. */
class SaveFromDeviceProvider(
    private val context: RemoteBackendContext,
    private val copies: RemoteSavedCopies,
    private val deviceName: () -> String,
    private val enabled: () -> Boolean = { true },
) : PlaybackSourceProvider {
    override suspend fun open(spec: MediaItemSpec, hostSongId: String): MediaItemSpec? {
        if (!enabled()) return null
        val saved = copies.find(context.deviceId, hostSongId) ?: copies.save(context, hostSongId, deviceName())
        return spec.playing(saved)
    }
}

private fun MediaItemSpec.playing(saved: SavedCopy) = copy(
    uri = saved.uri,
    mimeType = saved.mimeType,
    sourceUrl = null,
    sourceBackend = null,
    httpHeaders = emptyMap(),
    streamExpiresAtMillis = null,
)
