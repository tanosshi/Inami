package com.tanos.inami.data.trim

import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.CancellationException
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.SongTrimRepository
import com.tanos.inami.database.SongTrimDao
import com.tanos.inami.database.SongTrimEntity
import com.tanos.inami.model.SongTrim
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Everything is kept in memory, because the player asks for a trim while it builds a song's source. */
@Singleton
class SongTrimRepositoryImpl @Inject constructor(
    private val dao: SongTrimDao,
    @ApplicationScope scope: CoroutineScope,
) : SongTrimRepository {
    private val _trims = MutableStateFlow<Map<Long, SongTrim>>(emptyMap())
    override val trims: StateFlow<Map<Long, SongTrim>> = _trims.asStateFlow()

    private val _saved = MutableStateFlow<Map<Long, SongTrim>>(emptyMap())
    override val saved: StateFlow<Map<Long, SongTrim>> = _saved.asStateFlow()

    private val _editing = MutableStateFlow<Long?>(null)
    override val editing: StateFlow<Long?> = _editing.asStateFlow()

    private val _failures = MutableSharedFlow<Long>(extraBufferCapacity = 16)
    override val failures: Flow<Long> = _failures.asSharedFlow()

    private val touched = HashSet<Long>()
    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            val stored = runCatching { dao.all() }.getOrDefault(emptyList()).associate { it.songId to it.toTrim() }
            // Whatever was changed while this was read is newer.
            val untouched = synchronized(touched) { stored - touched }
            _saved.update { untouched + it }
            _trims.update { untouched + it }
            for (write in writes) write()
        }
    }

    override fun setEditing(songId: Long?) {
        _editing.value = songId
    }

    override fun set(songId: Long, trim: SongTrim?, remember: Boolean) {
        synchronized(touched) { touched += songId }
        val keep = trim?.takeIf { remember }
        val before = _saved.value[songId]
        _saved.update { if (keep == null) it - songId else it + (songId to keep) }
        _trims.update { if (trim == null) it - songId else it + (songId to trim) }
        if (before == keep) return
        writes.trySend { write(songId, keep, before) }
    }

    private suspend fun write(songId: Long, keep: SongTrim?, before: SongTrim?) {
        try {
            if (keep == null) dao.delete(songId) else dao.upsert(listOf(keep.toEntity(songId)))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Trim of song $songId couldn't be written", error)
            _saved.update { now ->
                when {
                    // Changed again meanwhile: that write is still to come.
                    now[songId] != keep -> now
                    before == null -> now - songId
                    else -> now + (songId to before)
                }
            }
            _failures.tryEmit(songId)
        }
    }

    override fun endPlaysExcept(songId: Long?) {
        _trims.update { now ->
            val saved = _saved.value
            if (now.keys.all { it == songId || it in saved }) now else now.filterKeys { it == songId || it in saved }
        }
    }

    /** Trims from a backup, which replace the ones these songs have. */
    fun restore(restored: Map<Long, SongTrim>) = restored.forEach { (songId, trim) -> set(songId, trim, remember = true) }

    private fun SongTrimEntity.toTrim() = SongTrim(startMs, endMs, durationMs)

    private fun SongTrim.toEntity(songId: Long) =
        SongTrimEntity(songId, startMs, endMs, durationMs, savedAtSec = System.currentTimeMillis() / 1_000)

    private companion object {
        const val TAG = "SongTrims"
    }
}
