package com.tanos.inami.data.metadata.translation

import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.data.metadata.fetchers.MusixmatchSession
import com.tanos.inami.data.metadata.fetchers.randomBrowserUserAgent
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
class LyricsTranslator internal constructor(
    private val http: MetadataHttp,
    private val musixmatch: MusixmatchSession,
) {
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
        val ua = randomBrowserUserAgent()
        return supervisorScope {
            providers.map { provider ->
                async(Dispatchers.IO) {
                    val translated = try {
                        when (provider) {
                            TranslationProvider.GOOGLE_GTX -> translateGtx(lines, targetLang, ua)
                            TranslationProvider.GOOGLE_CLIENTS5 -> translateClients5(lines, targetLang, ua)
                            TranslationProvider.MOZHI -> translateMozhi(lines, targetLang, ua)
                            TranslationProvider.MYMEMORY -> translateMyMemory(lines, targetLang, sourceLangHint, ua)
                            TranslationProvider.MUSIXMATCH -> translateMusixmatch(lines, targetLang, track, ua)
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

    private fun translateGtx(lines: List<String>, target: String, ua: String): List<String>? {
        val batched = gtxRequest(lines.joinToString("\n"), target, ua)
            ?.let { alignTranslated(lines, it) }
        if (batched != null) {
            val isolated = mutableMapOf<String, String?>()
            return batched.mapIndexed { index, translated ->
                val original = lines[index]
                if (!shouldRetryCjkLine(original, translated)) {
                    translated
                } else {
                    if (!isolated.containsKey(original)) {
                        isolated[original] = gtxRequest(original, target, ua)?.trim()?.takeIf { it.isNotBlank() }
                    }
                    isolated[original] ?: translated
                }
            }
        }
        // Some inputs make Google merge segments; retry every non-blank line individually.
        return lines.map { line ->
            if (line.isBlank()) line else gtxRequest(line, target, ua)?.trim() ?: return null
        }
    }

    private fun shouldRetryCjkLine(original: String, translated: String): Boolean {
        if (original.trim() != translated.trim()) return false
        var index = 0
        while (index < original.length) {
            val codePoint = Character.codePointAt(original, index)
            when (Character.UnicodeScript.of(codePoint)) {
                Character.UnicodeScript.HAN,
                Character.UnicodeScript.HIRAGANA,
                Character.UnicodeScript.KATAKANA,
                Character.UnicodeScript.HANGUL -> return true
                else -> Unit
            }
            index += Character.charCount(codePoint)
        }
        return false
    }

    private fun gtxRequest(text: String, target: String, ua: String): String? {
        val url = "https://translate.googleapis.com/translate_a/single" +
            "?client=gtx&sl=auto&tl=${target.metaEncoded()}&dt=t&q=${text.metaEncoded()}"
        val body = http.getText(url, mapOf("User-Agent" to ua), TRANSLATION_CALL_TIMEOUT_MS) ?: return null
        return parseGtxResponse(body)
    }

    private fun translateClients5(lines: List<String>, target: String, ua: String): List<String>? {
        val url = "https://clients5.google.com/translate_a/t" +
            "?client=dict-chrome-ex&sl=auto&tl=${target.metaEncoded()}&q=${lines.joinToString("\n").metaEncoded()}"
        val body = http.getText(url, mapOf("User-Agent" to ua), TRANSLATION_CALL_TIMEOUT_MS) ?: return null
        val blob = parseClients5Response(body) ?: return null
        return alignTranslated(lines, blob)
    }

    private fun translateMozhi(lines: List<String>, target: String, ua: String): List<String>? {
        val url = "https://mozhi.adminforge.de/api/translate" +
            "?engine=google&from=auto&to=${target.metaEncoded()}&text=${lines.joinToString("\n").metaEncoded()}"
        val json = http.getJson(url, mapOf("User-Agent" to ua), TRANSLATION_CALL_TIMEOUT_MS) ?: return null
        val blob = parseMozhiResponse(json) ?: return null
        return alignTranslated(lines, blob)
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
                "&langpair=${source.metaEncoded()}%7C${target.metaEncoded()}"
            val json = http.getJson(url, mapOf("User-Agent" to ua), TRANSLATION_CALL_TIMEOUT_MS) ?: return null
            val blob = parseMyMemoryResponse(json) ?: return null
            translated += alignTranslated(chunk, blob) ?: return null
        }
        return translated.takeIf { it.size == lines.size }
    }

    private suspend fun translateMusixmatch(
        lines: List<String>,
        target: String,
        track: TrackContext?,
        ua: String,
    ): List<String>? {
        if (track == null || track.title.isBlank()) return null
        val token = musixmatch.token(ua) ?: return null
        val headers = musixmatch.headers(ua)
        // Resolve the track_id via the same matcher call the lyrics fetch uses.
        val matchUrl = "https://apic-desktop.musixmatch.com/ws/1.1/macro.subtitles.get" +
            "?format=json&namespace=lyrics_richsynched&subtitle_format=lrc&app_id=web-desktop-app-v1.0" +
            "&q_artist=${track.artist.metaEncoded()}&q_track=${track.title.metaEncoded()}&usertoken=$token"
        val matchJson = http.getJson(matchUrl, headers, TRANSLATION_CALL_TIMEOUT_MS) ?: return null
        val trackId = matchJson.optJSONObject("message")?.optJSONObject("body")
            ?.optJSONObject("macro_calls")?.optJSONObject("matcher.track.get")
            ?.optJSONObject("message")?.optJSONObject("body")?.optJSONObject("track")
            ?.optLong("track_id", 0L)?.takeIf { it > 0L } ?: return null
        val crowdUrl = "https://apic-desktop.musixmatch.com/ws/1.1/crowd.track.translations.get" +
            "?translation_fields_set=minimal&selected_language=${target.metaEncoded()}" +
            "&format=json&app_id=web-desktop-app-v1.0&usertoken=$token&track_id=$trackId"
        val crowdJson = http.getJson(crowdUrl, headers, TRANSLATION_CALL_TIMEOUT_MS) ?: return null
        val translations = parseMusixmatchTranslations(crowdJson)
        if (translations.isEmpty()) return null
        // Human translations are keyed by original line text; unmatched lines keep the original.
        return lines.map { line -> translations[line.trim()] ?: line }
    }
}

internal const val TRANSLATION_CALL_TIMEOUT_MS = 10_000L
