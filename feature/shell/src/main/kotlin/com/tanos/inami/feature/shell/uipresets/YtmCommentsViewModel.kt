package com.tanos.inami.feature.shell.uipresets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.metadata.CommentsFetchException
import com.tanos.inami.data.withMomentFromText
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
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    /** The next part didn't arrive, for example without a connection; asking again may work. */
    val moreFailed: Boolean = false,
)

@HiltViewModel
class YtmCommentsViewModel @Inject constructor(
    private val metadataRepository: MetadataRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private data class Request(val songId: Long?, val artist: String, val title: String, val sourceUrl: String?)

    private val _state = MutableStateFlow(YtmCommentsUi())
    val state: StateFlow<YtmCommentsUi> = _state.asStateFlow()

    // Partials arrive on an IO thread and check this, so one already running cannot land on the next song.
    @Volatile
    private var last: Request? = null
    private var observeJob: Job? = null
    private var fetchJob: Job? = null
    private var loadMoreJob: Job? = null

    fun load(songId: Long?, artist: String?, title: String?, sourceUrl: String? = null) {
        val resolvedArtist = artist?.trim().orEmpty()
        val resolvedTitle = title?.trim().orEmpty()
        if (resolvedArtist.isBlank() || resolvedTitle.isBlank()) {
            last = null
            _state.value = YtmCommentsUi()
            observeJob?.cancel()
            fetchJob?.cancel()
            loadMoreJob?.cancel()
            return
        }
        val request = Request(songId, resolvedArtist, resolvedTitle, sourceUrl)
        if (request == last && (_state.value.comments.isNotEmpty() || _state.value.loading)) return
        last = request
        start(request)
    }

    fun retry() {
        last?.let { start(it, forceRefresh = true) }
    }

    fun loadMore() {
        val request = last ?: return
        val current = _state.value
        if (current.loading || current.loadingMore || !current.hasMore || current.comments.isEmpty()) return
        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true, moreFailed = false) }
            try {
                val more = metadataRepository.fetchMoreComments(
                    request.songId,
                    request.artist,
                    request.title,
                    request.sourceUrl,
                )
                _state.update { state ->
                    if (more.isEmpty()) {
                        state.copy(loadingMore = false, hasMore = false)
                    } else {
                        state.copy(
                            loadingMore = false,
                            comments = mergeComments(state.comments, more),
                            hasMore = true,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: CommentsFetchException) {
                _state.update { it.copy(loadingMore = false, hasMore = false) }
            } catch (_: Exception) {
                _state.update { it.copy(loadingMore = false, moreFailed = true) }
            }
        }
    }

    private fun start(request: Request, forceRefresh: Boolean = false) {
        _state.value = YtmCommentsUi(loading = true)
        loadMoreJob?.cancel()
        observeJob?.cancel()
        observeJob = request.songId?.let { songId ->
            viewModelScope.launch {
                metadataRepository.observe(songId).collect { info ->
                    val cached = info?.comments.orEmpty().map { it.withMomentFromText() }
                    if (cached.isNotEmpty()) _state.update { it.copy(comments = mergeComments(it.comments, cached)) }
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
                        forceRefresh = forceRefresh,
                        onPartial = { partial ->
                            _state.update {
                                if (last === request) it.copy(comments = mergeComments(it.comments, partial)) else it
                            }
                        },
                    )
                    _state.value = YtmCommentsUi(
                        comments = comments.map { it.withMomentFromText() },
                        hasMore = true,
                    )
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
                    val merged = mergeComments(current.comments, result.comments)
                    current.copy(loading = result.isIncremental, comments = merged, hasMore = true)
                }
            }
        _state.update { it.copy(loading = false) }
    }

    private fun mergeComments(existing: List<EnrichedComment>, incoming: List<EnrichedComment>): List<EnrichedComment> {
        if (incoming.isEmpty()) return existing
        return (existing + incoming.map { it.withMomentFromText() })
            .distinctBy { comment -> Triple(comment.user.lowercase(), comment.text.lowercase().trim(), comment.streamPositionMs) }
            .sortedByDescending { it.date }
    }
}
