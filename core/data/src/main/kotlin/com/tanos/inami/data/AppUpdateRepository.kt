package com.tanos.inami.data

sealed interface AppUpdateCheck {
    data class UpToDate(val latestVersion: String) : AppUpdateCheck

    data class Available(val version: String, val releaseUrl: String) : AppUpdateCheck

    data object NoReleases : AppUpdateCheck
}

interface AppUpdateRepository {
    suspend fun checkForUpdate(): Result<AppUpdateCheck>
}
