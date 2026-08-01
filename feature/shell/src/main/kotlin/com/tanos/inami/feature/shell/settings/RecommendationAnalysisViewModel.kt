package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.model.RecommendationAnalysis
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface RecommendationAnalysisUiState {
    data object Idle : RecommendationAnalysisUiState
    data object Loading : RecommendationAnalysisUiState
    data class Ready(val analysis: RecommendationAnalysis) : RecommendationAnalysisUiState
    data class Failed(val message: String) : RecommendationAnalysisUiState
}

@HiltViewModel
class RecommendationAnalysisViewModel @Inject constructor(
    private val recommendationRepository: RecommendationRepository,
) : ViewModel() {
    val input = MutableStateFlow("")

    private val _state = MutableStateFlow<RecommendationAnalysisUiState>(RecommendationAnalysisUiState.Idle)
    val state: StateFlow<RecommendationAnalysisUiState> = _state.asStateFlow()
    private var analysisJob: Job? = null

    fun analyze() {
        val value = input.value.trim()
        if (value.isBlank()) {
            _state.value = RecommendationAnalysisUiState.Failed("Enter a song name or YouTube URL.")
            return
        }
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            _state.value = RecommendationAnalysisUiState.Loading
            try {
                _state.value = RecommendationAnalysisUiState.Ready(
                    recommendationRepository.analyzeSongRadio(value),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                _state.value = RecommendationAnalysisUiState.Failed(
                    error.message?.takeIf { it in SAFE_INPUT_ERRORS }
                        ?: "Recommendation analysis failed.",
                )
            }
        }
    }

    fun clear() {
        analysisJob?.cancel()
        input.value = ""
        _state.value = RecommendationAnalysisUiState.Idle
    }

    private companion object {
        val SAFE_INPUT_ERRORS = setOf(
            "Enter a song name or YouTube URL.",
            "No YouTube song matched that name.",
            "Selected search result has no YouTube video ID.",
        )
    }
}

internal fun RecommendationAnalysis.toDiagnosticText(): String = buildString {
    appendLine("Recommendation analysis")
    appendLine("Input: $input")
    appendLine("Seed: ${seed.title} — ${seed.artist}")
    appendLine("Video ID: ${seed.videoId.orEmpty()}")
    appendLine("Resolved from search: $seedResolvedFromSearch")
    appendLine("Mode: ${mode?.name ?: "UNAVAILABLE"}")
    appendLine("YouTube Music: ${youtubeMode.name}")
    appendLine("Last.fm refinement: $lastFmRefinementUsed (${lastFmMode.name})")
    appendLine("NewPipe fallback: $newPipeFallbackUsed")
    appendLine("Request count: $requestCount")
    appendLine("Total analysis time: ${totalAnalysisTimeMs} ms")
    appendLine()
    appendLine("Ordered recommendations (${results.size})")
    results.forEach { item ->
        appendLine(
            "${item.finalRank}. ${item.title} — ${item.artist} | " +
                "video=${item.videoId} providerRank=${item.providerRank} " +
                "adjustment=${String.format(Locale.ROOT, "%+.3f", item.scoreAdjustment)}",
        )
    }
    appendLine()
    appendLine("Rejected items (${rejectedItems.size})")
    rejectedItems.forEach { item ->
        appendLine(
            "${item.title.ifBlank { "<missing title>" }} — ${item.artist.ifBlank { "<missing artist>" }} | " +
                "video=${item.videoId.ifBlank { "<missing>" }} providerRank=${item.providerRank} " +
                "reason=${item.reason.name}",
        )
    }
    appendLine()
    appendLine("Provider errors (${providerErrors.size})")
    providerErrors.forEach { error -> appendLine("${error.provider.name}: ${error.failure.name}") }
}
