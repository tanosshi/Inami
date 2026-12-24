package com.tanos.inami.feature.shell.settings.songinfo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.health.SourceSetup
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.EnricherBehavior
import com.tanos.inami.model.EnrichmentContext
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.SourceKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/** Something that already happened, with the way back. */
internal class UndoNotice(val text: String, val undo: suspend () -> Unit)

/** Sources and lookup moments. Every change counts at once and can be taken back. */
@HiltViewModel
internal class SongInfoSourcesViewModel @Inject constructor(
    private val repository: SettingsRepository,
    sources: SourceSetup,
    // A change stays when the page closes right after the tap.
    @param:ApplicationScope private val scope: CoroutineScope,
) : ViewModel() {
    val settings: StateFlow<AppSettings?> = repository.observeSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _notices = MutableSharedFlow<UndoNotice>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val notices: SharedFlow<UndoNotice> = _notices.asSharedFlow()

    val picker = SourcePicker(sources, viewModelScope)

    private val changes = Mutex()

    fun addSources(kind: CustomProviderCategory) =
        picker.open(SourceKind.entries.filter { it.covers(kind) }, recommended = false)

    fun setSource(row: SourceRow, enabled: Boolean) = change(
        text = if (enabled) "${row.name} on" else "${row.name} off",
        undo = { write(row, !enabled) },
    ) { write(row, enabled) }

    private suspend fun write(row: SourceRow, enabled: Boolean) {
        row.option?.let { repository.setMetadataSources(setOf(it), enabled) }
        if (row.customIds.isNotEmpty()) {
            repository.updateCustomMetadataProviders { all -> all.map { if (it.id in row.customIds) it.copy(enabled = enabled) else it } }
        }
    }

    fun moveSource(kind: CustomProviderCategory, movable: List<SourceRow>, from: Int, to: Int) = launch {
        var before = EnricherBehavior()
        var after = before
        repository.updateEnricherBehavior { current ->
            before = current
            after = current.withMoved(kind, movable, from, to)
            after
        }
        if (after == before) return@launch
        notify("Order changed") {
            repository.updateEnricherBehavior {
                if (kind == CustomProviderCategory.COVERS) it.copy(coverOrder = before.coverOrder)
                else it.copy(artistImageOrder = before.artistImageOrder)
            }
        }
    }

    fun setRace(kind: CustomProviderCategory, enabled: Boolean) = launch {
        repository.updateEnricherBehavior {
            if (kind == CustomProviderCategory.COVERS) it.copy(raceCovers = enabled) else it.copy(raceArtistImages = enabled)
        }
    }

    fun useOnlineLyrics() = launch { repository.setLyricsSource(LyricsSource.PREFER_LOCAL) }

    fun addOwnSource(source: CustomMetadataProvider) = launch {
        repository.updateCustomMetadataProviders { it + source }
    }

    fun deleteOwnSource(source: CustomMetadataProvider) {
        var place = 0
        change(
            text = "${source.name} deleted",
            undo = {
                repository.updateCustomMetadataProviders { all ->
                    if (all.any { it.id == source.id }) all else all.toMutableList().apply { add(place.coerceIn(0, size), source) }
                }
            },
        ) {
            repository.updateCustomMetadataProviders { all ->
                place = all.indexOfFirst { it.id == source.id }.coerceAtLeast(0)
                all.filterNot { it.id == source.id }
            }
        }
    }

    fun setMoments(level: LookupLevel) = launch {
        var before = emptySet<EnrichmentContext>()
        repository.updateEnricherBehavior {
            before = it.contexts
            it.copy(contexts = level.contexts)
        }
        val stopsAutomatic = level == LookupLevel.ASKED && repository.observeSettings().first().autoEnrichEnabled
        if (stopsAutomatic) repository.setAutoEnrichEnabled(false)
        notify(if (stopsAutomatic) "New songs are no longer enriched by themselves either" else level.title) {
            repository.updateEnricherBehavior { it.copy(contexts = before) }
            if (stopsAutomatic) repository.setAutoEnrichEnabled(true)
        }
    }

    fun setMoment(moment: EnrichmentContext, enabled: Boolean) = launch {
        repository.updateEnricherBehavior { it.copy(contexts = if (enabled) it.contexts + moment else it.contexts - moment) }
    }

    fun undo(notice: UndoNotice) = launch { notice.undo() }

    private fun change(text: String, undo: suspend () -> Unit, action: suspend () -> Unit) = launch {
        action()
        notify(text, undo)
    }

    private fun notify(text: String, undo: suspend () -> Unit) {
        _notices.tryEmit(UndoNotice(text, undo))
    }

    /** In the order they were tapped. */
    private fun launch(action: suspend () -> Unit) {
        scope.launch { changes.withLock { action() } }
    }
}

/** How often Inami looks things up without being asked. */
internal enum class LookupLevel(val title: String, val description: String, val contexts: Set<EnrichmentContext>) {
    PLAYING(
        "While playing",
        "Also when you search, open an artist or add songs",
        EnrichmentContext.entries.toSet(),
    ),
    ADDED(
        "When songs are added",
        "Downloads and imported playlists only",
        setOf(EnrichmentContext.DOWNLOADS, EnrichmentContext.PLAYLISTS),
    ),
    ASKED(
        "Only when I ask",
        "Nothing happens until you press Enrich",
        emptySet(),
    ),
}

/** Null when the seven moments were mixed by hand. */
internal fun AppSettings.lookupLevel(): LookupLevel? = LookupLevel.entries.firstOrNull {
    it.contexts == enricherBehavior.contexts && !(it == LookupLevel.ASKED && autoEnrichEnabled)
}
