package com.tanos.inami.remote.protocol

import kotlinx.serialization.Serializable

@Serializable
enum class RemoteRepeatMode { OFF, ONE, ALL }

@Serializable
data class RemotePlaybackSnapshot(
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val currentMediaId: String? = null,
    val currentSong: RemoteSongDto? = null,
    val currentQueueItemId: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bufferedPositionMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: RemoteRepeatMode = RemoteRepeatMode.OFF,
    val playbackSpeed: Double = 1.0,
    val queueRevision: Long = 0,
    val revision: Long = 0,
)

@Serializable
data class RemoteQueueItemDto(
    val itemId: String,
    val songId: String,
    val available: Boolean = true,
)

@Serializable
data class RemoteQueueSnapshot(
    val revision: Long = 0,
    val currentIndex: Int = -1,
    val items: List<RemoteQueueItemDto> = emptyList(),
    /** Actual host traversal order, expressed as occurrence indices; empty for older hosts. */
    val playOrder: List<Int> = emptyList(),
)
