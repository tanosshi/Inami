package com.tanos.inami.data

import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.Flow
import com.tanos.inami.model.SongTrim
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Which part of a song plays. A trim lasts for one play, or for good once it is saved, until it is forgotten. */
interface SongTrimRepository {
    /** Every trim that applies now, by song id. */
    val trims: StateFlow<Map<Long, SongTrim>>

    /** The ones that stay. */
    val saved: StateFlow<Map<Long, SongTrim>>

    /** The song being trimmed right now; the part that is kept loops meanwhile. */
    val editing: StateFlow<Long?>

    /** Songs whose saved trim couldn't be written; [saved] is back to what is stored by then. */
    val failures: Flow<Long> get() = emptyFlow()

    fun setEditing(songId: Long?)

    /** Null plays the whole song again and forgets a saved trim. */
    fun set(songId: Long, trim: SongTrim?, remember: Boolean)

    /** Drops trims made for one play, except the one of [songId]. */
    fun endPlaysExcept(songId: Long?)
}

object NoSongTrims : SongTrimRepository {
    override val trims = MutableStateFlow(emptyMap<Long, SongTrim>())
    override val saved = MutableStateFlow(emptyMap<Long, SongTrim>())
    override val editing = MutableStateFlow<Long?>(null)
    override fun setEditing(songId: Long?) = Unit
    override fun set(songId: Long, trim: SongTrim?, remember: Boolean) = Unit
    override fun endPlaysExcept(songId: Long?) = Unit
}
