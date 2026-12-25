package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.remote.session.RemoteSessionMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * How Play here finds audio (D3, D5, D6, D8). [priority] holds the sources that are on, in the user's order,
 * never changed silently; with [fallback] off only the first available source is tried and its own error is
 * shown.
 */
@Serializable
data class PlayHereSettings(
    val priority: List<PlaybackSource> = RemotePlaybackSourceResolver.DEFAULT_PRIORITY,
    val fallback: Boolean = true,
    val reportPlays: Boolean = true,
    /** Saved copies play and can be made (D5); off leaves existing files until they're cleared. */
    val savedAudio: Boolean = true,
    /** Space for saved copies; null is the platform's default (10 GB on Windows, 2 GB on Android). */
    val savedAudioMaxBytes: Long? = null,
    /** Online matches are tried (D6), using this device's own connection and providers. */
    val onlineMatching: Boolean = true,
    val minimumConfidence: MatchConfidence = MatchConfidence.HIGH,
    /** What choosing a device in the selector does; the other action stays one tap away. */
    val tapAction: RemoteSessionMode = RemoteSessionMode.CONTROL,
) {
    /** The sources to try now: the user's order, without online matching when that is off. */
    val activeSources: List<PlaybackSource>
        get() = priority.distinct().filter { it != PlaybackSource.ONLINE || onlineMatching }
}

/** How sure an online match must be to play without asking (D6). */
enum class MatchConfidence(val threshold: Double) { HIGH(0.90), MEDIUM(0.80) }

/** "Playing other libraries here" in Remote settings (D13). */
interface PlayHereSettingsController {
    val settings: StateFlow<PlayHereSettings>
    /** The largest space saved copies may use now. */
    val savedAudioMaxBytes: Long
    /** Whether this device can match songs online at all. */
    val supportsOnline: Boolean
    fun update(settings: PlayHereSettings)
    suspend fun savedAudioBytes(): Long
    suspend fun clearSavedAudio()
}

/** [PlayHereSettings] kept as JSON in the platform's own preferences; unreadable values fall back to the defaults. */
class StoredPlayHereSettings(
    private val load: () -> String?,
    private val save: (String) -> Unit,
    private val savedCopies: RemoteSavedCopies?,
    private val defaultSavedAudioBytes: Long,
    override val supportsOnline: Boolean,
) : PlayHereSettingsController {
    private val current = MutableStateFlow(read())
    override val settings: StateFlow<PlayHereSettings> = current.asStateFlow()
    override val savedAudioMaxBytes: Long get() = current.value.savedAudioMaxBytes ?: defaultSavedAudioBytes

    override fun update(settings: PlayHereSettings) {
        save(json.encodeToString(PlayHereSettings.serializer(), settings))
        current.value = settings.possible()
    }

    override suspend fun savedAudioBytes(): Long = savedCopies?.usedBytes() ?: 0L

    override suspend fun clearSavedAudio() {
        savedCopies?.clear()
    }

    private fun read(): PlayHereSettings =
        (load()?.let { runCatching { json.decodeFromString(PlayHereSettings.serializer(), it) }.getOrNull() } ?: PlayHereSettings()).possible()

    private fun PlayHereSettings.possible() = if (supportsOnline) this else copy(onlineMatching = false)

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
