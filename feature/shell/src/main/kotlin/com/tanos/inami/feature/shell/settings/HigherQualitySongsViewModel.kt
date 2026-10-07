package com.tanos.inami.feature.shell.settings

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.model.Song
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekSearchItem
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class HigherQualitySongsState(
    val hasScanned: Boolean = false,
    val isScanning: Boolean = false,
    val isResolving: Boolean = false,
    val scanned: Int = 0,
    val total: Int = 0,
    val completed: Int = 0,
    val candidates: List<Song> = emptyList(),
    val replacements: List<Song> = emptyList(),
    val currentTitle: String? = null,
    val message: String? = null,
)

@HiltViewModel
class HigherQualitySongsViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val settingsRepository: SettingsRepository,
    private val metadataRepository: MetadataRepository,
    private val recyclingBinRepository: RecyclingBinRepository,
    private val soulseekRepository: Lazy<SoulseekRepository>,
) : ViewModel() {
    private val _state = MutableStateFlow(HigherQualitySongsState())
    val state: StateFlow<HigherQualitySongsState> = _state.asStateFlow()

    fun scan() {
        if (state.value.isScanning || state.value.isResolving) return
        viewModelScope.launch {
            val songs = musicRepository.observeSongs().first()
            _state.value = HigherQualitySongsState(
                isScanning = true,
                total = songs.size,
            )
            val candidates = withContext(Dispatchers.Default) {
                songs.filter(Song::needsHigherQualityDownload)
            }
            _state.update {
                it.copy(
                    hasScanned = true,
                    isScanning = false,
                    scanned = songs.size,
                    candidates = candidates,
                )
            }
        }
    }

    fun resolveSongs() {
        if (state.value.isScanning || state.value.isResolving || state.value.candidates.isEmpty()) return
        viewModelScope.launch {
            val settings = settingsRepository.observeSettings().first()
            when {
                !settings.soulseekSearchEnabled -> {
                    showMessage("Enable Soulseek in Settings before resolving songs.")
                    return@launch
                }
                soulseekRepository.get().savedUsername().isNullOrBlank() -> {
                    showMessage("Log in to Soulseek before resolving songs.")
                    return@launch
                }
                settings.downloadTreeUri.isNullOrBlank() -> {
                    showMessage("Pick a downloads folder in Settings > Downloads first.")
                    return@launch
                }
                settings.metadataEnricherOptions.isEmpty() -> {
                    showMessage("Select at least one Customize enricher option first.")
                    return@launch
                }
            }

            val originals = state.value.candidates
            _state.update {
                it.copy(
                    isResolving = true,
                    completed = 0,
                    total = originals.size,
                    message = null,
                )
            }
            originals.forEachIndexed { index, original ->
                _state.update {
                    it.copy(
                        currentTitle = original.title,
                        completed = index,
                    )
                }
                try {
                    resolveOne(
                        original = original,
                        downloadTreeUri = requireNotNull(settings.downloadTreeUri),
                        enrichmentOptions = settings.metadataEnricherOptions,
                        batchCompleted = index,
                        batchTotal = originals.size,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    showMessage(error.userMessage ?: "Could not replace ${original.title}.")
                }
            }
            _state.update {
                it.copy(
                    isResolving = false,
                    currentTitle = null,
                    completed = originals.size,
                )
            }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    private suspend fun resolveOne(
        original: Song,
        downloadTreeUri: String,
        enrichmentOptions: Set<com.tanos.inami.model.MetadataEnricherOption>,
        batchCompleted: Int,
        batchTotal: Int,
    ) {
        val ranked = soulseekRepository.get().rankMatches(
            artist = original.artist,
            title = original.title,
            preferLossless = true,
        )
        val match = selectSoulseekUpgrade(original, ranked)
        if (match == null) {
            removeCandidate(original.id)
            showMessage("Song not found on Soulseek")
            return
        }

        val beforeIds = musicRepository.observeSongs().first().mapTo(hashSetOf(), Song::id)
        val result = soulseekRepository.get().download(match, downloadTreeUri)
        if (!result.ok) {
            showMessage(result.message ?: "Could not download ${original.title}.")
            return
        }
        val replacement = withTimeoutOrNull(REPLACEMENT_INDEX_TIMEOUT_MS) {
            musicRepository.observeSongs().first { songs ->
                songs.any { song ->
                    song.sourceUri == result.localFile || song.id !in beforeIds
                }
            }.first { song ->
                song.sourceUri == result.localFile || song.id !in beforeIds
            }
        }
        if (replacement == null) {
            showMessage("Downloaded ${original.title}, but it was not indexed.")
            return
        }

        metadataRepository.enrich(
            songId = replacement.id,
            input = MetadataInput(
                title = original.title,
                artist = original.artist,
                album = original.album,
                durationMs = replacement.durationMs.takeIf { it > 0L } ?: original.durationMs,
            ),
            batchCompleted = batchCompleted,
            batchTotal = batchTotal,
            options = enrichmentOptions,
        )
        val enriched = musicRepository.observeSong(replacement.id).first() ?: replacement
        recyclingBinRepository.recycle(listOf(original.id))
        _state.update {
            it.copy(
                candidates = it.candidates.filterNot { song -> song.id == original.id },
                replacements = it.replacements + enriched,
            )
        }
    }

    private fun removeCandidate(songId: Long) {
        _state.update { current ->
            current.copy(candidates = current.candidates.filterNot { it.id == songId })
        }
    }

    private fun showMessage(message: String) {
        _state.update { it.copy(message = message) }
    }

    private companion object {
        const val REPLACEMENT_INDEX_TIMEOUT_MS = 30_000L
    }
}

private val LOSSLESS_EXTENSIONS = setOf("flac", "wav", "wave", "alac", "aiff", "aif", "ape", "dsf", "dff")

internal fun Song.needsHigherQualityDownload(): Boolean {
    val mime = mimeType.orEmpty().lowercase()
    val extension = sourceUri.substringBefore('?').substringAfterLast('.', "").lowercase()
    val isLossless = LOSSLESS_EXTENSIONS.any { extension == it || mime.contains(it) } ||
        (bitrate ?: 0) >= 700_000
    return !isLossless
}

internal fun selectSoulseekUpgrade(
    original: Song,
    ranked: SoulseekRanked,
): SoulseekSearchItem? {
    if (!original.needsHigherQualityDownload()) return null
    return ranked.best?.takeIf { item ->
        item.fileName.substringAfterLast('.', "").lowercase() in LOSSLESS_EXTENSIONS
    }
}

internal fun Song.qualityLabel(): String {
    val extension = sourceUri.substringBefore('?').substringAfterLast('.', "").uppercase()
    val format = extension.ifBlank {
        mimeType?.substringAfterLast('/')?.uppercase().orEmpty().ifBlank { "Unknown format" }
    }
    val bitrateLabel = bitrate?.takeIf { it > 0 }?.let { "${it / 1_000} kbps" }
    return listOfNotNull(format, bitrateLabel).joinToString(" • ")
}
