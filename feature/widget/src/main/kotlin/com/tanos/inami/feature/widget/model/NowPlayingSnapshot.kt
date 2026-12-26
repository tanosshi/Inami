package com.tanos.inami.feature.widget.model

import android.os.SystemClock
import kotlinx.serialization.Serializable

@Serializable
data class NowPlayingSnapshot(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUri: String? = null,
    val songId: Long? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val sampledAtElapsedMs: Long = 0L,
    val speed: Float = 1f,
    val liked: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: Int = REPEAT_OFF,
    val history: List<QueueEntry> = emptyList(),
    val upNext: List<QueueEntry> = emptyList(),
    val output: OutputInfo = OutputInfo(),
    val artSeed: Long? = null,
    val lyrics: LyricWindow? = null,
    val sessionActive: Boolean = false,
) {
    val hasMedia: Boolean get() = title.isNotBlank()

    fun livePositionMs(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Long {
        val raw = if (isPlaying && sampledAtElapsedMs > 0L) {
            positionMs + ((nowElapsedMs - sampledAtElapsedMs).coerceAtLeast(0L) * speed).toLong()
        } else {
            positionMs
        }
        return if (durationMs > 0L) raw.coerceIn(0L, durationMs) else raw.coerceAtLeast(0L)
    }

    fun progress(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Float =
        if (durationMs <= 0L) 0f else (livePositionMs(nowElapsedMs).toFloat() / durationMs).coerceIn(0f, 1f)

    companion object {
        const val REPEAT_OFF = 0
        const val REPEAT_ONE = 1
        const val REPEAT_ALL = 2
    }
}

@Serializable
data class QueueEntry(
    val index: Int,
    val title: String,
    val artist: String,
)

@Serializable
data class OutputInfo(
    val name: String = "This phone",
    val kind: OutputKind = OutputKind.PHONE,
)

@Serializable
enum class OutputKind { PHONE, BLUETOOTH, HEADPHONES, USB, OTHER }

@Serializable
data class LyricWindow(
    val previous: String? = null,
    val current: String,
    val next: String? = null,
    val synced: Boolean = true,
)
