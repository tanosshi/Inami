package com.tanos.inami.playback.queue

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/** Replacing [removed] songs from [start] on with [added] makes one queue the same as the other. */
internal class QueueDifference(val start: Int, val removed: Int, val added: List<MediaItem>)

/** Compares by instance: an item with new details is a new item, even when Media3 calls the two equal. */
internal fun queueDifference(from: List<MediaItem>, to: List<MediaItem>): QueueDifference {
    val shorter = minOf(from.size, to.size)
    var start = 0
    while (start < shorter && from[start] === to[start]) start++
    var end = 0
    while (end < shorter - start && from[from.size - 1 - end] === to[to.size - 1 - end]) end++
    return QueueDifference(start, to.size - end - start, from.subList(start, from.size - end))
}

internal fun Player.items(from: Int = 0, until: Int = mediaItemCount): List<MediaItem> =
    List((until - from).coerceAtLeast(0)) { getMediaItemAt(from + it) }

/** Gives [to] the queue of [from] around the song it is playing, which is song [index] of [from]. */
@UnstableApi
internal fun copyQueueAround(from: Player, index: Int, to: Player) {
    fun copy(source: List<MediaItem>, at: Int, until: Int) {
        val difference = queueDifference(source, to.items(at, until))
        val start = at + difference.start
        if (difference.removed > 0) to.removeMediaItems(start, start + difference.removed)
        if (difference.added.isNotEmpty()) to.addMediaItems(start, difference.added)
    }
    copy(from.items(index + 1), to.currentMediaItemIndex + 1, to.mediaItemCount)
    copy(from.items(until = index), 0, to.currentMediaItemIndex)

    val wanted = from.getMediaItemAt(index)
    val playing = to.currentMediaItem ?: return
    // New details go in without a break; another source would start the song again.
    val sameSource = wanted.localConfiguration?.uri == playing.localConfiguration?.uri &&
        wanted.localConfiguration?.customCacheKey == playing.localConfiguration?.customCacheKey
    if (wanted !== playing && sameSource) to.replaceMediaItem(to.currentMediaItemIndex, wanted)
}
