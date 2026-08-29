package com.tanos.inami.common

object InamiConstants {
    const val USER_AGENT = "Inami/1.0 ( https://github.com/tanos/inami )"

    const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    const val YOUTUBE_ORIGIN = "https://www.youtube.com"

    /** Foreground-service notification channel id for the single Media3 playback service. */
    const val PLAYBACK_CHANNEL_ID = "inami_playback"

    const val DOWNLOAD_CHANNEL_ID = "inami_download"

    const val FLOATING_LYRICS_CHANNEL_ID = "inami_floating_lyrics"

    const val PLAY_COMPLETION_FRACTION = 0.5f

    const val SCROBBLE_THRESHOLD_MS = 4L * 60L * 1000L

    const val MUSICBRAINZ_MIN_INTERVAL_MS = 1_000L

    const val POSITION_TICK_MS = 500L

    // --- Unique WorkManager work names ---
    const val WORK_LIBRARY_SCAN = "inami_library_scan"
    const val WORK_ENRICHMENT = "inami_enrichment"
    const val WORK_DOWNLOAD = "inami_download"
    const val WORK_SCROBBLE_SYNC = "inami_scrobble_sync"
    const val WORK_ENGAGE_PUBLISH = "inami_engage_publish"

    const val DEEP_LINK_SCHEME = "inami"
}
