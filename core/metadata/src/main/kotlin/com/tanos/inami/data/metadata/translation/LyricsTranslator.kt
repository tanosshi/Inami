package com.tanos.inami.data.metadata.translation

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.data.metadata.sources.TranslationSource
import com.tanos.inami.data.metadata.sources.TranslationTrack
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.model.TranslationProvider
import java.util.concurrent.ConcurrentHashMap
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
    private val failureStreaks = ConcurrentHashMap<TranslationProvider, Int>()
    private val restingUntil = ConcurrentHashMap<TranslationProvider, Long>()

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
        val now = System.currentTimeMillis()
        return supervisorScope {
            providers.filterNot { (restingUntil[it] ?: 0L) > now }.map { provider ->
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
                    recordOutcome(provider, succeeded = translated != null)
                    translated?.let { Result(it, provider) }
                }
            }.awaitAll().filterNotNull().firstOrNull()
        }
    }

    suspend fun romanize(texts: List<String>, sourceLang: String): List<String>? =
        contributed[TranslationProvider.GOOGLE_GTX]?.romanize(texts, sourceLang, InamiConstants.USER_AGENT, http)?.takeIf { it.size == texts.size }

    private fun recordOutcome(provider: TranslationProvider, succeeded: Boolean) {
        if (provider !in MACHINE_PROVIDERS) return
        if (succeeded) {
            failureStreaks.remove(provider)
            return
        }
        val streak = failureStreaks.merge(provider, 1, Int::plus) ?: 1
        if (streak < FAILURES_TO_REST) return
        failureStreaks.remove(provider)
        restingUntil[provider] = System.currentTimeMillis() + REST_MS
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
private const val FAILURES_TO_REST = 3
private const val REST_MS = 15 * 60_000L
private val MACHINE_PROVIDERS = setOf(
    TranslationProvider.GOOGLE_GTX,
    TranslationProvider.GOOGLE_CLIENTS5,
    TranslationProvider.MOZHI,
)
