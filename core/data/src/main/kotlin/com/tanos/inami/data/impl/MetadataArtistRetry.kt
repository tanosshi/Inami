package com.tanos.inami.data.impl

import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import kotlinx.coroutines.CancellationException

internal suspend fun fetchMetadataWithPrimaryArtistRetry(
    input: MetadataInput,
    existing: MetadataResult?,
    onRetry: (String) -> Unit = {},
    fetch: suspend (MetadataInput, MetadataResult?) -> MetadataResult,
): MetadataResult {
    val primaryArtist = input.artist.primaryArtistForMetadataRetry()
    val canRetry = primaryArtist != input.artist.trim()

    suspend fun retry(cache: MetadataResult?): MetadataResult {
        onRetry(primaryArtist)
        val retried = fetch(input.copy(artist = primaryArtist), cache)
        return retried.copy(
            notes = (
                retried.notes +
                    "Retried failed metadata sources with primary artist $primaryArtist."
                ).distinct(),
        )
    }

    val initial = try {
        fetch(input, existing)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        if (!canRetry) throw error
        return retry(existing)
    }

    return if (canRetry && initial.sourceAttempts.any { !it.worked }) {
        retry(initial)
    } else {
        initial
    }
}

internal fun String.primaryArtistForMetadataRetry(): String {
    val trimmed = trim()
    val separator = CONTRIBUTOR_SEPARATOR.find(trimmed) ?: return trimmed
    return trimmed.substring(0, separator.range.first).trim().ifBlank { trimmed }
}

private val CONTRIBUTOR_SEPARATOR =
    Regex("""\s*(?:,|\||&|\bfeat(?:\.|\b)).*$""", RegexOption.IGNORE_CASE)
