package com.tanos.inami.data.discord

import android.util.LruCache
import com.tanos.inami.data.YouTubeMusicParser
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.creditsShareAct
import com.tanos.inami.data.metadata.isMetaUnknownArtist
import com.tanos.inami.data.metadata.titlesAgree
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.network.youtubeVideoIdOf
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.math.abs

/** Which of the user's metadata sources may look up covers right now. */
internal data class CoverSources(
    val options: Set<MetadataEnricherOption>,
    val providers: List<CustomMetadataProvider>,
    /** Online search is on, so songs no store sells can be looked up among YouTube uploads. */
    val youtube: Boolean = false,
) {
    val any: Boolean get() = providers.isNotEmpty() || options.any { it in COVER_OPTIONS }
    val searchable: Boolean get() = any || youtube
    val signature: Int get() = (options.hashCode() * 31 + providers.map { it.id }.hashCode()) * 31 + youtube.hashCode()

    companion object {
        private val COVER_OPTIONS = setOf(
            MetadataEnricherOption.COVERS_ITUNES,
            MetadataEnricherOption.COVERS_DEEZER,
            MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE,
            MetadataEnricherOption.COVERS_BANDCAMP,
            MetadataEnricherOption.TAGS_ITUNES,
            MetadataEnricherOption.TAGS_MUSICBRAINZ,
        )

        /** An enricher never customized means every source, the same reading the rest of Inami uses. */
        fun of(settings: AppSettings, available: Set<MetadataEnricherOption>) = CoverSources(
            options = settings.metadataEnricherOptions.ifEmpty { MetadataEnricherOption.entries.toSet() } intersect available,
            providers = settings.customMetadataProviders.filter { it.enabled && it.category == CustomProviderCategory.COVERS },
            youtube = settings.streamingEnabled,
        )
    }
}

/**
 * Discord cannot take a picture from the phone, only a web address it fetches itself. So a song's cover is the
 * public link it already has, or found again on the web: first through the cover sources the user enabled, then as the
 * picture of its YouTube upload, for songs no store sells. It is then registered with Discord's media proxy.
 */
internal class DiscordCovers(
    private val metadataFetcher: MetadataFetcher,
    private val api: DiscordApi,
    private val streaming: Lazy<StreamingRepository>,
) {
    private val found = LruCache<String, String>(CACHE_SIZE)
    private val misses = LruCache<String, Long>(CACHE_SIZE)
    private val assets = LruCache<String, String>(CACHE_SIZE)

    fun cached(track: DiscordTrack): String? = track.webCover ?: found[track.coverKey]

    suspend fun find(track: DiscordTrack, sources: CoverSources, nowMs: Long): String? {
        cached(track)?.let { return it }
        if (track.title.isBlank()) return track.uploadStill
        val missKey = "${sources.signature}|${track.coverKey}"
        misses[missKey]?.let { missedAt -> if (nowMs - missedAt < MISS_RETRY_MS) return null }
        val url = (if (sources.any) attempt { storeCover(track, sources) } else null)
            ?: track.uploadStill
            ?: if (sources.youtube) attempt { uploadCover(track) } else null
        if (url == null) misses.put(missKey, nowMs) else found.put(track.coverKey, url)
        return url
    }

    private suspend fun attempt(lookup: suspend () -> String?): String? = try {
        withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { lookup() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private suspend fun storeCover(track: DiscordTrack, sources: CoverSources): String? =
        metadataFetcher.fetchCover(
            input = MetadataInput(
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs.takeIf { it > 0L },
            ),
            options = sources.options,
            customProviders = sources.providers,
        )?.artworkUrl?.let(::webAddress)

    private suspend fun uploadCover(track: DiscordTrack): String? {
        if (track.artist.isMetaUnknownArtist() || !streaming.get().isAvailable) return null
        val uploads = streaming.get().searchVideosResult("${track.artist} ${track.title}").getOrNull() ?: return null
        return DiscordCoverLinks.matchingStill(track, uploads)
    }

    /** The `mp:` asset Discord shows for [url], or null when Discord would not take it. */
    suspend fun asset(url: String, accessToken: String): String? {
        assets[url]?.let { return it }
        val registered = try {
            api.externalAssets(accessToken, listOf(url))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
        return registered[url]?.also { assets.put(url, it) }
    }

    /** Discord's proxy only fetches over https; Cover Art Archive still hands out plain http links. */
    private fun webAddress(raw: String): String? {
        val url = raw.trim()
        return when {
            url.startsWith("https://") -> url
            url.startsWith("http://") -> "https://" + url.removePrefix("http://")
            else -> null
        }
    }

    private companion object {
        const val CACHE_SIZE = 160
        const val LOOKUP_TIMEOUT_MS = 15_000L
        const val MISS_RETRY_MS = 10 * 60_000L
    }
}

/** Public picture addresses a song already carries. Anything else may be a private server or hold a sign-in key. */
internal object DiscordCoverLinks {
    private val COVER_HOSTS = listOf(
        "googleusercontent.com", "mzstatic.com", "dzcdn.net", "sndcdn.com", "scdn.co", "bcbits.com", "coverartarchive.org",
    )
    private val STILL = Regex("^https://i\\d*\\.ytimg\\.com/vi(?:_webp)?/([A-Za-z0-9_-]{11})/")
    private const val LENGTH_TOLERANCE_MS = 5_000L

    fun webCover(address: String?): String? {
        val url = address?.toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return null
        if (COVER_HOSTS.none { url.host == it || url.host.endsWith(".$it") }) return null
        return YouTubeMusicParser.upscaleThumbnailUrl(address)
    }

    fun uploadStill(song: Song): String? =
        (stillId(song.artworkUri) ?: song.streamSourceUrl?.let(::youtubeVideoIdOf))?.let(::still)

    /** Anyone can upload under any name, so title, artist and length all have to fit. */
    fun matchingStill(track: DiscordTrack, uploads: List<RemoteTrack>): String? = uploads.firstNotNullOfOrNull { upload ->
        val fits = track.durationMs > 0L && upload.durationMs > 0L &&
            abs(track.durationMs - upload.durationMs) <= LENGTH_TOLERANCE_MS &&
            titlesAgree(track.title, upload.title) &&
            creditsShareAct(track.artist, upload.artist.orEmpty())
        if (fits) (youtubeVideoIdOf(upload.sourceUrl) ?: stillId(upload.thumbnailUrl))?.let(::still) else null
    }

    private fun stillId(address: String?): String? = address?.let(STILL::find)?.groupValues?.get(1)

    /** The larger hqdefault has black bars above and below, which Discord's square crop would keep. */
    private fun still(videoId: String): String = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"
}
