package com.tanos.inami.data.impl

import android.os.Build
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.AppUpdateFile
import com.tanos.inami.data.AppUpdateRepository
import com.tanos.inami.data.compareVersions
import com.tanos.inami.model.ReleaseNotes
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

/** Asks the project's own releases on GitHub, for builds people download from there. */
@Singleton
class AppUpdateRepositoryImpl @Inject constructor(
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
                    when {
                        // A tag that names no version can't be newer than anything.
                        !VERSION.matches(latest) -> AppUpdateCheck.UpToDate(InamiConstants.APP_VERSION)
                        compareVersions(latest, InamiConstants.APP_VERSION) > 0 -> AppUpdateCheck.Available(
                            version = latest,
                            releaseUrl = release.htmlUrl,
                            notes = ReleaseNotes.parse(release.body.orEmpty(), version = latest),
                            file = fileFor(Build.SUPPORTED_ABIS.toList(), release.assets),
                        )
                        else -> AppUpdateCheck.UpToDate(latest)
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
        val body: String? = null,
        val assets: List<GitHubFile> = emptyList(),
    )

    @Serializable
    internal data class GitHubFile(
        val name: String,
        @SerialName("browser_download_url") val url: String,
        val size: Long = 0L,
    )

    companion object {
        private const val LATEST_RELEASE_URL = "https://api.github.com/repos/tanosshi/inami/releases/latest"
        private const val GITHUB_API_VERSION = "2022-11-28"
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val UNIVERSAL = "universal"
        private val VERSION = Regex("""\d+(\.\d+)*(-.+)?""")

        /** The release has one file per processor type and one for all of them, named `Inami-1.0.0-arm64-v8a.apk`. */
        internal fun fileFor(abis: List<String>, files: List<GitHubFile>): AppUpdateFile? =
            (abis + UNIVERSAL).firstNotNullOfOrNull { abi ->
                files.firstOrNull { it.name.endsWith("-$abi.apk") && it.url.startsWith("https://") }
            }?.let { AppUpdateFile(url = it.url, sizeBytes = it.size) }
    }
}
