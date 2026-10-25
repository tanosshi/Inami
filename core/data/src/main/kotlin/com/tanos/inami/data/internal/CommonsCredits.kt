package com.tanos.inami.data.internal

import java.net.URLDecoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal data class CommonsFileMeta(
    val author: String?,
    val license: String?,
    val licenseUrl: String?,
    val pageUrl: String?,
)

/** Parsing for Wikimedia Commons image URLs and the `imageinfo` + `extmetadata` API answer. */
internal object CommonsCredits {
    private const val FILE_PREFIX = "File:"
    private const val FILE_PATH_MARKER = "/Special:FilePath/"
    private const val UPLOAD_MARKER = "upload.wikimedia.org/wikipedia/commons/"
    private val tags = Regex("<[^>]*>")
    private val whitespace = Regex("\\s+")

    /** Commons file name ("Foo bar.jpg") behind a stored artist image URL, or null for non-Commons URLs. */
    fun fileName(imageUrl: String): String? {
        val decoded = runCatching { URLDecoder.decode(imageUrl.substringBefore('?'), Charsets.UTF_8.name()) }
            .getOrNull() ?: return null
        val name = when {
            FILE_PATH_MARKER in decoded -> decoded.substringAfter(FILE_PATH_MARKER)
            UPLOAD_MARKER in decoded -> {
                val segments = decoded.substringAfter(UPLOAD_MARKER).split('/')
                // thumb/a/ab/Name.jpg/320px-Name.jpg keeps the original name one segment before the end.
                if (segments.firstOrNull() == "thumb") segments.getOrNull(segments.size - 2) else segments.lastOrNull()
            }
            else -> null
        }
        return name?.replace('_', ' ')?.trim()?.takeIf { it.isNotEmpty() && '/' !in it }
    }

    fun filePage(fileName: String): String =
        "https://commons.wikimedia.org/wiki/$FILE_PREFIX" + fileName.replace(' ', '_')

    fun title(fileName: String): String = FILE_PREFIX + fileName

    /** Maps each requested file name to its metadata; names Commons doesn't know are left out. */
    fun parse(body: String, requested: List<String>, json: Json): Map<String, CommonsFileMeta> {
        val query = json.parseToJsonElement(body).jsonObject["query"]?.jsonObject ?: return emptyMap()
        val normalized = (query["normalized"] as? JsonArray).orEmpty().associate { entry ->
            val pair = entry.jsonObject
            pair.string("from") to pair.string("to")
        }
        val pages = (query["pages"] as? JsonArray).orEmpty()
            .map { it.jsonObject }
            .filter { it["missing"] == null }
            .associateBy { it.string("title") }
        return requested.mapNotNull { name ->
            val requestedTitle = title(name)
            val page = pages[normalized[requestedTitle] ?: requestedTitle] ?: return@mapNotNull null
            val info = (page["imageinfo"] as? JsonArray)?.firstOrNull()?.jsonObject
            val meta = info?.get("extmetadata") as? JsonObject
            name to CommonsFileMeta(
                author = meta?.value("Artist")?.let(::plainText),
                license = meta?.value("LicenseShortName")?.let(::plainText),
                licenseUrl = meta?.value("LicenseUrl"),
                pageUrl = info?.string("descriptionurl"),
            )
        }.toMap()
    }

    /** Commons authors are HTML (often a link to the user page); keep only the readable name. */
    fun plainText(html: String): String? = html
        .replace(tags, " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
        .replace(whitespace, " ")
        .trim()
        .takeIf { it.isNotEmpty() }

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.value(key: String): String? =
        (get(key) as? JsonObject)?.get("value")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
}
