package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.data.ImageCreditsRepository
import com.tanos.inami.data.WikimediaCredit
import com.tanos.inami.data.internal.CommonsCredits
import com.tanos.inami.data.internal.CommonsFileMeta
import com.tanos.inami.database.MetadataCacheDao
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
internal class ImageCreditsRepositoryImpl @Inject constructor(
    private val metadataCacheDao: MetadataCacheDao,
    private val okHttpClient: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : ImageCreditsRepository {
    private val json = Json { ignoreUnknownKeys = true }

    // Files Commons didn't describe are cached as empty too, so reopening the list doesn't ask again.
    private val cache = ConcurrentHashMap<String, CommonsFileMeta>()

    override suspend fun wikimediaCredits(): Result<List<WikimediaCredit>> = runCatching {
        withContext(ioDispatcher) {
            val files = metadataCacheDao.wikimediaArtistImages()
                .mapNotNull { row -> CommonsCredits.fileName(row.imageUrl)?.let { name -> row.artist to name } }
                .distinctBy { it.second }
            files.map { it.second }.filterNot(cache::containsKey).chunked(TITLES_PER_REQUEST).forEach { batch ->
                ensureActive()
                val found = fetch(batch)
                batch.forEach { name -> cache[name] = found[name] ?: UNDESCRIBED }
            }
            files.map { (artist, name) ->
                val meta = cache[name]
                WikimediaCredit(
                    artist = artist,
                    fileName = name,
                    author = meta?.author,
                    license = meta?.license,
                    licenseUrl = meta?.licenseUrl,
                    filePageUrl = meta?.pageUrl ?: CommonsCredits.filePage(name),
                )
            }
        }
    }.onFailure { error ->
        if (error is CancellationException) throw error
    }

    private fun fetch(names: List<String>): Map<String, CommonsFileMeta> {
        val url = API_URL.toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
            .addQueryParameter("prop", "imageinfo")
            .addQueryParameter("iiprop", "extmetadata|url")
            .addQueryParameter("iiextmetadatafilter", "Artist|LicenseShortName|LicenseUrl")
            .addQueryParameter("titles", names.joinToString("|", transform = CommonsCredits::title))
            .build()
        val request = Request.Builder().url(url).header("User-Agent", InamiConstants.USER_AGENT).build()
        return okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw UserFacingException("Wikimedia Commons answered with HTTP ${response.code}.")
            CommonsCredits.parse(response.body?.string().orEmpty(), names, json)
        }
    }

    private companion object {
        const val API_URL = "https://commons.wikimedia.org/w/api.php"
        const val TITLES_PER_REQUEST = 50
        val UNDESCRIBED = CommonsFileMeta(author = null, license = null, licenseUrl = null, pageUrl = null)
    }
}
