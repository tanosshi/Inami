package com.tanos.inami.feature.lyrics

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.LyricsRomanizer
import com.tanos.inami.data.NoLyricsRomanizer
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RomanizedLyrics
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.translation.detectLyricsSourceLanguage
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.LyricsStyle
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.SaverTopic
import com.tanos.inami.model.activeTranslationProviders
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val lyricsRepository: LyricsRepository,
    private val playerController: PlayerController,
    private val settingsRepository: SettingsRepository,
    private val sponsorBlock: com.tanos.inami.data.SponsorBlockRepository = com.tanos.inami.data.NoSponsorBlock,
    private val telemetry: com.tanos.inami.data.TelemetryRepository = com.tanos.inami.data.NoTelemetry,
    private val romanizer: LyricsRomanizer = NoLyricsRomanizer,
) : ViewModel() {

    val sourceReport: StateFlow<com.tanos.inami.model.LyricsSourceReport?> =
        playerController.state
            .map { it.currentSong?.id }
            .distinctUntilChanged()
            .flatMapLatest { songId -> songId?.let(lyricsRepository::observeSourceReport) ?: flowOf(null) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val transient = MutableStateFlow(TransientState())
    private val syncUpgradeAttempts = BoundedSet<Long>(5)
    // Keyed by lyrics too: a synced upgrade drops the cached translation and deserves a fresh attempt.
    private val autoTranslateAttempts = BoundedSet<Pair<Long, Int>>(5)

    private val timingOffsetMs = settingsRepository.observeSettings()
        .map { it.lyricsTimingOffsetMs.toLong() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    private val skipTimeline = combine(sponsorBlock.timeline, sponsorBlock.alignsLyrics) { _, _ -> Unit }

    val positionMs: StateFlow<Long> =
        combine(playerController.positionState, timingOffsetMs, skipTimeline) { position, offset, _ ->
            lyricsTimeAt(position.positionMs, offset)
        }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val livePosition: StateFlow<com.tanos.inami.model.PlaybackPositionState> =
        combine(playerController.positionState, timingOffsetMs, skipTimeline) { position, offset, _ ->
            position.copy(positionMs = lyricsTimeAt(position.positionMs, offset))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playerController.positionState.value)

    val lyricsStyle: StateFlow<LyricsStyle> = settingsRepository.observeSettings()
        .map { it.lyricsStyle }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsStyle())

    val isAdvancing: StateFlow<Boolean> =
        playerController.state
            .map { it.isPlaying && !it.isBuffering }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val songState: StateFlow<LyricsUiState> =
        combine(
            playerController.state.distinctUntilChanged { a, b -> a.currentSong?.id == b.currentSong?.id },
            transient,
        ) { playback, transientState -> playback to transientState }
            .flatMapLatest { (playback, transientState) ->
                val song = playback.currentSong
                if (song == null) {
                    flowOf(LyricsUiState())
                } else {
                    combine(
                        lyricsRepository.observeLyrics(song.id),
                        lyricsRepository.observeTranslation(song.id),
                        lyricsRepository.observeTargetLanguage(),
                        settingsRepository.observeSettings(),
                        lyricsRepository.observeLyricsProvider(song.id),
                    ) { lyrics, translation, targetLang, settings, lyricsProvider ->
                        val providers = settings.activeTranslationProviders()
                        val activeTranslation = translation?.takeIf {
                            it.language.equals(targetLang, ignoreCase = true) &&
                                cachedTranslationUsable(it.lyrics) &&
                                translationDiffers(lyrics, it.lyrics)
                        }
                        val untranslatable = song.id in transientState.untranslatableSongIds
                        // With online lyrics preferred, unsynced lyrics wait until the synced search has finished.
                        val holdingPlain = lyrics is Lyrics.Plain &&
                            settings.lyricsSource == LyricsSource.PREFER_ONLINE &&
                            transientState.loadingSongId == song.id
                        val lyrics = if (holdingPlain) Lyrics.None else lyrics
                        LyricsUiState(
                            lyrics = lyrics,
                            songId = song.id,
                            title = song.title,
                            artist = song.artist,
                            artworkUri = song.artworkUri,
                            isPlaying = playback.isPlaying,
                            isLoading = transientState.loadingSongId == song.id,
                            errorMessage = transientState.errorForSongId
                                ?.takeIf { transientState.errorSongId == song.id },
                            translated = activeTranslation?.lyrics,
                            showTranslated = transientState.showTranslatedSongId == song.id &&
                                activeTranslation != null,
                            isTranslating = transientState.translatingSongId == song.id,
                            translateIconVisible = translateIconVisible(
                                showIconSetting = settings.showTranslateIconOnLyrics,
                                hasProviders = providers.isNotEmpty(),
                                lyrics = lyrics,
                                detectedLang = lyricsLanguageOf(lyrics),
                                targetLang = targetLang,
                                hasTranslation = activeTranslation != null,
                            ) && (activeTranslation != null || !untranslatable),
                            canAutoTranslate = !untranslatable && canAutoTranslate(
                                hasProviders = providers.isNotEmpty(),
                                lyrics = lyrics,
                                detectedLang = lyricsLanguageOf(lyrics),
                                targetLang = targetLang,
                                hasTranslation = activeTranslation != null,
                            ),
                            translationError = transientState.translationError
                                ?.takeIf { transientState.translationErrorSongId == song.id },
                            lyricsProvider = lyricsProvider,
                            translationProvider = activeTranslation?.provider?.label,
                            translatedLyricsPlace = settings.translatedLyricsPlace,
                            romanization = settings.lyricsRomanization,
                        )
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsUiState())

    private val romanized: Flow<Pair<Lyrics, RomanizedLyrics?>> = songState
        .map { it.lyrics }
        .distinctUntilChanged()
        .flatMapLatest { lyrics -> romanizer.observe(lyrics).map { lyrics to it } }
        .onStart { emit(Lyrics.None to null) }

    val uiState: StateFlow<LyricsUiState> =
        combine(songState, romanized) { state, (lyrics, letters) ->
            if (letters != null && lyrics == state.lyrics) state.copy(romanized = letters) else state
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsUiState())

    init {
        viewModelScope.launch {
            uiState.collectLatest { state ->
                val songId = state.songId
                val needsSyncedUpgrade = state.lyrics is Lyrics.None || state.lyrics is Lyrics.Plain
                if (
                    songId != null &&
                    needsSyncedUpgrade &&
                    !state.isLoading &&
                    syncUpgradeAttempts.add(songId)
                ) {
                    onLoad()
                }
            }
        }

        viewModelScope.launch {
            settingsRepository.observeSettings()
                .map { Triple(it.themeMode, it.themePresetId, it.uiPreset) }
                .distinctUntilChanged()
                .drop(1)
                .collectLatest {
                    playerController.state.value.currentSong?.id?.let(syncUpgradeAttempts::remove)
                    onLoad()
                }
        }

        viewModelScope.launch {
            combine(uiState, settingsRepository.observeSettings()) { state, settings ->
                Triple(state, settings.autoTranslateLyrics, settings.networking.holdsBack(SaverTopic.LOOKUPS))
            }.collectLatest { (state, autoTranslate, waits) ->
                val songId = state.songId ?: return@collectLatest
                if (!autoTranslate) return@collectLatest
                if (state.translated != null) {
                    // Covers cached, background auto-saved and late-finishing translations alike.
                    if (!state.showTranslated && transient.value.translationHiddenSongId != songId) {
                        transient.update { it.copy(showTranslatedSongId = songId) }
                    }
                    return@collectLatest
                }
                if (
                    !waits &&
                    state.canAutoTranslate &&
                    state.translated == null &&
                    !state.isTranslating &&
                    (state.lyrics is Lyrics.Synced || state.lyrics is Lyrics.Plain) &&
                    autoTranslateAttempts.add(songId to state.lyrics.hashCode())
                ) {
                    startTranslate(songId, state.title, state.artist, showWhenDone = true)
                }
            }
        }
    }

    /** Lyrics that were stored in an earlier session load nothing by themselves, so nobody has said yet where they are from. */
    fun onSourcesOpened() {
        val song = playerController.state.value.currentSong ?: return
        viewModelScope.launch {
            if (lyricsRepository.observeSourceReport(song.id).first() == null && isCurrentSong(song.id)) onLoad()
        }
    }

    fun onLoad() {
        val playback: PlaybackState = playerController.state.value
        val song = playback.currentSong ?: return
        transient.update { it.copy(loadingSongId = song.id, errorForSongId = null, errorSongId = null) }
        viewModelScope.launch {
            val result = lyricsRepository.load(
                songId = song.id,
                title = song.title,
                artist = song.artist,
                album = song.album,
            )
            telemetry.record("lyricsScreen", if (result is InamiResult.Error) "load:error" else "load:ok")
            transient.update { current ->
                when (result) {
                    is InamiResult.Success ->
                        current.copy(loadingSongId = null, errorForSongId = null, errorSongId = null)

                    is InamiResult.Error ->
                        current.copy(
                            loadingSongId = null,
                            errorForSongId = result.throwable.userMessage ?: "Couldn't load lyrics",
                            errorSongId = song.id,
                        )

                    InamiResult.Loading ->
                        current.copy(loadingSongId = song.id)
                }
            }
        }
    }

    /** Cycle the translate icon: show cached translation, fetch one, or return to the original. */
    fun onToggleTranslate() {
        val state = uiState.value
        val songId = state.songId ?: return
        when {
            state.isTranslating -> null
            state.showTranslated -> "translationHide"
            state.translated != null -> "translationShow"
            else -> "translationFetch"
        }?.let { telemetry.record("lyricsScreen", it) }
        when {
            state.isTranslating -> Unit
            state.showTranslated -> transient.update {
                it.copy(showTranslatedSongId = null, translationHiddenSongId = songId)
            }
            state.translated != null -> transient.update {
                it.copy(showTranslatedSongId = songId, translationHiddenSongId = null)
            }
            else -> startTranslate(songId, state.title, state.artist, showWhenDone = true)
        }
    }

    fun onTranslationErrorShown() {
        transient.update { it.copy(translationError = null, translationErrorSongId = null) }
    }

    private fun startTranslate(songId: Long, title: String, artist: String, showWhenDone: Boolean) {
        transient.update {
            it.copy(translatingSongId = songId, translationError = null, translationErrorSongId = null)
        }
        viewModelScope.launch {
            when (val result = lyricsRepository.translate(songId, title, artist)) {
                is InamiResult.Success -> {
                    val translated = lyricsRepository.observeTranslation(songId).first()?.lyrics
                    val original = lyricsRepository.observeLyrics(songId).first()
                    val proper = translated != null && cachedTranslationUsable(translated) && translationDiffers(original, translated)
                    transient.update {
                        val translatingSongId = it.translatingSongId.takeIf { id -> id != songId }
                        if (proper) {
                            it.copy(
                                translatingSongId = translatingSongId,
                                showTranslatedSongId = if (showWhenDone && isCurrentSong(songId)) songId else it.showTranslatedSongId,
                            )
                        } else {
                            // Nothing worth showing came back: hide the button for this song instead of offering it again.
                            it.copy(
                                translatingSongId = translatingSongId,
                                untranslatableSongIds = it.untranslatableSongIds + songId,
                                translationError = if (showWhenDone) "These lyrics are already in your language" else null,
                                translationErrorSongId = songId.takeIf { showWhenDone },
                            )
                        }
                    }
                }
                is InamiResult.Error -> transient.update {
                    it.copy(
                        translatingSongId = it.translatingSongId.takeIf { id -> id != songId },
                        untranslatableSongIds = it.untranslatableSongIds + songId,
                        translationError = result.throwable.userMessage ?: "No translation is available for these lyrics",
                        translationErrorSongId = songId,
                    )
                }
                InamiResult.Loading -> Unit
            }
        }
    }

    private fun isCurrentSong(songId: Long): Boolean = playerController.state.value.currentSong?.id == songId

    /** [lineMs] is in lyrics time. Keyframe seeks can land seconds early, on the line before, so this one is exact. */
    fun onSeek(lineMs: Long) {
        telemetry.record("lyricsScreen", "lineSeek")
        playerController.seekToExact(sponsorBlock.playbackPosition((lineMs - timingOffsetMs.value).coerceAtLeast(0L)))
    }

    /** Lyrics time a seek bar points at, or null while the song's length is unknown. */
    internal fun lyricsTimeAtFraction(fraction: Float): Long? =
        playerController.state.value.durationMs.takeIf { it > 0L }?.let { lyricsTimeAt((it * fraction).toLong(), timingOffsetMs.value) }

    private fun lyricsTimeAt(positionMs: Long, offsetMs: Long): Long =
        (sponsorBlock.lyricsPosition(positionMs) + offsetMs).coerceAtLeast(0L)

    fun onTogglePlayPause() {
        if (playerController.state.value.isPlaying) {
            playerController.pause()
        } else {
            playerController.play()
        }
    }

    private data class TransientState(
        val loadingSongId: Long? = null,
        val errorForSongId: String? = null,
        val errorSongId: Long? = null,
        val translatingSongId: Long? = null,
        val showTranslatedSongId: Long? = null,
        val translationHiddenSongId: Long? = null,
        val translationError: String? = null,
        val translationErrorSongId: Long? = null,
        val untranslatableSongIds: Set<Long> = emptySet(),
    )

    private class BoundedSet<T>(private val maxSize: Int) {
        private val list = java.util.Collections.synchronizedList(mutableListOf<T>())
        fun add(element: T): Boolean {
            if (element in list) return false
            list.add(element)
            if (list.size > maxSize) list.removeAt(0)
            return true
        }
        fun remove(element: T) = list.remove(element)
    }
}

/** Which language the currently shown lyrics are in, by Unicode script (null = undetected/Latin). */
internal fun lyricsLanguageOf(lyrics: Lyrics): String? = when (lyrics) {
    is Lyrics.Synced -> detectLyricsSourceLanguage(lyrics.lines.joinToString("\n") { it.text })
    is Lyrics.Plain -> detectLyricsSourceLanguage(lyrics.text)
    else -> null
}

internal fun cachedTranslationUsable(lyrics: Lyrics): Boolean = when (lyrics) {
    is Lyrics.Synced -> lyrics.lines.any { it.text.isNotBlank() }
    is Lyrics.Plain -> lyrics.text.isNotBlank()
    Lyrics.Instrumental, Lyrics.None -> false
}

/** A "translation" identical to the original (same language, provider echo) is not worth a button. */
internal fun translationDiffers(original: Lyrics, translated: Lyrics): Boolean {
    fun text(lyrics: Lyrics): String = when (lyrics) {
        is Lyrics.Synced -> lyrics.lines.joinToString("\n") { it.text }
        is Lyrics.Plain -> lyrics.text
        else -> ""
    }.lowercase().filter(Char::isLetterOrDigit)
    val before = text(original)
    val after = text(translated)
    return after.isNotEmpty() && after != before
}

/** Whether the floating translate icon should render on the lyrics container. */
internal fun translateIconVisible(
    showIconSetting: Boolean,
    hasProviders: Boolean,
    lyrics: Lyrics,
    detectedLang: String?,
    targetLang: String,
    hasTranslation: Boolean,
): Boolean {
    if (!showIconSetting) return false
    if (lyrics !is Lyrics.Synced && lyrics !is Lyrics.Plain) return false
    if (hasTranslation) return true
    return canAutoTranslate(hasProviders, lyrics, detectedLang, targetLang, hasTranslation = false)
}

/** Whether a translation is possible and appropriate for these lyrics. */
internal fun canAutoTranslate(
    hasProviders: Boolean,
    lyrics: Lyrics,
    detectedLang: String?,
    targetLang: String,
    hasTranslation: Boolean,
): Boolean {
    if (!hasProviders) return false
    if (lyrics !is Lyrics.Synced && lyrics !is Lyrics.Plain) return false

    if (hasTranslation) return true

    if (detectedLang != null && detectedLang.equals(targetLang, ignoreCase = true)) return false

    if (detectedLang == null && targetLang.equals("en", ignoreCase = true) && lyricsIsLikelyEnglish(lyrics)) return false

    return true
}

private fun lyricsIsLikelyEnglish(lyrics: Lyrics): Boolean {
    val text = when (lyrics) {
        is Lyrics.Synced -> lyrics.lines.joinToString(" ") { it.text }
        is Lyrics.Plain -> lyrics.text
        else -> ""
    }
    if (text.isBlank()) return false
    return text.all { it.code < 0x0370 }
}
