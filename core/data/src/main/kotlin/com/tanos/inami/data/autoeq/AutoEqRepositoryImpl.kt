package com.tanos.inami.data.autoeq

import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
internal class AutoEqRepositoryImpl @Inject constructor(
    private val client: OkHttpClient,
) : AutoEqRepository {
    private val json = Json { ignoreUnknownKeys = true }
    private val indexLock = Mutex()

    @Volatile
    private var index: List<AutoEqDevice>? = null

    @Volatile
    private var indexFetchedAt = 0L

    override suspend fun devices(): List<AutoEqDevice> {
        freshIndex()?.let { return it }
        return indexLock.withLock {
            freshIndex()?.let { return@withLock it }
            val parsed = withContext(Dispatchers.IO) {
                try {
                    parseTree(download(TREE_URLS, INDEX_MAX_BYTES))
                } catch (error: Exception) {
                    index?.takeIf { it.isNotEmpty() } ?: throw error
                }
            }
            require(parsed.isNotEmpty()) { "AutoEq returned an empty catalogue" }
            index = parsed
            indexFetchedAt = System.currentTimeMillis()
            parsed
        }
    }

    override suspend fun profile(device: AutoEqDevice): String = withContext(Dispatchers.IO) {
        val urls = PROFILE_BASES.map { base ->
            base.toHttpUrl().newBuilder()
                .addPathSegments(device.path)
                .addPathSegment(device.profileFile)
                .build()
        }
        download(urls, PROFILE_MAX_BYTES)
    }

    private fun freshIndex(): List<AutoEqDevice>? =
        index?.takeIf { System.currentTimeMillis() - indexFetchedAt < INDEX_TTL_MS }

    private fun download(urls: List<HttpUrl>, limit: Int): String {
        var failure: IOException? = null
        for (url in urls) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json, text/plain")
                    .build()
                client.newCall(request).execute().use { response ->
                    when {
                        response.code == 403 || response.code == 429 ->
                            throw IOException("AutoEq lookups are rate limited right now. Try again in a minute.")
                        !response.isSuccessful -> throw IOException("AutoEq responded ${response.code}")
                    }
                    val body = response.body ?: throw IOException("AutoEq sent an empty response")
                    if (body.contentLength() > limit) throw IOException("AutoEq response is too large")
                    val text = body.string()
                    if (text.length > limit) throw IOException("AutoEq response is too large")
                    return text
                }
            } catch (error: IOException) {
                failure = error
            }
        }
        throw failure ?: IOException("AutoEq was unreachable")
    }

    /**
     * The results tree lists every generated profile, so a directory is only offered when at least one
     * profile file exists and the best available one (parametric before fixed-band before graphic) is
     * kept. Formats are handled by the existing import adapters, so nothing here parses filters.
     */
    private fun parseTree(text: String): List<AutoEqDevice> {
        val tree = runCatching { json.decodeFromString<TreeResponse>(text).tree }.getOrNull().orEmpty()
        val best = LinkedHashMap<String, Pair<Int, String>>()
        tree.forEach { entry ->
            val path = entry.path
            if (entry.type != "blob" || !path.startsWith(RESULTS_PREFIX)) return@forEach
            val rank = PROFILE_SUFFIXES.indexOfFirst { path.endsWith(it) }
            if (rank < 0) return@forEach
            val directory = path.substringBeforeLast('/')
            val current = best[directory]
            if (current == null || rank < current.first) best[directory] = rank to path
        }
        return best.mapNotNull { (directory, value) ->
            val segments = directory.removePrefix(RESULTS_PREFIX).split('/')
            if (segments.size != 3) return@mapNotNull null
            val folder = segments[1]
            val label = segments[2]
            AutoEqDevice(
                label = label,
                path = segments.joinToString("/"),
                profileFile = value.second.substringAfterLast('/'),
                form = formLabel(folder),
                source = segments[0],
                normalized = "$label ${segments[0]}".lowercase(Locale.US),
            )
        }.sortedBy { it.label }
    }

    private fun formLabel(folder: String): String = when (val form = folder.substringAfterLast(' ')) {
        "in-ear" -> "In-ear"
        "over-ear" -> "Over-ear"
        "earbud" -> "Earbud"
        else -> form.replaceFirstChar { it.uppercase(Locale.US) }
    }

    @Serializable
    private data class TreeResponse(val tree: List<TreeEntry> = emptyList())

    @Serializable
    private data class TreeEntry(val path: String = "", val type: String = "")

    private companion object {
        const val INDEX_TTL_MS = 12L * 60L * 60L * 1_000L
        const val INDEX_MAX_BYTES = 24 * 1024 * 1024
        const val PROFILE_MAX_BYTES = 256 * 1024
        const val RESULTS_PREFIX = "results/"

        val PROFILE_SUFFIXES = listOf(" ParametricEQ.txt", " FixedBandEQ.txt", " GraphicEQ.txt")

        val TREE_URLS: List<HttpUrl> = listOf(
            "https://api.github.com/repos/jaakkopasanen/AutoEq/git/trees/master?recursive=1",
        ).map { it.toHttpUrl() }

        val PROFILE_BASES = listOf(
            "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results",
            "https://cdn.jsdelivr.net/gh/jaakkopasanen/AutoEq@master/results",
        )
    }
}
