package com.tanos.inami.common

object InamiConstants {
    const val APP_VERSION = BuildConfig.APP_VERSION
    const val APP_VERSION_CODE = BuildConfig.APP_VERSION_CODE

    const val REPOSITORY_URL = "https://github.com/tanosshi/inami"
    /** The exact source of this release: every release is tagged `v<versionName>` on GitHub (GPL section 6). */
    const val RELEASE_SOURCE_URL = "$REPOSITORY_URL/tree/v$APP_VERSION"
    const val WEBSITE_URL = "https://inami.app"
    const val PRIVACY_POLICY_URL = "$WEBSITE_URL/privacy"

    const val CONTACT_EMAIL = "taanossh.i@gmail.com"

    /** MusicBrainz-style identity: `App/version ( contact )`. Metadata APIs rate-limit and ban spoofed browsers. */
    const val USER_AGENT = "Inami/$APP_VERSION ( $REPOSITORY_URL ; $CONTACT_EMAIL )"

    const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    const val YOUTUBE_ORIGIN = "https://www.youtube.com"

    const val DOWNLOAD_CHANNEL_ID = "inami_download"

    const val MUSICBRAINZ_MIN_INTERVAL_MS = 1_000L

    // --- Unique WorkManager work names ---
    const val WORK_ENRICHMENT = "inami_enrichment"
    const val WORK_FILE_WRITE = "inami_file_write"
    const val WORK_SCROBBLE_SYNC = "inami_scrobble_sync"
}
