package com.tanos.inami.feature.shell.setup

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.health.SourceChoice
import com.tanos.inami.data.health.SourceSetup
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.SourceKind
import dagger.Lazy
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A kind of info Inami can look up for the songs. [tag] is how the sources that have it are marked in their list. */
internal enum class FillIn(
    @StringRes val title: Int,
    @StringRes val detail: Int,
    val icon: ImageVector,
    val kind: SourceKind,
    val tag: String,
    private val prefix: String?,
) {
    COVERS(R.string.setup_covers, R.string.setup_covers_detail, Icons.Rounded.Image, SourceKind.SONG_INFO, "Covers", "COVERS_"),
    LYRICS(R.string.setup_lyrics, R.string.setup_lyrics_detail, Icons.Rounded.Lyrics, SourceKind.LYRICS, "Lyrics", "LYRICS_"),
    ARTIST_PHOTOS(
        R.string.setup_artist_photos,
        R.string.setup_artist_photos_detail,
        Icons.Rounded.AccountCircle,
        SourceKind.SONG_INFO,
        "Artist photos",
        "ARTIST_IMAGES_",
    ),
    TAGS(R.string.setup_tags, R.string.setup_tags_detail, Icons.Rounded.Sell, SourceKind.SONG_INFO, "Tags", "TAGS_"),
    TRANSLATIONS(
        R.string.setup_translations,
        R.string.setup_translations_detail,
        Icons.Rounded.Translate,
        SourceKind.TRANSLATION,
        "Translation",
        null,
    ),
    ;

    fun covers(option: MetadataEnricherOption): Boolean = prefix != null && option.name.startsWith(prefix)

    fun isOn(settings: AppSettings): Boolean = when (this) {
        TRANSLATIONS -> settings.autoTranslateLyrics && settings.translationProvidersEnabled.isNotEmpty()
        LYRICS -> settings.lyricsSource.looksOnline && settings.metadataEnricherOptions.any(::covers)
        COVERS, ARTIST_PHOTOS, TAGS -> settings.metadataEnricherOptions.any(::covers)
    }
}

internal val LyricsSource.looksOnline: Boolean
    get() = this == LyricsSource.PREFER_ONLINE || this == LyricsSource.PREFER_LOCAL

internal data class FillInUi(
    val loading: Boolean = true,
    /** The sources a tile switches on. A kind nobody offers is missing here. */
    val offers: Map<FillIn, List<SourceChoice>> = emptyMap(),
    val adding: Set<FillIn> = emptySet(),
    val failed: Set<FillIn> = emptySet(),
)

/** The recommended sources of each kind; where none is recommended, the first that has it. */
internal fun fillInOffers(
    choices: Map<SourceKind, List<SourceChoice>>,
    tags: Map<String, List<String>>,
): Map<FillIn, List<SourceChoice>> = buildMap {
    FillIn.entries.forEach { fillIn ->
        val fitting = choices[fillIn.kind].orEmpty().filter { fillIn.tag in tags[it.id].orEmpty() }
        val offered = fitting.filter { it.recommended }.ifEmpty { fitting.take(1) }
        if (offered.isNotEmpty()) put(fillIn, offered)
    }
}

/** Switches on the sources behind the tiles of the song info page. Works on after the page is left. */
internal class SetupFillIns @Inject constructor(
    private val plugins: PluginRepository,
    private val sources: SourceSetup,
    private val settings: SettingsRepository,
    private val metadata: Lazy<MetadataRepository>,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val _ui = MutableStateFlow(FillInUi())
    val ui: StateFlow<FillInUi> = _ui.asStateFlow()

    private val jobs = HashMap<FillIn, Job>()
    private val oneAtATime = Mutex()
    private var loadJob: Job? = null
    private var changed = false

    fun load() {
        if (_ui.value.offers.isEmpty()) reload { plugins.refreshIfNeeded() }
    }

    fun retry() = reload { plugins.refresh() }

    /** Shows what is known already before [refresh] asks the server. */
    private fun reload(refresh: suspend () -> Unit) {
        if (loadJob?.isActive == true) return
        _ui.update { it.copy(loading = true) }
        loadJob = scope.launch {
            try {
                plugins.loadInstalled()
                showOffers()
                refresh()
                showOffers()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Without a list the page offers to try again.
            } finally {
                _ui.update { it.copy(loading = false) }
            }
        }
    }

    /** The latest tap wins: switching a kind off while its sources are still being added stops that. */
    fun toggle(fillIn: FillIn, on: Boolean) {
        changed = true
        val previous = jobs[fillIn]
        _ui.update { it.copy(adding = if (on) it.adding + fillIn else it.adding - fillIn, failed = it.failed - fillIn) }
        jobs[fillIn] = scope.launch {
            previous?.cancelAndJoin()
            oneAtATime.withLock {
                val done = try {
                    if (on) add(fillIn) else remove(fillIn)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
                // The tile stays busy until the settings show it as on, so it never flashes off in between.
                if (done && on) withTimeoutOrNull(SETTLE_MS) { settings.observeSettings().first(fillIn::isOn) }
                _ui.update { it.copy(adding = it.adding - fillIn, failed = if (done) it.failed else it.failed + fillIn) }
            }
        }
    }

    /** For leaving the page: what was picked is looked up by itself from now on. */
    fun finish() {
        if (!changed) return
        changed = false
        val running = jobs.values.toList()
        scope.launch {
            running.joinAll()
            val current = settings.observeSettings().first()
            val looksUp = FillIn.entries.any { it != FillIn.TRANSLATIONS && it.isOn(current) }
            settings.setAutoEnrichEnabled(looksUp)
            if (looksUp) metadata.get().enrichNewSongs()
        }
    }

    private suspend fun add(fillIn: FillIn): Boolean {
        val offered = _ui.value.offers[fillIn].orEmpty()
        if (offered.isEmpty()) return false
        val before = settings.observeSettings().first().metadataEnricherOptions
        val added = try {
            sources.enable(fillIn.kind, offered).isSuccess
        } finally {
            // Installing a source switches on everything it has, also what wasn't tapped.
            withContext(NonCancellable) {
                val unasked = settings.observeSettings().first().metadataEnricherOptions
                    .filterTo(HashSet()) { it !in before && !fillIn.covers(it) }
                if (unasked.isNotEmpty()) settings.setMetadataSources(unasked, false)
            }
        }
        if (added) {
            when (fillIn) {
                FillIn.LYRICS -> settings.setLyricsSource(LyricsSource.PREFER_ONLINE)
                FillIn.TRANSLATIONS -> settings.setAutoTranslateLyrics(true)
                FillIn.COVERS, FillIn.ARTIST_PHOTOS, FillIn.TAGS -> Unit
            }
        }
        // Two kinds can share a source; the next tile has to know that it is installed by now.
        showOffers()
        return added
    }

    private suspend fun remove(fillIn: FillIn): Boolean {
        if (fillIn == FillIn.TRANSLATIONS) {
            settings.setAutoTranslateLyrics(false)
            settings.setTranslationProvidersEnabled(emptySet())
            return true
        }
        val options = settings.observeSettings().first().metadataEnricherOptions.filterTo(HashSet(), fillIn::covers)
        if (options.isNotEmpty()) settings.setMetadataSources(options, false)
        if (fillIn == FillIn.LYRICS) settings.setLyricsSource(LyricsSource.LOCAL_ONLY)
        return true
    }

    private suspend fun showOffers() {
        val listed = plugins.catalog.value.repositories.flatMap { it.plugins }
        val offers = if (listed.isEmpty()) {
            emptyMap()
        } else {
            fillInOffers(
                choices = FillIn.entries.mapTo(LinkedHashSet()) { it.kind }.associateWith { sources.choices(it).getOrDefault(emptyList()) },
                tags = listed.associate { it.entry.id to it.entry.tags },
            )
        }
        _ui.update { it.copy(offers = offers) }
    }

    private companion object {
        const val SETTLE_MS = 2_000L
    }
}
