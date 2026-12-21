package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.SpotifyImportTrack

/** Rounds of re-searching songs YouTube Music refused, each after its cooldown. */
internal const val SPOTIFY_SEARCH_RETRIES = 2

private const val SPOTIFY_RETRY_MIN_MS = 15_000L
private const val SPOTIFY_RETRY_FALLBACK_MS = 30_000L
private const val SPOTIFY_RETRY_MAX_MS = 6 * 60_000L

/** Songs whose search could not run, and when YouTube Music takes searches again (null when unknown). */
internal class SpotifySearchBacklog(
    val tracks: List<SpotifyImportTrack>,
    val retryAtMillis: Long?,
)

/**
 * Spotify's stand-in for a playlist without a cover: a 2x2 of four song covers, frozen at import. Skipping it
 * lets the cover follow the playlist's own songs instead.
 */
internal fun isSpotifyMosaic(url: String): Boolean = "mosaic.scdn.co" in url

internal fun isSpotifyImage(url: String): Boolean = "scdn.co" in url || "spotifycdn.com" in url

internal fun spotifyRetryDelayMillis(retryAtMillis: Long?, nowMillis: Long): Long =
    retryAtMillis?.let { (it - nowMillis + 1_000L).coerceIn(SPOTIFY_RETRY_MIN_MS, SPOTIFY_RETRY_MAX_MS) }
        ?: SPOTIFY_RETRY_FALLBACK_MS

/** Matched-song progress is written to the link every this many songs, plus once at the end. */
internal const val SPOTIFY_LINK_SAVE_STEP = 5

/** A Spotify playlist opened again after this long is re-read for songs added since. */
internal const val SPOTIFY_REFRESH_AFTER_SEC = 6 * 60 * 60L
