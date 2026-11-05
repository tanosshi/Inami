package com.tanos.inami.data

import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.Song
import com.tanos.inami.model.applyMinimalQuickFilter
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey

/** Writes the minimal quick filter into a downloaded file's own tags, before it is published. */
@Singleton
class DownloadedFileTagCleaner @Inject internal constructor(
    private val settingsRepository: SettingsRepository,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun clean(file: File) {
        if (!file.isFile) return
        val enabled = runCatching { settingsRepository.observeSettings().first().minimalQuickFilterEnabled }.getOrDefault(false)
        if (!enabled) return
        withContext(ioDispatcher) {
            runCatching {
                val audio = AudioFileIO.read(file)
                val tag = audio.tag ?: return@runCatching
                val title = tag.getFirst(FieldKey.TITLE).orEmpty()
                val artist = tag.getFirst(FieldKey.ARTIST).orEmpty()
                val album = tag.getFirst(FieldKey.ALBUM).orEmpty()
                val albumArtist = tag.getFirst(FieldKey.ALBUM_ARTIST).orEmpty()
                val filtered = Song(id = 0L, title = title, artist = artist, album = album, durationMs = 0L, sourceUri = "")
                    .applyMinimalQuickFilter(true)
                    ?: return@runCatching
                val filteredAlbumArtist = Song(id = 0L, title = "", artist = albumArtist, album = "", durationMs = 0L, sourceUri = "")
                    .applyMinimalQuickFilter(true)?.artist ?: albumArtist
                var changed = false
                fun update(key: FieldKey, before: String, after: String) {
                    if (after.isNotBlank() && after != before) {
                        tag.setField(key, after)
                        changed = true
                    }
                }
                update(FieldKey.TITLE, title, filtered.title)
                update(FieldKey.ARTIST, artist, filtered.artist)
                update(FieldKey.ALBUM, album, filtered.album)
                update(FieldKey.ALBUM_ARTIST, albumArtist, filteredAlbumArtist)
                if (changed) AudioFileIO.write(audio)
            }.onFailure { Log.w(TAG, "Couldn't apply the quick filter to ${file.name}", it) }
        }
    }

    suspend fun cleanedCopy(file: File, workDir: File): File = withContext(ioDispatcher) {
        workDir.mkdirs()
        val copy = File(workDir, file.name)
        file.copyTo(copy, overwrite = true)
        clean(copy)
        copy
    }

    private companion object {
        const val TAG = "DownloadedFileTags"
    }
}
