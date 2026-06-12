package com.tanos.inami.data.impl

import android.content.Context
import android.net.Uri
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.BackupPlayStat
import com.tanos.inami.data.BackupPlaylist
import com.tanos.inami.data.BackupSmartPlaylist
import com.tanos.inami.data.LibraryBackup
import com.tanos.inami.data.SyncRepository
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistSongEntity
import com.tanos.inami.database.SmartPlaylistDao
import com.tanos.inami.database.SmartPlaylistEntity
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SyncRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val songDao: SongDao,
    private val playlistDao: PlaylistDao,
    private val smartPlaylistDao: SmartPlaylistDao,
    private val playStatsDao: PlayStatsDao,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : SyncRepository {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }


    override suspend fun exportPlaylistM3u(
        playlistId: Long,
        destDocumentUri: String,
    ): InamiResult<Unit> = io {
        val tracks = playlistDao.observePlaylistTracks(playlistId).first()
        val text = buildString {
            append("#EXTM3U\n")
            for (s in tracks) {
                val secs = (s.durationMs / 1000L).toInt()
                append("#EXTINF:").append(secs).append(',').append(s.artist).append(" - ").append(s.title).append('\n')
                append(s.mediaUri).append('\n')
            }
        }
        writeText(destDocumentUri, text)
        InamiResult.Success(Unit)
    }

    override suspend fun importPlaylistM3u(
        srcDocumentUri: String,
        playlistName: String,
    ): InamiResult<Long> = io {
        val text = readText(srcDocumentUri) ?: return@io InamiResult.Error(IllegalStateException("Cannot read M3U"))
        val paths = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
        val songIds = resolvePaths(paths)

        val playlistId = playlistDao.insertPlaylist(
            PlaylistEntity(name = playlistName, createdAtSec = nowSec(), isSmart = false),
        )
        if (songIds.isNotEmpty()) {
            playlistDao.insertMembers(
                songIds.mapIndexed { i, id -> PlaylistSongEntity(playlistId = playlistId, songId = id, position = i) },
            )
        }
        InamiResult.Success(playlistId)
    }


    override suspend fun exportBackup(destDocumentUri: String): InamiResult<Unit> = io {
        val songById = songDao.observeAll().first().associateBy { it.id }

        val playlists = playlistDao.observePlaylists().first().map { pl ->
            val paths = playlistDao.observePlaylistTracks(pl.id).first().map { it.mediaUri }
            BackupPlaylist(name = pl.name, songPaths = paths)
        }
        val smart = smartPlaylistDao.observeAll().first().map {
            BackupSmartPlaylist(name = it.name, ruleSetJson = it.ruleSetJson)
        }
        val stats = playStatsDao.topSongs(Int.MAX_VALUE).first().mapNotNull { row ->
            val path = songById[row.songId]?.mediaUri ?: return@mapNotNull null
            BackupPlayStat(songPath = path, playCount = row.playCount, lastPlayedSec = row.lastPlayedSec)
        }

        val backup = LibraryBackup(
            exportedAtSec = nowSec(),
            playlists = playlists,
            smartPlaylists = smart,
            playStats = stats,
        )
        writeText(destDocumentUri, json.encodeToString(LibraryBackup.serializer(), backup))
        InamiResult.Success(Unit)
    }

    override suspend fun importBackup(srcDocumentUri: String): InamiResult<Int> = io {
        val text = readText(srcDocumentUri) ?: return@io InamiResult.Error(IllegalStateException("Cannot read backup"))
        val backup = runCatching { json.decodeFromString(LibraryBackup.serializer(), text) }
            .getOrElse { return@io InamiResult.Error(it) }

        var restored = 0
        for (pl in backup.playlists) {
            val songIds = resolvePaths(pl.songPaths)
            val playlistId = playlistDao.insertPlaylist(
                PlaylistEntity(name = pl.name, createdAtSec = nowSec(), isSmart = false),
            )
            if (songIds.isNotEmpty()) {
                playlistDao.insertMembers(
                    songIds.mapIndexed { i, id -> PlaylistSongEntity(playlistId = playlistId, songId = id, position = i) },
                )
            }
            restored++
        }
        for (sp in backup.smartPlaylists) {
            smartPlaylistDao.insert(SmartPlaylistEntity(name = sp.name, ruleSetJson = sp.ruleSetJson))
        }
        InamiResult.Success(restored)
    }

    // --- Path resolution + SAF I/O -----------------------------------------------------------

    private suspend fun resolvePaths(paths: List<String>): List<Long> {
        if (paths.isEmpty()) return emptyList()
        val all = songDao.observeAll().first()
        val byUri = all.associateBy { it.mediaUri }
        val byTail = HashMap<String, SongEntity>(all.size)
        for (s in all) byTail.putIfAbsent(s.mediaUri.fileTail(), s)
        return paths.mapNotNull { p ->
            (byUri[p] ?: byTail[p.fileTail()])?.id
        }
    }

    private fun String.fileTail(): String = substringAfterLast('/').substringBefore('?').lowercase()

    private fun writeText(documentUri: String, content: String) {
        context.contentResolver.openOutputStream(Uri.parse(documentUri), "wt")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        } ?: error("Cannot open output stream for $documentUri")
    }

    private fun readText(documentUri: String): String? =
        runCatching {
            context.contentResolver.openInputStream(Uri.parse(documentUri))?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()

    private fun nowSec(): Long = System.currentTimeMillis() / 1000L

    private suspend inline fun <T> io(crossinline block: suspend () -> InamiResult<T>): InamiResult<T> =
        withContext(ioDispatcher) { runCatching { block() }.getOrElse { InamiResult.Error(it) } }
}
