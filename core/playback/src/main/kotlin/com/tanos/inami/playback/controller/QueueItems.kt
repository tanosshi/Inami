package com.tanos.inami.playback.controller

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.tanos.inami.data.SmartShuffleQueueItem
import com.tanos.inami.data.SmartShuffleSourceType
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.playback.queue.MediaItemMapper

private val ARTIST_SEPARATORS = Regex("[,;&/]")

internal fun Player.indexOfMediaId(mediaId: String): Int =
    (0 until mediaItemCount).firstOrNull { getMediaItemAt(it).mediaId == mediaId } ?: C.INDEX_UNSET

/** Where [mediaId] is now. The queue may have moved since it was at [lastIndex]; that place wins when it still fits. */
internal fun Player.indexOfMediaId(mediaId: String, lastIndex: Int): Int =
    lastIndex.takeIf { it in 0 until mediaItemCount && getMediaItemAt(it).mediaId == mediaId } ?: indexOfMediaId(mediaId)

internal fun localSongId(item: MediaItem): Long? =
    item.mediaId.toLongOrNull().takeIf { MediaItemMapper.sourceOf(item) == SongSource.LOCAL }

internal fun upcomingIndices(player: Player, count: Int): List<Int> = buildList {
    val timeline = player.currentTimeline
    var index = player.currentMediaItemIndex
    if (timeline.isEmpty || index !in 0 until timeline.windowCount) return@buildList
    repeat(count) {
        index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
        if (index == C.INDEX_UNSET) return@buildList
        add(index)
    }
}

internal fun MediaItem.toRemoteTrack(): RemoteTrack? {
    val sourceUrl = MediaItemMapper.streamSourceUrlOf(this) ?: return null
    val backend = MediaItemMapper.streamBackendOf(this)
        ?.let { runCatching { StreamSource.valueOf(it) }.getOrNull() }
        ?: return null
    return RemoteTrack(
        sourceId = mediaId,
        sourceUrl = sourceUrl,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString(),
        durationMs = MediaItemMapper.wantedDurationMsOf(this),
        thumbnailUrl = mediaMetadata.artworkUri?.toString(),
        backend = backend,
    )
}

internal fun MediaItem.toSong(): Song {
    val md = mediaMetadata
    return Song(
        id = MediaItemMapper.songIdOf(mediaId),
        title = md.title?.toString().orEmpty(),
        artist = md.artist?.toString().orEmpty(),
        album = md.albumTitle?.toString().orEmpty(),
        durationMs = 0L,
        trackNumber = md.trackNumber ?: 0,
        year = md.recordingYear ?: 0,
        artworkUri = md.artworkUri?.toString(),
        sourceUri = localConfiguration?.uri?.toString().orEmpty(),
        source = MediaItemMapper.sourceOf(this),
        streamSourceUrl = MediaItemMapper.streamSourceUrlOf(this),
        streamSourceBackend = MediaItemMapper.streamBackendOf(this)
            ?.let { runCatching { StreamSource.valueOf(it) }.getOrNull() },
    )
}

internal fun MediaItemSpec.toPendingSong(): Song =
    Song(
        id = id.toLongOrNull() ?: id.hashCode().toLong(),
        title = title,
        artist = artist,
        album = "",
        durationMs = 0L,
        trackNumber = 0,
        year = 0,
        artworkUri = artworkUri,
        sourceUri = uri,
        source = source,
        streamSourceUrl = sourceUrl,
        streamSourceBackend = sourceBackend
            ?.let { runCatching { StreamSource.valueOf(it) }.getOrNull() },
    )

internal fun RecommendationCandidate.toPendingSpec(): MediaItemSpec {
    val watchUrl = sourceUrl ?: "https://www.youtube.com/watch?v=$remoteId"
    return MediaItemSpec(
        id = remoteId,
        uri = watchUrl,
        title = title,
        artist = artists.joinToString().ifBlank { "Unknown artist" },
        durationMs = durationMs ?: 0L,
        artworkUri = artworkUrl,
        source = SongSource.STREAM,
        sourceUrl = watchUrl,
        sourceBackend = StreamSource.NEWPIPE.name,
    )
}

internal fun MediaItem.toSmartShuffleQueueItem(queueIndex: Int): SmartShuffleQueueItem {
    val source = MediaItemMapper.sourceOf(this)
    return SmartShuffleQueueItem(
        queueIndex = queueIndex,
        stableQueueId = mediaId,
        localSongId = localSongId(this),
        sourceType = if (source == SongSource.LOCAL) {
            SmartShuffleSourceType.LOCAL
        } else {
            SmartShuffleSourceType.REMOTE
        },
        title = mediaMetadata.title?.toString().orEmpty(),
        artists = mediaMetadata.artist?.toString()?.let { ArtistCredit.splitOn(it, ARTIST_SEPARATORS) }.orEmpty(),
        albumArtist = mediaMetadata.albumArtist?.toString(),
        album = mediaMetadata.albumTitle?.toString(),
        genres = mediaMetadata.genre?.toString()?.takeIf(String::isNotBlank)?.let(::setOf).orEmpty(),
        year = mediaMetadata.recordingYear,
        durationMs = null,
        folderKey = null,
        isPlayable = mediaMetadata.isPlayable != false,
        isUnavailable = false,
        wasManuallyPinned = false,
    )
}

internal fun MediaItem.keepingPolishOf(previous: MediaItem): MediaItem =
    if (!MediaItemMapper.isPolished(previous)) {
        this
    } else {
        MediaItemMapper.withPolishedMetadata(
            item = this,
            title = previous.mediaMetadata.title?.toString(),
            // A placeholder never hides a name the resolve found (a nameless upload credited from its stand-in).
            artist = previous.mediaMetadata.artist?.toString()?.takeUnless { it.isPlaceholderArtist() },
            artworkUri = previous.mediaMetadata.artworkUri?.toString(),
        )
    }

private fun String.isPlaceholderArtist(): Boolean =
    isBlank() || equals("Unknown", ignoreCase = true) || equals("Unknown Artist", ignoreCase = true)

internal fun Int.toDomainRepeat(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    else -> RepeatMode.OFF
}

internal fun RepeatMode.toPlayerRepeat(): Int = when (this) {
    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
}
