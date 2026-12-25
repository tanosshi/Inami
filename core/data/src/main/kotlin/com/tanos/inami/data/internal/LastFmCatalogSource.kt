package com.tanos.inami.data.internal

import com.tanos.inami.model.LastFmAlbumInfo
import com.tanos.inami.model.LastFmArtistInfo
import com.tanos.inami.model.LastFmArtistPlayCount
import com.tanos.inami.model.LastFmPeriod
import com.tanos.inami.model.LastFmRecentTrack
import com.tanos.inami.model.LastFmSimilarArtist
import com.tanos.inami.model.LastFmSimilarTrack
import com.tanos.inami.model.LastFmTrackInfo
import com.tanos.inami.model.LastFmTrackPlayCount
import com.tanos.inami.network.LastFmApi
import com.tanos.inami.network.largest
import com.tanos.inami.network.lastFmBoolean
import com.tanos.inami.network.lastFmDouble
import com.tanos.inami.network.lastFmImage
import com.tanos.inami.network.lastFmLong
import com.tanos.inami.network.lastFmObjects
import com.tanos.inami.network.lastFmPlainText
import com.tanos.inami.network.lastFmString
import com.tanos.inami.network.health.ProviderCircuitOpenException
import com.tanos.inami.network.lastfm.LASTFM_PRO_REQUIRED
import com.tanos.inami.network.lastfm.LastFmApiException
import com.tanos.inami.network.lastfm.LastFmDebugLog
import com.tanos.inami.network.lastfm.LastFmPausedException
import com.tanos.inami.network.string
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
internal class LastFmCatalogSource @Inject constructor(
    private val api: LastFmApi,
) {
    private class Entry<T>(val value: T, val expiresAt: Long)

    private val cache = ConcurrentHashMap<String, Entry<Any?>>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> cached(key: String, ttlMs: Long, load: suspend () -> T): T? {
        val now = System.currentTimeMillis()
        (cache[key]?.takeIf { it.expiresAt > now })?.let { return it.value as T? }
        val lock = locks.getOrPut(key) { Mutex() }
        return lock.withLock {
            (cache[key]?.takeIf { it.expiresAt > System.currentTimeMillis() })?.let { return@withLock it.value as T? }
            val value = try {
                load()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                LastFmDebugLog.w("catalog", "Lookup failed for $key", error)
                cache[key] = Entry(null, negativeUntil(error, System.currentTimeMillis()))
                return@withLock null
            }
            if (cache.size > MaxEntries) trim()
            cache[key] = Entry(value, System.currentTimeMillis() + ttlMs)
            value
        }
    }

    private fun negativeUntil(error: Throwable, now: Long): Long {
        val retryAt = generateSequence(error) { it.cause }.firstNotNullOfOrNull { cause ->
            when (cause) {
                is LastFmPausedException -> cause.untilMs.coerceAtMost(now + PausedTtlCapMs)
                is ProviderCircuitOpenException -> cause.cooldownUntilMillis?.coerceAtMost(now + PausedTtlCapMs)
                is LastFmApiException -> (now + ProOnlyTtlMs).takeIf { cause.code == LASTFM_PRO_REQUIRED }
                else -> null
            }
        }
        return maxOf(now + NegativeTtlMs, retryAt ?: 0L)
    }

    private fun trim() {
        val now = System.currentTimeMillis()
        cache.entries.removeIf { it.value.expiresAt < now }
        if (cache.size > MaxEntries) cache.keys.take(cache.size - MaxEntries / 2).forEach(cache::remove)
    }

    /** Forgets every answer, the refused ones included: another key or account may get different ones. */
    fun clear() = cache.clear()

    fun invalidateTrack(artist: String, title: String) {
        val key = "track|${key(artist)}|${key(title)}"
        cache.keys.filter { it.startsWith(key) }.forEach(cache::remove)
    }

    suspend fun trackInfo(artist: String, title: String, username: String?): LastFmTrackInfo? =
        cached("track|${key(artist)}|${key(title)}|${username.orEmpty().lowercase(Locale.ROOT)}", InfoTtlMs) {
            val dto = api.getTrackInfo(artist, title, username?.takeIf(String::isNotBlank)).track ?: return@cached null
            LastFmTrackInfo(
                title = dto.name.ifBlank { title },
                artist = dto.artist.lastFmString() ?: artist,
                url = dto.url,
                album = dto.album?.title,
                artworkUrl = dto.album?.image?.largest(),
                listeners = dto.listeners.lastFmLong(),
                playCount = dto.playcount.lastFmLong(),
                userPlayCount = dto.userplaycount.lastFmLong(),
                loved = dto.userloved.lastFmBoolean(),
                tags = dto.toptags.lastFmObjects("tag").mapNotNull { it.string("name") }.take(MaxTags),
                summary = dto.wiki?.summary.lastFmPlainText(),
            )
        }

    suspend fun artistInfo(artist: String, username: String?): LastFmArtistInfo? =
        cached("artist|${key(artist)}|${username.orEmpty().lowercase(Locale.ROOT)}", InfoTtlMs) {
            val dto = api.getArtistInfo(artist, username?.takeIf(String::isNotBlank)).artist ?: return@cached null
            LastFmArtistInfo(
                name = dto.name.ifBlank { artist },
                url = dto.url,
                imageUrl = dto.image.largest(),
                listeners = dto.stats?.listeners.lastFmLong(),
                playCount = dto.stats?.playcount.lastFmLong(),
                userPlayCount = dto.stats?.userplaycount.lastFmLong(),
                tags = dto.tags.lastFmObjects("tag").mapNotNull { it.string("name") }.take(MaxTags),
                bio = dto.bio?.summary.lastFmPlainText(),
                similar = dto.similar.lastFmObjects("artist").mapNotNull { similar ->
                    similar.string("name")?.let { LastFmSimilarArtist(it, 1f, similar["image"].lastFmImage()) }
                },
            )
        }

    /** Tags come from `artist.getInfo`, so this shares [artistInfo]'s cache entry instead of paying for a second call. */
    suspend fun artistTags(artist: String): List<String> =
        artistInfo(artist, null)?.tags.orEmpty()

    suspend fun tagTopTracks(tag: String, limit: Int): List<LastFmTrackPlayCount> =
        cached("tagTop|${key(tag)}|$limit", SimilarTtlMs) {
            api.getTagTopTracks(tag, limit).tracks?.track.lastFmObjects().mapNotNull { track ->
                val name = track.string("name") ?: return@mapNotNull null
                LastFmTrackPlayCount(
                    name = name,
                    artist = track["artist"].lastFmString() ?: return@mapNotNull null,
                    playCount = 0L,
                    artworkUrl = track["image"].lastFmImage(),
                )
            }
        }.orEmpty()

    suspend fun userTopTags(username: String, limit: Int): List<Pair<String, Long>> =
        cached("userTags|$limit|${username.lowercase(Locale.ROOT)}", ChartTtlMs) {
            api.getUserTopTags(username, limit).toptags?.tag.lastFmObjects().mapNotNull { tag ->
                val name = tag.string("name") ?: return@mapNotNull null
                name to (tag["count"].lastFmLong() ?: 0L)
            }
        }.orEmpty()

    suspend fun albumInfo(artist: String, album: String, username: String?): LastFmAlbumInfo? =
        cached("album|${key(artist)}|${key(album)}|${username.orEmpty().lowercase(Locale.ROOT)}", InfoTtlMs) {
            val dto = api.getAlbumInfo(artist, album, username?.takeIf(String::isNotBlank)).album ?: return@cached null
            LastFmAlbumInfo(
                title = dto.name.ifBlank { album },
                artist = dto.artist ?: artist,
                url = dto.url,
                artworkUrl = dto.image.largest(),
                listeners = dto.listeners.lastFmLong(),
                playCount = dto.playcount.lastFmLong(),
                userPlayCount = dto.userplaycount.lastFmLong(),
                tags = dto.tags.lastFmObjects("tag").mapNotNull { it.string("name") }.take(MaxTags),
                summary = dto.wiki?.summary.lastFmPlainText(),
            )
        }

    suspend fun similarTracks(artist: String, title: String, limit: Int): List<LastFmSimilarTrack> =
        cached("similarTracks|${key(artist)}|${key(title)}|$limit", SimilarTtlMs) {
            api.getSimilarTracks(artist, title, limit).similartracks?.track.lastFmObjects().mapNotNull { track ->
                val name = track.string("name") ?: return@mapNotNull null
                val by = track["artist"].lastFmString() ?: return@mapNotNull null
                LastFmSimilarTrack(
                    title = name,
                    artist = by,
                    match = track["match"].lastFmDouble()?.toFloat() ?: 0f,
                    durationMs = (track["duration"].lastFmLong() ?: 0L) * 1000L,
                    artworkUrl = track["image"].lastFmImage(),
                )
            }
        }.orEmpty()

    suspend fun similarArtists(artist: String, limit: Int): List<LastFmSimilarArtist> =
        cached("similarArtists|${key(artist)}|$limit", SimilarTtlMs) {
            api.getSimilarArtists(artist, limit).similarartists?.artist.lastFmObjects().mapNotNull { similar ->
                val name = similar.string("name") ?: return@mapNotNull null
                LastFmSimilarArtist(name, similar["match"].lastFmDouble()?.toFloat() ?: 0f, similar["image"].lastFmImage())
            }
        }.orEmpty()

    suspend fun artistTopTracks(artist: String, limit: Int): List<LastFmTrackPlayCount> =
        cached("artistTop|${key(artist)}|$limit", SimilarTtlMs) {
            api.getArtistTopTracks(artist, limit).toptracks?.track.lastFmObjects().mapNotNull { track ->
                val name = track.string("name") ?: return@mapNotNull null
                LastFmTrackPlayCount(
                    name = name,
                    artist = track["artist"].lastFmString() ?: artist,
                    playCount = track["playcount"].lastFmLong() ?: 0L,
                    artworkUrl = track["image"].lastFmImage(),
                )
            }
        }.orEmpty()

    suspend fun topArtists(username: String, period: LastFmPeriod, limit: Int): List<LastFmArtistPlayCount> =
        cached("topArtists|${period.apiValue}|$limit|${username.lowercase(Locale.ROOT)}", ChartTtlMs) {
            api.getTopArtists(username, limit, period.apiValue).topartists.artist.map { artist ->
                LastFmArtistPlayCount(
                    name = artist.name,
                    playCount = artist.playcount?.toLongOrNull() ?: 0L,
                    artworkUrl = artist.image.largest(),
                )
            }
        }.orEmpty()

    suspend fun topTracks(username: String, period: LastFmPeriod, limit: Int): List<LastFmTrackPlayCount> =
        cached("topTracks|${period.apiValue}|$limit|${username.lowercase(Locale.ROOT)}", ChartTtlMs) {
            api.getTopTracks(username, limit, period.apiValue).toptracks.track.map { track ->
                LastFmTrackPlayCount(
                    name = track.name,
                    artist = track.artist.value(),
                    playCount = track.playcount?.toLongOrNull() ?: 0L,
                    artworkUrl = track.image.largest(),
                )
            }
        }.orEmpty()

    suspend fun lovedTracks(username: String, limit: Int): List<LastFmTrackPlayCount> =
        cached("loved|$limit|${username.lowercase(Locale.ROOT)}", ChartTtlMs) {
            api.getLovedTracks(username, limit).lovedtracks?.track.lastFmObjects().mapNotNull { track ->
                val name = track.string("name") ?: return@mapNotNull null
                LastFmTrackPlayCount(
                    name = name,
                    artist = track["artist"].lastFmString() ?: return@mapNotNull null,
                    playCount = 0L,
                    artworkUrl = track["image"].lastFmImage(),
                )
            }
        }.orEmpty()

    suspend fun recentTracks(username: String, limit: Int): List<LastFmRecentTrack> =
        cached("recent|$limit|${username.lowercase(Locale.ROOT)}", RecentTtlMs) {
            api.getRecentTracks(username, limit).recenttracks.tracks.map { track ->
                LastFmRecentTrack(
                    name = track.name,
                    artist = track.artist.value(),
                    album = track.album.value().takeIf(String::isNotBlank),
                    artworkUrl = track.image.largest(),
                    playedAtEpochSec = track.date?.uts?.toLongOrNull(),
                    isNowPlaying = track.attr?.nowplaying.equals("true", ignoreCase = true),
                )
            }
        }.orEmpty()

    fun invalidateRecent(username: String) {
        val marker = "|${username.lowercase(Locale.ROOT)}"
        cache.keys.filter { (it.startsWith("recent|") || it.startsWith("topTracks|") || it.startsWith("topArtists|")) && it.endsWith(marker) }
            .forEach(cache::remove)
    }

    private fun key(value: String): String = value.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

    private companion object {
        const val InfoTtlMs = 6 * 60 * 60 * 1000L
        const val SimilarTtlMs = 24 * 60 * 60 * 1000L
        const val ChartTtlMs = 30 * 60 * 1000L
        const val RecentTtlMs = 60 * 1000L
        const val NegativeTtlMs = 2 * 60 * 1000L
        const val ProOnlyTtlMs = 6 * 60 * 60 * 1000L
        const val PausedTtlCapMs = 10 * 60 * 1000L
        const val MaxEntries = 600
        const val MaxTags = 6
    }
}
