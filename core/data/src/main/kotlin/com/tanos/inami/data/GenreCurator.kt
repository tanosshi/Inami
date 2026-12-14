package com.tanos.inami.data

import android.content.Context
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.edit
import androidx.core.net.toUri
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.GenreEntity
import com.tanos.inami.database.SongDao
import com.tanos.inami.model.GenreRules
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The only way genres get into the library. Spellings of one genre merge into one, and tags that are not genres
 * ("Music", "yyyy", the name of an artist in the library) are dropped. A tag dropped for naming an artist stays
 * dropped, even after that artist leaves the library.
 */
@Singleton
class GenreCurator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val genreDao: GenreDao,
    private val artistDao: ArtistDao,
    private val songDao: SongDao,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val mutex = Mutex()
    private var blocked: Set<String>? = null
    private var artistWords: List<String> = emptyList()
    private var artistsLoadedAtMs = 0L

    fun attach(scope: CoroutineScope) {
        scope.launch(ioDispatcher) {
            try {
                cleanUp()
                relinkUntaggedSongs()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
            }
        }
    }

    suspend fun tag(songId: Long, names: List<String>) = withContext(ioDispatcher) {
        val accepted = mutex.withLock { names.mapNotNull { acceptLocked(it) } }
        if (accepted.isNotEmpty()) genreDao.tagAll(songId, accepted)
    }

    /** Genres that pass the rules, for tags shown from outside the library such as Last.fm's. */
    suspend fun filter(names: List<String>): List<String> = withContext(ioDispatcher) {
        mutex.withLock { names.mapNotNull { acceptLocked(it, remember = false) } }
    }

    /**
     * Groups every stored genre by the key of its canonical name first, then merges each group into one keeper.
     * Merging while walking the rows let a row merge into itself (an earlier spelling had already pointed the key at
     * it), which deleted the genre and all its song links.
     */
    suspend fun cleanUp() = withContext(ioDispatcher) {
        mutex.withLock {
            refreshArtistsLocked(force = true)
            val genres = genreDao.allGenres()
            val plan = planGenreCleanup(genres.map { it to acceptLocked(it.name) })
            plan.removals.forEach { genreDao.remove(it) }
            plan.merges.forEach { (from, to) -> genreDao.merge(from, to) }
            if (plan.renames.isNotEmpty()) genreDao.upsertGenres(plan.renames)
            genreDao.deleteUnused()
        }
    }

    private suspend fun relinkUntaggedSongs() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || prefs.getBoolean(KEY_RELINKED, false)) return
        val songIdByMediaId = songDao.untaggedMediaStoreSongs().mapNotNull { row ->
            row.mediaUri.toUri().lastPathSegment?.toLongOrNull()?.let { it to row.id }
        }.toMap()
        songIdByMediaId.keys.chunked(RELINK_CHUNK).forEach { mediaIds ->
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.AudioColumns.GENRE),
                "${MediaStore.Audio.Media._ID} IN (${mediaIds.joinToString(",")})",
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val songId = songIdByMediaId[cursor.getLong(0)] ?: continue
                    val names = cursor.getString(1)?.split('/', ';', ',')?.map(String::trim)?.filter(String::isNotEmpty)
                    if (!names.isNullOrEmpty()) tag(songId, names)
                }
            }
        }
        prefs.edit { putBoolean(KEY_RELINKED, true) }
    }

    private suspend fun acceptLocked(name: String, remember: Boolean = true): String? {
        val canonical = GenreRules.canonical(name) ?: return null
        val key = GenreRules.key(canonical)
        val blockedKeys = blockedLocked()
        if (key in blockedKeys) return null
        refreshArtistsLocked(force = false)
        if (GenreRules.namesArtist(canonical, artistWords)) {
            if (remember) block(key, blockedKeys)
            return null
        }
        return canonical
    }

    private fun block(key: String, current: Set<String>) {
        val updated = (current + key).let { if (it.size > MAX_BLOCKED) it.toList().takeLast(MAX_BLOCKED).toSet() else it }
        blocked = updated
        prefs.edit { putStringSet(KEY_BLOCKED, updated) }
    }

    private fun blockedLocked(): Set<String> = blocked ?: prefs.getStringSet(KEY_BLOCKED, emptySet()).orEmpty().toSet()
        .also { blocked = it }

    private suspend fun refreshArtistsLocked(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - artistsLoadedAtMs < ARTIST_TTL_MS) return
        artistWords = artistDao.allNames().map(GenreRules::words).filter(String::isNotEmpty).distinct()
        artistsLoadedAtMs = now
    }

    private companion object {
        const val PREFS_NAME = "genre_curation"
        const val KEY_BLOCKED = "blocked_genre_keys"
        const val KEY_RELINKED = "relinked_untagged_v1"
        const val RELINK_CHUNK = 500
        const val MAX_BLOCKED = 2_000
        const val ARTIST_TTL_MS = 5 * 60 * 1_000L
    }
}

internal data class GenreCleanupPlan(
    val removals: List<Long>,
    val merges: List<Pair<Long, Long>>,
    val renames: List<GenreEntity>,
)

internal fun planGenreCleanup(genres: List<Pair<GenreEntity, String?>>): GenreCleanupPlan {
    val removals = ArrayList<Long>()
    val groups = LinkedHashMap<String, MutableList<Pair<GenreEntity, String>>>()
    genres.forEach { (genre, canonical) ->
        if (canonical == null) removals += genre.id else groups.getOrPut(GenreRules.key(canonical)) { ArrayList(1) } += genre to canonical
    }
    val merges = ArrayList<Pair<Long, Long>>()
    val renames = ArrayList<GenreEntity>()
    groups.values.forEach { members ->
        val canonical = members.first().second
        val keeper = members.firstOrNull { (genre, _) -> genre.name == canonical }?.first ?: members.first().first
        members.forEach { (genre, _) -> if (genre.id != keeper.id) merges += genre.id to keeper.id }
        if (keeper.name != canonical) renames += keeper.copy(name = canonical)
    }
    return GenreCleanupPlan(removals, merges, renames)
}
