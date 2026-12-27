package com.tanos.inami.data.trim

import com.tanos.inami.data.BackupContributor
import com.tanos.inami.data.BackupSettingsGroup
import com.tanos.inami.data.BackupSongRef
import com.tanos.inami.data.internal.BackupSongMatcher
import com.tanos.inami.database.SongDao
import com.tanos.inami.model.SongTrim
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** Saved trims of library songs, found again by file or by tags. Online songs have nothing that names them elsewhere. */
internal class SongTrimBackupContributor @Inject constructor(
    private val trims: SongTrimRepositoryImpl,
    private val songDao: SongDao,
) : BackupContributor {
    override val id: String = "song_trims"
    override val group: BackupSettingsGroup = BackupSettingsGroup.PLAYBACK

    override suspend fun export(): JsonElement? {
        val saved = trims.saved.value
        if (saved.isEmpty()) return null
        val rows = songDao.observeAll().first().mapNotNull { song ->
            saved[song.id]?.let { BackupTrim(BackupSongMatcher.refOf(song), it.startMs, it.endMs, it.durationMs) }
        }
        return rows.takeIf { it.isNotEmpty() }?.let { json.encodeToJsonElement(TrimBackup.serializer(), TrimBackup(it)) }
    }

    override suspend fun restore(data: JsonElement) {
        val rows = json.decodeFromJsonElement(TrimBackup.serializer(), data).trims
        val matcher = BackupSongMatcher(songDao.observeAll().first(), rows.map(BackupTrim::song))
        trims.restore(
            rows.mapNotNull { row ->
                val songId = matcher.resolve(row.song.path) ?: return@mapNotNull null
                SongTrim.of(row.startMs, row.endMs, row.durationMs)?.let { songId to it }
            }.toMap(),
        )
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
private data class TrimBackup(val trims: List<BackupTrim> = emptyList())

@Serializable
private data class BackupTrim(val song: BackupSongRef, val startMs: Long, val endMs: Long, val durationMs: Long)
