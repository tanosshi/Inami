package com.tanos.inami.feature.library.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.GenreCurator
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.feature.library.home.externalGenreId
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Genre
import com.tanos.inami.model.GenreRules
import com.tanos.inami.model.LastFmTasteTag
import com.tanos.inami.model.LastFmSurface
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

data class GenresUiState(
    val library: List<Genre> = emptyList(),
    val lastFm: List<Genre> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GenresViewModel @Inject constructor(
    musicRepository: MusicRepository,
    lastFmRepositoryProvider: Lazy<LastFmRepository>,
    settingsRepository: SettingsRepository,
    private val genreCurator: GenreCurator,
    @Dispatcher(InamiDispatcher.Default) defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {
    // Resolved off Main: creating it initialises Tink, which a startup worker may already hold.
    private val lastFmRepository =
        viewModelScope.async(defaultDispatcher, start = CoroutineStart.LAZY) { lastFmRepositoryProvider.get() }

    private val lastFmActive = combine(
        flow { emitAll(lastFmRepository.await().observeProfile()) }.map { it.isLoggedIn },
        settingsRepository.observeSettings().map {
            it.networking.lastFmTrackingEnabled && !it.networking.offlineMode && it.lastFm.shows(LastFmSurface.YOUR_TASTE)
        },
    ) { connected, enabled -> connected && enabled }
        .distinctUntilChanged()

    private val lastFmTags = lastFmActive
        .mapLatest { active -> if (active) loadTasteTags() else emptyList() }
        .onStart { emit(emptyList()) }

    val state: StateFlow<UiState<GenresUiState>> =
        combine(musicRepository.observeGenres(), lastFmTags) { genres, tags ->
            val library = genres.filter { it.name.isNotBlank() }
            val libraryKeys = library.mapTo(HashSet()) { GenreRules.key(it.name) }
            val lastFm = tags
                .filter { GenreRules.key(it.name) !in libraryKeys }
                .distinctBy { GenreRules.key(it.name) }
                .take(LAST_FM_GENRE_LIMIT)
                .map { Genre(id = externalGenreId(it.name), name = it.name, trackCount = it.trackCount) }
            if (library.isEmpty() && lastFm.isEmpty()) UiState.Empty else UiState.Content(GenresUiState(library, lastFm))
        }
            .flowOn(defaultDispatcher)
            .catch { emit(UiState.Error(it.userMessage ?: "Couldn't load genres")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    /** Last.fm tags that pass the genre rules, under their library spelling. */
    private suspend fun loadTasteTags(): List<LastFmTasteTag> = try {
        val tags = lastFmRepository.await().tasteProfile()?.tags.orEmpty()
        val accepted = genreCurator.filter(tags.map(LastFmTasteTag::name))
        val canonicalByKey = accepted.associateBy(GenreRules::key)
        tags.mapNotNull { tag -> GenreRules.canonical(tag.name)?.let(GenreRules::key)?.let(canonicalByKey::get)?.let { tag.copy(name = it) } }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }

    private companion object {
        const val LAST_FM_GENRE_LIMIT = 24
    }
}
