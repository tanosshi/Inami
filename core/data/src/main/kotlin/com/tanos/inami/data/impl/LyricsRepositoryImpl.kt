package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.internal.LrcParser
import com.tanos.inami.model.LyricsSourceAttempt
import com.tanos.inami.model.LyricsSourceReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.fetchers.OnlineLyricsResult
import com.tanos.inami.data.scan.LocalLyricsReader
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class LyricsRepositoryImpl @Inject constructor(
    private val dao: MetadataCacheDao,
    private val fetcher: MetadataFetcher,
    private val settingsRepository: SettingsRepository,
    private val musicRepository: MusicRepository,
    private val localLyricsReader: LocalLyricsReader,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : LyricsRepository {

    private val _lastSourceReport = MutableStateFlow<LyricsSourceReport?>(null)
    override val lastSourceReport: StateFlow<LyricsSourceReport?> = _lastSourceReport.asStateFlow()

    override fun observeLyrics(songId: Long): Flow<Lyrics> =
        combine(dao.observe(songId), settingsRepository.observeSettings()) { entity, settings ->
            LrcParser.parse(entity?.lyrics, process = settings.processLyrics)
        }

    override suspend fun load(
        songId: Long,
        title: String,
        artist: String,
        album: String,
    ): InamiResult<Lyrics> = withContext(ioDispatcher) {
        runCatching {
            val settings = settingsRepository.observeSettings().first()
            val source = settings.lyricsSource
            if (source == LyricsSource.NONE) {
                publishReport(songId, emptyList(), chosen = null)
                return@runCatching Lyrics.None
            }
            val existing = dao.get(songId)
            val song = runCatching { musicRepository.getSong(songId) }.getOrNull()
            val localLyrics = localLyricsReader.read(song?.sourceUri)?.takeIf { it.text.isNotBlank() }
            val local = localLyrics?.text
            if (local != null) {
                persist(songId, existing, title, artist, album, local, LyricsOrigin.LOCAL, null)
                val parsedLocal = LrcParser.parse(local)
                if (
                    source == LyricsSource.LOCAL_ONLY ||
                    source == LyricsSource.PREFER_LOCAL ||
                    parsedLocal is Lyrics.Synced ||
                    parsedLocal is Lyrics.Instrumental
                ) {
                    publishReport(songId, localAttempts(localLyrics), chosen = localSourceLabel(localLyrics))
                    return@runCatching parsedLocal
                }
            }
            val cached = existing?.lyrics?.takeIf {
                it.isNotBlank() && (source != LyricsSource.LOCAL_ONLY || existing.lyricsOrigin == "LOCAL")
            }
            val parsedCached = LrcParser.parse(cached)
            if (local == null && (parsedCached is Lyrics.Synced || parsedCached is Lyrics.Instrumental)) {
                publishReport(
                    songId,
                    localAttempts(localLyrics) + LyricsSourceAttempt(SOURCE_CACHE, matched = true, accuracyPercent = 100),
                    chosen = SOURCE_CACHE,
                )
                return@runCatching parsedCached
            }
            val unsyncedFallback = local ?: cached

            val online = when (source) {
                LyricsSource.PREFER_ONLINE, LyricsSource.PREFER_LOCAL -> fetchOnline(
                    songId = songId,
                    title = title,
                    artist = artist,
                    album = album,
                    playbackDurationMs = song?.durationMs,
                    existing = existing,
                    options = settings.metadataEnricherOptions,
                    customProviders = settings.customMetadataProviders,
                )
                LyricsSource.LOCAL_ONLY, LyricsSource.NONE -> null
            }

            val onlineIsSynced = online?.lyrics?.let(LrcParser::parse) is Lyrics.Synced
            val selectedRaw = when {
                onlineIsSynced -> online?.lyrics
                !unsyncedFallback.isNullOrBlank() -> unsyncedFallback
                else -> online?.lyrics
            }
            val onlineAttempts = online?.attempts.orEmpty()
                .map { it.copy(matched = it.matched && it.accuracyPercent > 60) }
            val chosen = when {
                selectedRaw.isNullOrBlank() -> null
                selectedRaw == local -> localSourceLabel(localLyrics)
                selectedRaw == cached && selectedRaw != online?.lyrics -> SOURCE_CACHE
                else -> onlineAttempts.firstOrNull { it.matched }?.source
            }
            publishReport(songId, localAttempts(localLyrics) + onlineAttempts, chosen)
            if (!selectedRaw.isNullOrBlank()) {
                val selectedOrigin = if (selectedRaw == local) LyricsOrigin.LOCAL else LyricsOrigin.ONLINE
                persist(
                    songId, existing, title, artist, album, selectedRaw,
                    selectedOrigin, online?.normalTrackDurationMs,
                )
            }
            LrcParser.parse(selectedRaw)
        }.fold(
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
    ) =
        runCatching {
            val lyricsOptions = options.filterTo(mutableSetOf()) { it.name.startsWith("LYRICS_") }
            val builtIn = lyricsOptions.takeIf { it.isNotEmpty() }?.let {
                fetcher.fetchLyrics(
                    artist = artist,
                    title = title,
                    playbackDurationMs = playbackDurationMs,
                    knownNormalDurationMs = existing?.normalTrackDurationMs,
                    allowItunesDurationLookup = existing?.enriched != true,
                    onFirstResult = { first ->
                        persist(
                            songId, existing, title, artist, album, first,
                            LyricsOrigin.ONLINE, existing?.normalTrackDurationMs,
                        )
                    },
                    enabledOptions = lyricsOptions,
                )
            }
            var customLyrics: String? = null
            val customAttempts = mutableListOf<LyricsSourceAttempt>()
            for (provider in customProviders) {
                if (!provider.enabled || provider.category != CustomProviderCategory.LYRICS) continue
                customLyrics = fetcher.testCustomProvider(
                    provider,
                    MetadataInput(title = title, artist = artist, album = album),
                ).lyrics?.takeIf { it.isNotBlank() }
                customAttempts += LyricsSourceAttempt(
                    source = "${provider.name} (custom)",
                    matched = customLyrics != null,
                    accuracyPercent = if (customLyrics != null) 100 else 0,
                )
                if (customLyrics != null) break
            }
            val result = builtIn ?: customLyrics?.let(::OnlineLyricsResult)
            result?.copy(attempts = result.attempts + customAttempts)
        }.getOrNull()

    private suspend fun persist(
        songId: Long,
        existing: MetadataCacheEntity?,
        title: String,
        artist: String,
        album: String,
        raw: String,
        origin: LyricsOrigin,
        normalTrackDurationMs: Long?,
    ) {
        val current = dao.get(songId)
        if (origin == LyricsOrigin.ONLINE && current?.lyricsOrigin == LyricsOrigin.LOCAL.name) {
            val currentLyrics = LrcParser.parse(current.lyrics)
            val replacement = LrcParser.parse(raw)
            if (currentLyrics !is Lyrics.Plain || replacement !is Lyrics.Synced) return
        }
        val merged = (current ?: existing ?: MetadataCacheEntity(songId = songId)).copy(
            title = existing?.title ?: title,
            artist = existing?.artist ?: artist,
            album = existing?.album ?: album,
            lyrics = raw,
            fetchedAtEpochMs = System.currentTimeMillis(),
            enriched = current?.enriched ?: existing?.enriched ?: false,
            normalTrackDurationMs = normalTrackDurationMs ?: current?.normalTrackDurationMs,
            lyricsOrigin = origin.name,
        )
        dao.upsert(merged)
    }

    private fun publishReport(songId: Long, attempts: List<LyricsSourceAttempt>, chosen: String?) {
        _lastSourceReport.value = LyricsSourceReport(attempts = attempts, chosen = chosen, songId = songId)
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

    private enum class LyricsOrigin { LOCAL, ONLINE }

    private companion object {
        const val SOURCE_LOCAL_FILE = "Local file (.lrc/.txt)"
        const val SOURCE_EMBEDDED = "Embedded tags"
        const val SOURCE_CACHE = "Cached lyrics"
    }
}
