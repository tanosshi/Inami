package com.tanos.inami.data.impl

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.AppUpdateRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
internal class AppUpdateRepositoryImpl @Inject constructor(
    private val okHttpClient: OkHttpClient,
) : AppUpdateRepository {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun checkForUpdate(): Result<AppUpdateCheck> = runCatching {
        val request = Request.Builder()
            .url(LATEST_RELEASE_URL)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
            .header("User-Agent", InamiConstants.USER_AGENT)
            .build()
        okHttpClient.newCall(request).awaitResponse().use { response ->
            when {
                response.code == HTTP_NOT_FOUND -> AppUpdateCheck.NoReleases
                response.code == HTTP_FORBIDDEN || response.code == HTTP_TOO_MANY_REQUESTS ->
                    throw UserFacingException("GitHub is rate limiting update checks. Try again in a while.")
                !response.isSuccessful -> throw UserFacingException("GitHub answered with HTTP ${response.code}.")
                else -> {
                    val release = json.decodeFromString(GitHubRelease.serializer(), response.body?.string().orEmpty())
                    val latest = release.tagName.removePrefix("v").removePrefix("V")
                    if (compareVersions(latest, InamiConstants.APP_VERSION) > 0) {
                        AppUpdateCheck.Available(latest, release.htmlUrl)
                    } else {
                        AppUpdateCheck.UpToDate(latest)
                    }
                }
            }
        }
    }.onFailure { error ->
        if (error is CancellationException) throw error
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(
            object : Callback {
                override fun onResponse(call: Call, response: Response) {
                    continuation.resume(response) { _, value, _ -> value.close() }
                }

                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isCancelled) continuation.resumeWithException(e)
                }
            },
        )
    }

    @Serializable
    private data class GitHubRelease(
        @SerialName("tag_name") val tagName: String,
        @SerialName("html_url") val htmlUrl: String,
    )

    companion object {
        private const val LATEST_RELEASE_URL = "https://api.github.com/repos/tanosshi/inami/releases/latest"
        private const val GITHUB_API_VERSION = "2022-11-28"
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_TOO_MANY_REQUESTS = 429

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
    }
}
