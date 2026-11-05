package com.tanos.inami.feature.shell.uipresets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.metadata.CommentsFetchException
import com.tanos.inami.model.MetadataEnricherOption
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class YtmCommentsUi(
    val loading: Boolean = false,
    val comments: List<EnrichedComment> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class YtmCommentsViewModel @Inject constructor(
    private val metadataRepository: MetadataRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(YtmCommentsUi())
    val state: StateFlow<YtmCommentsUi> = _state.asStateFlow()

    private data class Request(val songId: Long?, val artist: String, val title: String, val sourceUrl: String?)

    private var last: Request? = null
    private var observeJob: Job? = null
    private var fetchJob: Job? = null

    fun load(songId: Long?, artist: String?, title: String?, sourceUrl: String? = null) {
        val resolvedArtist = artist?.trim().orEmpty()
        val resolvedTitle = title?.trim().orEmpty()
        if (resolvedArtist.isBlank() || resolvedTitle.isBlank()) {
            last = null
            _state.value = YtmCommentsUi()
            observeJob?.cancel()
            fetchJob?.cancel()
            return
        }
        val request = Request(songId, resolvedArtist, resolvedTitle, sourceUrl)
        if (request == last && (_state.value.comments.isNotEmpty() || _state.value.loading)) return
        last = request
        start(request)
    }

    fun retry() {
        last?.let(::start)
    }

    private fun start(request: Request) {
        _state.value = YtmCommentsUi(loading = true)
        observeJob?.cancel()
        observeJob = request.songId?.let { songId ->
            viewModelScope.launch {
                metadataRepository.observe(songId).collect { info ->
                    val cached = info?.comments.orEmpty()
                    if (cached.isNotEmpty()) _state.update { it.copy(comments = cached) }
                }
            }
        }
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            try {
                if (request.songId != null) {
                    val comments = metadataRepository.fetchComments(
                        request.songId,
                        request.artist,
                        request.title,
                        request.sourceUrl,
                    )
                    _state.value = YtmCommentsUi(comments = comments)
                } else {
                    fetchIncremental(request)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: CommentsFetchException) {
                _state.update { it.copy(loading = false, error = null) }
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        error = error.toUserMessage("Couldn't load comments").takeIf { _ -> it.comments.isEmpty() },
                    )
                }
            }
        }
    }

    private suspend fun fetchIncremental(request: Request) {
        val options = settingsRepository.observeSettings().first().metadataEnricherOptions intersect setOf(
            MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC,
            MetadataEnricherOption.COMMENTS_SOUNDCLOUD,
            MetadataEnricherOption.COMMENTS_LAST_FM,
        )
        metadataRepository.fetchCommentsIncremental(request.artist, request.title, request.sourceUrl, options)
            .collect { result ->
                _state.update { current ->
                    val merged = (current.comments + result.comments)
                        .distinctBy { it.user.lowercase() to it.text.lowercase().trim() }
                        .sortedByDescending { it.date }
                    current.copy(loading = result.isIncremental, comments = merged)
                }
            }
        _state.update { it.copy(loading = false) }
    }
}
