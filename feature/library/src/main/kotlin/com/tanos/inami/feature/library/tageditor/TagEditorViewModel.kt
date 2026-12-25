package com.tanos.inami.feature.library.tageditor

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.TagEditRepository
import com.tanos.inami.data.TagEditRequest
import com.tanos.inami.data.TagWriteResult
import com.tanos.inami.data.metadata.MetadataDiff
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.diffFrom
import com.tanos.inami.model.EditedField
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class TagEditorViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val metadataRepository: MetadataRepository,
    private val tagEditRepository: TagEditRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(TagEditorState())
    val state: StateFlow<TagEditorState> = _state.asStateFlow()

    fun load(songId: Long) {
        _state.update { it.copy(songId = songId, phase = TagEditorPhase.Loading) }
        viewModelScope.launch {
            val song = runCatching { musicRepository.getSong(songId) }.getOrNull()
            if (song == null) {
                _state.update { it.copy(phase = TagEditorPhase.Error, errorMessage = "Track not found") }
                return@launch
            }
            _state.update {
                it.copy(
                    phase = TagEditorPhase.Editing,
                    song = song,
                    editable = song.editableTags(),
                )
            }
        }
    }

    fun onTitleChange(value: String) = updateEditable { it.copy(title = value) }
    fun onArtistChange(value: String) = updateEditable { it.copy(artist = value) }
    fun onAlbumChange(value: String) = updateEditable { it.copy(album = value) }
    fun onGenreChange(value: String) = updateEditable { it.copy(genre = value) }
    fun onYearChange(value: String) = updateEditable { it.copy(year = value.filter(Char::isDigit)) }
    fun onTrackNumberChange(value: String) = updateEditable { it.copy(trackNumber = value.filter(Char::isDigit)) }

    fun preview() {
        val current = _state.value
        val song = current.song ?: return
        val editable = current.editable
        _state.update { it.copy(phase = TagEditorPhase.Previewing) }
        viewModelScope.launch {
            val input = MetadataInput(
                title = editable.title,
                artist = editable.artist,
                album = editable.album,
                durationMs = song.durationMs,
                sourceUrl = song.streamSourceUrl,
            )
            runCatching { metadataRepository.lookUp(song.id, input).result }
                .onSuccess { result ->
                    _state.update {
                        it.copy(
                            phase = TagEditorPhase.Confirming,
                            enriched = result,
                            diff = result.diffFrom(input),
                        )
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(phase = TagEditorPhase.Error, errorMessage = e.userMessage ?: "Couldn't look this song up")
                    }
                }
        }
    }

    fun backToEditing() = _state.update { it.copy(phase = TagEditorPhase.Editing, diff = emptyList()) }

    fun confirmWrite() {
        val current = _state.value
        val song = current.song ?: return
        val editable = current.editable
        _state.update { it.copy(phase = TagEditorPhase.Writing, errorMessage = null, needsSafGrant = false) }
        viewModelScope.launch {
            val typed = editable.typedFields(song)
            val request = TagEditRequest(
                songId = song.id,
                newTitle = editable.title.trim().takeIf { it.isNotBlank() },
                newArtist = editable.artist.trim().takeIf { it.isNotBlank() },
                newAlbum = editable.album.trim().takeIf { it.isNotBlank() },
                // The field shows one genre only, so an untouched one must not replace the others.
                newGenre = editable.genre.trim().takeIf { it.isNotBlank() && EditedField.GENRES in typed },
                newYear = editable.year.toIntOrNull()?.takeIf { it > 0 },
                newTrackNumber = editable.trackNumber.toIntOrNull()?.takeIf { it > 0 },
                userEdit = true,
                typedFields = typed,
            )
            val result = runCatching { tagEditRepository.write(request) }
                .getOrElse { TagWriteResult.Failed(it.userMessage ?: "Tag write failed") }
            when (result) {
                is TagWriteResult.Success -> _state.update { it.copy(phase = TagEditorPhase.Written) }
                is TagWriteResult.NeedsSafGrant -> _state.update {
                    it.copy(
                        phase = TagEditorPhase.Error,
                        needsSafGrant = true,
                        errorMessage = "Grant write access to this track's folder, then try again." +
                            (result.suggestedTreeHint?.let { hint -> "\n($hint)" } ?: ""),
                    )
                }
                is TagWriteResult.Failed -> _state.update {
                    it.copy(phase = TagEditorPhase.Error, errorMessage = result.reason)
                }
            }
        }
    }

    private fun updateEditable(transform: (EditableTags) -> EditableTags) =
        _state.update { it.copy(editable = transform(it.editable)) }
}

enum class TagEditorPhase { Loading, Editing, Previewing, Confirming, Writing, Written, Error }

data class EditableTags(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val genre: String = "",
    val year: String = "",
    val trackNumber: String = "",
)

private fun Song.editableTags() = EditableTags(
    title = title,
    artist = artist,
    album = album,
    genre = genres.firstOrNull().orEmpty(),
    year = year.takeIf { it > 0 }?.toString().orEmpty(),
    trackNumber = trackNumber.takeIf { it > 0 }?.toString().orEmpty(),
)

private fun EditableTags.typedFields(song: Song): Set<EditedField> {
    val before = song.editableTags()
    return buildSet {
        if (title.trim() != before.title.trim()) add(EditedField.TITLE)
        if (artist.trim() != before.artist.trim()) add(EditedField.ARTIST)
        if (album.trim() != before.album.trim()) add(EditedField.ALBUM)
        if (genre.trim() != before.genre.trim()) add(EditedField.GENRES)
        if (year != before.year) add(EditedField.YEAR)
    }
}

data class TagEditorState(
    val songId: Long = -1L,
    val phase: TagEditorPhase = TagEditorPhase.Loading,
    val song: Song? = null,
    val editable: EditableTags = EditableTags(),
    val enriched: MetadataResult? = null,
    val diff: List<MetadataDiff> = emptyList(),
    val errorMessage: String? = null,
    /** True when the last write failed because a writable SAF grant on the track's tree is required. */
    val needsSafGrant: Boolean = false,
)
