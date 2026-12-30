package com.tanos.inami.data.impl

import com.tanos.inami.common.LocalBackend
import android.content.Context
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.deviceLanguageCode
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.internal.LrcParser
import com.tanos.inami.data.internal.LyricsOrigin
import com.tanos.inami.data.internal.hasEditedLyrics
import com.tanos.inami.data.internal.resolveTargetLanguage
import com.tanos.inami.data.metadata.translation.LyricsTranslator
import com.tanos.inami.data.metadata.translation.detectLyricsLanguage
import com.tanos.inami.data.metadata.translation.isLikelyRomanizedKorean
import com.tanos.inami.data.metadata.translation.romanizedKoreanToHangul
import com.tanos.inami.data.metadata.translation.rebuildLrc
import com.tanos.inami.model.TranslatedLyrics
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.activeTranslationProviders
import dagger.hilt.android.qualifiers.ApplicationContext
import com.tanos.inami.model.LyricsSourceAttempt
import com.tanos.inami.model.LyricsSourceReport
import com.tanos.inami.model.LyricsSourceState
import com.tanos.inami.data.LyricsSourceReports
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.fetchers.OnlineLyricsResult
import com.tanos.inami.data.scan.LocalLyricsReader
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongInfoDao
import com.tanos.inami.database.SongInfoStateEntity
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsAttribution
import com.tanos.inami.model.LyricsSample
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class LyricsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: MetadataCacheDao,
    private val songInfoDao: SongInfoDao,
    private val fetcher: MetadataFetcher,
    private val settingsRepository: SettingsRepository,
    @param:LocalBackend private val musicRepository: MusicRepository,
    private val localLyricsReader: LocalLyricsReader,
    private val lyricsIndexController: LyricsIndexController,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : LyricsRepository {

    private val reports = LyricsSourceReports()

    override fun observeSourceReport(songId: Long): Flow<LyricsSourceReport?> = reports.observe(songId)

    /** Fire-and-forget scope for background auto-saved translations; survives caller cancellation. */
    private val autoSaveScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private data class LoadKey(val songId: Long, val title: String, val artist: String, val album: String)

    private val loadsInFlight = HashMap<LoadKey, Deferred<InamiResult<Lyrics>>>()

    private val matcherUpgrade = Mutex()

    @Volatile
    private var matcherUpToDate = false

    private suspend fun dropLyricsFromOlderMatcher() {
        if (matcherUpToDate) return
        matcherUpgrade.withLock {
            if (matcherUpToDate) return
            val prefs = context.getSharedPreferences(MATCHER_PREFS, Context.MODE_PRIVATE)
            if (prefs.getInt(KEY_MATCHER_VERSION, 0) < LYRICS_MATCHER_VERSION) {
                val songIds = dao.songIdsWithOnlineLyrics()
                songInfoDao.forgetOnlineLyrics()
                dao.clearOnlineLyrics()
                prefs.edit().putInt(KEY_MATCHER_VERSION, LYRICS_MATCHER_VERSION).apply()
                autoSaveScope.launch { runCatching { lyricsIndexController.onLyricsChanged(songIds) } }
            }
            matcherUpToDate = true
        }
    }

    override fun observeLyrics(songId: Long): Flow<Lyrics> =
        combine(
            dao.observe(songId),
            settingsRepository.observeSettings(),
            musicRepository.observeSong(songId),
        ) { entity, settings, song ->
            LrcParser.parse(
                entity?.lyrics,
                // Clean-up is for lyrics from elsewhere; what someone wrote themselves is shown as written.
                process = settings.processLyrics && entity?.hasEditedLyrics != true,
                title = song?.title ?: entity?.title,
                artist = song?.artist ?: entity?.artist,
                wordTiming = settings.wordSyncedLyrics,
                predictWords = settings.predictiveWordLyrics,
            )
        }

    override fun observeTranslation(songId: Long): Flow<TranslatedLyrics?> =
        combine(
            dao.observe(songId),
            settingsRepository.observeSettings()
                .map { it.wordSyncedLyrics && it.predictiveWordLyrics }
                .distinctUntilChanged(),
        ) { entity, estimateWords ->
            val text = entity?.translatedLyrics?.takeIf { it.isNotBlank() } ?: return@combine null
            val provider = entity.translationProvider
                ?.let { name -> runCatching { TranslationProvider.valueOf(name) }.getOrNull() }
                ?: return@combine null
            TranslatedLyrics(
                // A translation only has line times, so its words can only be estimated.
                lyrics = LrcParser.parse(text, process = false, wordTiming = estimateWords, predictWords = estimateWords),
                language = entity.translatedLang.orEmpty(),
                provider = provider,
            )
        }

    override fun observeLyricsProvider(songId: Long): Flow<String?> =
        dao.observe(songId)
            .map { entity -> entity?.lyricsProvider?.takeIf { entity.lyricsOrigin == LyricsOrigin.ONLINE.name } }
            .distinctUntilChanged()

    override suspend fun randomSyncedSample(minLines: Int): LyricsSample? = withContext(ioDispatcher) {
        val process = settingsRepository.observeSettings().first().processLyrics
        // Clean-up can drop lines, so a few candidates are read before giving up.
        dao.randomTimedLyrics(minLines, SAMPLE_CANDIDATES).firstNotNullOfOrNull { row ->
            val parsed = LrcParser.parse(row.lyrics, process = process, title = row.title, artist = row.artist)
            (parsed as? Lyrics.Synced)?.lines?.filter { it.text.isNotBlank() }?.takeIf { it.size >= minLines }
                ?.let { LyricsSample(row.songId, row.title, row.artist, row.album, it) }
        }
    }

    override fun observeTargetLanguage(): Flow<String> =
        settingsRepository.observeSettings().map {
            resolveTargetLanguage(it.translationTargetLanguage, deviceLanguageCode(context))
        }

    override suspend fun translate(
        songId: Long,
        title: String,
        artist: String,
    ): InamiResult<TranslatedLyrics> = withContext(ioDispatcher) {
        val first = translateOnce(songId, title, artist)
        if ((first as? InamiResult.Error)?.throwable is LyricsReplacedException) {
            translateOnce(songId, title, artist)
        } else {
            first
        }
    }

    private suspend fun translateOnce(
        songId: Long,
        title: String,
        artist: String,
    ): InamiResult<TranslatedLyrics> = withContext(ioDispatcher) {
        runCatching {
            val entity = dao.get(songId)
            val raw = entity?.lyrics?.takeIf { it.isNotBlank() }
                ?: error("No lyrics to translate yet")
            val settings = settingsRepository.observeSettings().first()
            val target = resolveTargetLanguage(settings.translationTargetLanguage, deviceLanguageCode(context))
            val providers = settings.activeTranslationProviders()
            if (providers.isEmpty()) error("Turn on a translation engine in Settings › Lyrics › Translation")

            // Cached hit for the same target language.
            if (
                entity.translatedLang == target &&
                !entity.translatedLyrics.isNullOrBlank() &&
                !isEcho(raw, entity.translatedLyrics.orEmpty())
            ) {
                val cachedProvider = entity.translationProvider
                    ?.let { name -> runCatching { TranslationProvider.valueOf(name) }.getOrNull() }
                if (cachedProvider != null) {
                    return@runCatching TranslatedLyrics(
                        lyrics = LrcParser.parse(entity.translatedLyrics, process = false),
                        language = target,
                        provider = cachedProvider,
                    )
                }
            }

            val parsed = LrcParser.parse(raw, process = settings.processLyrics, title = title, artist = artist)
            val words = LyricsAttribution.strip(raw)
            val scriptLanguage = detectLyricsLanguage(words)
            val detected = scriptLanguage ?: "ko".takeIf { isLikelyRomanizedKorean(words) }
            if (detected != null && detected == target) error("Lyrics are already in $target")
            val lines = when (parsed) {
                is Lyrics.Synced -> parsed.lines.map { it.text }
                is Lyrics.Plain -> parsed.text.split('\n')
                else -> error("Nothing to translate")
            }
            val romanized = scriptLanguage == null && detected == "ko"
            val requestLines = if (romanized) lines.map(::romanizedKoreanToHangul) else lines
            val result = fetcher.translateLyrics(
                lines = requestLines,
                targetLang = target,
                sourceLangHint = detected,
                providers = providers,
                track = LyricsTranslator.TrackContext(artist, title)
                    .takeIf { TranslationProvider.MUSIXMATCH in providers },
            ) ?: error("No translation provider succeeded")
            if (isEcho(requestLines.joinToString("\n"), result.lines.joinToString("\n"))) {
                error("No translation is available for these lyrics")
            }

            val rebuilt = when (parsed) {
                is Lyrics.Synced -> rebuildLrc(parsed.lines, result.lines)
                    ?: error("Translated line count mismatch")
                else -> result.lines.joinToString("\n")
            }
            val latest = dao.get(songId) ?: entity
            // A synced upgrade landed mid-request; these lines no longer match what's on screen.
            if (latest.lyrics != raw) throw LyricsReplacedException()
            dao.upsert(
                latest.copy(
                    translatedLyrics = rebuilt,
                    translatedLang = target,
                    translationProvider = result.provider.name,
                ),
            )
            TranslatedLyrics(
                lyrics = LrcParser.parse(rebuilt, process = false),
                language = target,
                provider = result.provider,
            )
        }.fold(
            onSuccess = { InamiResult.Success(it) },
            onFailure = { InamiResult.Error(it) },
        )
    }

    /** The lyrics page, the floating window, widgets and stream preloading all ask for the same song at once; one search answers all. */
    override suspend fun load(
        songId: Long,
        title: String,
        artist: String,
        album: String,
    ): InamiResult<Lyrics> {
        val key = LoadKey(songId, title, artist, album)
        val shared = synchronized(loadsInFlight) {
            loadsInFlight[key] ?: autoSaveScope.async(start = CoroutineStart.LAZY) { loadOnce(songId, title, artist, album) }
                .also { started ->
                    loadsInFlight[key] = started
                    started.invokeOnCompletion { synchronized(loadsInFlight) { loadsInFlight.remove(key) } }
                }
        }
        return shared.await()
    }

    private suspend fun loadOnce(
        songId: Long,
        title: String,
        artist: String,
        album: String,
    ): InamiResult<Lyrics> = withContext(ioDispatcher) {
        reports.started(songId)
        runCatching {
            val settings = settingsRepository.observeSettings().first()
            val source = settings.lyricsSource
            if (source == LyricsSource.NONE) {
                publishReport(songId, emptyList(), chosen = null)
                return@runCatching Lyrics.None
            }
            dropLyricsFromOlderMatcher()
            val lookUpOnline = settings.enricherBehavior.allows(com.tanos.inami.model.EnrichmentContext.LYRICS)
            val existing = dao.get(songId)
            if (existing?.hasEditedLyrics == true) {
                publishReport(
                    songId,
                    listOf(LyricsSourceAttempt(SOURCE_EDITED, matched = true, accuracyPercent = 100)),
                    chosen = SOURCE_EDITED,
                )
                maybeAutoSaveTranslation(songId, title, artist, settings)
                return@runCatching LrcParser.parse(existing.lyrics, process = false)
            }
            val song = runCatching { musicRepository.getSong(songId) }.getOrNull()
            val localLyrics = localLyricsReader.read(
                sourceUri = song?.sourceUri,
                title = song?.title ?: title,
                artist = song?.artist ?: artist,
                looseMatch = settings.lyricsLooseFileMatching,
            )?.takeIf { it.text.isNotBlank() }
            val local = localLyrics?.text
            if (local != null) {
                persist(songId, existing, title, artist, album, local, LyricsOrigin.LOCAL, null)
                val parsedLocal = LrcParser.parse(local)
                val upgradePlain = parsedLocal is Lyrics.Plain && lookUpOnline
                if (
                    source == LyricsSource.LOCAL_ONLY ||
                    (source == LyricsSource.PREFER_LOCAL && !upgradePlain) ||
                    parsedLocal is Lyrics.Synced ||
                    parsedLocal is Lyrics.Instrumental
                ) {
                    publishReport(songId, localAttempts(localLyrics), chosen = localSourceLabel(localLyrics))
                    maybeAutoSaveTranslation(songId, title, artist, settings)
                    return@runCatching parsedLocal
                }
            }
            // A search that recently found nothing better, with every source answering, is not repeated on each play.
            val missSignature = lyricsMissSignature(title, artist, song?.durationMs, settings)
            val missedRecently = existing?.lyricsMissSignature == missSignature &&
                existing.lyricsMissAtEpochMs?.let { System.currentTimeMillis() - it in 0 until LYRICS_MISS_TTL_MS } == true
            // Lyrics timed past the end of the song are a last resort, kept only until the next search is due.
            val cached = existing?.lyrics?.takeIf {
                it.isNotBlank() && (source != LyricsSource.LOCAL_ONLY || existing.lyricsOrigin == "LOCAL") &&
                    (existing.lyricsOrigin != "ONLINE" || missedRecently || fetcher.lyricsFitTrack(it, song?.durationMs))
            }
            val parsedCached = LrcParser.parse(cached)
            if (local == null && (parsedCached is Lyrics.Synced || parsedCached is Lyrics.Instrumental)) {
                publishReport(
                    songId,
                    localAttempts(localLyrics) + LyricsSourceAttempt(SOURCE_CACHE, matched = true, accuracyPercent = 100),
                    chosen = SOURCE_CACHE,
                )
                maybeAutoSaveTranslation(songId, title, artist, settings)
                return@runCatching parsedCached
            }
            val unsyncedFallback = local ?: cached

            val lookup = when (source) {
                LyricsSource.PREFER_ONLINE, LyricsSource.PREFER_LOCAL -> if (!lookUpOnline || missedRecently) null else fetchOnline(
                    songId = songId,
                    title = title,
                    artist = artist,
                    album = album,
                    playbackDurationMs = song?.durationMs,
                    existing = existing,
                    options = settings.metadataEnricherOptions,
                    customProviders = settings.customMetadataProviders,
                    onAttempts = { online ->
                        reports.publish(
                            songId,
                            LyricsSourceReport(
                                attempts = localAttempts(localLyrics) + online,
                                chosen = online.firstOrNull { it.matched }?.source
                                    ?: localSourceLabel(localLyrics)
                                    ?: SOURCE_CACHE.takeIf { cached != null },
                                searching = true,
                            ),
                        )
                    },
                )
                LyricsSource.LOCAL_ONLY, LyricsSource.NONE -> null
            }
            val online = lookup?.result

            val onlineIsSynced = online?.lyrics?.let(LrcParser::parse) is Lyrics.Synced
            val onlineFits = onlineIsSynced && online?.lyrics?.let { fetcher.lyricsFitTrack(it, song?.durationMs) } == true
            val selectedRaw = when {
                onlineFits -> online?.lyrics
                !unsyncedFallback.isNullOrBlank() -> unsyncedFallback
                else -> online?.lyrics
            }
            val onlineAttempts = lookup?.attempts.orEmpty()
                .map { it.copy(matched = it.matched && it.accuracyPercent > 60) }
            val chosen = when {
                selectedRaw.isNullOrBlank() -> null
                selectedRaw == local -> localSourceLabel(localLyrics)
                selectedRaw == cached && selectedRaw != online?.lyrics -> SOURCE_CACHE
                else -> onlineAttempts.firstOrNull { it.matched }?.source
            }
            val missAttempt = LyricsSourceAttempt(
                SOURCE_ONLINE, matched = false, accuracyPercent = 0, state = LyricsSourceState.ASKED_RECENTLY,
            )
                .takeIf { missedRecently && lookUpOnline && source != LyricsSource.LOCAL_ONLY }
            publishReport(songId, localAttempts(localLyrics) + onlineAttempts + listOfNotNull(missAttempt), chosen)
            if (!selectedRaw.isNullOrBlank()) {
                val selectedOrigin = if (selectedRaw == local) LyricsOrigin.LOCAL else LyricsOrigin.ONLINE
                persist(
                    songId, existing, title, artist, album, selectedRaw,
                    selectedOrigin, online?.normalTrackDurationMs,
                    provider = chosen.takeIf { selectedOrigin == LyricsOrigin.ONLINE && it != SOURCE_CACHE },
                )
                maybeAutoSaveTranslation(songId, title, artist, settings)
            }
            if (lookup != null && lookup.conclusive && !onlineFits) {
                rememberLyricsMiss(songId, title, artist, album, missSignature)
            }
            LrcParser.parse(selectedRaw)
        }.also { reports.finished(songId) }.fold(
            onSuccess = { InamiResult.Success(it) },
            onFailure = { InamiResult.Error(it) },
        )
    }

    private suspend fun fetchOnline(
        songId: Long,
        title: String,
        artist: String,
        album: String,
        playbackDurationMs: Long?,
        existing: MetadataCacheEntity?,
        options: Set<MetadataEnricherOption>,
        customProviders: List<CustomMetadataProvider>,
        onAttempts: (List<LyricsSourceAttempt>) -> Unit,
    ): OnlineLookup? =
        runCatching {
            val lyricsOptions = options.filterTo(mutableSetOf()) { it.name.startsWith("LYRICS_") }
            val builtInLookup = lyricsOptions.takeIf { it.isNotEmpty() }?.let {
                fetcher.lookUpLyrics(
                    artist = artist,
                    title = title,
                    playbackDurationMs = playbackDurationMs,
                    knownNormalDurationMs = existing?.normalTrackDurationMs,
                    allowItunesDurationLookup = existing?.enriched != true,
                    onLyricsUpdate = { first ->
                        persist(
                            songId, existing, title, artist, album, first,
                            LyricsOrigin.ONLINE, existing?.normalTrackDurationMs,
                        )
                    },
                    enabledOptions = lyricsOptions,
                    onAttempts = onAttempts,
                )
            }
            val builtIn = builtInLookup?.result
            var conclusive = builtInLookup?.conclusive ?: true
            val builtInAttempts = builtInLookup?.attempts.orEmpty()
            var customLyrics: String? = null
            val customAttempts = mutableListOf<LyricsSourceAttempt>()
            for (provider in customProviders) {
                if (!provider.enabled || provider.category != CustomProviderCategory.LYRICS) continue
                val label = "${provider.name} (custom)"
                onAttempts(
                    builtInAttempts + customAttempts +
                        LyricsSourceAttempt(label, matched = false, accuracyPercent = 0, state = LyricsSourceState.CHECKING),
                )
                val custom = fetcher.testCustomProvider(
                    provider,
                    MetadataInput(title = title, artist = artist, album = album),
                )
                if (custom.error != null) conclusive = false
                customLyrics = custom.lyrics?.takeIf { it.isNotBlank() && fetcher.lyricsFitTrack(it, playbackDurationMs) }
                customAttempts += LyricsSourceAttempt(
                    source = label,
                    matched = customLyrics != null,
                    accuracyPercent = if (customLyrics != null) 100 else 0,
                    state = if (custom.error != null) LyricsSourceState.NO_ANSWER else LyricsSourceState.CHECKED,
                )
                if (customLyrics != null) break
            }
            val result = builtIn ?: customLyrics?.let(::OnlineLyricsResult)
            OnlineLookup(result, conclusive, builtInAttempts + customAttempts)
        }.getOrNull()

    private suspend fun rememberLyricsMiss(songId: Long, title: String, artist: String, album: String, signature: String) {
        val current = dao.get(songId)
        dao.upsert(
            (current ?: MetadataCacheEntity(songId = songId, title = title, artist = artist, album = album, enriched = false))
                .copy(lyricsMissAtEpochMs = System.currentTimeMillis(), lyricsMissSignature = signature),
        )
    }

    private fun lyricsMissSignature(title: String, artist: String, durationMs: Long?, settings: AppSettings): String {
        val sources = settings.metadataEnricherOptions.filter { it.name.startsWith("LYRICS_") }.map { it.name } +
            settings.customMetadataProviders.filter { it.enabled && it.category == CustomProviderCategory.LYRICS }
                .map { "custom:${it.id}" }
        return listOf(
            MISS_LOOKUP_VERSION,
            artist.trim().lowercase(),
            title.trim().lowercase(),
            ((durationMs ?: 0L) / 1_000L).toString(),
            sources.sorted().joinToString(","),
        ).joinToString("|")
    }

    private data class OnlineLookup(
        val result: OnlineLyricsResult?,
        val conclusive: Boolean,
        val attempts: List<LyricsSourceAttempt>,
    )

    private suspend fun persist(
        songId: Long,
        existing: MetadataCacheEntity?,
        title: String,
        artist: String,
        album: String,
        raw: String,
        origin: LyricsOrigin,
        normalTrackDurationMs: Long?,
        provider: String? = null,
    ) {
        val current = dao.get(songId)
        // The person may have saved their own version while this search was still running.
        if (current?.hasEditedLyrics == true) return
        if (origin == LyricsOrigin.ONLINE && current?.lyricsOrigin == LyricsOrigin.LOCAL.name) {
            val currentLyrics = LrcParser.parse(current.lyrics)
            val replacement = LrcParser.parse(raw)
            if (currentLyrics !is Lyrics.Plain || replacement !is Lyrics.Synced) return
        }
        // A cached translation belongs to the previous lyrics text — clear it when they change.
        val lyricsChanged = raw != (current ?: existing)?.lyrics
        val base = current ?: existing ?: MetadataCacheEntity(songId = songId)
        val merged = base.copy(
            title = existing?.title ?: title,
            artist = existing?.artist ?: artist,
            album = existing?.album ?: album,
            lyrics = raw,
            fetchedAtEpochMs = System.currentTimeMillis(),
            enriched = current?.enriched ?: existing?.enriched ?: false,
            normalTrackDurationMs = normalTrackDurationMs ?: current?.normalTrackDurationMs,
            lyricsOrigin = origin.name,
            translatedLyrics = if (lyricsChanged) null else (current ?: existing)?.translatedLyrics,
            translatedLang = if (lyricsChanged) null else (current ?: existing)?.translatedLang,
            translationProvider = if (lyricsChanged) null else (current ?: existing)?.translationProvider,
            lyricsMissAtEpochMs = base.lyricsMissAtEpochMs.takeUnless { lyricsChanged },
            lyricsMissSignature = base.lyricsMissSignature.takeUnless { lyricsChanged },
            lyricsProvider = when {
                origin == LyricsOrigin.LOCAL -> null
                provider != null -> provider
                lyricsChanged -> null
                else -> base.lyricsProvider
            },
        )
        dao.upsert(merged)
        if (raw.isNotBlank()) {
            songInfoDao.upsert(
                listOf(
                    SongInfoStateEntity(
                        songId = songId,
                        kind = CustomProviderCategory.LYRICS.name,
                        state = SongInfoStateEntity.FOUND,
                        lastTriedAtEpochMs = merged.fetchedAtEpochMs,
                    ),
                ),
            )
        }
        if (lyricsChanged) {
            autoSaveScope.launch {
                runCatching { lyricsIndexController.onLyricsChanged(songId) }
            }
        }
    }

    /**
     * "Auto save translations": translate freshly loaded lyrics in the background so the cache
     * is warm before the user ever opens them. [translate] already short-circuits on a cached
     * hit for the current target language, so this never repeats provider requests.
     */
    private fun maybeAutoSaveTranslation(songId: Long, title: String, artist: String, settings: AppSettings) {
        if (!settings.autoSaveTranslations || !settings.networking.looksUpByItself) return
        val providers = settings.activeTranslationProviders()
        if (providers.isEmpty()) return
        autoSaveScope.launch {
            val target = resolveTargetLanguage(settings.translationTargetLanguage, deviceLanguageCode(context))
            val entity = dao.get(songId)
            if (entity?.translatedLang == target && !entity.translatedLyrics.isNullOrBlank()) return@launch
            translate(songId, title, artist)
        }
    }

    /** Providers that misread the source language hand the original back unchanged. */
    private fun isEcho(original: String, translated: String): Boolean {
        fun letters(text: String) = text.replace(LRC_TAG, "").lowercase().filter(Char::isLetterOrDigit)
        return letters(original) == letters(translated)
    }

    private fun publishReport(songId: Long, attempts: List<LyricsSourceAttempt>, chosen: String?) {
        reports.publish(songId, LyricsSourceReport(attempts, chosen))
    }

    /** The two local lookups are always tried first; render them as report rows. */
    private fun localAttempts(local: LocalLyricsReader.LocalLyrics?): List<LyricsSourceAttempt> = listOf(
        LyricsSourceAttempt(
            source = SOURCE_LOCAL_FILE,
            matched = local?.origin == LocalLyricsReader.LocalLyrics.Origin.SIDECAR,
            accuracyPercent = if (local?.origin == LocalLyricsReader.LocalLyrics.Origin.SIDECAR) 100 else 0,
        ),
        LyricsSourceAttempt(
            source = SOURCE_EMBEDDED,
            matched = local?.origin == LocalLyricsReader.LocalLyrics.Origin.EMBEDDED,
            accuracyPercent = if (local?.origin == LocalLyricsReader.LocalLyrics.Origin.EMBEDDED) 100 else 0,
        ),
    )

    private fun localSourceLabel(local: LocalLyricsReader.LocalLyrics?): String? = when (local?.origin) {
        LocalLyricsReader.LocalLyrics.Origin.SIDECAR -> SOURCE_LOCAL_FILE
        LocalLyricsReader.LocalLyrics.Origin.EMBEDDED -> SOURCE_EMBEDDED
        null -> null
    }

    private class LyricsReplacedException : IllegalStateException("Lyrics changed while translating")

    private companion object {
        const val SOURCE_LOCAL_FILE = "Lyrics file next to the song"
        const val SOURCE_EMBEDDED = "Inside the song file"
        const val SOURCE_EDITED = "Edited by you"
        const val SOURCE_CACHE = "Saved earlier"
        const val SOURCE_ONLINE = "Online sources"
        const val LYRICS_MISS_TTL_MS = 3L * 24 * 60 * 60_000L

        /** Raise when a lookup learns to find more, so songs it missed before are asked again at once. */
        const val MISS_LOOKUP_VERSION = "2"
        const val SAMPLE_CANDIDATES = 5
        const val MATCHER_PREFS = "lyrics_matcher"
        const val KEY_MATCHER_VERSION = "online_lyrics_matcher_version"

        const val LYRICS_MATCHER_VERSION = 2
        val LRC_TAG = Regex("\\[[^]]*]")
    }
}
