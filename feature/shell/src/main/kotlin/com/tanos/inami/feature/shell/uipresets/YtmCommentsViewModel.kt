package com.tanos.inami.feature.shell.uipresets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.metadata.SongComment
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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

    fun load(songId: Long?, artist: String?, title: String?) {
        val resolvedArtist = artist?.trim().orEmpty()
        val resolvedTitle = title?.trim().orEmpty()
        if (resolvedArtist.isBlank() || resolvedTitle.isBlank()) {
            lastKey = null
            _state.value = YtmCommentsUi()
            return
        }
        val key = "${songId ?: 0L}|$resolvedArtist|$resolvedTitle"
        if (key == lastKey && !_state.value.comments.isEmpty()) return
        lastKey = key
        _state.value = YtmCommentsUi(loading = true)
        viewModelScope.launch {
            val result = runCatching {
                val cached = songId?.let { metadataRepository.observe(it).first() }
                if (cached?.commentsFetchCompleted == true) {
                    cached.comments
                } else {
                    metadataRepository.fetchComments(resolvedArtist, resolvedTitle)
                }
            }
            _state.value = result.fold(
                onSuccess = { YtmCommentsUi(loading = false, comments = it) },
                onFailure = { YtmCommentsUi(loading = false, error = it.message ?: "Couldn't load comments") },
            )
        }
    }
}
