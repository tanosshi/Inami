package com.tanos.inami.data

import com.tanos.inami.model.ReleaseNotes
import kotlinx.serialization.Serializable

sealed interface AppUpdateCheck {
    data class UpToDate(val latestVersion: String) : AppUpdateCheck

    @Serializable
    data class Available(
        val version: String,
        val releaseUrl: String,
        /** Null when the release has no notes Inami can read. */
        val notes: ReleaseNotes? = null,
        /** The download for this phone's processor; null when the release has none, then [releaseUrl] is all there is. */
        val file: AppUpdateFile? = null,
    ) : AppUpdateCheck

    data object NoReleases : AppUpdateCheck
}

@Serializable
data class AppUpdateFile(val url: String, val sizeBytes: Long)

interface AppUpdateRepository {
    suspend fun checkForUpdate(): Result<AppUpdateCheck>
}

/** Numeric dotted compare; a pre-release suffix (`1.2.0-beta`) sorts before its release. */
internal fun compareVersions(left: String, right: String): Int {
    val a = left.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    val b = right.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    for (index in 0 until maxOf(a.size, b.size)) {
        val diff = a.getOrElse(index) { 0 }.compareTo(b.getOrElse(index) { 0 })
        if (diff != 0) return diff
    }
    return (right.contains('-')).compareTo(left.contains('-'))
}
