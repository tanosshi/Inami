package com.tanos.inami.feature.recap

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.RecapRepository
import com.tanos.inami.data.metadata.ArtworkColorRepository
import com.tanos.inami.feature.recap.deck.RecapDeck
import com.tanos.inami.feature.recap.deck.RecapDeckBuilder
import com.tanos.inami.feature.recap.deck.RecapFormat
import com.tanos.inami.feature.recap.ui.FallbackSeed
import com.tanos.inami.feature.recap.ui.RecapTone
import com.tanos.inami.feature.recap.ui.ToneRecipe
import com.tanos.inami.feature.recap.ui.recapTones
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.Month
import javax.inject.Inject

sealed interface RecapUiState {
    data object Loading : RecapUiState

    data object Empty : RecapUiState

    data class Failed(val year: Int?) : RecapUiState

    data class Ready(
        val deck: RecapDeck,
        val years: List<Int>,
        val tones: Map<ToneRecipe, RecapTone>,
        val startIndex: Int,
        val serial: String,
        val loadingYear: Int? = null,
    ) : RecapUiState
}

class RecapSeenStore(context: Context, name: String) {
    @Inject constructor(@ApplicationContext context: Context) : this(context, "recap")

    private val prefs by lazy { context.getSharedPreferences(name, Context.MODE_PRIVATE) }

    suspend fun seen(year: Int): Boolean = withContext(Dispatchers.IO) { prefs.getBoolean("seen_$year", false) }

    suspend fun markSeen(year: Int) = withContext(Dispatchers.IO) { prefs.edit { putBoolean("seen_$year", true) } }
}

@HiltViewModel
class RecapViewModel @Inject constructor(
    private val repository: RecapRepository,
    private val colors: ArtworkColorRepository,
    private val seenStore: RecapSeenStore,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _state = MutableStateFlow<RecapUiState>(RecapUiState.Loading)
    val state: StateFlow<RecapUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        load(savedStateHandle.get<Int>(RecapActivity.EXTRA_YEAR)?.takeIf { it > 0 }, fromStart = false)
    }

    fun retry() {
        val year = (state.value as? RecapUiState.Failed)?.year
        load(year, fromStart = false)
    }

    fun selectYear(year: Int) {
        val ready = state.value as? RecapUiState.Ready
        if (ready != null && ready.deck.story.year == year && ready.loadingYear == null) return
        if (ready != null) _state.value = ready.copy(loadingYear = year)
        load(year, fromStart = true)
    }

    fun markSeen(year: Int) {
        viewModelScope.launch { seenStore.markSeen(year) }
    }

    private fun load(requested: Int?, fromStart: Boolean) {
        loadJob?.cancel()
        if (state.value !is RecapUiState.Ready) _state.value = RecapUiState.Loading
        loadJob = viewModelScope.launch {
            _state.value = try {
                val years = repository.years()
                if (years.isEmpty()) {
                    RecapUiState.Empty
                } else {
                    val year = requested?.takeIf { it in years } ?: defaultYear(years)
                    val story = repository.story(year)
                    val deck = RecapDeckBuilder.build(story)
                    val seed = seedFor(deck)
                    val tones = withContext(Dispatchers.Default) { recapTones(seed) }
                    val start = if (!fromStart && seenStore.seen(year)) deck.chapters.lastIndex else 0
                    val totals = story.recap.totals
                    RecapUiState.Ready(deck, years, tones, start, RecapFormat.serial(year, totals.plays, story.listeningMs))
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                RecapUiState.Failed(requested)
            }
        }
    }

    private fun defaultYear(years: List<Int>): Int {
        val today = LocalDate.now()
        val previous = today.year - 1
        return if (today.month == Month.JANUARY && previous in years) previous else years.first()
    }

    private suspend fun seedFor(deck: RecapDeck): Long {
        val story = deck.story
        val candidates = listOfNotNull(
            story.topArtist?.let { story.artwork.artist(it.name) },
            story.recap.topSongs.firstOrNull()?.let { story.artwork.song(it.songId) },
        ) + story.recap.topSongs.mapNotNull { story.artwork.song(it.songId) }
        for (uri in candidates.distinct().take(SEED_ATTEMPTS)) {
            val color = runCatching { colors.colorFor(uri) }.getOrNull()
            if (color != null) return color
        }
        return FallbackSeed
    }

    private companion object {
        const val SEED_ATTEMPTS = 4
    }
}

suspend fun savePoster(context: Context, bitmap: Bitmap, year: Int): Uri = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "recap").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val file = File(dir, "inami-recap-$year.png")
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    FileProvider.getUriForFile(context, "${context.packageName}.recap.files", file)
}
