package com.tanos.inami.feature.player

import androidx.compose.runtime.Immutable
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.metadata.ArtworkColorRepository
import com.tanos.inami.model.ArtworkPalette
import com.tanos.inami.model.LyricsSample
import dagger.Lazy
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The song every picture of a player shows: the line being sung and the ones around it belong to it. */
@Immutable
data class PreviewSong(
    val title: String,
    val artist: String,
    val artworkUri: String?,
    val durationMs: Long,
    val lyrics: PreviewLines,
    val palette: ArtworkPalette? = null,
    /** For looks that show the queue; empty for a library with next to nothing in it. */
    val neighbours: List<PreviewNeighbour> = emptyList(),
) {
    companion object {
        /** For a library without timed lyrics. */
        val Fallback = PreviewSong(
            title = "Duvet",
            artist = "bôa",
            artworkUri = null,
            durationMs = 203_000L,
            lyrics = PreviewLines(PreviewPreviousLyric, PreviewLyric, PreviewNextLyric),
        )
    }
}

@Immutable
data class PreviewNeighbour(val title: String, val artist: String, val artworkUri: String?)

@Immutable
data class PreviewLines(val before: String, val current: String, val after: String)

/** Picks one library song per app start, so every preview shows the same one. */
@Singleton
class PlayerPreviewSongs @Inject constructor(
    private val lyrics: Lazy<LyricsRepository>,
    private val music: MusicRepository,
    private val artworkColors: ArtworkColorRepository,
) {
    private val picking = Mutex()

    @Volatile
    var picked: PreviewSong? = null
        private set

    private var fallbackCover: String? = null

    suspend fun pick(): PreviewSong = picked ?: picking.withLock {
        // The fallback is not kept: the library may have lyrics the next time a preview opens.
        picked ?: fromLibrary()?.also { picked = it } ?: fallback()
    }

    private suspend fun fromLibrary(): PreviewSong? {
        var withoutCover: PreviewSong? = null
        repeat(COVER_TRIES) {
            val song = orNull { lyrics.get().randomSyncedSample(MIN_LINES)?.let { toPreview(it) } } ?: return withoutCover
            if (song.artworkUri != null) return song
            withoutCover = song
        }
        return withoutCover
    }

    private suspend fun toPreview(sample: LyricsSample): PreviewSong? {
        val lines = previewLines(sample.lines.map { it.text }) ?: return null
        val song = music.getSong(sample.songId)
        val cover = song?.artworkUri?.takeIf(String::isNotBlank)
        return PreviewSong(
            title = sample.title,
            artist = sample.artist,
            artworkUri = cover,
            durationMs = song?.durationMs?.takeIf { it > 0L } ?: PreviewSong.Fallback.durationMs,
            lyrics = lines,
            palette = paletteOf(cover),
            neighbours = neighbours(sample.songId),
        )
    }

    private suspend fun fallback(): PreviewSong {
        val cover = fallbackCover ?: orNull { music.sampleArtworkUri() }?.also { fallbackCover = it }
        return PreviewSong.Fallback.copy(artworkUri = cover, palette = paletteOf(cover), neighbours = neighbours(null))
    }

    private suspend fun neighbours(except: Long?): List<PreviewNeighbour> = orNull {
        music.observeRecentlyAddedSongs(NEIGHBOURS * 2).first()
            .filter { it.id != except }
            .take(NEIGHBOURS)
            .map { PreviewNeighbour(it.title, it.artist, it.artworkUri) }
    }.orEmpty()

    private suspend fun paletteOf(cover: String?): ArtworkPalette? = cover?.let { orNull { artworkColors.paletteFor(it) } }

    private suspend fun <T> orNull(read: suspend () -> T?): T? = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val MIN_LINES = 8
        const val COVER_TRIES = 4
        const val NEIGHBOURS = 6
    }
}

/** Three lines in a row out of [lines], short and different ones if the song has them. */
internal fun previewLines(lines: List<String>, random: Random = Random.Default): PreviewLines? {
    val runs = lines.filter(String::isNotBlank).windowed(3)
    val good = runs.filter { run -> run.distinct().size == run.size && run.all { it.length in GoodLineLength } }
    return good.ifEmpty { runs }.randomOrNull(random)?.let { (before, current, after) -> PreviewLines(before, current, after) }
}

private val GoodLineLength = 8..42
