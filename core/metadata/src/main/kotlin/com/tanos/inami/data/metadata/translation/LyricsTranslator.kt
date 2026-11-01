package com.tanos.inami.data.metadata.translation

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.data.metadata.sources.TranslationSource
import com.tanos.inami.data.metadata.sources.TranslationTrack
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.model.TranslationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

/**
 * Translates lyric lines with every enabled provider concurrently. Results retain configured
 * priority order, so the most-preferred successful provider wins regardless of completion time.
 * Every provider must return exactly one translated line per input line.
 */
class LyricsTranslator(
    private val http: MetadataHttp,
    sources: List<TranslationSource> = emptyList(),
) {
    private val contributed = sources.associateBy { it.provider }

    data class TrackContext(val artist: String, val title: String)

    data class Result(val lines: List<String>, val provider: TranslationProvider)

    suspend fun translate(
        lines: List<String>,
        targetLang: String,
        sourceLangHint: String?,
        providers: List<TranslationProvider>,
        track: TrackContext?,
    ): Result? {
        if (lines.isEmpty() || targetLang.isBlank()) return null
        val ua = InamiConstants.USER_AGENT
        return supervisorScope {
            providers.map { provider ->
                async(Dispatchers.IO) {
                    val translated = try {
                        if (provider == TranslationProvider.MYMEMORY) {
                            translateMyMemory(lines, targetLang, sourceLangHint, ua)
                        } else {
                            contributed[provider]?.translate(
                                lines,
                                targetLang,
                                track?.let { TranslationTrack(it.artist, it.title) },
                                ua,
                                http,
                            )
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Throwable) {
                        null
                    }
                    translated?.let { Result(it, provider) }
                }
            }.awaitAll().filterNotNull().firstOrNull()
        }
    }

    private fun translateMyMemory(
        lines: List<String>,
        target: String,
        sourceLangHint: String?,
        ua: String,
    ): List<String>? {
        // MyMemory needs an explicit langpair source — skip when the script is undetected.
        val source = sourceLangHint?.takeIf { it.isNotBlank() } ?: return null
        val translated = mutableListOf<String>()
        for (chunk in chunkLinesByBytes(lines)) {
            val url = "https://api.mymemory.translated.net/get" +
                "?q=${chunk.joinToString("\n").metaEncoded()}" +
                "&langpair=${source.metaEncoded()}%7C${target.metaEncoded()}" +
                "&de=${InamiConstants.CONTACT_EMAIL.metaEncoded()}"
            val json = http.getJson(url, mapOf("User-Agent" to ua), TRANSLATION_CALL_TIMEOUT_MS) ?: return null
            val blob = parseMyMemoryResponse(json) ?: return null
            translated += alignTranslated(chunk, blob) ?: return null
        }
        return translated.takeIf { it.size == lines.size }
    }
}

internal const val TRANSLATION_CALL_TIMEOUT_MS = 10_000L
