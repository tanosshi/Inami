package com.tanos.inami.data

import android.content.Context
import androidx.core.content.edit
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.GenreDao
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
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val mutex = Mutex()
    private var blocked: Set<String>? = null
    private var artistWords: List<String> = emptyList()
    private var artistsLoadedAtMs = 0L

    /** Tidies the genres already stored, once per app start. */
    fun attach(scope: CoroutineScope) {
        scope.launch(ioDispatcher) {
            try {
                cleanUp()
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

    suspend fun cleanUp() = withContext(ioDispatcher) {
        mutex.withLock {
            refreshArtistsLocked(force = true)
            val idsByName = HashMap<String, Long>()
            genreDao.allGenres().forEach { genre ->
                val canonical = acceptLocked(genre.name)
                when {
                    canonical == null -> genreDao.remove(genre.id)
                    canonical == genre.name -> idsByName.putIfAbsent(GenreRules.key(canonical), genre.id)?.let { keeper ->
                        genreDao.merge(genre.id, keeper)
                    }
                    else -> {
                        val target = idsByName[GenreRules.key(canonical)]
                            ?: genreDao.getByName(canonical)?.id?.takeIf { it != genre.id }
                        if (target != null) {
                            genreDao.merge(genre.id, target)
                            idsByName.putIfAbsent(GenreRules.key(canonical), target)
                        } else {
                            // Renaming keeps the row and its songs; the unique name index has no clash here.
                            genreDao.upsertGenres(listOf(genre.copy(name = canonical)))
                            idsByName[GenreRules.key(canonical)] = genre.id
                        }
                    }
                }
            }
        }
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
        const val MAX_BLOCKED = 2_000
        const val ARTIST_TTL_MS = 5 * 60 * 1_000L
    }
}
