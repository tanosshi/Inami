package com.tanos.inami.data.metadata.translation

import com.tanos.inami.model.LyricLine
import org.json.JSONArray
import org.json.JSONObject

/**
 * gtx response: nested array where segment i is `[translated, original, ...]` under index 0.
 * Concatenating the translated segments reproduces the full text with newlines preserved.
 */
fun parseGtxResponse(body: String): String? {
    val root = runCatching { JSONArray(body) }.getOrNull() ?: return null
    val segments = root.optJSONArray(0) ?: return null
    val builder = StringBuilder()
    for (i in 0 until segments.length()) {
        val segment = segments.optJSONArray(i) ?: continue
        val text = segment.optString(0, "")
        if (text.isNotEmpty()) builder.append(text)
    }
    return builder.toString().takeIf { it.isNotBlank() }
}

/** How the text sounds in Latin letters, from a `dt=rm` response: `[[[null,null,null,"yozora"]],…]`. */
fun parseGtxRomanization(body: String): String? {
    val segments = runCatching { JSONArray(body) }.getOrNull()?.optJSONArray(0) ?: return null
    return (0 until segments.length())
        .mapNotNull { segments.optJSONArray(it) }
        .filter { it.length() > 3 && !it.isNull(3) }
        .joinToString("") { it.optString(3) }
        .takeIf { it.isNotBlank() }
}

/**
 * clients5 response: `["translated\ntext"]`, or with sl=auto sometimes `[["translated", "lang"]]`.
 */
fun parseClients5Response(body: String): String? {
    val root = runCatching { JSONArray(body) }.getOrNull() ?: return null
    if (root.length() == 0) return null
    root.optJSONArray(0)?.let { inner ->
        return inner.optString(0, "").takeIf { it.isNotBlank() }
    }
    return root.optString(0, "").takeIf { it.isNotBlank() }
}

fun parseMozhiResponse(json: JSONObject): String? =
    json.optString("translated-text", "").takeIf { it.isNotBlank() }

internal fun parseMyMemoryResponse(json: JSONObject): String? =
    json.optJSONObject("responseData")
        ?.optString("translatedText", "")
        ?.takeIf { it.isNotBlank() }

/**
 * Groups lines so each chunk's UTF-8 size (including the joining newlines) stays under
 * [maxBytes]. A single line exceeding the cap gets its own chunk (better one truncated
 * provider response than none).
 */
fun chunkLinesByBytes(lines: List<String>, maxBytes: Int = 450): List<List<String>> {
    val chunks = mutableListOf<List<String>>()
    var current = mutableListOf<String>()
    var currentBytes = 0
    for (line in lines) {
        val lineBytes = line.encodeToByteArray().size
        val joinerBytes = if (current.isEmpty()) 0 else 1
        if (current.isNotEmpty() && currentBytes + joinerBytes + lineBytes > maxBytes) {
            chunks += current
            current = mutableListOf()
            currentBytes = 0
        }
        current += line
        currentBytes += (if (currentBytes == 0) 0 else 1) + lineBytes
    }
    if (current.isNotEmpty()) chunks += current
    return chunks
}

/**
 * Splits a translated blob back into per-line texts; null unless the count matches the
 * original (translators occasionally merge lines — the caller then falls back per-line).
 * Trailing whitespace per line is trimmed (Mozhi inserts a space before newlines).
 */
fun alignTranslated(original: List<String>, translatedBlob: String): List<String>? {
    val translated = translatedBlob.split('\n').map { it.trim() }
    return translated.takeIf { it.size == original.size }
}

/** Rebuilds LRC text from the original timestamps and the translated line texts. */
fun rebuildLrc(lines: List<LyricLine>, translated: List<String>): String? {
    if (lines.size != translated.size) return null
    return lines.zip(translated).joinToString("\n") { (line, text) ->
        "[${formatLrcTimestamp(line.startMs)}]$text"
    }
}

internal fun formatLrcTimestamp(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val minutes = clamped / 60_000
    val seconds = (clamped % 60_000) / 1_000
    val millis = clamped % 1_000
    // Simplified formatting for multiplatform
    val minStr = minutes.toString().padStart(2, '0')
    val secStr = seconds.toString().padStart(2, '0')
    val milStr = millis.toString().padStart(3, '0')
    return "$minStr:$secStr.$milStr"
}

/**
 * Musixmatch crowd translations: `message.body.translations_list[].translation` entries
 * mapping an original line (`subtitle_matched_line` or `snippet`) to its translation
 * (`description` or `translation`). Defensive against shape variations.
 */
fun parseMusixmatchTranslations(json: JSONObject): Map<String, String> {
    val list = json.optJSONObject("message")
        ?.optJSONObject("body")
        ?.optJSONArray("translations_list")
        ?: return emptyMap()
    val result = mutableMapOf<String, String>()
    for (i in 0 until list.length()) {
        val translation = list.optJSONObject(i)?.optJSONObject("translation") ?: continue
        val source = translation.optString("subtitle_matched_line", "")
            .ifBlank { translation.optString("snippet", "") }
            .trim()
        val translated = translation.optString("description", "")
            .ifBlank { translation.optString("translation", "") }
            .trim()
        if (source.isNotEmpty() && translated.isNotEmpty()) {
            result[source] = translated
        }
    }
    return result
}
