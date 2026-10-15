package com.tanos.inami.data.impl

import android.content.Context
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.NewReleaseRepository
import com.tanos.inami.model.NewRelease
import com.tanos.inami.model.NewReleaseTrack
import com.tanos.inami.model.ReleaseType
import com.tanos.inami.network.deezer.DeezerReleaseService
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Singleton
internal class NewReleaseRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val deezer: DeezerReleaseService,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : NewReleaseRepository {
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE) }
    private val lookups = Semaphore(PARALLEL_LOOKUPS)

    override suspend fun latestReleases(artists: List<String>, windowDays: Int, force: Boolean): List<NewRelease> =
        withContext(ioDispatcher) {
            val cutoff = LocalDate.now().minusDays(windowDays.toLong())
            coroutineScope {
                artists.distinctBy { it.trim().lowercase() }
                    .map { artist -> async { lookups.withPermit { latestFor(artist, force) } } }
                    .awaitAll()
            }
                .filterNotNull()
                .filter { release -> release.releaseDate.toLocalDateOrNull()?.let { !it.isBefore(cutoff) } == true }
        }

    override suspend fun tracks(release: NewRelease): List<NewReleaseTrack> = withContext(ioDispatcher) {
        runCatching { deezer.tracks(release.catalogId) }
            .onFailure { if (it is CancellationException) throw it }
            .getOrDefault(emptyList())
            .map { NewReleaseTrack(it.title, it.artist.ifBlank { release.artistName }, it.durationMs, it.position) }
    }

    private suspend fun latestFor(artist: String, force: Boolean): NewRelease? {
        val key = KEY_PREFIX + artist.trim().lowercase()
        val cached = preferences.getString(key, null)?.let { runCatching { json.decodeFromString(CachedLookup.serializer(), it) }.getOrNull() }
        if (!force && cached != null && System.currentTimeMillis() - cached.savedAtMs < CACHE_TTL_MS) return cached.release
        val fresh = try {
            val match = deezer.findArtist(artist) ?: run {
                save(key, null)
                return null
            }
            deezer.releases(match.id)
                .filter { it.releaseDate.toLocalDateOrNull() != null }
                .maxByOrNull { it.releaseDate }
                ?.let { latest ->
                    NewRelease(
                        artistName = artist,
                        artistImageUrl = match.pictureUrl,
                        title = latest.title,
                        coverUrl = latest.coverUrl,
                        releaseDate = latest.releaseDate,
                        type = when (latest.recordType.lowercase()) {
                            "single" -> ReleaseType.SINGLE
                            "ep" -> ReleaseType.EP
                            else -> ReleaseType.ALBUM
                        },
                        catalogId = latest.id,
                    )
                }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return cached?.release
        }
        save(key, fresh)
        return fresh
    }

    private fun save(key: String, release: NewRelease?) {
        preferences.edit()
            .putString(key, json.encodeToString(CachedLookup.serializer(), CachedLookup(release, System.currentTimeMillis())))
            .apply()
    }

    @Serializable
    private data class CachedLookup(val release: NewRelease?, val savedAtMs: Long)

    private companion object {
        const val PREFERENCES_NAME = "new_releases"
        const val KEY_PREFIX = "artist:"
        const val PARALLEL_LOOKUPS = 3
        const val CACHE_TTL_MS = 24 * 60 * 60 * 1_000L
        val json = Json { ignoreUnknownKeys = true }

        fun String.toLocalDateOrNull(): LocalDate? = try {
            LocalDate.parse(this)
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
