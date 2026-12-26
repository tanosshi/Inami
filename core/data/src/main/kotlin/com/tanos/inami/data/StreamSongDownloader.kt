package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.FeatureId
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
    /** Queued; it starts on Wi-Fi, or once the person allows mobile data in Downloads. */
    WAITING_FOR_WIFI,
    /** No download folder is set yet, and nobody could be asked for one. */
    NO_FOLDER,
    /** Soulseek is the source, but it lacks an account or sharing is off, and nobody could be asked. */
    SOULSEEK_LOCKED,
    /** The person is asked for what is missing; the download starts right after. */
    WAITING_FOR_ANSWER,
    /** Over already, and the person has been told how it went. */
    REPORTED,
    /** Not an online song, or nothing to download it from. */
    UNAVAILABLE,
    /** Soulseek is already busy with this very song. */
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
    private val health: FeatureHealth,
    private val messages: UserMessages,
) {
    private val fromSoulseek = ConcurrentHashMap.newKeySet<Long>()
    private val _findingSources = MutableStateFlow(false)

    /** True while Soulseek is searched for a source; that can take a while. */
    val findingSources: StateFlow<Boolean> = _findingSources.asStateFlow()

    private val likeDownloads = ConcurrentHashMap<Long, String>()
    private val likesWaitingForAnswer = ConcurrentHashMap.newKeySet<Long>()

    fun canDownload(song: Song): Boolean = song.source == SongSource.STREAM && !song.streamSourceUrl.isNullOrBlank()

    /** The download a like starts; [cancelLikeDownload] stops it again when the like is taken back. */
    suspend fun downloadForLike(song: Song): StreamDownloadResult = download(song, forLike = true)

    /** False while a like can only ask for what is missing. */
    suspend fun canSaveLikes(): Boolean = health.missing(FeatureId.LIKE_DOWNLOADS).first().isEmpty()

    suspend fun cancelLikeDownload(song: Song) {
        likesWaitingForAnswer -= song.id
        val downloadId = likeDownloads.remove(song.id) ?: return
        runCatching { downloadRepository.cancel(downloadId) }
    }

    suspend fun download(song: Song): StreamDownloadResult = download(song, forLike = false)

    private suspend fun download(song: Song, forLike: Boolean): StreamDownloadResult {
        if (!canDownload(song)) return StreamDownloadResult.UNAVAILABLE
        if (song.id in fromSoulseek) return StreamDownloadResult.BUSY
        val settings = settingsRepository.observeSettings().first()
        telemetryRepository.record("download", "request:${settings.effectiveDownloadSource.name}")
        return try {
            // A song on the user's own server is saved from there, whatever other songs are downloaded from.
            val source = if (OwnNetwork.isOwn(song.streamSourceUrl)) {
                StreamLikeDownloadSource.YOUTUBE_MUSIC
            } else {
                settings.effectiveDownloadSource
            }
            when (source) {
                StreamLikeDownloadSource.SOULSEEK ->
                    if (health.missing(FeatureId.DOWNLOADS).first().isEmpty()) {
                        downloadFromSoulseek(song, settings)
                    } else {
                        askForMissing(song, forLike, otherwise = StreamDownloadResult.SOULSEEK_LOCKED)
                    }
                StreamLikeDownloadSource.YOUTUBE_MUSIC -> {
                    val request = song.toStreamDownloadRequest(settings)?.takeIf { downloadFolder.usableFolder(it.destTreeUri) != null }
                        ?: return askForMissing(song, forLike, otherwise = StreamDownloadResult.NO_FOLDER)
                    val downloadId = downloadRepository.enqueueOnce(request)
                    if (forLike) likeDownloads[song.id] = downloadId else likeDownloads.remove(song.id)
                    if (settings.downloadOnWifiOnly && downloadRepository.observeMeteredNetwork().first()) {
                        StreamDownloadResult.WAITING_FOR_WIFI
                    } else {
                        StreamDownloadResult.STARTED
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            StreamDownloadResult.FAILED
        }
    }

    private suspend fun askForMissing(song: Song, forLike: Boolean, otherwise: StreamDownloadResult): StreamDownloadResult {
        if (forLike) likesWaitingForAnswer += song.id
        val asked = health.askFor(if (forLike) FeatureId.LIKE_DOWNLOADS else FeatureId.DOWNLOADS, once = forLike) {
            if (!forLike || likesWaitingForAnswer.remove(song.id)) {
                download(song, forLike).message(song.title)?.let(messages::show)
            }
        }
        return if (asked) StreamDownloadResult.WAITING_FOR_ANSWER else otherwise
    }

    private suspend fun downloadFromSoulseek(song: Song, settings: AppSettings): StreamDownloadResult {
        val controller = soulseekController.orElse(null) ?: return StreamDownloadResult.UNAVAILABLE
        if (!fromSoulseek.add(song.id)) return StreamDownloadResult.BUSY
        _findingSources.value = true
        val start = try {
            controller.startDownload(track = song.toDownloadTrack(), format = settings.defaultDownloadFormat)
        } finally {
            fromSoulseek -= song.id
            _findingSources.value = fromSoulseek.isNotEmpty()
        }
        return when (start) {
            // Soulseek tells how it went by itself.
            is TrackDownloadStart.Saved, is TrackDownloadStart.Failed -> StreamDownloadResult.REPORTED
            is TrackDownloadStart.Queued -> StreamDownloadResult.STARTED
            TrackDownloadStart.WaitingForWifi, TrackDownloadStart.Asked -> StreamDownloadResult.WAITING_FOR_ANSWER
        }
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
    StreamDownloadResult.WAITING_FOR_WIFI -> "“$title” waits for Wi-Fi. Downloads can start it right away."
    StreamDownloadResult.NO_FOLDER -> "Choose a download folder in Settings › Downloads first"
    StreamDownloadResult.UNAVAILABLE -> "This song can't be downloaded"
    StreamDownloadResult.SOULSEEK_LOCKED -> "Downloads come from Soulseek, and it isn't ready. Open Settings › Accounts & sources › Soulseek."
    StreamDownloadResult.BUSY, StreamDownloadResult.WAITING_FOR_ANSWER, StreamDownloadResult.REPORTED -> null
    StreamDownloadResult.FAILED -> "Couldn't start the download"
}
