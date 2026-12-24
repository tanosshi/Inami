package com.tanos.inami.feature.shell.settings

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.model.CustomMetadataProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface CustomProviderTestState {
    data object Idle : CustomProviderTestState
    data object Running : CustomProviderTestState
    data class Success(
        val song: String,
        val summary: String,
        val values: List<Pair<String, String>>,
        val responseSample: String?,
    ) : CustomProviderTestState
    data class Failure(
        val message: String,
        val responseSample: String? = null,
    ) : CustomProviderTestState
}

@HiltViewModel
class CustomProviderViewModel @Inject constructor(
    private val metadataFetcher: MetadataFetcher,
) : ViewModel() {
    private val _testState = MutableStateFlow<CustomProviderTestState>(CustomProviderTestState.Idle)
    val testState: StateFlow<CustomProviderTestState> = _testState.asStateFlow()

    fun test(provider: CustomMetadataProvider) {
        viewModelScope.launch {
            _testState.value = CustomProviderTestState.Running
            val input = MetadataInput(
                title = TEST_SONG,
                artist = TEST_ARTIST,
                album = TEST_ALBUM,
            )
            runCatching { metadataFetcher.testCustomProvider(provider, input) }
                .onSuccess { result ->
                    if (result.worked) {
                        val values = buildList {
                            result.lyrics?.let { add("lyrics (${it.length} chars)") }
                            result.artworkUrl?.let { add("cover URL") }
                            result.artistImageUrl?.let { add("artist cover URL") }
                            if (result.genres.isNotEmpty()) add("${result.genres.size} genres")
                            if (result.comments.isNotEmpty()) add("${result.comments.size} comments")
                            listOf(result.title, result.artist, result.album, result.releaseDate)
                                .count { !it.isNullOrBlank() }
                                .takeIf { it > 0 }
                                ?.let { add("$it tag values") }
                        }
                        _testState.value = CustomProviderTestState.Success(
                            song = "$TEST_SONG — $TEST_ARTIST",
                            summary = values.joinToString().ifBlank { "The source answered with usable data" },
                            values = buildList {
                                result.finalHost?.let { add("Final host" to it) }
                                result.title?.let { add("Title" to it) }
                                result.artist?.let { add("Artist" to it) }
                                result.album?.let { add("Album" to it) }
                                result.releaseDate?.let { add("Release date" to it) }
                                if (result.genres.isNotEmpty()) add("Genres" to result.genres.joinToString())
                                result.artworkUrl?.let { add("Cover URL" to it) }
                                result.artistImageUrl?.let { add("Artist cover URL" to it) }
                                result.lyrics?.let { add("Lyrics" to it) }
                                result.comments.forEachIndexed { index, comment ->
                                    add(
                                        "Comment ${index + 1}" to buildString {
                                            if (comment.user.isNotBlank()) append("${comment.user}: ")
                                            append(comment.text)
                                            comment.streamPositionMs?.let { append(" ($it ms)") }
                                            if (comment.date.isNotBlank()) append(" — ${com.tanos.inami.common.CommentDates.display(comment.date)}")
                                        },
                                    )
                                    if (comment.profile.isNotBlank()) {
                                        add("Comment ${index + 1} profile" to comment.profile)
                                    }
                                }
                            },
                            responseSample = result.responseSample,
                        )
                    } else {
                        _testState.value = CustomProviderTestState.Failure(
                            result.error ?: "No configured values were found in the response.",
                            result.responseSample,
                        )
                    }
                }
                .onFailure { error ->
                    _testState.value = CustomProviderTestState.Failure(
                        ProviderDiagnostics.redact(error.userMessage ?: "Test request failed"),
                    )
                }
        }
    }

    fun resetTest() {
        _testState.value = CustomProviderTestState.Idle
    }

    private companion object {
        const val TEST_SONG = "No Surprises"
        const val TEST_ARTIST = "Radiohead"
        const val TEST_ALBUM = "OK Computer"
    }
}
