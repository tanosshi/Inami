package com.tanos.inami.data.impl

import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.TrueSongCheck
import com.tanos.inami.data.TrueSongRepository
import com.tanos.inami.data.TrueSongVerdict
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.data.internal.ItunesLookup
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamLikeDownloadSource
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max

@Singleton
class TrueSongRepositoryImpl @Inject constructor(
    private val itunesLookup: ItunesLookup,
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val streamingRepository: StreamingRepository,
    private val settingsRepository: SettingsRepository,
    private val downloadRepository: DownloadRepository,
    private val soulseekDownloadController: SoulseekDownloadController,
    private val libraryRepository: LibraryRepository,
    @param:LocalBackend private val musicRepository: MusicRepository,
    private val metadataRepository: MetadataRepository,
    private val recyclingBinRepository: RecyclingBinRepository,
) : TrueSongRepository {

    override suspend fun check(song: Song): TrueSongCheck = coroutineScope {
        val query = listOf(song.artist, song.title).filter { it.isNotBlank() }.joinToString(" ")
        val itunes = async { runCatching { itunesLookup.verify(song.artist, song.title) }.getOrNull() }
        val youtube = async { youtubeMusicRepository.searchTrack(query).getOrNull() }
        val references = buildMap {
            itunes.await()?.durationMs?.takeIf { it > 0L }?.let { put("iTunes", it) }
            youtube.await()?.durationMs?.takeIf { it > 0L }?.let { put("YouTube Music", it) }
        }
        val verdict = when {
            song.source != SongSource.LOCAL || song.durationMs <= 0L -> TrueSongVerdict.UNAVAILABLE
            references.isEmpty() -> TrueSongVerdict.UNAVAILABLE
            references.values.any { TrueSongMatcher.durationsMatch(song.durationMs, it) } -> TrueSongVerdict.TRUE
            else -> TrueSongVerdict.FALSE
        }
        TrueSongCheck(verdict, song.durationMs, references)
    }

    override suspend fun resolve(song: Song, onProgress: (String) -> Unit): Long {
        require(song.source == SongSource.LOCAL) { "Only local songs can be resolved" }
        val settings = settingsRepository.observeSettings().first()
        val query = listOf(song.artist, song.title).filter { it.isNotBlank() }.joinToString(" ")
        onProgress("Finding original for ${song.title}")
        val remote = youtubeMusicRepository.searchTrack(query).getOrNull()
            ?: when (val result = streamingRepository.search(query, limit = 5).first { it !is InamiResult.Loading }) {
                is InamiResult.Success -> result.data.firstOrNull()
                is InamiResult.Error, InamiResult.Loading -> null
            }
            ?: error("No online original found")
        val previousIds = musicRepository.observeSongs().first().mapTo(mutableSetOf()) { it.id }

        val libraryUri = when (settings.streamLikeDownloadSource) {
            StreamLikeDownloadSource.YOUTUBE_MUSIC -> {
                val tree = settings.downloadTreeUri?.takeIf { it.isNotBlank() }
                    ?: error("Configure a download folder first")
                onProgress("Downloading ${song.title}")
                val id = downloadRepository.enqueue(
                    DownloadRequest(
                        track = remote,
                        format = settings.defaultDownloadFormat,
                        destTreeUri = tree,
                        embedThumbnail = true,
                    ),
                )
                when (val state = withTimeout(DOWNLOAD_TIMEOUT_MS) {
                    downloadRepository.observeDownload(id)
                        .filter { it is DownloadState.Completed || it is DownloadState.Failed || it is DownloadState.Cancelled }
                        .first()
                }) {
                    is DownloadState.Completed -> state.libraryUri
                    is DownloadState.Failed -> error(state.reason)
                    DownloadState.Cancelled -> error("Download cancelled")
                    else -> error("Download did not complete")
                }
            }
            StreamLikeDownloadSource.SOULSEEK -> {
                onProgress("Downloading ${song.title} from Soulseek")
                soulseekDownloadController.consumeStatus()
                val fallbackId = soulseekDownloadController.startDownload(
                    track = remote,
                    format = settings.defaultDownloadFormat,
                    embedThumbnail = true,
                    fallbackToYtDlpIfNoMatch = true,
                    pickFirstMatch = true,
                )
                if (fallbackId != null) {
                    when (val state = withTimeout(DOWNLOAD_TIMEOUT_MS) {
                        downloadRepository.observeDownload(fallbackId)
                            .filter { it is DownloadState.Completed || it is DownloadState.Failed || it is DownloadState.Cancelled }
                            .first()
                    }) {
                        is DownloadState.Completed -> state.libraryUri
                        is DownloadState.Failed -> error(state.reason)
                        DownloadState.Cancelled -> error("Download cancelled")
                        else -> error("Download did not complete")
                    }
                } else {
                    val status = withTimeout(DOWNLOAD_TIMEOUT_MS) {
                        soulseekDownloadController.status.filter { value ->
                            value?.startsWith("Saved ") == true || value?.contains("failed", ignoreCase = true) == true
                        }.first().orEmpty()
                    }
                    if (!status.startsWith("Saved ")) error(status)
                    ""
                }
            }
        }

        onProgress("Adding replacement to library")
        libraryRepository.rescan()
        val replacement = withTimeout(LIBRARY_TIMEOUT_MS) {
            musicRepository.observeSongs().first { songs ->
                songs.any { candidate ->
                    candidate.id !in previousIds &&
                        (libraryUri.isBlank() || candidate.sourceUri == libraryUri ||
                            TrueSongMatcher.sameTrack(candidate, song))
                }
            }.first { candidate ->
                candidate.id !in previousIds &&
                    (libraryUri.isBlank() || candidate.sourceUri == libraryUri || TrueSongMatcher.sameTrack(candidate, song))
            }
        }

        if (settings.metadataEnricherOptions.isNotEmpty() || settings.customMetadataProviders.any { it.enabled }) {
            onProgress("Enriching ${replacement.title}")
            metadataRepository.enrich(
                songId = replacement.id,
                input = MetadataInput(
                    title = replacement.title,
                    artist = replacement.artist,
                    album = replacement.album,
                    durationMs = replacement.durationMs,
                    sourceUrl = replacement.streamSourceUrl,
                ),
                options = settings.metadataEnricherOptions,
            )
        }
        onProgress("Moving old copy to recycling bin")
        recyclingBinRepository.recycle(listOf(song.id))
        return replacement.id
    }

    private companion object {
        const val DOWNLOAD_TIMEOUT_MS = 10 * 60_000L
        const val LIBRARY_TIMEOUT_MS = 90_000L
    }
}

internal object TrueSongMatcher {
    fun durationsMatch(localMs: Long, referenceMs: Long): Boolean {
        if (localMs <= 0L || referenceMs <= 0L) return false
        return abs(localMs - referenceMs) <= max(5_000L, referenceMs / 20L)
    }

    fun sameTrack(candidate: Song, original: Song): Boolean {
        val candidateText = "${candidate.artist} ${candidate.title}".normalizedTokens()
        val originalText = "${original.artist} ${original.title}".normalizedTokens()
        return originalText.isNotEmpty() && candidateText.intersect(originalText).size * 2 >= originalText.size
    }

    private fun String.normalizedTokens(): Set<String> = lowercase()
        .split(Regex("[^a-z0-9]+"))
        .filterTo(mutableSetOf()) { it.length > 1 }
}
