package com.tanos.inami.feature.shell.uipresets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.CommunityCommentsFetchResult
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

    private var lastKey: String? = null
    private var observeJob: Job? = null
    private var fetchJob: Job? = null

    fun load(songId: Long?, artist: String?, title: String?, sourceUrl: String? = null) {
        val resolvedArtist = artist?.trim().orEmpty()
        val resolvedTitle = title?.trim().orEmpty()
        if (resolvedArtist.isBlank() || resolvedTitle.isBlank()) {
            lastKey = null
            _state.value = YtmCommentsUi()
            observeJob?.cancel()
            fetchJob?.cancel()
            return
        }
        val key = "${songId ?: 0L}|$resolvedArtist|$resolvedTitle|${sourceUrl.orEmpty()}"
        if (key == lastKey && (_state.value.comments.isNotEmpty())) return
        lastKey = key
        _state.value = YtmCommentsUi(loading = true)
        
        observeJob?.cancel()
        if (songId != null) {
            observeJob = viewModelScope.launch {
                metadataRepository.observe(songId).collect { info ->
                    _state.update { it.copy(comments = info?.comments.orEmpty()) }
                }
            }
        }

        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            try {
                if (songId != null) {
                    val comments = metadataRepository.fetchComments(songId, resolvedArtist, resolvedTitle, sourceUrl)
                    _state.value = YtmCommentsUi(comments = comments)
                } else {
                    val settings = settingsRepository.observeSettings().first()
                    val options = settings.metadataEnricherOptions intersect setOf(
                        com.tanos.inami.model.MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC,
                        com.tanos.inami.model.MetadataEnricherOption.COMMENTS_SOUNDCLOUD,
                        com.tanos.inami.model.MetadataEnricherOption.COMMENTS_LAST_FM,
                    )
                    metadataRepository.fetchCommentsIncremental(resolvedArtist, resolvedTitle, sourceUrl, options).collect { result ->
                        _state.update { current ->
                            val merged = (current.comments + result.comments)
                                .distinctBy { it.user.lowercase() to it.text.lowercase().trim() }
                                .sortedByDescending { it.date }
                            current.copy(loading = result.isIncremental, comments = merged)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (songId == null) {
                    _state.value = YtmCommentsUi(
                        loading = false,
                        error = error.toUserMessage("Couldn't load comments"),
                    )
                }
            }
        }
    }
}
