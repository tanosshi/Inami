package com.tanos.inami.data.discord

import android.util.LruCache
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** Which of the user's metadata sources may look up covers right now. */
internal data class CoverSources(
    val options: Set<MetadataEnricherOption>,
    val providers: List<CustomMetadataProvider>,
) {
    val any: Boolean get() = providers.isNotEmpty() || options.any { it in COVER_OPTIONS }
    val signature: Int get() = options.hashCode() * 31 + providers.map { it.id }.hashCode()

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
        )
    }
}

/**
 * Discord cannot take a picture from the phone, only a web address it fetches itself. So a song's cover is found
 * again on the web through the cover sources the user enabled, then registered with Discord's media proxy.
 */
internal class DiscordCovers(
    private val metadataFetcher: MetadataFetcher,
    private val api: DiscordApi,
) {
    private val found = LruCache<String, String>(CACHE_SIZE)
    private val misses = LruCache<String, Long>(CACHE_SIZE)
    private val assets = LruCache<String, String>(CACHE_SIZE)

    fun cached(track: DiscordTrack): String? = found[track.coverKey]

    suspend fun find(track: DiscordTrack, sources: CoverSources, nowMs: Long): String? {
        found[track.coverKey]?.let { return it }
        if (!sources.any || track.title.isBlank()) return null
        val missKey = "${sources.signature}|${track.coverKey}"
        misses[missKey]?.let { missedAt -> if (nowMs - missedAt < MISS_RETRY_MS) return null }
        val url = try {
            withTimeoutOrNull(LOOKUP_TIMEOUT_MS) {
                metadataFetcher.fetchCover(
                    input = MetadataInput(
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        durationMs = track.durationMs.takeIf { it > 0L },
                    ),
                    options = sources.options,
                    customProviders = sources.providers,
                )?.artworkUrl
            }?.let(::webAddress)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (url == null) misses.put(missKey, nowMs) else found.put(track.coverKey, url)
        return url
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
