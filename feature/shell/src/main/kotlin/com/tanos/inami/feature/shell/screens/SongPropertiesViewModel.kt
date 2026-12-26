package com.tanos.inami.feature.shell.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.FileWriteAccess
import com.tanos.inami.data.LyricsEditRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.NoLyricsEdits
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SongLookup
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.TagEditRepository
import com.tanos.inami.data.TagEditRequest
import com.tanos.inami.data.TagWriteResult
import com.tanos.inami.data.fileWriteAccess
import com.tanos.inami.data.isOnlineMediaUri
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.model.EditedField
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SongTagField(val label: String) {
    Title("Title"),
    Artist("Artist"),
    Album("Album"),
    Genre("Genre"),
    Year("Year"),
    TrackNumber("Track"),
    ;

    internal val edited: EditedField?
        get() = when (this) {
            Title -> EditedField.TITLE
            Artist -> EditedField.ARTIST
            Album -> EditedField.ALBUM
            Genre -> EditedField.GENRES
            Year -> EditedField.YEAR
            TrackNumber -> null
        }
}

data class SongTagDraft(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val genre: String = "",
    val year: String = "",
    val trackNumber: String = "",
) {
    operator fun get(field: SongTagField): String = when (field) {
        SongTagField.Title -> title
        SongTagField.Artist -> artist
        SongTagField.Album -> album
        SongTagField.Genre -> genre
        SongTagField.Year -> year
        SongTagField.TrackNumber -> trackNumber
    }

    fun with(field: SongTagField, value: String): SongTagDraft = when (field) {
        SongTagField.Title -> copy(title = value)
        SongTagField.Artist -> copy(artist = value)
        SongTagField.Album -> copy(album = value)
        SongTagField.Genre -> copy(genre = value)
        SongTagField.Year -> copy(year = value)
        SongTagField.TrackNumber -> copy(trackNumber = value)
    }
}

/** A cover ready to embed: [model] previews it, [path] is the file the tag writer reads. */
data class PendingCover(val model: Any, val path: String)

data class SongTagEditorState(
    val draft: SongTagDraft,
    val original: SongTagDraft,
    val originalCover: Any?,
    val fileBacked: Boolean = true,
    val pendingCover: PendingCover? = null,
    val suggestedCover: PendingCover? = null,
    val fetchedLyrics: String? = null,
    val embedLyrics: Boolean = true,
    val lyricsKnown: Boolean = false,
    val enrichedFields: Set<SongTagField> = emptySet(),
    /** Found, but not stored before the person saves. */
    val lookup: SongLookup? = null,
    /** Whether the found cover can be seen and turned down here. */
    val coverOffered: Boolean = false,
    /** What else saving brings along, without a field of its own. */
    val foundMore: List<FoundInfo> = emptyList(),
    val enriching: Boolean = false,
    val enrichStep: String? = null,
    val saving: Boolean = false,
    val preparingCover: Boolean = false,
) {
    val coverModel: Any? get() = pendingCover?.model ?: originalCover
    val yearError: Boolean get() = draft.year.isNotEmpty() && draft.year.length != 4
    val trackError: Boolean get() = draft.trackNumber.isNotEmpty() && draft.trackNumber.toInt() == 0
    val titleError: Boolean get() = draft.title.isBlank()
    val busy: Boolean get() = enriching || saving || preparingCover
    val hasChanges: Boolean get() = changesTags || changesLyrics || foundMore.isNotEmpty()

    /** Whether saving has to touch the file, or the names in the library if there is none. */
    val changesTags: Boolean
        get() = draft != original || pendingCover != null || (fileBacked && fetchedLyrics != null && embedLyrics)

    private val changesLyrics: Boolean get() = !lyricsKnown && keptLyrics != null

    /** Without a file the switch decides about the lyrics themselves, not only about embedding them. */
    val keptLyrics: String? get() = fetchedLyrics?.takeIf { embedLyrics || fileBacked }
    val canSave: Boolean get() = hasChanges && !busy && !titleError && !yearError && !trackError
    fun isChanged(field: SongTagField): Boolean = draft[field] != original[field]

    /** Changed by the person, not filled in by a lookup. */
    val typedFields: Set<EditedField>
        get() = SongTagField.entries.filter { isChanged(it) && it !in enrichedFields }.mapNotNullTo(HashSet()) { it.edited }
}

enum class FoundInfo(val label: String) {
    Cover("Cover"),
    ArtistPicture("Picture of the artist"),
    Comments("Comments"),
}

data class PropertyEntry(val label: String, val value: String, val copyable: Boolean = false)

data class PropertySection(val title: String, val entries: List<PropertyEntry>)

data class EnrichedEntry(val label: String, val before: String, val after: String)

sealed interface SongPropertiesEvent {
    data class Message(val text: String, val error: Boolean = false) : SongPropertiesEvent
    data class Saved(val text: String) : SongPropertiesEvent
}

/** What the Lyrics row says about a song on this phone. */
enum class SongLyricsKind(val label: String) {
    NONE("None yet. Look them up or write them."),
    PLAIN("Not synced to the song"),
    SYNCED("Synced to the song"),
}

data class SongPropertiesState(
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val title: String = "",
    val artist: String? = null,
    val album: String? = null,
    val artworkModel: Any? = null,
    val highlights: List<String> = emptyList(),
    val sections: List<PropertySection> = emptyList(),
    val enrichedEntries: List<EnrichedEntry> = emptyList(),
    val fetching: Boolean = false,
    val canEdit: Boolean = false,
    val canChangeCover: Boolean = false,
    val editor: SongTagEditorState? = null,
    val storageAccess: FileWriteAccess? = null,
    /** Null for songs whose lyrics can't be edited here. */
    val lyrics: SongLyricsKind? = null,
    val lyricsEdited: Boolean = false,
)

private val TimedLine = Regex("""^\s*\[\d{1,2}:\d{2}""", RegexOption.MULTILINE)

private fun lyricsKind(lyrics: String?): SongLyricsKind = when {
    lyrics.isNullOrBlank() -> SongLyricsKind.NONE
    TimedLine.containsMatchIn(lyrics) -> SongLyricsKind.SYNCED
    else -> SongLyricsKind.PLAIN
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class SongPropertiesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val metadataRepository: MetadataRepository,
    private val streamingRepository: StreamingRepository,
    private val settingsRepository: SettingsRepository,
    private val tagEditRepository: TagEditRepository,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val lyricsEdits: LyricsEditRepository = NoLyricsEdits,
) : ViewModel() {

    private val _state = MutableStateFlow(SongPropertiesState())
    val state: StateFlow<SongPropertiesState> = _state.asStateFlow()

    private val _events = Channel<SongPropertiesEvent>(Channel.BUFFERED)
    val events: Flow<SongPropertiesEvent> = _events.receiveAsFlow()

    private var currentSong: Song? = null
    private var knownInfo: MetadataResult? = null
    private var loadedKey: Any? = null
    private var loadJob: Job? = null
    private var enrichJob: Job? = null
    private var coverJob: Job? = null
    private var pickedCoverFile: File? = null

    fun loadLocal(songId: Long) {
        if (loadedKey == songId) return
        loadedKey = songId
        viewModelScope.launch {
            lyricsEdits.observeEdited(songId).collect { edited -> _state.update { it.copy(lyricsEdited = edited) } }
        }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            // Another device's song IDs can equal this phone's: its metadata cache must never answer for them.
            musicRepository.observeSong(songId).flatMapLatest { song ->
                if (song == null || song.source == SongSource.REMOTE) flowOf(song to null)
                else metadataRepository.observe(songId).catch { emit(null) }.map { song to it }
            }
                .collect { (song, metadata) ->
                    currentSong = song
                    knownInfo = metadata
                    if (song == null) {
                        _state.update { it.copy(loading = false, notFound = true, editor = null) }
                        return@collect
                    }
                    _state.update {
                        it.copy(
                            loading = false,
                            notFound = false,
                            title = song.title,
                            artist = song.artist,
                            album = song.album,
                            artworkModel = song.artworkUri ?: metadata?.artworkUrl,
                            highlights = song.highlights(),
                            sections = song.sections(),
                            enrichedEntries = metadata?.let { result -> enrichedEntries(song, result) }.orEmpty(),
                            lyrics = lyricsKind(metadata?.lyrics).takeIf { song.source != SongSource.REMOTE },
                            canEdit = song.source != SongSource.REMOTE,
                            canChangeCover = song.isFileBacked,
                        )
                    }
                }
        }
    }

    fun loadOnline(title: String, artist: String?, artworkUrl: String?, sourceUrl: String, durationMs: Long) {
        if (loadedKey == sourceUrl) return
        loadedKey = sourceUrl
        _state.value = SongPropertiesState(
            loading = false,
            title = title,
            artist = artist,
            artworkModel = artworkUrl,
            highlights = buildList {
                add("Online stream")
                if (durationMs > 0) add(formatDurationMs(durationMs))
            },
            sections = listOf(
                PropertySection(
                    "Source",
                    buildList {
                        if (durationMs > 0) add(PropertyEntry("Duration", formatDurationMs(durationMs)))
                        add(PropertyEntry("Link", sourceUrl, copyable = true))
                    },
                ),
            ),
        )
        viewModelScope.launch {
            val settings = settingsRepository.observeSettings().first()
            if (settings.metadataEnricherOptions.isEmpty()) return@launch
            _state.update { it.copy(fetching = true) }
            val fetched = runCatching {
                streamingRepository.cleanTrackMetadata(
                    RemoteTrack(
                        sourceId = sourceUrl.substringAfter("watch?v=").substringBefore('&'),
                        sourceUrl = sourceUrl,
                        title = title,
                        artist = artist,
                        durationMs = durationMs,
                        thumbnailUrl = artworkUrl,
                        backend = StreamSource.NEWPIPE,
                    ),
                )
            }.getOrNull()
            _state.update {
                it.copy(
                    fetching = false,
                    enrichedEntries = fetched?.let { track ->
                        buildList {
                            if (track.title != title) add(EnrichedEntry("Title", title, track.title))
                            val fetchedArtist = track.artist
                            if (fetchedArtist != null && fetchedArtist != artist) {
                                add(EnrichedEntry("Artist", artist.orEmpty(), fetchedArtist))
                            }
                            if (track.thumbnailUrl != null && track.thumbnailUrl != artworkUrl) {
                                add(EnrichedEntry("Cover", "Original", "Fetched"))
                            }
                        }
                    }.orEmpty(),
                )
            }
        }
    }

    fun startEditing(enrichNow: Boolean = false) {
        val song = currentSong ?: return
        if (!_state.value.canEdit) return
        if (_state.value.editor == null) {
            val draft = song.toDraft()
            _state.update {
                it.copy(
                    editor = SongTagEditorState(
                        draft = draft,
                        original = draft,
                        originalCover = it.artworkModel,
                        fileBacked = song.isFileBacked,
                    ),
                )
            }
        }
        if (enrichNow) enrich()
    }

    fun cancelEditing() {
        if (_state.value.editor?.saving == true) return
        enrichJob?.cancel()
        coverJob?.cancel()
        discardPickedCover()
        _state.update { it.copy(editor = null) }
    }

    fun updateField(field: SongTagField, value: String) {
        val clean = when (field) {
            SongTagField.Year -> value.filter(Char::isDigit).take(4)
            SongTagField.TrackNumber -> value.filter(Char::isDigit).take(3)
            else -> value
        }
        updateEditor { it.copy(draft = it.draft.with(field, clean), enrichedFields = it.enrichedFields - field) }
    }

    fun revertField(field: SongTagField) = updateEditor {
        it.copy(draft = it.draft.with(field, it.original[field]), enrichedFields = it.enrichedFields - field)
    }

    fun revertAll() {
        enrichJob?.cancel()
        coverJob?.cancel()
        discardPickedCover()
        updateEditor {
            it.copy(
                draft = it.original,
                pendingCover = null,
                suggestedCover = null,
                fetchedLyrics = null,
                enrichedFields = emptySet(),
                lookup = null,
                coverOffered = false,
                foundMore = emptyList(),
                enriching = false,
                enrichStep = null,
                preparingCover = false,
            )
        }
    }

    fun setEmbedLyrics(embed: Boolean) = updateEditor { it.copy(embedLyrics = embed) }

    fun useSuggestedCover() {
        discardPickedCover()
        updateEditor { it.copy(pendingCover = it.suggestedCover ?: it.pendingCover, suggestedCover = null) }
    }

    fun resetCover() {
        coverJob?.cancel()
        discardPickedCover()
        updateEditor { it.copy(pendingCover = null, preparingCover = false) }
    }

    fun pickCover(uri: Uri) {
        val song = currentSong ?: return
        if (_state.value.editor?.saving != false) return
        coverJob?.cancel()
        updateEditor { it.copy(preparingCover = true) }
        coverJob = viewModelScope.launch {
            val file = try {
                withContext(ioDispatcher) { prepareCover(uri, song.id) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                null
            }
            if (file == null) {
                updateEditor { it.copy(preparingCover = false) }
                _events.send(SongPropertiesEvent.Message("Couldn't read that image", error = true))
                return@launch
            }
            discardPickedCover()
            pickedCoverFile = file
            updateEditor {
                it.copy(pendingCover = PendingCover(file, file.absolutePath), suggestedCover = null, preparingCover = false)
            }
        }
    }

    fun enrich() {
        val song = currentSong ?: return
        val editor = _state.value.editor ?: return
        if (editor.busy) return
        enrichJob = viewModelScope.launch {
            val settings = settingsRepository.observeSettings().first()
            val options = settings.metadataEnricherOptions
            if (options.isEmpty() && settings.customMetadataProviders.none { it.enabled }) {
                _events.send(
                    SongPropertiesEvent.Message("Turn on a source in Settings › Song info first", error = true),
                )
                return@launch
            }
            updateEditor { it.copy(enriching = true, enrichStep = "Preparing…") }
            try {
                val draft = _state.value.editor?.draft ?: return@launch
                val lookup = metadataRepository.lookUp(
                    songId = song.id,
                    input = MetadataInput(
                        title = draft.title.ifBlank { song.title },
                        artist = draft.artist.ifBlank { song.artist },
                        album = draft.album,
                        durationMs = song.durationMs,
                        sourceUrl = song.streamSourceUrl,
                    ),
                    options = options,
                    onProgress = { _, step -> updateEditor { it.copy(enrichStep = step) } },
                )
                val result = lookup.result
                val known = knownInfo
                val fetchedCover = if (song.isFileBacked) {
                    result.artworkUrl?.takeIf(String::isNotBlank)?.let { url ->
                        metadataRepository.cachedArtworkUri(url)?.let { path -> PendingCover(url, path) }
                    }
                } else {
                    null
                }
                var updates = 0
                updateEditor { current ->
                    val merged = current.draft.mergedWith(result)
                    val changed = SongTagField.entries.filterTo(mutableSetOf()) { merged[it] != current.draft[it] }
                    val lyricsKnown = result.lyrics == known?.lyrics
                    val lyrics = result.lyrics?.takeIf { it.isNotBlank() && (current.fileBacked || !lyricsKnown) }
                    val adoptCover = fetchedCover != null && current.pendingCover == null && !song.hasOwnCover
                    val more = result.foundMore(known, coverOffered = fetchedCover != null)
                    updates = changed.size + more.size +
                        (if (lyrics != null) 1 else 0) + (if (fetchedCover != null) 1 else 0)
                    current.copy(
                        draft = merged,
                        enrichedFields = current.enrichedFields + changed,
                        fetchedLyrics = lyrics ?: current.fetchedLyrics,
                        lyricsKnown = if (lyrics != null) lyricsKnown else current.lyricsKnown,
                        pendingCover = if (adoptCover) fetchedCover else current.pendingCover,
                        suggestedCover = if (fetchedCover != null && !adoptCover) fetchedCover else current.suggestedCover,
                        lookup = lookup,
                        coverOffered = fetchedCover != null,
                        foundMore = more,
                        enriching = false,
                        enrichStep = null,
                    )
                }
                _events.send(
                    when {
                        updates > 0 -> SongPropertiesEvent.Message(
                            "Found $updates ${if (updates == 1) "update" else "updates"}. Review, then save",
                        )
                        lookup.unanswered -> SongPropertiesEvent.Message("No source answered. Try again later", error = true)
                        else -> SongPropertiesEvent.Message("Nothing new found")
                    },
                )
            } catch (error: CancellationException) {
                updateEditor { it.copy(enriching = false, enrichStep = null) }
                throw error
            } catch (error: Throwable) {
                updateEditor { it.copy(enriching = false, enrichStep = null) }
                _events.send(
                    SongPropertiesEvent.Message(
                        error.userMessage?.takeIf(String::isNotBlank) ?: "Couldn't look this song up",
                        error = true,
                    ),
                )
            }
        }
    }

    fun stopEnriching() {
        enrichJob?.cancel()
    }

    fun save() {
        val song = currentSong ?: return
        val editor = _state.value.editor ?: return
        if (!editor.canSave) return
        updateEditor { it.copy(saving = true) }
        viewModelScope.launch {
            // Leaving the screen must not end this half-way, with new tags in the file and old ones in the library.
            val result = withContext(NonCancellable) {
                store(song, editor).also { if (it == TagWriteResult.Success) discardPickedCover() }
            }
            when (result) {
                TagWriteResult.Success -> {
                    _state.update { it.copy(editor = null) }
                    val inFile = song.isFileBacked && editor.changesTags
                    _events.send(SongPropertiesEvent.Saved(if (inFile) "Saved to the file" else "Saved"))
                }

                is TagWriteResult.NeedsSafGrant -> {
                    updateEditor { it.copy(saving = false) }
                    val access = fileWriteAccess(song.sourceUri)
                    if (access == null) {
                        _events.send(
                            SongPropertiesEvent.Message("Inami can't write to this file. Its storage may be read-only", error = true),
                        )
                    } else {
                        _state.update { it.copy(storageAccess = access) }
                    }
                }

                is TagWriteResult.Failed -> {
                    updateEditor { it.copy(saving = false) }
                    _events.send(SongPropertiesEvent.Message(result.reason, error = true))
                }
            }
        }
    }

    private suspend fun store(song: Song, editor: SongTagEditorState): TagWriteResult = try {
        val written = if (editor.changesTags) tagEditRepository.write(editor.toRequest(song.id)) else TagWriteResult.Success
        val lookup = editor.lookup
        if (written == TagWriteResult.Success && lookup != null) metadataRepository.keep(lookup, editor.kept(lookup))
        written
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        TagWriteResult.Failed(error.userMessage?.takeIf(String::isNotBlank) ?: "Couldn't save the tags")
    }

    // Cleared on launch so a rotation while the system dialog is up doesn't open it twice.
    fun storageAccessLaunched() = _state.update { it.copy(storageAccess = null) }

    fun onStorageAccessResult(granted: Boolean) {
        _state.update { it.copy(storageAccess = null) }
        if (granted) {
            save()
        } else {
            viewModelScope.launch {
                _events.send(SongPropertiesEvent.Message("Write access is needed to save into the file", error = true))
            }
        }
    }

    override fun onCleared() {
        // A save that is still running reads the picked cover.
        if (_state.value.editor?.saving != true) discardPickedCover()
        super.onCleared()
    }

    private inline fun updateEditor(crossinline transform: (SongTagEditorState) -> SongTagEditorState) =
        _state.update { state -> state.editor?.let { state.copy(editor = transform(it)) } ?: state }

    private fun discardPickedCover() {
        pickedCoverFile?.delete()
        pickedCoverFile = null
    }

    // Downscaled so a phone photo never bloats the audio file.
    private fun prepareCover(uri: Uri, songId: Long): File? {
        val decoded = decodeCover(uri) ?: return null
        val longest = maxOf(decoded.width, decoded.height)
        val scaled = if (longest > MAX_COVER_PX) {
            val factor = MAX_COVER_PX.toFloat() / longest
            Bitmap.createScaledBitmap(decoded, (decoded.width * factor).toInt(), (decoded.height * factor).toInt(), true)
        } else {
            decoded
        }
        val dir = File(context.cacheDir, "cover-edits").apply { mkdirs() }
        val target = File(dir, "$songId-${System.currentTimeMillis()}.jpg")
        target.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
        return target
    }

    // ImageDecoder applies EXIF rotation, so camera shots land upright.
    private fun decodeCover(uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > MAX_COVER_PX) {
                    val factor = MAX_COVER_PX.toFloat() / longest
                    decoder.setTargetSize(
                        (info.size.width * factor).toInt().coerceAtLeast(1),
                        (info.size.height * factor).toInt().coerceAtLeast(1),
                    )
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_COVER_PX) sample *= 2
        return resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    private companion object {
        const val MAX_COVER_PX = 1400
    }
}

private val Song.isFileBacked: Boolean
    get() = source == SongSource.LOCAL && !sourceUri.isOnlineMediaUri()

private val Song.hasOwnCover: Boolean
    get() = artworkUri?.let { it.isNotBlank() && !it.isOnlineMediaUri() } == true

private fun Song.toDraft() = SongTagDraft(
    title = title,
    artist = artist,
    album = album,
    genre = genres.joinToString(", "),
    year = year.takeIf { it > 0 }?.toString().orEmpty(),
    trackNumber = trackNumber.takeIf { it > 0 }?.toString().orEmpty(),
)

private fun SongTagEditorState.toRequest(songId: Long) = TagEditRequest(
    songId = songId,
    newTitle = draft.title.trim().takeIf(String::isNotEmpty),
    newArtist = draft.artist.trim().takeIf(String::isNotEmpty),
    newAlbum = draft.album.trim().takeIf(String::isNotEmpty),
    newGenre = draft.genre.trim().takeIf(String::isNotEmpty),
    newYear = draft.year.toIntOrNull()?.takeIf { it > 0 },
    newTrackNumber = draft.trackNumber.toIntOrNull()?.takeIf { it > 0 },
    // Without a file they are part of the song info, which stores them.
    newLyrics = fetchedLyrics?.takeIf { fileBacked && embedLyrics },
    newArtworkPath = pendingCover?.path,
    userEdit = true,
    typedFields = typedFields,
)

/** What is left of [lookup] after the person looked it over: fields as they stand now, without what was turned down. */
private fun SongTagEditorState.kept(lookup: SongLookup): MetadataResult {
    val found = lookup.result
    val artist = draft.artist.trim()
    val aboutThisArtist = artist.equals(found.artist?.trim(), ignoreCase = true) ||
        artist.equals(lookup.input.artist.trim(), ignoreCase = true)
    val tags = found.copy(
        title = draft.title.trim(),
        artist = artist,
        album = draft.album.trim(),
        genres = draft.genre.split(',', ';').map(String::trim).filter(String::isNotEmpty),
        releaseDate = found.releaseDate?.takeIf { it.take(4) == draft.year } ?: draft.year.takeIf(String::isNotEmpty),
        lyrics = keptLyrics,
        artworkUrl = found.artworkUrl?.takeIf { !coverOffered || pendingCover?.model == it },
    )
    return if (aboutThisArtist) {
        tags
    } else {
        tags.copy(
            artistMbid = null,
            artistCountry = null,
            artistImageUrl = null,
            artistImageSource = null,
            wikidataId = null,
            tumblrUrl = null,
            bandcampUrl = null,
        )
    }
}

private fun MetadataResult.foundMore(known: MetadataResult?, coverOffered: Boolean): List<FoundInfo> = buildList {
    fun isNew(found: String?, stored: String?) = !found.isNullOrBlank() && found != stored
    if (!coverOffered && isNew(artworkUrl, known?.artworkUrl)) add(FoundInfo.Cover)
    if (isNew(artistImageUrl, known?.artistImageUrl)) add(FoundInfo.ArtistPicture)
    if (comments.isNotEmpty() && known?.comments.isNullOrEmpty()) add(FoundInfo.Comments)
}

private fun SongTagDraft.mergedWith(result: MetadataResult) = copy(
    title = result.title?.trim()?.takeIf(String::isNotEmpty) ?: title,
    artist = result.artist?.trim()?.takeIf(String::isNotEmpty) ?: artist,
    album = result.album?.trim()?.takeIf(String::isNotEmpty) ?: album,
    genre = result.genres.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: genre,
    year = result.releaseDate?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) } ?: year,
)

private fun Song.highlights(): List<String> = buildList {
    mimeType?.let(::formatLabel)?.let(::add)
    sampleRate?.takeIf { it > 0 }?.let { add(sampleRateLabel(it, mimeType)) }
    bitrate?.takeIf { it > 0 }?.let { add("${it / 1000} kbps") }
    if (durationMs > 0) add(formatDurationMs(durationMs))
}

private fun Song.sections(): List<PropertySection> = buildList {
    val track = buildList {
        if (album.isNotBlank()) add(PropertyEntry("Album", album))
        if (trackNumber > 0) add(PropertyEntry("Track number", trackNumber.toString()))
        if (discNumber > 0) add(PropertyEntry("Disc", discNumber.toString()))
        if (year > 0) add(PropertyEntry("Year", year.toString()))
        if (genres.isNotEmpty()) add(PropertyEntry("Genres", genres.joinToString(", ")))
        if (durationMs > 0) add(PropertyEntry("Duration", formatDurationMs(durationMs)))
    }
    val audio = buildList {
        mimeType?.let { add(PropertyEntry("Format", it)) }
        bitrate?.takeIf { it > 0 }?.let { add(PropertyEntry("Bitrate", "${it / 1000} kbps")) }
        sampleRate?.takeIf { it > 0 }?.let { add(PropertyEntry("Sample rate", sampleRateLabel(it, mimeType))) }
        trackGainDb?.let { add(PropertyEntry("Track gain", "${"%.2f".format(it)} dB")) }
        albumGainDb?.let { add(PropertyEntry("Album gain", "${"%.2f".format(it)} dB")) }
    }
    val file = buildList {
        if (sizeBytes > 0) add(PropertyEntry("File size", formatBytes(sizeBytes)))
        val onServer = streamSourceBackend == StreamSource.SERVER
        if (!onServer) streamSourceBackend?.let { add(PropertyEntry("Stream backend", it.name)) }
        val link = streamSourceUrl
        when {
            // The song's address only means something inside the app.
            onServer -> add(PropertyEntry("Library", com.tanos.inami.data.OwnNetwork.nameOf(link)))
            link != null -> add(PropertyEntry("Link", link, copyable = true))
            source == SongSource.REMOTE -> add(PropertyEntry("Library", "Another device"))
            else -> add(PropertyEntry("Path", sourceUri, copyable = true))
        }
    }
    if (track.isNotEmpty()) add(PropertySection("Track", track))
    if (audio.isNotEmpty()) add(PropertySection("Audio", audio))
    add(PropertySection(if (streamSourceUrl != null || source == SongSource.REMOTE) "Source" else "File", file))
}

private fun enrichedEntries(song: Song, result: MetadataResult): List<EnrichedEntry> = buildList {
    result.title?.takeIf { it.isNotBlank() }?.let { add(EnrichedEntry("Title", song.title, it)) }
    result.artist?.takeIf { it.isNotBlank() }?.let { add(EnrichedEntry("Artist", song.artist, it)) }
    result.album?.takeIf { it.isNotBlank() }?.let { add(EnrichedEntry("Album", song.album, it)) }
    result.releaseDate?.takeIf { it.isNotBlank() }?.let {
        add(EnrichedEntry("Release date", song.year.takeIf { y -> y > 0 }?.toString().orEmpty(), it))
    }
    if (result.genres.isNotEmpty()) {
        add(EnrichedEntry("Genres", song.genres.joinToString(", "), result.genres.joinToString(", ")))
    }
    if (!result.lyrics.isNullOrBlank()) add(EnrichedEntry("Lyrics", "", "Found"))
    if (!result.artworkUrl.isNullOrBlank()) add(EnrichedEntry("Cover", "", "Found"))
    if (result.sources.isNotEmpty()) add(EnrichedEntry("Sources", "", result.sources.joinToString(", ")))
}

private fun formatLabel(mimeType: String): String? {
    val subtype = mimeType.substringAfter('/', "").removePrefix("x-").lowercase()
    return when (subtype) {
        "" -> null
        "mpeg", "mp3" -> "MP3"
        "mp4", "m4a", "mp4a-latm" -> "M4A"
        "wav", "wave" -> "WAV"
        "vorbis" -> "OGG"
        else -> subtype.uppercase()
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> "%.2f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1_024 -> "%.0f KB".format(bytes / 1_024.0)
    else -> "$bytes B"
}

private fun formatDurationMs(durationMs: Long): String {
    val totalSec = durationMs / 1_000
    return "%d:%02d".format(totalSec / 60, totalSec % 60)
}

private fun sampleRateLabel(sampleRate: Int, mimeType: String?): String {
    val dsd = mimeType?.lowercase()?.let { "dsf" in it || "dff" in it || "dsd" in it } == true || sampleRate > 1_000_000
    if (!dsd) return "${"%.1f".format(sampleRate / 1000.0)} kHz"
    val multiple = if (sampleRate % 44_100 == 0) sampleRate / 44_100 else sampleRate / 48_000
    return "DSD$multiple · ${"%.4f".format(sampleRate / 1_000_000.0)} MHz"
}
