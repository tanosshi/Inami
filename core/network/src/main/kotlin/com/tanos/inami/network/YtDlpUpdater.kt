package com.tanos.inami.network

import kotlinx.coroutines.flow.StateFlow

/**
 * Lets the user move yt-dlp past the copy shipped in the app, without waiting for an app release. Only the GitHub
 * (full) build provides one; Play builds carry no yt-dlp at all.
 */
interface YtDlpUpdater {
    val state: StateFlow<YtDlpUpdateState>

    /** Reads the installed version and asks GitHub for the newest stable release. */
    suspend fun check()

    /** Downloads, verifies and installs the release [check] found. */
    suspend fun update()

    /** Drops a user-installed yt-dlp and goes back to the copy shipped in the app. */
    suspend fun restoreBundled()
}

data class YtDlpUpdateState(
    val installedVersion: String? = null,
    val bundledVersion: String? = null,
    /** The installed copy came from an update the user started, not from the app. */
    val userInstalled: Boolean = false,
    val latestVersion: String? = null,
    val phase: YtDlpUpdatePhase = YtDlpUpdatePhase.IDLE,
    /** 0..1 while downloading, null when unknown. */
    val progress: Float? = null,
    val message: String? = null,
) {
    val updateAvailable: Boolean
        get() = latestVersion != null && YtDlpVersions.isNewer(latestVersion, installedVersion)
}

enum class YtDlpUpdatePhase { IDLE, CHECKING, DOWNLOADING, VERIFYING, INSTALLING, DONE, FAILED }

/** yt-dlp versions are dates, sometimes with a build number: "2026.10.26", "2026.10.26.1". */
object YtDlpVersions {
    fun isNewer(candidate: String?, than: String?): Boolean {
        val a = parse(candidate) ?: return false
        val b = parse(than) ?: return true
        for (i in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(i) { 0 }
            val right = b.getOrElse(i) { 0 }
            if (left != right) return left > right
        }
        return false
    }

    fun parse(version: String?): List<Int>? {
        val parts = version?.trim()?.split('.')?.takeIf { it.size >= 3 } ?: return null
        return parts.map { it.toIntOrNull() ?: return null }
    }
}
