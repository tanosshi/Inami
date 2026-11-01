package com.tanos.inami.data.metadata

import android.content.Context
import android.content.SharedPreferences
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.metadata.di.MetadataHttpClient
import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.model.MetadataEnricherOption
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** An artist's logo as a local file URI and a press photo, either missing when none was found. */
data class ArtistBranding(val logoUri: String? = null, val photoUrl: String? = null)

/**
 * Finds the artist's logo and photo for the Apple Music style artist page. Logo order: Wikidata signature SVG, logo
 * SVG, TheAudioDB's transparent logo, then any Wikimedia raster. Vectors are fetched as Commons PNG renders and
 * every logo is downloaded here, with this app's User-Agent (Wikimedia refuses anonymous image requests), into
 * app storage, so the page loads it offline and never retries a broken link. The photo is TheAudioDB's artist thumb.
 * Results, misses included, persist across launches. Each service is only asked once its source plugin is installed.
 */
@Singleton
class ArtistLogoRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @MetadataHttpClient private val client: OkHttpClient,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val gate: SourceGate,
) {
    private val http = MetadataHttp(client)
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val logoDir: File by lazy { File(context.filesDir, LOGO_DIR).apply { mkdirs() } }
    private val memory = HashMap<String, ArtistBranding>()
    private val locks = HashMap<String, Mutex>()

    /** False until a source plugin for artist logos is installed; the page then shows no logo and asks nobody. */
    val available: Boolean
        get() = gate.allows(MetadataEnricherOption.ARTIST_LOGOS_WIKIMEDIA) || gate.allows(MetadataEnricherOption.ARTIST_LOGOS_THEAUDIODB)

    suspend fun brandingFor(artist: String, wantLogo: Boolean): ArtistBranding {
        if (!available) return ArtistBranding()
        val key = keyOf(artist).takeIf(String::isNotEmpty) ?: return ArtistBranding()
        val lock = synchronized(locks) { locks.getOrPut(key) { Mutex() } }
        val branding = lock.withLock {
            synchronized(memory) { memory[key] }
                ?: withContext(ioDispatcher) { stored(key) ?: lookUp(artist.trim(), key) }
                    ?.also { found -> synchronized(memory) { memory[key] = found } }
        } ?: ArtistBranding()
        return if (wantLogo) branding else branding.copy(logoUri = null)
    }

    private suspend fun lookUp(artist: String, key: String): ArtistBranding? = try {
        coroutineScope {
            val audioDb = async {
                if (gate.allows(MetadataEnricherOption.ARTIST_LOGOS_THEAUDIODB)) theAudioDb(artist) else null to null
            }
            val wikimedia = async {
                if (gate.allows(MetadataEnricherOption.ARTIST_LOGOS_WIKIMEDIA)) wikimediaFiles(artist) else emptyList()
            }
            val files = wikimedia.await()
            val (audioDbLogo, photo) = audioDb.await()
            val candidates = buildList {
                files.firstOrNull { it.signature && it.vector }?.let { add(it.url) }
                files.filter { it.vector && !it.signature }.forEach { add(it.url) }
                audioDbLogo?.let(::add)
                files.filterNot { it.vector }.forEach { add(it.url) }
            }.distinct()
            val logo = candidates.firstNotNullOfOrNull { url -> download(url, File(logoDir, "$key.png")) }
            ArtistBranding(logo, photo).also { remember(key, it) }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun stored(key: String): ArtistBranding? {
        val raw = prefs.getString(key, null) ?: return null
        val parts = raw.split(SEPARATOR)
        val savedAt = parts.getOrNull(0)?.toLongOrNull() ?: return null
        val logo = parts.getOrNull(1)?.takeIf(String::isNotEmpty)?.takeIf { File(it.removePrefix(FILE_SCHEME)).exists() }
        val photo = parts.getOrNull(2)?.takeIf(String::isNotEmpty)
        val ttl = if (logo == null && photo == null) MISS_TTL_MS else HIT_TTL_MS
        if (System.currentTimeMillis() - savedAt > ttl) return null
        if (parts.getOrNull(1)?.isNotEmpty() == true && logo == null) return null
        return ArtistBranding(logo, photo)
    }

    private fun remember(key: String, branding: ArtistBranding) {
        val value = listOf(System.currentTimeMillis().toString(), branding.logoUri.orEmpty(), branding.photoUrl.orEmpty())
            .joinToString(SEPARATOR)
        prefs.edit().putString(key, value).apply()
    }

    private fun download(url: String, target: File): String? {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null || body.contentType()?.type != "image") return@use null
                val partial = File(target.parentFile, "${target.name}.part")
                partial.outputStream().use { body.byteStream().copyTo(it) }
                if (partial.length() == 0L || !partial.renameTo(target.also { it.delete() })) {
                    partial.delete()
                    return@use null
                }
                FILE_SCHEME + target.absolutePath
            }
        }.getOrNull()
    }

    private fun theAudioDb(artist: String): Pair<String?, String?> {
        val json = http.getJson("https://www.theaudiodb.com/api/v1/json/123/search.php?s=${artist.metaEncoded()}") ?: return null to null
        val entry = json.optJSONArray("artists")?.optJSONObject(0) ?: return null to null
        if (!sameName(entry.optString("strArtist"), artist)) return null to null
        fun field(name: String) = entry.optString(name).takeIf { it.startsWith("http") }
        return field("strArtistLogo") to (field("strArtistThumb") ?: field("strArtistFanart"))
    }

    private fun wikimediaFiles(artist: String): List<LogoFile> {
        val search = http.getJson(
            "https://www.wikidata.org/w/api.php?action=wbsearchentities&search=${artist.metaEncoded()}&language=en&type=item&limit=5&format=json",
            WIKI_HEADERS,
        ) ?: return emptyList()
        val hits = search.optJSONArray("search") ?: return emptyList()
        val id = (0 until hits.length()).asSequence()
            .mapNotNull(hits::optJSONObject)
            .firstOrNull { hit -> sameName(hit.optString("label"), artist) && hit.optString("description").isMusical() }
            ?.optString("id")
            ?.takeIf(String::isNotBlank)
            ?: return emptyList()
        val claims = http.getJson(
            "https://www.wikidata.org/w/api.php?action=wbgetentities&ids=$id&props=claims&format=json",
            WIKI_HEADERS,
        )?.optJSONObject("entities")?.optJSONObject(id)?.optJSONObject("claims") ?: return emptyList()
        return listOf(SIGNATURE to true, LOGO to false).flatMap { (property, signature) ->
            claims.fileNames(property).map { name ->
                LogoFile(
                    url = "https://commons.wikimedia.org/wiki/Special:FilePath/${name.replace(' ', '_').metaEncoded()}?width=$RENDER_WIDTH",
                    vector = name.endsWith(".svg", ignoreCase = true),
                    signature = signature,
                )
            }
        }
    }

    private fun JSONObject.fileNames(property: String): List<String> {
        val values = optJSONArray(property) ?: return emptyList()
        return (0 until values.length()).mapNotNull { index ->
            values.optJSONObject(index)?.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.optString("value")
                ?.takeIf(String::isNotBlank)
        }
    }

    private fun String.isMusical(): Boolean {
        val text = lowercase(Locale.ROOT)
        return MUSIC_WORDS.any(text::contains)
    }

    private fun sameName(candidate: String, wanted: String): Boolean = keyOf(candidate) == keyOf(wanted)

    private fun keyOf(value: String): String =
        value.lowercase(Locale.ROOT).replace("&", "and").filter(Char::isLetterOrDigit)

    private data class LogoFile(val url: String, val vector: Boolean, val signature: Boolean)

    private companion object {
        const val PREFS_NAME = "artist_branding"
        const val LOGO_DIR = "artist_logos"
        const val SEPARATOR = "\u0001"
        const val FILE_SCHEME = "file://"
        const val HIT_TTL_MS = 14L * 24 * 60 * 60 * 1_000L
        const val MISS_TTL_MS = 2L * 24 * 60 * 60 * 1_000L
        const val RENDER_WIDTH = 960
        const val LOGO = "P154"
        const val SIGNATURE = "P109"
        const val USER_AGENT = InamiConstants.USER_AGENT
        val WIKI_HEADERS = mapOf("User-Agent" to USER_AGENT)
        val MUSIC_WORDS = listOf(
            "singer", "band", "musician", "rapper", "music", "songwriter", "dj", "composer", "group", "duo",
            "producer", "vocalist", "guitarist", "pianist", "orchestra", "idol", "artist",
        )
    }
}
