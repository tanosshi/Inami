package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.LyricsEditRepository
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.LyricsRestoreResult
import com.tanos.inami.data.LyricsSaveResult
import com.tanos.inami.data.LyricsSidecar
import com.tanos.inami.data.internal.LyricsOrigin
import com.tanos.inami.data.internal.OriginalLyrics
import com.tanos.inami.data.internal.OriginalLyricsStore
import com.tanos.inami.data.internal.hasEditedLyrics
import com.tanos.inami.data.scan.LyricsSidecarFile
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongInfoDao
import com.tanos.inami.database.SongInfoStateEntity
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

@Singleton
internal class LyricsEditRepositoryImpl @Inject constructor(
    private val dao: MetadataCacheDao,
    private val songInfoDao: SongInfoDao,
    @param:LocalBackend private val lyricsRepository: LyricsRepository,
    private val originals: OriginalLyricsStore,
    private val sidecarFile: LyricsSidecarFile,
    private val lyricsIndexController: LyricsIndexController,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : LyricsEditRepository {

    private val restores = MutableStateFlow(0)

    /** Also true while the file next to the song still waits to be put back, so going back can be tried again. */
    override fun observeEdited(songId: Long): Flow<Boolean> =
        combine(dao.observe(songId), restores) { entity, _ -> entity?.hasEditedLyrics == true || originals.read(songId)?.fileWaits == true }
            .distinctUntilChanged()
            .flowOn(ioDispatcher)

    override suspend fun load(song: Song): String? = withContext(ioDispatcher) {
        dao.get(song.id)?.takeIf { it.hasEditedLyrics }?.lyrics ?: loadStored(song)
    }

    private suspend fun loadStored(song: Song): String? {
        lyricsRepository.load(song.id, song.title, song.artist, song.album)
        return dao.get(song.id)?.lyrics?.takeIf(String::isNotBlank)
    }

    override suspend fun sidecar(song: Song): LyricsSidecar? = withContext(ioDispatcher) {
        if (song.source == SongSource.LOCAL) sidecarFile.describe(song.sourceUri) else null
    }

    override suspend fun save(song: Song, lyrics: String, besideSong: Boolean): LyricsSaveResult =
        // Leaving the page right after the tap must not stop halfway between the original and the new version.
        withContext(NonCancellable + ioDispatcher) {
            require(lyrics.isNotBlank()) { "Lyrics to save can't be empty" }
            val stored = dao.get(song.id)
            var original = originals.read(song.id)?.takeIf { stored?.hasEditedLyrics == true || it.fileWaits }?.copy(fileWaits = false)
                ?: OriginalLyrics(
                    lyrics = stored?.lyrics.takeUnless { stored?.hasEditedLyrics == true },
                    origin = stored?.lyricsOrigin.takeUnless { stored?.hasEditedLyrics == true },
                    provider = stored?.lyricsProvider,
                )
            originals.write(song.id, original)
            store(song, lyrics, LyricsOrigin.EDITED.name, provider = null)
            val fileWritten = if (!besideSong) null else {
                val before = sidecarFile.read(song.sourceUri)
                if (!original.fileReplaced) original = original.copy(fileReplaced = true, fileBytes = before?.let(Base64.getEncoder()::encodeToString))
                // Written down first: if this stops in between, going back still knows what the file held.
                originals.write(song.id, original)
                sidecarFile.write(song.sourceUri, lyrics)
            }
            LyricsSaveResult(fileWritten)
        }

    override suspend fun restoreOriginal(song: Song): LyricsRestoreResult = withContext(NonCancellable + ioDispatcher) {
        val original = originals.read(song.id)
        val fileRestored = if (original?.fileReplaced != true) null else {
            val before = original.fileContent()
            if (before == null) sidecarFile.delete(song.sourceUri) else sidecarFile.write(song.sourceUri, before)
        }
        store(song, original?.lyrics, original?.origin, original?.provider)
        if (fileRestored == false) originals.write(song.id, original!!.copy(fileWaits = true)) else originals.delete(song.id)
        restores.update { it + 1 }
        LyricsRestoreResult(loadStored(song), fileRestored)
    }

    private suspend fun store(song: Song, lyrics: String?, origin: String?, provider: String?) {
        val current = dao.get(song.id)
            ?: MetadataCacheEntity(songId = song.id, title = song.title, artist = song.artist, album = song.album, enriched = false)
        val now = System.currentTimeMillis()
        val changed = current.lyrics != lyrics
        dao.upsert(
            current.copy(
                lyrics = lyrics,
                lyricsOrigin = origin,
                lyricsProvider = provider,
                fetchedAtEpochMs = now,
                lyricsMissAtEpochMs = null,
                lyricsMissSignature = null,
                translatedLyrics = current.translatedLyrics.takeUnless { changed },
                translatedLang = current.translatedLang.takeUnless { changed },
                translationProvider = current.translationProvider.takeUnless { changed },
            ),
        )
        if (!lyrics.isNullOrBlank()) {
            songInfoDao.upsert(
                listOf(SongInfoStateEntity(song.id, CustomProviderCategory.LYRICS.name, SongInfoStateEntity.FOUND, lastTriedAtEpochMs = now)),
            )
        }
        if (changed) runCatching { lyricsIndexController.onLyricsChanged(song.id) }
    }
}
