package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.CustomProviderFields
import com.tanos.inami.model.CustomProviderHttpMethod
import com.tanos.inami.model.CustomProviderResponseFormat
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.common.unescapeHtml
import org.json.JSONArray
import org.json.JSONObject
import com.tanos.inami.data.metadata.parseJson
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class CustomProviderResult(
    val provider: CustomMetadataProvider,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val releaseDate: String? = null,
    val genres: List<String> = emptyList(),
    val artworkUrl: String? = null,
    val artistImageUrl: String? = null,
    val lyrics: String? = null,
    val comments: List<EnrichedComment> = emptyList(),
    val error: String? = null,
    /** False when the provider couldn't be reached. */
    val answered: Boolean = true,
    val responseSample: String? = null,
    val finalHost: String? = null,
) {
    val worked: Boolean
        get() = error == null && (
            listOfNotNull(
                title,
                artist,
                album,
                releaseDate,
                artworkUrl,
                artistImageUrl,
                lyrics,
            ).isNotEmpty() || genres.isNotEmpty() || comments.isNotEmpty()
        )
}

class CustomMetadataProviderFetcher(
    private val http: MetadataHttp,
) {
    fun fetch(provider: CustomMetadataProvider, input: MetadataInput): CustomProviderResult {
        val url = provider.urlTemplate.expand(input, encode = true)
        val response = runCatching {
            when (provider.method) {
                CustomProviderHttpMethod.GET -> http.getCustomProviderText(url, provider.headers)
                CustomProviderHttpMethod.POST -> http.postCustomProviderJson(
                    url = url,
                    body = provider.requestBodyTemplate.expand(input, encode = false),
                    headers = provider.headers,
                )
            }
        }.getOrElse { error ->
            return CustomProviderResult(
                provider,
                error = ProviderDiagnostics.redact(error.message ?: "Invalid provider request"),
                answered = false,
            )
        } ?: return CustomProviderResult(provider, error = "Provider request failed", answered = false)

        return when (provider.responseFormat) {
            CustomProviderResponseFormat.JSON -> fetchJson(provider, response.body)
            CustomProviderResponseFormat.HTML -> fetchHtml(provider, response.body)
            CustomProviderResponseFormat.TEXT -> fetchText(provider, response.body)
        }.copy(
            responseSample = response.body.take(MAX_RESPONSE_SAMPLE_CHARS),
            finalHost = response.finalHost,
        )
    }

    private fun fetchJson(provider: CustomMetadataProvider, response: String): CustomProviderResult {
        val json = runCatching { parseJson(response) }.getOrElse {
            return CustomProviderResult(provider, error = "Response is not valid JSON")
        }
        val root = json.atPath(provider.rootPath)
            ?: return CustomProviderResult(provider, error = "Root path did not match the JSON response")
        return resultFrom(provider) { field -> root.stringAt(provider.mapping(field)) }
            .copy(
                genres = if (provider.category == CustomProviderCategory.TAGS) {
                    root.stringsAt(provider.mapping(CustomProviderFields.GENRES))
                } else emptyList(),
                comments = if (provider.category == CustomProviderCategory.COMMENTS) {
                    root.asItems().mapNotNull { item -> jsonComment(provider, item) }
                } else emptyList(),
            )
            .withEmptyError()
    }

    private fun fetchText(provider: CustomMetadataProvider, response: String): CustomProviderResult {
        val text = response.trim().ifEmpty { return CustomProviderResult(provider, error = "The response was empty") }
        return when (provider.category) {
            CustomProviderCategory.TAGS -> CustomProviderResult(
                provider = provider,
                genres = text.split(',', ';', '\n').map(String::trim).filter(String::isNotBlank),
            )
            CustomProviderCategory.COMMENTS -> CustomProviderResult(provider, error = "Plain-text responses can't hold comments")
            else -> resultFrom(provider) { field -> text.takeIf { field == CustomProviderFields.VALUE } }
        }.withEmptyError()
    }

    private fun fetchHtml(provider: CustomMetadataProvider, response: String): CustomProviderResult {
        val roots = response.selectHtml(provider.rootPath).ifEmpty {
            return CustomProviderResult(provider, error = "The item selector did not match the HTML response")
        }
        val first = roots.first()
        return resultFrom(provider) { field -> first.extract(provider.mapping(field), provider.attribute(field)) }
            .copy(
                genres = if (provider.category == CustomProviderCategory.TAGS) {
                    first.extract(provider.mapping(CustomProviderFields.GENRES), provider.attribute(CustomProviderFields.GENRES))
                        ?.split(',', ';')
                        ?.map(String::trim)
                        ?.filter(String::isNotBlank)
                        .orEmpty()
                } else emptyList(),
                comments = if (provider.category == CustomProviderCategory.COMMENTS) {
                    roots.mapNotNull { root -> htmlComment(provider, root) }
                } else emptyList(),
            )
            .withEmptyError()
    }

    private fun resultFrom(
        provider: CustomMetadataProvider,
        value: (String) -> String?,
    ): CustomProviderResult = when (provider.category) {
            CustomProviderCategory.LYRICS -> CustomProviderResult(
                provider = provider,
                lyrics = value(CustomProviderFields.VALUE),
            )
            CustomProviderCategory.COVERS -> CustomProviderResult(
                provider = provider,
                artworkUrl = value(CustomProviderFields.VALUE),
            )
            CustomProviderCategory.ARTIST_COVERS -> CustomProviderResult(
                provider = provider,
                artistImageUrl = value(CustomProviderFields.VALUE),
            )
            CustomProviderCategory.TAGS -> CustomProviderResult(
                provider = provider,
                title = value(CustomProviderFields.TITLE),
                artist = value(CustomProviderFields.ARTIST),
                album = value(CustomProviderFields.ALBUM),
                releaseDate = value(CustomProviderFields.RELEASE_DATE),
            )
            CustomProviderCategory.COMMENTS -> CustomProviderResult(provider = provider)
        }

    private fun jsonComment(provider: CustomMetadataProvider, item: Any?): EnrichedComment? {
        val text = item.stringAt(provider.mapping(CustomProviderFields.COMMENT_TEXT)) ?: return null
        return EnrichedComment(
            provider = provider.name,
            user = item.stringAt(provider.mapping(CustomProviderFields.COMMENT_USER)).orEmpty(),
            text = text,
            profile = item.stringAt(provider.mapping(CustomProviderFields.COMMENT_PROFILE)).orEmpty(),
            date = item.stringAt(provider.mapping(CustomProviderFields.COMMENT_DATE)).orEmpty(),
            streamPositionMs = item.numberAt(provider.mapping(CustomProviderFields.COMMENT_POSITION_MS))?.toLong(),
        )
    }

    private fun htmlComment(provider: CustomMetadataProvider, item: HtmlSelection): EnrichedComment? {
        val text = item.extract(
            provider.mapping(CustomProviderFields.COMMENT_TEXT),
            provider.attribute(CustomProviderFields.COMMENT_TEXT),
        ) ?: return null
        return EnrichedComment(
            provider = provider.name,
            user = item.extract(
                provider.mapping(CustomProviderFields.COMMENT_USER),
                provider.attribute(CustomProviderFields.COMMENT_USER),
            ).orEmpty(),
            text = text,
            profile = item.extract(
                provider.mapping(CustomProviderFields.COMMENT_PROFILE),
                provider.attribute(CustomProviderFields.COMMENT_PROFILE),
            ).orEmpty(),
            date = item.extract(
                provider.mapping(CustomProviderFields.COMMENT_DATE),
                provider.attribute(CustomProviderFields.COMMENT_DATE),
            ).orEmpty(),
            streamPositionMs = item.extract(
                provider.mapping(CustomProviderFields.COMMENT_POSITION_MS),
                provider.attribute(CustomProviderFields.COMMENT_POSITION_MS),
            )?.toLongOrNull(),
        )
    }
}

private fun CustomProviderResult.withEmptyError(): CustomProviderResult =
    if (worked) this else copy(error = "The configured paths returned no usable values")

private fun CustomMetadataProvider.mapping(field: String): String = mappings[field].orEmpty()
private fun CustomMetadataProvider.attribute(field: String): String =
    mappingAttributes[field].orEmpty().ifBlank { "text" }

private fun String.expand(input: MetadataInput, encode: Boolean): String {
    fun value(raw: String): String = if (encode) {
        URLEncoder.encode(raw, StandardCharsets.UTF_8.toString())
    } else {
        raw.replace("\\", "\\\\").replace("\"", "\\\"")
    }
    return replace("{song}", value(input.title))
        .replace("{artist}", value(input.artist))
        .replace("{album}", value(input.album))
}

private fun Any?.atPath(path: String): Any? {
    if (path.isBlank()) return this
    var current = this
    path.replace("[", ".").replace("]", "")
        .split('.')
        .filter { it.isNotBlank() }
        .forEach { segment ->
            current = when (val node = current) {
                is JSONObject -> node.opt(segment).takeUnless { it == JSONObject.NULL }
                is JSONArray -> segment.toIntOrNull()?.let { index -> node.opt(index) }
                else -> null
            }
            if (current == null) return null
        }
    return current
}

private fun Any?.stringAt(path: String): String? {
    val value = atPath(path)
    return when (value) {
        null, JSONObject.NULL -> null
        is String -> value.trim().takeIf { it.isNotBlank() }
        is Number, is Boolean -> value.toString()
        else -> null
    }
}

private fun Any?.numberAt(path: String): Number? = when (val value = atPath(path)) {
    is Number -> value
    is String -> value.toDoubleOrNull()
    else -> null
}

private fun Any?.stringsAt(path: String): List<String> = when (val value = atPath(path)) {
    is JSONArray -> (0 until value.length()).mapNotNull { value.optString(it).trim().takeIf(String::isNotBlank) }
    is String -> value.split(',', ';').map(String::trim).filter(String::isNotBlank)
    else -> emptyList()
}

private fun Any?.asItems(): List<Any?> = when (this) {
    is JSONArray -> (0 until length()).map { get(it) }
    is JSONObject -> listOf(this)
    else -> emptyList()
}

private data class HtmlSelection(
    val outerHtml: String,
    val innerHtml: String,
    val openingTag: String,
) {
    fun extract(selector: String, attribute: String): String? {
        val target = if (selector.isBlank()) this else innerHtml.selectHtml(selector).firstOrNull() ?: return null
        return if (attribute.equals("text", ignoreCase = true)) {
            target.innerHtml
                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<[^>]+>"), " ")
                .unescapeHtml()
                .lineSequence()
                .map { it.replace(Regex("[ \\t]+"), " ").trim() }
                .filter(String::isNotBlank)
                .joinToString("\n")
                .takeIf(String::isNotBlank)
        } else {
            Regex("\\b${Regex.escape(attribute)}\\s*=\\s*([\"'])(.*?)\\1", RegexOption.IGNORE_CASE)
                .find(target.openingTag)
                ?.groupValues
                ?.getOrNull(2)
                ?.unescapeHtml()
                ?.trim()
                ?.takeIf(String::isNotBlank)
        }
    }
}

private fun String.selectHtml(selector: String): List<HtmlSelection> {
    if (selector.isBlank()) return listOf(HtmlSelection(this, this, ""))
    var contexts = listOf(this)
    selector.trim().split(Regex("\\s+")).forEach { token ->
        contexts = contexts.flatMap { html -> html.selectHtmlToken(token) }
        if (contexts.isEmpty()) return emptyList()
    }
    return contexts.map { html ->
        val opening = html.substringBefore('>').plus(">")
        val inner = if ('>' in html) html.substringAfter('>').substringBeforeLast("</", "") else ""
        HtmlSelection(html, inner, opening)
    }
}

private fun String.selectHtmlToken(token: String): List<String> {
    val tag = token.takeUnless { it.startsWith('.') }?.substringBefore('.')?.takeIf { it.isNotBlank() }
    val className = token.substringAfter('.', "").takeIf { '.' in token && it.isNotBlank() }
    val tagPattern = tag?.let(Regex::escape) ?: "[a-zA-Z][a-zA-Z0-9:-]*"
    val classLookahead = className?.let {
        "(?=[^>]*\\bclass\\s*=\\s*[\"'][^\"']*\\b${Regex.escape(it)}\\b[^\"']*[\"'])"
    }.orEmpty()
    val normal = Regex(
        "<($tagPattern)\\b$classLookahead[^>]*>[\\s\\S]*?</\\1\\s*>",
        setOf(RegexOption.IGNORE_CASE),
    ).findAll(this).map { it.value }.toList()
    if (normal.isNotEmpty()) return normal
    return Regex(
        "<($tagPattern)\\b$classLookahead[^>]*?/?>",
        setOf(RegexOption.IGNORE_CASE),
    ).findAll(this).map { it.value }.toList()
}

private const val MAX_RESPONSE_SAMPLE_CHARS = 12_000
