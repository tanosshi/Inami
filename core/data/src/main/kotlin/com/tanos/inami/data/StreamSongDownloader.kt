package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.effectiveDownloadSource
import com.tanos.inami.model.StreamSource
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

enum class StreamDownloadResult {
    STARTED,
    /** No download folder is set yet. */
    NO_FOLDER,
    /** Not an online song, or nothing to download it from. */
    UNAVAILABLE,
    /** A Soulseek source search is already running. */
    BUSY,
    FAILED,
}

/** Downloads an online song (a liked stream, a radio or Smart Shuffle pick) the way the settings ask for. */
@Singleton
class StreamSongDownloader @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val downloadRepository: DownloadRepository,
    private val downloadFolder: DownloadFolderAccess,
    private val soulseekController: Optional<SoulseekDownloadController>,
    private val telemetryRepository: TelemetryRepository,
) {
    private val _findingSources = MutableStateFlow(false)

    /** True while Soulseek is searched for a source; that can take a while. */
    val findingSources: StateFlow<Boolean> = _findingSources.asStateFlow()

    private val likeDownloads = ConcurrentHashMap<Long, String>()

    fun canDownload(song: Song): Boolean = song.source == SongSource.STREAM && !song.streamSourceUrl.isNullOrBlank()

    /** The download a like starts; [cancelLikeDownload] stops it again when the like is taken back. */
    suspend fun downloadForLike(song: Song): StreamDownloadResult = download(song, forLike = true)

    suspend fun cancelLikeDownload(song: Song) {
        val downloadId = likeDownloads.remove(song.id) ?: return
        runCatching { downloadRepository.cancel(downloadId) }
    }

    suspend fun download(song: Song): StreamDownloadResult = download(song, forLike = false)

    private suspend fun download(song: Song, forLike: Boolean): StreamDownloadResult {
        if (!canDownload(song)) return StreamDownloadResult.UNAVAILABLE
        if (_findingSources.value) return StreamDownloadResult.BUSY
        val settings = settingsRepository.observeSettings().first()
        telemetryRepository.record("download", "request:${settings.effectiveDownloadSource.name}")
        return try {
            when (settings.effectiveDownloadSource) {
                StreamLikeDownloadSource.SOULSEEK -> downloadFromSoulseek(song, settings)
                StreamLikeDownloadSource.YOUTUBE_MUSIC -> {
                    val request = song.toStreamDownloadRequest(settings)?.takeIf { downloadFolder.usableFolder(it.destTreeUri) != null }
                        ?: return StreamDownloadResult.NO_FOLDER
                    val downloadId = downloadRepository.enqueueOnce(request)
                    if (forLike) likeDownloads[song.id] = downloadId else likeDownloads.remove(song.id)
                    StreamDownloadResult.STARTED
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            StreamDownloadResult.FAILED
        }
    }

    private suspend fun downloadFromSoulseek(song: Song, settings: AppSettings): StreamDownloadResult {
        val controller = soulseekController.orElse(null) ?: return StreamDownloadResult.UNAVAILABLE
        _findingSources.value = true
        try {
            controller.startDownload(track = song.toDownloadTrack(), format = settings.defaultDownloadFormat)
        } finally {
            _findingSources.value = false
        }
        return StreamDownloadResult.STARTED
    }

}

/** The download of an online song into the download folder; null for library songs or without a folder. */
fun Song.toStreamDownloadRequest(settings: AppSettings): DownloadRequest? {
    if (source != SongSource.STREAM || streamSourceUrl.isNullOrBlank()) return null
    val folder = settings.downloadTreeUri?.takeIf { it.isNotBlank() } ?: return null
    return DownloadRequest(
        track = toDownloadTrack(),
        format = settings.defaultDownloadFormat,
        destTreeUri = folder,
        embedThumbnail = true,
    )
}

private fun Song.toDownloadTrack() = RemoteTrack(
    sourceId = id.toString(),
    sourceUrl = streamSourceUrl.orEmpty(),
    title = title,
    artist = artist.takeIf { it.isNotBlank() },
    album = album.takeIf { it.isNotBlank() },
    durationMs = durationMs,
    thumbnailUrl = artworkUri,
    backend = streamSourceBackend ?: StreamSource.YT_DLP,
)

/** What to tell the user about [result], or null when nothing needs saying. */
fun StreamDownloadResult.message(title: String): String? = when (this) {
    StreamDownloadResult.STARTED -> "Downloading “$title”"
    StreamDownloadResult.NO_FOLDER -> "Choose a download folder in Settings › Downloads first"
    StreamDownloadResult.UNAVAILABLE -> "This song can't be downloaded"
    StreamDownloadResult.BUSY -> null
    StreamDownloadResult.FAILED -> "Couldn't start the download"
}
