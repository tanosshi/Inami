package com.tanos.inami.feature.shell.uipresets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.metadata.SongComment
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class YtmCommentsUi(
    val loading: Boolean = false,
    val comments: List<SongComment> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class YtmCommentsViewModel @Inject constructor(
    private val metadataRepository: MetadataRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(YtmCommentsUi())
    val state: StateFlow<YtmCommentsUi> = _state.asStateFlow()

    private var lastKey: String? = null

    fun load(songId: Long?, artist: String?, title: String?, sourceUrl: String? = null) {
        val resolvedArtist = artist?.trim().orEmpty()
        val resolvedTitle = title?.trim().orEmpty()
        if (resolvedArtist.isBlank() || resolvedTitle.isBlank()) {
            lastKey = null
            _state.value = YtmCommentsUi()
            return
        }
        val key = "${songId ?: 0L}|$resolvedArtist|$resolvedTitle|${sourceUrl.orEmpty()}"
        if (key == lastKey && !_state.value.comments.isEmpty()) return
        lastKey = key
        _state.value = YtmCommentsUi(loading = true)
        viewModelScope.launch {
            try {
                val comments = metadataRepository.fetchComments(songId, resolvedArtist, resolvedTitle, sourceUrl)
                _state.value = YtmCommentsUi(loading = false, comments = comments)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.value = YtmCommentsUi(
                    loading = false,
                    error = error.toUserMessage("Couldn't load comments"),
                )
            }
        }
    }
}
