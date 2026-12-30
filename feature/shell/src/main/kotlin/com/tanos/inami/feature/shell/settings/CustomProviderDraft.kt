package com.tanos.inami.feature.shell.settings

import androidx.compose.runtime.saveable.Saver
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.CustomProviderFields
import com.tanos.inami.model.CustomProviderHttpMethod
import com.tanos.inami.model.CustomProviderResponseFormat

/** An own source while it is being written. Two equal drafts ask the same thing of the same address. */
internal data class ProviderDraft(
    val name: String = "",
    val category: CustomProviderCategory = CustomProviderCategory.LYRICS,
    val format: CustomProviderResponseFormat = CustomProviderResponseFormat.JSON,
    val url: String = "",
    val method: CustomProviderHttpMethod = CustomProviderHttpMethod.GET,
    val body: String = "",
    val headers: String = "",
    val rootPath: String = "",
    val mappings: Map<String, String> = emptyMap(),
    val attributes: Map<String, String> = emptyMap(),
) {
    /** What an answer holds and how it is read belong together: changing either clears the paths. */
    fun withCategory(value: CustomProviderCategory) =
        if (value == category) this else copy(category = value, rootPath = "", mappings = emptyMap(), attributes = emptyMap())

    fun withFormat(value: CustomProviderResponseFormat) =
        if (value == format) this else copy(format = value, rootPath = "", mappings = emptyMap(), attributes = emptyMap())

    fun filledFrom(preset: ProviderPreset) = copy(
        name = name.ifBlank { preset.name },
        category = preset.category,
        format = preset.responseFormat,
        url = preset.url,
        headers = preset.headers.entries.joinToString("\n") { (key, value) -> "$key: $value" },
        rootPath = preset.rootPath,
        mappings = preset.mappings,
        attributes = preset.mappingAttributes,
    )

    fun toProvider(id: String) = CustomMetadataProvider(
        id = id,
        name = name.trim(),
        category = category,
        urlTemplate = url.trim(),
        method = method,
        responseFormat = format,
        requestBodyTemplate = body,
        headers = parseHeaders(headers),
        rootPath = rootPath.trim(),
        mappings = mappings.filled(),
        mappingAttributes = attributes.filled(),
    )

    companion object {
        val Saver: Saver<ProviderDraft?, Any> = Saver(
            save = { draft ->
                draft?.run {
                    arrayListOf(
                        name, category.name, format.name, url, method.name, body, headers, rootPath,
                        HashMap(mappings), HashMap(attributes),
                    )
                } ?: arrayListOf<Any>()
            },
            restore = { saved -> (saved as List<*>).takeIf { it.isNotEmpty() }?.toDraft() },
        )

        @Suppress("UNCHECKED_CAST")
        private fun List<*>.toDraft() = ProviderDraft(
            name = this[0] as String,
            category = CustomProviderCategory.valueOf(this[1] as String),
            format = CustomProviderResponseFormat.valueOf(this[2] as String),
            url = this[3] as String,
            method = CustomProviderHttpMethod.valueOf(this[4] as String),
            body = this[5] as String,
            headers = this[6] as String,
            rootPath = this[7] as String,
            mappings = this[8] as Map<String, String>,
            attributes = this[9] as Map<String, String>,
        )
    }
}

private fun Map<String, String>.filled() = mapValues { it.value.trim() }.filterValues(String::isNotBlank)

/** What still has to be filled in before the source can be tried, or null. */
internal fun ProviderDraft.problem(): String? {
    val placeholders = listOf("{song}", "{artist}")
    val hasValue = mappings.values.any(String::isNotBlank)
    return when {
        !url.trim().startsWith("https://", ignoreCase = true) -> "The address has to start with https://"
        placeholders.none { it in url || it in body } -> "Add the song or the artist to the address, so it knows what to look for."
        format == CustomProviderResponseFormat.TEXT ->
            "Plain text can't hold comments. Pick JSON or web page.".takeIf { category == CustomProviderCategory.COMMENTS }
        format == CustomProviderResponseFormat.HTML && rootPath.isBlank() -> "Add the selector for each result."
        !hasValue && category == CustomProviderCategory.TAGS -> "Say where at least one tag is."
        !hasValue -> "Say where the ${category.label().lowercase()} are in the answer."
        else -> null
    }
}

private fun parseHeaders(value: String): Map<String, String> = value.lineSequence()
    .mapNotNull { line ->
        val separator = line.indexOf(':')
        if (separator <= 0) null else line.substring(0, separator).trim() to line.substring(separator + 1).trim()
    }
    .filter { (key, value) -> key.isNotBlank() && value.isNotBlank() }
    .toMap()

internal fun mappingFields(
    category: CustomProviderCategory,
    responseFormat: CustomProviderResponseFormat,
): List<Pair<String, String>> {
    val suffix = if (responseFormat == CustomProviderResponseFormat.HTML) "selector" else "path"
    return when (category) {
    CustomProviderCategory.LYRICS -> listOf(CustomProviderFields.VALUE to "Lyrics value $suffix")
    CustomProviderCategory.COVERS -> listOf(CustomProviderFields.VALUE to "Cover URL $suffix")
    CustomProviderCategory.ARTIST_COVERS -> listOf(CustomProviderFields.VALUE to "Artist cover URL $suffix")
    CustomProviderCategory.TAGS -> listOf(
        CustomProviderFields.TITLE to "Song title $suffix (optional)",
        CustomProviderFields.ARTIST to "Artist $suffix (optional)",
        CustomProviderFields.ALBUM to "Album $suffix (optional)",
        CustomProviderFields.RELEASE_DATE to "Release date $suffix (optional)",
        CustomProviderFields.GENRES to "Genres $suffix",
    )
    CustomProviderCategory.COMMENTS -> listOf(
        CustomProviderFields.COMMENT_USER to "Comment author $suffix (optional)",
        CustomProviderFields.COMMENT_TEXT to "Comment text $suffix",
        CustomProviderFields.COMMENT_PROFILE to "Profile URL $suffix (optional)",
        CustomProviderFields.COMMENT_DATE to "Date $suffix (optional)",
        CustomProviderFields.COMMENT_POSITION_MS to "Position in milliseconds $suffix (optional)",
    )
    }
}

internal fun CustomProviderCategory.label(): String = when (this) {
    CustomProviderCategory.LYRICS -> "Lyrics"
    CustomProviderCategory.COVERS -> "Covers"
    CustomProviderCategory.ARTIST_COVERS -> "Artist covers"
    CustomProviderCategory.TAGS -> "Tags"
    CustomProviderCategory.COMMENTS -> "Comments"
}
