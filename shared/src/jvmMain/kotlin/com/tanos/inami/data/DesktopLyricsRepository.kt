package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.internal.LrcParser
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsSourceReport
import com.tanos.inami.model.TranslatedLyrics
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.activeTranslationProviders
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

class DesktopLyricsRepository(
    private val metadataCacheDao: MetadataCacheDao,
    private val settings: Flow<AppSettings>,
) : LyricsRepository {
    private val translator = DesktopTranslationClient()
    private val sourceReport = MutableStateFlow<LyricsSourceReport?>(null)
    override val lastSourceReport: StateFlow<LyricsSourceReport?> = sourceReport

    override fun observeLyrics(songId: Long): Flow<Lyrics> =
        combine(metadataCacheDao.observe(songId), settings) { cache, current ->
            if (current.lyricsSource == LyricsSource.NONE) Lyrics.None
            else LrcParser.parse(cache?.lyrics, process = current.processLyrics)
        }

    override suspend fun load(songId: Long, title: String, artist: String, album: String): InamiResult<Lyrics> {
        val current = settings.first()
        val lyrics = if (current.lyricsSource == LyricsSource.NONE) Lyrics.None else {
            LrcParser.parse(metadataCacheDao.get(songId)?.lyrics, process = current.processLyrics)
        }
        sourceReport.value = LyricsSourceReport(emptyList(), if (lyrics == Lyrics.None) null else "Local file", songId)
        return InamiResult.Success(lyrics)
    }

    override fun observeTranslation(songId: Long): Flow<TranslatedLyrics?> =
        metadataCacheDao.observe(songId).map { entity ->
            val raw = entity?.translatedLyrics ?: return@map null
            val language = entity.translatedLang ?: return@map null
            val provider = entity.translationProvider
                ?.let { runCatching { TranslationProvider.valueOf(it) }.getOrNull() }
                ?: return@map null
            TranslatedLyrics(LrcParser.parse(raw, process = false), language, provider)
        }

    override fun observeTargetLanguage(): Flow<String> = settings.map { it.translationTargetLanguage }

    override suspend fun translate(songId: Long, title: String, artist: String): InamiResult<TranslatedLyrics> {
        val current = settings.first()
        val target = current.translationTargetLanguage.ifBlank { "en" }
        val providers = current.activeTranslationProviders()
        if (providers.isEmpty()) return InamiResult.Error(IllegalStateException("Enable an online translation provider first."))
        val entity = metadataCacheDao.get(songId)
            ?: return InamiResult.Error(IllegalStateException("Lyrics are not cached for this song."))
        if (entity.translatedLang == target && !entity.translatedLyrics.isNullOrBlank()) {
            val provider = entity.translationProvider?.let { runCatching { TranslationProvider.valueOf(it) }.getOrNull() }
                ?: providers.first()
            return InamiResult.Success(TranslatedLyrics(LrcParser.parse(entity.translatedLyrics, false), target, provider))
        }
        val raw = entity.lyrics?.takeIf(String::isNotBlank)
            ?: return InamiResult.Error(IllegalStateException("Lyrics are not cached for this song."))
        val prepared = splitLyrics(raw)
        val result = translator.translate(prepared.map { it.second }, target, providers)
            ?: return InamiResult.Error(IllegalStateException("All configured translation providers failed."))
        val rebuilt = prepared.zip(result.lines).joinToString("\n") { (source, translated) -> source.first + translated }
        metadataCacheDao.updateLyricsTranslation(songId, rebuilt, target, result.provider.name)
        return InamiResult.Success(TranslatedLyrics(LrcParser.parse(rebuilt, false), target, result.provider))
    }

    private fun splitLyrics(raw: String): List<Pair<String, String>> = raw.lineSequence().map { line ->
        val prefix = Regex("^(?:\\[[^]]+])+\\s*").find(line)?.value.orEmpty()
        prefix to line.removePrefix(prefix)
    }.toList()
}
