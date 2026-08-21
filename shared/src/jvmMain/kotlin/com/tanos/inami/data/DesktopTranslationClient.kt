package com.tanos.inami.data

import com.tanos.inami.model.TranslationProvider
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

internal class DesktopTranslationClient(
    private val client: OkHttpClient = OkHttpClient.Builder().callTimeout(java.time.Duration.ofSeconds(12)).build(),
) {
    data class Result(val lines: List<String>, val provider: TranslationProvider)

    suspend fun translate(
        lines: List<String>,
        target: String,
        providers: List<TranslationProvider>,
        sourceHint: String? = detectLanguage(lines.joinToString("\n")),
    ): Result? = supervisorScope {
        if (lines.isEmpty() || target.isBlank()) return@supervisorScope null
        providers.map { provider ->
            async(Dispatchers.IO) {
                try {
                    val output = when (provider) {
                        TranslationProvider.GOOGLE_GTX -> google(lines, target, "gtx")
                        TranslationProvider.GOOGLE_CLIENTS5 -> google(lines, target, "dict-chrome-ex")
                        TranslationProvider.MOZHI -> mozhi(lines, target)
                        TranslationProvider.MYMEMORY -> myMemory(lines, target, sourceHint)
                        TranslationProvider.MUSIXMATCH -> null
                    }
                    output?.takeIf { it.size == lines.size }?.let { Result(it, provider) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    null
                }
            }
        }.awaitAll().filterNotNull().firstOrNull()
    }

    private fun google(lines: List<String>, target: String, clientName: String): List<String>? {
        val joined = lines.joinToString("\n")
        val host = if (clientName == "gtx") "translate.googleapis.com/translate_a/single" else "clients5.google.com/translate_a/t"
        val query = if (clientName == "gtx") {
            "client=gtx&sl=auto&tl=${enc(target)}&dt=t&q=${enc(joined)}"
        } else {
            "client=dict-chrome-ex&sl=auto&tl=${enc(target)}&q=${enc(joined)}"
        }
        val root = getJson("https://$host?$query") ?: return null
        val translated = if (clientName == "gtx") {
            root.jsonArray.firstOrNull()?.jsonArray?.joinToString("") { segment ->
                segment.jsonArray.firstOrNull()?.jsonPrimitive?.content.orEmpty()
            }
        } else {
            root.jsonArray.firstOrNull()?.jsonPrimitive?.content
                ?: root.jsonArray.firstOrNull()?.jsonArray?.firstOrNull()?.jsonPrimitive?.content
        }
        return align(lines, translated)
    }

    private fun mozhi(lines: List<String>, target: String): List<String>? {
        val root = getJson(
            "https://mozhi.adminforge.de/api/translate?engine=google&from=auto&to=${enc(target)}&text=${enc(lines.joinToString("\n"))}",
        )?.jsonObject ?: return null
        return align(lines, root["translated-text"]?.jsonPrimitive?.content ?: root["translatedText"]?.jsonPrimitive?.content)
    }

    private fun myMemory(lines: List<String>, target: String, source: String?): List<String>? {
        if (source.isNullOrBlank()) return null
        val translated = mutableListOf<String>()
        lines.chunked(20).forEach { chunk ->
            val root = getJson(
                "https://api.mymemory.translated.net/get?q=${enc(chunk.joinToString("\n"))}&langpair=${enc(source)}%7C${enc(target)}",
            )?.jsonObject ?: return null
            val text = root["responseData"]?.jsonObject?.get("translatedText")?.jsonPrimitive?.content
            translated += align(chunk, text) ?: return null
        }
        return translated
    }

    private fun getJson(url: String) = runCatching {
        client.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build()).execute().use { response ->
            if (!response.isSuccessful) return@use null
            response.body?.string()?.let(Json::parseToJsonElement)
        }
    }.getOrNull()

    private fun align(source: List<String>, translated: String?): List<String>? {
        val output = translated?.replace("\\n", "\n")?.split('\n') ?: return null
        if (output.size == source.size) return output
        return if (source.size == 1) listOf(translated.trim()) else null
    }

    private fun enc(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)

    private fun detectLanguage(text: String): String? = when {
        text.any { it in '\u3040'..'\u30ff' } -> "ja"
        text.any { it in '\uac00'..'\ud7af' } -> "ko"
        text.any { it in '\u4e00'..'\u9fff' } -> "zh"
        text.any { it in '\u0400'..'\u04ff' } -> "ru"
        text.any(Char::isLetter) -> "en"
        else -> null
    }

    private companion object {
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/127 Safari/537.36"
    }
}
