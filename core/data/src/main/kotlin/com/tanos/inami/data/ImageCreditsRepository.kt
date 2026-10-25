package com.tanos.inami.data

/** A Wikimedia Commons photo shown in the app, with the author and licence its terms require next to it. */
data class WikimediaCredit(
    val artist: String?,
    val fileName: String,
    val author: String?,
    val license: String?,
    val licenseUrl: String?,
    val filePageUrl: String,
)

interface ImageCreditsRepository {
    /** Credits for every Wikimedia artist photo the library uses, sorted by artist. Cached for the process lifetime. */
    suspend fun wikimediaCredits(): Result<List<WikimediaCredit>>
}
