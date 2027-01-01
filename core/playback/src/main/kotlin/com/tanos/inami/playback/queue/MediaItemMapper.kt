package com.tanos.inami.playback.queue

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.data.OwnNetwork
import com.tanos.inami.model.EXTERNAL_MEDIA_ID_PREFIX
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamDeliveryMethod
import com.tanos.inami.model.onlineSongId
import com.tanos.inami.model.visibleTextOrNull
import com.tanos.inami.remote.backend.RemoteUris

internal fun MediaItemSpec.playbackMimeType(): String? =
    if (deliveryMethod == StreamDeliveryMethod.HLS || isHlsPlaylistUri(uri)) MimeTypes.APPLICATION_M3U8 else mimeType

internal fun isHlsPlaylistUri(uri: String): Boolean =
    uri.substringBefore('#').substringBefore('?').endsWith(".m3u8", ignoreCase = true)

@UnstableApi
object MediaItemMapper {

    const val EXTRA_SOURCE = "com.tanos.inami.SOURCE"
    const val EXTRA_ALBUM_GAIN_DB = "com.tanos.inami.ALBUM_GAIN_DB"
    const val EXTRA_TRACK_GAIN_DB = "com.tanos.inami.TRACK_GAIN_DB"
    const val EXTRA_TRACK_PEAK = "com.tanos.inami.TRACK_PEAK"
    const val EXTRA_STREAM_SOURCE_URL = "com.tanos.inami.STREAM_SOURCE_URL"
    const val EXTRA_STREAM_BACKEND = "com.tanos.inami.STREAM_BACKEND"
    const val EXTRA_WANTED_DURATION_MS = "com.tanos.inami.WANTED_DURATION_MS"
    const val EXTRA_PENDING_STREAM = "com.tanos.inami.PENDING_STREAM"
    const val EXTRA_PENDING_REMOTE = "com.tanos.inami.PENDING_REMOTE"
    const val EXTRA_REMOTE_ORIGIN = "com.tanos.inami.REMOTE_ORIGIN"
    const val EXTRA_RESTORED = "com.tanos.inami.RESTORED"
    const val EXTRA_POLISHED = "com.tanos.inami.POLISHED"
    const val EXTRA_NOTICE = "com.tanos.inami.NOTICE"

    fun fromSpec(spec: MediaItemSpec): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(spec.title)
            .setArtist(spec.artist)
            .setArtworkUri(spec.artworkUri?.let(Uri::parse))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(
                android.os.Bundle().apply {
                    putString(EXTRA_SOURCE, spec.source.name)
                    putBoolean(EXTRA_PENDING_STREAM, spec.sourceUrl != null && spec.uri == spec.sourceUrl && !isOwnNetwork(spec.uri))
                    putBoolean(EXTRA_PENDING_REMOTE, spec.isUnresolvedRemote())
                    if (spec.metadataPolished) putBoolean(EXTRA_POLISHED, true)
                    spec.notice?.let { putString(EXTRA_NOTICE, it) }
                },
            )
            .build()
        return MediaItem.Builder()
            .setMediaId(spec.id)
            .setUri(spec.uri)
            .setMimeType(spec.playbackMimeType())
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder()
                    .setExtras(
                        android.os.Bundle().apply {
                            spec.httpHeaders.forEach { (name, value) ->
                                putString(InamiMediaSourceFactory.HEADER_PREFIX + name, value)
                            }
                            spec.sourceUrl?.let { putString(EXTRA_STREAM_SOURCE_URL, it) }
                            spec.sourceBackend?.let { putString(EXTRA_STREAM_BACKEND, it) }
                            if (spec.durationMs > 0L) putLong(EXTRA_WANTED_DURATION_MS, spec.durationMs)
                            if (spec.isUnresolvedRemote()) putString(EXTRA_REMOTE_ORIGIN, spec.uri)
                        },
                    )
                    .build(),
            )
            .setMediaMetadata(metadata)
            .build()
    }

    fun streamSourceUrlOf(item: MediaItem): String? =
        item.requestMetadata.extras?.getString(EXTRA_STREAM_SOURCE_URL)

    fun streamBackendOf(item: MediaItem): String? =
        item.requestMetadata.extras?.getString(EXTRA_STREAM_BACKEND)

    /**
     * How long the song itself runs, 0 when unknown. An upload that stands in for it is checked against this, so it
     * stays the song's own length even while a longer or shorter upload plays.
     */
    fun wantedDurationMsOf(item: MediaItem): Long =
        item.requestMetadata.extras?.getLong(EXTRA_WANTED_DURATION_MS, 0L) ?: 0L

    fun isPeerStream(item: MediaItem): Boolean =
        streamBackendOf(item) != com.tanos.inami.model.StreamSource.SOULSEEK.name &&
            com.tanos.inami.model.SoulseekPeerStream.isPeerUri(item.localConfiguration?.uri?.toString())

    fun fromSong(song: Song): MediaItem =
        MediaItem.Builder()
            .setMediaId(song.id.toString())
            .setUri(song.sourceUri)
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder()
                    .setExtras(
                        android.os.Bundle().apply {
                            song.streamSourceUrl?.let { putString(EXTRA_STREAM_SOURCE_URL, it) }
                            song.streamSourceBackend?.let { putString(EXTRA_STREAM_BACKEND, it.name) }
                        },
                    )
                    .build(),
            )
            .setMediaMetadata(metadataFromSong(song))
            .build()

    fun withSongMetadata(item: MediaItem, song: Song): MediaItem =
        item.buildUpon()
            .setMediaMetadata(metadataFromSong(song))
            .build()

    fun hasSongMetadata(item: MediaItem, song: Song): Boolean {
        val metadata = item.mediaMetadata
        return metadata.title?.toString() == song.title &&
            metadata.artist?.toString() == song.artist &&
            metadata.albumTitle?.toString() == song.album &&
            metadata.trackNumber == song.trackNumber.takeIf { it > 0 } &&
            metadata.recordingYear == song.year.takeIf { it > 0 } &&
            metadata.artworkUri?.toString() == song.artworkUri
    }

    private fun metadataFromSong(song: Song): MediaMetadata =
        MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setAlbumTitle(song.album)
            .setTrackNumber(song.trackNumber.takeIf { it > 0 })
            .setRecordingYear(song.year.takeIf { it > 0 })
            .setArtworkUri(song.artworkUri?.let(Uri::parse))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(
                android.os.Bundle().apply {
                    putString(EXTRA_SOURCE, song.source.name)
                    song.trackGainDb?.let { putFloat(EXTRA_TRACK_GAIN_DB, it.toFloat()) }
                    song.albumGainDb?.let { putFloat(EXTRA_ALBUM_GAIN_DB, it.toFloat()) }
                },
            )
            .build()

    /**
     * The [Song.id] a queue item maps to; online items have no numeric id, so their media id hashes. Files opened
     * from another app get an id outside the library range, so they can never be taken for a library song.
     */
    fun songIdOf(mediaId: String): Long = mediaId.toLongOrNull() ?: when {
        mediaId.startsWith(EXTERNAL_MEDIA_ID_PREFIX) -> onlineSongId(mediaId)
        else -> mediaId.hashCode().toLong()
    }

    fun sourceOf(item: MediaItem): SongSource =
        item.mediaMetadata.extras?.getString(EXTRA_SOURCE)
            ?.let { runCatching { SongSource.valueOf(it) }.getOrNull() }
            ?: SongSource.LOCAL

    fun isStream(item: MediaItem): Boolean = sourceOf(item) == SongSource.STREAM

    /**
     * Songs from the user's own servers and Taildrive. Their address never expires and no online source stands behind
     * them, so they play as they are, also in a build without a streaming engine.
     */
    fun isOwnNetwork(uri: String?): Boolean = OwnNetwork.isOwn(uri)

    fun isOwnNetwork(item: MediaItem): Boolean = isOwnNetwork(item.localConfiguration?.uri?.toString())

    fun noticeOf(item: MediaItem): String? = item.mediaMetadata.extras?.getString(EXTRA_NOTICE)

    fun isPendingStream(item: MediaItem): Boolean =
        item.mediaMetadata.extras?.getBoolean(EXTRA_PENDING_STREAM, false) == true

    fun isPendingRemote(item: MediaItem): Boolean =
        item.mediaMetadata.extras?.getBoolean(EXTRA_PENDING_REMOTE, false) == true

    fun markRestored(item: MediaItem): MediaItem = item.buildUpon()
        .setMediaMetadata(
            item.mediaMetadata.buildUpon()
                .setExtras(android.os.Bundle(item.mediaMetadata.extras ?: android.os.Bundle()).apply { putBoolean(EXTRA_RESTORED, true) })
                .build(),
        )
        .build()

    fun isRestored(item: MediaItem): Boolean =
        item.mediaMetadata.extras?.getBoolean(EXTRA_RESTORED, false) == true

    fun withPolishedMetadata(item: MediaItem, title: String?, artist: String?, artworkUri: String?): MediaItem {
        val metadata = item.mediaMetadata.buildUpon()
        title?.visibleTextOrNull()?.let(metadata::setTitle)
        artist?.visibleTextOrNull()?.let(metadata::setArtist)
        if (!artworkUri.isNullOrBlank()) metadata.setArtworkUri(Uri.parse(artworkUri))
        metadata.setExtras(
            android.os.Bundle(item.mediaMetadata.extras ?: android.os.Bundle()).apply { putBoolean(EXTRA_POLISHED, true) },
        )
        return item.buildUpon().setMediaMetadata(metadata.build()).build()
    }

    fun markPolished(item: MediaItem): MediaItem = withPolishedMetadata(item, title = null, artist = null, artworkUri = null)

    fun isPolished(item: MediaItem): Boolean =
        item.mediaMetadata.extras?.getBoolean(EXTRA_POLISHED, false) == true

    fun remoteOriginOf(item: MediaItem): String? = item.requestMetadata.extras?.getString(EXTRA_REMOTE_ORIGIN)

    fun withRemoteOrigin(item: MediaItem, origin: String): MediaItem = item.buildUpon()
        .setRequestMetadata(
            item.requestMetadata.buildUpon()
                .setExtras(android.os.Bundle(item.requestMetadata.extras ?: android.os.Bundle()).apply { putString(EXTRA_REMOTE_ORIGIN, origin) })
                .build(),
        )
        .build()

    private fun MediaItemSpec.isUnresolvedRemote() = source == SongSource.REMOTE && RemoteUris.isRemote(uri)
}
