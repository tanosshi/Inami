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
    val primaryInput = input.copy(artist = primaryArtist)
        .takeIf { primaryArtist != input.artist.trim() }
    val titleArtistInput = input.titleArtistForMetadataRetry()
    val retryNotes = mutableListOf<String>()
    var lastError: Throwable? = null

    suspend fun attempt(nextInput: MetadataInput, cache: MetadataResult?): Result<MetadataResult> =
        try {
            Result.success(fetch(nextInput, cache))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Result.failure(error)
        }

    val initialAttempt = attempt(input, existing)
    var result = initialAttempt.getOrNull()
    var enrichmentFound = result?.hasUsefulEnrichment(input) == true
    lastError = initialAttempt.exceptionOrNull()

    if (primaryInput != null && (result == null || result.sourceAttempts.any { !it.worked })) {
        onRetry(primaryInput.artist)
        val primaryAttempt = attempt(primaryInput, result ?: existing)
        primaryAttempt.getOrNull()?.let { retried ->
            val retryEnriched = retried.hasUsefulEnrichment(primaryInput)
            if (retryEnriched || !enrichmentFound) result = retried
            enrichmentFound = enrichmentFound || retryEnriched
            retryNotes += "Retried failed metadata sources with primary artist $primaryArtist."
        }
        lastError = primaryAttempt.exceptionOrNull() ?: lastError
    }

    if (titleArtistInput != null && !enrichmentFound) {
        onRetry("${titleArtistInput.artist} — ${titleArtistInput.title}")
        val titleAttempt = attempt(titleArtistInput, result ?: existing)
        titleAttempt.getOrNull()?.let { retried ->
            if (retried.hasUsefulEnrichment(titleArtistInput)) {
                result = retried
                retryNotes +=
                    "Retried empty metadata with artist ${titleArtistInput.artist} and title ${titleArtistInput.title}."
            } else if (result == null) {
                result = retried.copy(title = input.title, artist = input.artist)
            }
        }
        lastError = titleAttempt.exceptionOrNull() ?: lastError
    }

    val finalResult = result ?: throw lastError ?: IllegalStateException("Metadata fetch produced no result")
    return finalResult.copy(notes = (finalResult.notes + retryNotes).distinct())
}

internal fun String.primaryArtistForMetadataRetry(): String {
    val trimmed = trim()
    val separator = CONTRIBUTOR_SEPARATOR.find(trimmed) ?: return trimmed
    return trimmed.substring(0, separator.range.first).trim().ifBlank { trimmed }
}

internal fun MetadataInput.titleArtistForMetadataRetry(): MetadataInput? {
    val trimmedTitle = title.trim()
    val separator = TITLE_ARTIST_SEPARATOR.find(trimmedTitle) ?: return null
    val retryArtist = trimmedTitle.substring(0, separator.range.first).trim()
    val retryTitle = trimmedTitle.substring(separator.range.last + 1).trim()
    if (retryArtist.isBlank() || retryTitle.isBlank()) return null
    return copy(title = retryTitle, artist = retryArtist)
}

private fun MetadataResult.hasUsefulEnrichment(input: MetadataInput): Boolean =
    sourceAttempts.any { it.worked } ||
        sources.isNotEmpty() ||
        (album?.let { it.isNotBlank() && !it.trim().equals(input.album.trim(), ignoreCase = true) } == true) ||
        !artworkUrl.isNullOrBlank() ||
        !lyrics.isNullOrBlank() ||
        !releaseDate.isNullOrBlank() ||
        genres.isNotEmpty() ||
        !artistMbid.isNullOrBlank() ||
        !artistCountry.isNullOrBlank() ||
        listeners != null ||
        popularity != null ||
        !trackSmallInfo.isNullOrBlank() ||
        !trackBigInfo.isNullOrBlank() ||
        !artistImageUrl.isNullOrBlank() ||
        !wikidataId.isNullOrBlank() ||
        !tumblrUrl.isNullOrBlank() ||
        !bandcampUrl.isNullOrBlank() ||
        comments.isNotEmpty() ||
        commentGroups.values.any { it.isNotEmpty() } ||
        normalTrackDurationMs != null

private val CONTRIBUTOR_SEPARATOR =
    Regex("""\s*(?:,|\||&|\bfeat(?:\.|\b)).*$""", RegexOption.IGNORE_CASE)

private val TITLE_ARTIST_SEPARATOR =
    Regex("""\s+(?:-|–|—|\||:)\s+""")
