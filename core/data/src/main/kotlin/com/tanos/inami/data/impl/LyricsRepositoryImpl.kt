package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.internal.LrcParser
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
            if (source == LyricsSource.NONE) return@runCatching Lyrics.None
            val existing = dao.get(songId)
            val song = runCatching { musicRepository.getSong(songId) }.getOrNull()
            val local = localLyricsReader.read(song?.sourceUri)?.takeIf { it.isNotBlank() }
            if (local != null) {
                persist(songId, existing, title, artist, album, local, LyricsOrigin.LOCAL, null)
                val parsedLocal = LrcParser.parse(local)
                if (
                    source == LyricsSource.LOCAL_ONLY ||
                    source == LyricsSource.PREFER_LOCAL ||
                    parsedLocal is Lyrics.Synced ||
                    parsedLocal is Lyrics.Instrumental
                ) {
                    return@runCatching parsedLocal
                }
            }
            val cached = existing?.lyrics?.takeIf {
                it.isNotBlank() && (source != LyricsSource.LOCAL_ONLY || existing.lyricsOrigin == "LOCAL")
            }
            val parsedCached = LrcParser.parse(cached)
            if (local == null && (parsedCached is Lyrics.Synced || parsedCached is Lyrics.Instrumental)) {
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

            online?.attempts?.takeIf { it.isNotEmpty() }?.let { attempts ->
                _lastSourceReport.value = LyricsSourceReport(
                    attempts = attempts.map { it.copy(matched = it.matched && it.accuracyPercent > 60) },
                    chosen = attempts.firstOrNull { it.matched && it.accuracyPercent > 60 }?.source,
                )
            }
            val onlineIsSynced = online?.lyrics?.let(LrcParser::parse) is Lyrics.Synced
            val selectedRaw = when {
                onlineIsSynced -> online?.lyrics
                !unsyncedFallback.isNullOrBlank() -> unsyncedFallback
                else -> online?.lyrics
            }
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
            for (provider in customProviders) {
                if (!provider.enabled || provider.category != CustomProviderCategory.LYRICS) continue
                customLyrics = fetcher.testCustomProvider(
                    provider,
                    MetadataInput(title = title, artist = artist, album = album),
                ).lyrics?.takeIf { it.isNotBlank() }
                if (customLyrics != null) break
            }
            builtIn ?: customLyrics?.let(::OnlineLyricsResult)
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

    private enum class LyricsOrigin { LOCAL, ONLINE }
}
