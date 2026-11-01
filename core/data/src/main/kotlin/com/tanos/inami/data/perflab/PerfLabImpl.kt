package com.tanos.inami.data.perflab

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.room.withTransaction
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.diagnostics.FakeLibrary
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.data.FakeArtworkMode
import com.tanos.inami.data.FakeLibraryConfig
import com.tanos.inami.data.FakeLibraryStats
import com.tanos.inami.data.PerfLab
import com.tanos.inami.data.PerfLabJob
import com.tanos.inami.data.QueryBenchmarkResult
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.AlbumEntity
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.ArtistEntity
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.GenreEntity
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.PerfLabDao
import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistSongEntity
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.SongGenreCrossRef
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.SongSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow
import kotlin.random.Random

@Singleton
internal class PerfLabImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: InamiDatabase,
    private val dao: PerfLabDao,
    private val artistDao: ArtistDao,
    private val albumDao: AlbumDao,
    private val genreDao: GenreDao,
    @ApplicationScope private val appScope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) : PerfLab {

    private val _job = MutableStateFlow<PerfLabJob>(PerfLabJob.Idle)
    override val job: StateFlow<PerfLabJob> = _job.asStateFlow()

    private data class FileStats(val playlists: Int = 0, val artworkFiles: Int = 0, val artworkBytes: Long = 0)

    private val fileStats = MutableStateFlow(FileStats())
    private val catalog by lazy { FakeCatalog(FakeLibrary.catalogFile(context)) }

    @Volatile
    private var running: Job? = null

    override val stats: Flow<FakeLibraryStats> = combine(
        dao.observeFakeCounts(FakeLibrary.URI_LOW, FakeLibrary.URI_HIGH, FakeLibrary.ID_BASE),
        fileStats.onStart { refreshFileStats() },
    ) { counts, files ->
        FakeLibraryStats(
            songs = counts.songs,
            albums = counts.albums,
            artists = counts.artists,
            genres = counts.genres,
            playlists = files.playlists,
            plays = counts.plays,
            artworkFiles = files.artworkFiles,
            artworkBytes = files.artworkBytes,
        )
    }

    override fun generate(config: FakeLibraryConfig) = launchJob("Generate") { progress -> runGenerate(config, progress) }

    override fun remove(count: Int?) = launchJob("Remove") { progress -> runRemove(count, progress) }

    override fun cancel() {
        running?.cancel()
    }

    override suspend fun benchmarkQueries(rounds: Int, onProgress: (Int, Int) -> Unit): List<QueryBenchmarkResult> =
        withContext(ioDispatcher) { PerfLabQueryBenchmark(database).run(rounds, onProgress) }

    override suspend fun randomFakeQueue(limit: Int): List<MediaItemSpec> = withContext(ioDispatcher) {
        dao.randomFakeSongs(FakeLibrary.URI_LOW, FakeLibrary.URI_HIGH, limit).map { row ->
            MediaItemSpec(
                id = row.id.toString(),
                uri = row.mediaUri,
                title = row.title,
                artist = row.artist,
                album = row.album,
                artworkUri = row.artworkUri,
                source = SongSource.LOCAL,
                durationMs = row.durationMs,
            )
        }
    }

    override suspend fun fakeArtworkFiles(limit: Int): List<File> = withContext(ioDispatcher) {
        FakeLibrary.artworkDir(context).listFiles()?.filter(File::isFile)?.shuffled()?.take(limit).orEmpty()
    }

    private fun launchJob(action: String, block: suspend (Progress) -> String) {
        if (running?.isActive == true) return
        _job.value = PerfLabJob.Running(action, "Starting", 0, 0)
        running = appScope.launch(ioDispatcher) {
            val startMs = SystemClock.elapsedRealtime()
            val cookie = PerfDiagnostics.beginAsync("lab: $action")
            val progress = Progress(action)
            try {
                val message = block(progress)
                val elapsed = SystemClock.elapsedRealtime() - startMs
                _job.value = PerfLabJob.Finished(message, elapsed)
                PerfDiagnostics.event("lab") {
                    "action=$action ms=$elapsed result=${PerfDiagnostics.quote(message)}"
                }
            } catch (cancelled: CancellationException) {
                _job.value = PerfLabJob.Finished("$action cancelled. Rows written so far stay until removed.", SystemClock.elapsedRealtime() - startMs)
                throw cancelled
            } catch (error: Throwable) {
                _job.value = PerfLabJob.Failed("$action failed: ${error.message ?: error.javaClass.simpleName}")
                PerfDiagnostics.event("lab") { "action=$action error=${PerfDiagnostics.quote(error.toString())}" }
            } finally {
                PerfDiagnostics.endAsync("lab: $action", cookie)
                withContext(NonCancellable) { refreshFileStats() }
            }
        }
    }

    private inner class Progress(private val action: String) {
        private var lastPhase = ""
        private var lastPercent = -1

        fun report(phase: String, done: Int, total: Int) {
            val percent = if (total <= 0) 0 else done * 100 / total
            if (phase == lastPhase && percent == lastPercent && done != total) return
            lastPhase = phase
            lastPercent = percent
            _job.value = PerfLabJob.Running(action, phase, done, total)
        }
    }

    private class PlannedArtist(val name: String, val index: Int) {
        var id: Long = 0
        var imageUri: String? = null
    }

    private class PlannedAlbum(
        val name: String,
        val artist: PlannedArtist,
        val year: Int,
        val trackCount: Int,
        val format: AudioFormat,
        val index: Int,
    ) {
        var id: Long = 0
        var artworkUri: String? = null
    }

    private class SongRef(val id: Long, val title: String, val artist: String, val durationMs: Long, val addedSec: Long)

    private suspend fun runGenerate(config: FakeLibraryConfig, progress: Progress): String = coroutineScope {
        val songCount = config.songCount.coerceIn(1, MAX_SONGS)
        val random = Random(System.nanoTime())
        val names = FakeNames(random, config.unicodeTitles)
        progress.report("Preparing", 0, 0)
        FakeToneWriter.ensure(FakeLibrary.toneFile(context))
        val firstId = maxOf(dao.maxFakeId(FakeLibrary.ID_BASE) ?: 0L, FakeLibrary.ID_BASE - 1) + 1
        val runTag = firstId - FakeLibrary.ID_BASE

        val artists = planArtists(songCount, names)
        val albums = planAlbums(songCount, artists, names, random)
        ensureActive()

        val songArtwork = paintArtwork(config, runTag, artists, albums, songCount, random, progress)
        ensureActive()

        progress.report("Writing artists and albums", 0, artists.size + albums.size)
        insertArtists(artists)
        insertAlbums(albums)
        val genreIds = insertGenres()
        ensureActive()

        val refs = ArrayList<SongRef>(songCount)
        val nowSec = System.currentTimeMillis() / 1000
        val songs = ArrayList<SongEntity>(SONG_CHUNK)
        val links = ArrayList<SongGenreCrossRef>(SONG_CHUNK * 2)
        var nextId = firstId
        var written = 0
        suspend fun flush() {
            if (songs.isEmpty()) return
            database.withTransaction {
                dao.insertSongs(songs)
                dao.insertSongGenres(links)
            }
            written += songs.size
            songs.clear()
            links.clear()
            progress.report("Writing songs", written, songCount)
            ensureActive()
        }
        for (album in albums) {
            val addedSec = nowSec - (random.nextDouble().pow(2) * FOUR_YEARS_SEC).toLong()
            for (track in 1..album.trackCount) {
                val id = nextId++
                val title = names.title()
                val artistLine = if (random.nextInt(12) == 0) "${album.artist.name}, ${names.artist()}" else album.artist.name
                val durationMs = durationFor(random)
                val bitrate = album.format.bitrate(random)
                val fileName = "${track.toString().padStart(2, '0')} - ${title.take(60)}.${album.format.extension}"
                val artwork = songArtwork?.get((id - firstId).toInt()) ?: album.artworkUri
                songs += SongEntity(
                    id = id,
                    mediaUri = mediaUri(album, fileName, id),
                    displayName = fileName,
                    title = title,
                    sortTitle = title,
                    artist = artistLine,
                    album = album.name,
                    artistId = album.artist.id,
                    albumId = album.id,
                    trackNumber = track,
                    discNumber = if (album.trackCount > 20) 1 + (track - 1) / 15 else 1,
                    durationMs = durationMs,
                    year = album.year,
                    mimeType = album.format.mime,
                    sizeBytes = bitrate.toLong() * 125L * (durationMs / 1000),
                    dateAddedSec = addedSec - track,
                    dateModifiedSec = addedSec - track,
                    sampleRate = album.format.sampleRate(random),
                    bitrate = bitrate * 1000,
                    artworkUri = artwork,
                    trackGainDb = -12.0 + random.nextDouble() * 13.0,
                    albumGainDb = -10.0 + random.nextDouble() * 9.0,
                )
                names.genres().forEach { genre -> genreIds[genre]?.let { links += SongGenreCrossRef(id, it) } }
                refs += SongRef(id, title, artistLine, durationMs, addedSec - track)
                if (songs.size >= SONG_CHUNK) flush()
            }
        }
        flush()

        val plays = if (config.listeningHistory) writeHistory(refs, random, nowSec, progress) else 0
        val playlists = if (config.playlists) writePlaylists(refs, names, random, nowSec, progress) else 0
        PerfDiagnostics.event("lab_generate") {
            "songs=$written albums=${albums.size} artists=${artists.size} plays=$plays playlists=$playlists " +
                "artwork=${config.artworkMode} artworkPx=${config.artworkSizePx}"
        }
        "Added %,d songs, %,d albums, %,d artists, %,d plays and %d playlists."
            .format(written, albums.size, artists.size, plays, playlists)
    }

    private fun planArtists(songCount: Int, names: FakeNames): List<PlannedArtist> {
        val count = (songCount / SONGS_PER_ARTIST).coerceIn(3, MAX_ARTISTS)
        val used = HashSet<String>(count * 2)
        return List(count) { index ->
            var name = names.artist()
            var attempt = 0
            while (!used.add(name)) name = if (++attempt < 6) names.artist() else "${names.artist()} $attempt"
            PlannedArtist(name, index)
        }
    }

    private fun planAlbums(songCount: Int, artists: List<PlannedArtist>, names: FakeNames, random: Random): List<PlannedAlbum> {
        val albums = ArrayList<PlannedAlbum>(songCount / 9 + 1)
        val used = HashSet<String>()
        var remaining = songCount
        while (remaining > 0) {
            val artist = names.pickSkewed(artists)
            val tracks = when (random.nextInt(100)) {
                in 0..14 -> random.nextInt(1, 4)
                in 15..84 -> random.nextInt(6, 17)
                else -> random.nextInt(17, 31)
            }.coerceAtMost(remaining)
            var name = names.album()
            var attempt = 0
            while (!used.add("${artist.index}|$name")) name = if (++attempt < 6) names.album() else "${names.album()} ($attempt)"
            albums += PlannedAlbum(
                name = name,
                artist = artist,
                year = (2026 - (random.nextDouble().pow(1.8) * 66).toInt()),
                trackCount = tracks,
                format = AudioFormat.entries[names.pickSkewed(AudioFormat.entries.indices.toList())],
                index = albums.size,
            )
            remaining -= tracks
        }
        return albums
    }

    /** Paints covers off the IO pool and returns per-song URIs in PER_SONG mode (album URIs are set on the plan). */
    private suspend fun paintArtwork(
        config: FakeLibraryConfig,
        runTag: Long,
        artists: List<PlannedArtist>,
        albums: List<PlannedAlbum>,
        songCount: Int,
        random: Random,
        progress: Progress,
    ): Array<String?>? {
        if (config.artworkMode == FakeArtworkMode.NONE) return null
        val artDir = FakeLibrary.artworkDir(context).apply { mkdirs() }
        val artistDir = FakeLibrary.artistArtDir(context).apply { mkdirs() }
        val perSong = config.artworkMode == FakeArtworkMode.PER_SONG
        val coverCount = if (perSong) songCount else albums.size
        val total = coverCount + artists.size
        val seedBase = random.nextLong()
        val songUris = if (perSong) arrayOfNulls<String>(songCount) else null
        val songAlbum = if (perSong) IntArray(songCount).also { owners ->
            var cursor = 0
            albums.forEach { album -> repeat(album.trackCount) { owners[cursor++] = album.index } }
        } else null
        val done = AtomicInteger()
        val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, MAX_PAINT_WORKERS)
        progress.report("Painting artwork", 0, total)
        withContext(defaultDispatcher) {
            coroutineScope {
                repeat(workers) { worker ->
                    launch {
                        val painter = FakeArtworkPainter(config.artworkSizePx)
                        try {
                            var index = worker
                            while (index < total) {
                                ensureActive()
                                if (index < coverCount) {
                                    val album = albums[songAlbum?.get(index) ?: index]
                                    val file = File(artDir, if (perSong) "s_${runTag}_$index.jpg" else "a_${runTag}_$index.jpg")
                                    painter.paint(seedBase + index, album.name, round = false, target = file)
                                    val uri = Uri.fromFile(file).toString()
                                    if (songUris != null) {
                                        songUris[index] = uri
                                        if (album.artworkUri == null) album.artworkUri = uri
                                    } else {
                                        album.artworkUri = uri
                                    }
                                } else {
                                    val artist = artists[index - coverCount]
                                    val file = File(artistDir, "r_${runTag}_${artist.index}.jpg")
                                    painter.paint(seedBase - index, artist.name, round = true, target = file)
                                    artist.imageUri = Uri.fromFile(file).toString()
                                }
                                val finished = done.incrementAndGet()
                                if (worker == 0) progress.report("Painting artwork", finished, total)
                                index += workers
                            }
                        } finally {
                            painter.release()
                        }
                    }
                }
            }
        }
        return songUris
    }

    private suspend fun insertArtists(artists: List<PlannedArtist>) {
        val ids = dao.insertArtists(artists.map { ArtistEntity(name = it.name, imageUri = it.imageUri) })
        val created = ArrayList<Long>(ids.size)
        artists.forEachIndexed { index, artist ->
            val id = ids[index]
            artist.id = if (id > 0) id.also(created::add) else artistDao.getByName(artist.name)?.id ?: 0L
        }
        catalog.add(FakeCatalog.Kind.ARTISTS, created)
    }

    private suspend fun insertAlbums(albums: List<PlannedAlbum>) {
        val ids = dao.insertAlbums(
            albums.map { AlbumEntity(name = it.name, artistId = it.artist.id.takeIf { id -> id > 0 }, year = it.year, artworkUri = it.artworkUri) },
        )
        val created = ArrayList<Long>(ids.size)
        albums.forEachIndexed { index, album ->
            val id = ids[index]
            album.id = if (id > 0) id.also(created::add) else albumDao.getByNameAndArtist(album.name, album.artist.id)?.id ?: 0L
        }
        catalog.add(FakeCatalog.Kind.ALBUMS, created)
    }

    private suspend fun insertGenres(): Map<String, Long> {
        val names = FakeNames.GENRES
        val ids = dao.insertGenres(names.map { GenreEntity(name = it) })
        val created = ArrayList<Long>()
        val byName = HashMap<String, Long>(names.size)
        names.forEachIndexed { index, name ->
            val id = ids[index]
            val resolved = if (id > 0) id.also(created::add) else genreDao.getByName(name)?.id
            if (resolved != null) byName[name] = resolved
        }
        catalog.add(FakeCatalog.Kind.GENRES, created)
        return byName
    }

    private suspend fun writeHistory(refs: List<SongRef>, random: Random, nowSec: Long, progress: Progress): Int {
        val budget = refs.size * MAX_PLAYS_PER_SONG_AVERAGE
        val batch = ArrayList<PlayEventEntity>(PLAY_CHUNK)
        var written = 0
        progress.report("Writing listening history", 0, budget)
        for (ref in refs) {
            if (random.nextInt(100) < 45) continue
            val plays = 1 + (random.nextDouble().pow(3) * 60).toInt()
            repeat(plays) {
                val span = (nowSec - ref.addedSec).coerceAtLeast(DAY_SEC)
                val completed = random.nextInt(100) < 85
                batch += PlayEventEntity(
                    songId = ref.id,
                    playedAtSec = nowSec - (random.nextDouble().pow(1.5) * span).toLong(),
                    msPlayed = if (completed) ref.durationMs else (ref.durationMs * random.nextDouble(0.05, 0.6)).toLong(),
                    completed = completed,
                    title = ref.title,
                    artist = ref.artist,
                    durationMs = ref.durationMs,
                )
            }
            if (batch.size >= PLAY_CHUNK) {
                dao.insertPlayEvents(batch)
                written += batch.size
                batch.clear()
                progress.report("Writing listening history", written.coerceAtMost(budget), budget)
                checkCancelled()
            }
            if (written + batch.size >= budget) break
        }
        if (batch.isNotEmpty()) {
            dao.insertPlayEvents(batch)
            written += batch.size
        }
        return written
    }

    private suspend fun writePlaylists(refs: List<SongRef>, names: FakeNames, random: Random, nowSec: Long, progress: Progress): Int {
        if (refs.isEmpty()) return 0
        val count = (PLAYLIST_BASE + refs.size / 1000).coerceAtMost(MAX_PLAYLISTS)
        var created = 0
        val usedNames = HashSet<String>()
        repeat(count) { index ->
            progress.report("Writing playlists", index, count)
            var name = names.playlist()
            if (!usedNames.add(name)) name = "$name ${index + 1}".also(usedNames::add)
            val size = random.nextInt(10, minOf(MAX_PLAYLIST_SIZE, refs.size).coerceAtLeast(11))
            val picks = List(size) { refs[random.nextInt(refs.size)] }.distinctBy(SongRef::id)
            val playlistId = database.withTransaction {
                dao.insertPlaylist(PlaylistEntity(name = name, createdAtSec = nowSec - random.nextLong(0, FOUR_YEARS_SEC))).also { id ->
                    dao.insertPlaylistSongs(
                        picks.mapIndexed { position, ref ->
                            PlaylistSongEntity(playlistId = id, songId = ref.id, position = position, addedAtSec = nowSec - position)
                        },
                    )
                }
            }
            catalog.addPlaylist(playlistId, name)
            created++
            checkCancelled()
        }
        return created
    }

    private suspend fun runRemove(count: Int?, progress: Progress): String {
        val ids = dao.newestFakeIds(FakeLibrary.URI_LOW, FakeLibrary.URI_HIGH, count ?: Int.MAX_VALUE)
        var removed = 0
        progress.report("Removing songs", 0, ids.size)
        for (chunk in ids.chunked(DELETE_CHUNK)) {
            database.withTransaction {
                dao.deletePlayEvents(chunk)
                removed += dao.deleteSongs(chunk)
            }
            progress.report("Removing songs", removed, ids.size)
            checkCancelled()
        }

        progress.report("Cleaning up catalog", 0, 0)
        val removeEverything = count == null
        val gonePlaylists = catalog.playlists().filter { (id, name) ->
            if (removeEverything) dao.deletePlaylist(id, name) > 0 else dao.deletePlaylistIfEmpty(id, name) > 0
        }.keys
        catalog.removePlaylists(gonePlaylists)
        catalog.ids(FakeCatalog.Kind.ALBUMS).chunked(DELETE_CHUNK).forEach { dao.deleteOrphanAlbums(it) }
        catalog.ids(FakeCatalog.Kind.ARTISTS).chunked(DELETE_CHUNK).forEach { dao.deleteOrphanArtists(it) }
        catalog.ids(FakeCatalog.Kind.GENRES).chunked(DELETE_CHUNK).forEach { dao.deleteOrphanGenres(it) }

        val noneLeft = dao.newestFakeIds(FakeLibrary.URI_LOW, FakeLibrary.URI_HIGH, 1).isEmpty()
        if (noneLeft) {
            catalog.playlists().forEach { (id, name) -> dao.deletePlaylist(id, name) }
            catalog.clear()
            FakeLibrary.root(context).deleteRecursively()
        } else {
            pruneArtworkFiles()
        }
        return "Removed %,d fake songs.".format(removed)
    }

    /** Deletes cover files nothing points at any more, after a partial removal. */
    private suspend fun pruneArtworkFiles() {
        val prefix = Uri.fromFile(FakeLibrary.root(context)).toString()
        val high = prefix + '￿'
        val referenced = HashSet<String>()
        referenced += dao.songArtworkIn(prefix, high)
        referenced += dao.albumArtworkIn(prefix, high)
        referenced += dao.artistImagesIn(prefix, high)
        listOf(FakeLibrary.artworkDir(context), FakeLibrary.artistArtDir(context)).forEach { dir ->
            dir.listFiles()?.forEach { file -> if (Uri.fromFile(file).toString() !in referenced) file.delete() }
        }
    }

    private suspend fun refreshFileStats() = withContext(ioDispatcher) {
        var files = 0
        var bytes = 0L
        listOf(FakeLibrary.artworkDir(context), FakeLibrary.artistArtDir(context)).forEach { dir ->
            dir.listFiles()?.forEach { file ->
                files++
                bytes += file.length()
            }
        }
        val playlists = catalog.playlists().keys.toList().chunked(DELETE_CHUNK).sumOf { dao.countPlaylists(it) }
        fileStats.value = FileStats(playlists = playlists, artworkFiles = files, artworkBytes = bytes)
    }

    private fun mediaUri(album: PlannedAlbum, fileName: String, id: Long): String = Uri.Builder()
        .scheme(FakeLibrary.SCHEME)
        .authority(FakeLibrary.AUTHORITY)
        .appendPath(album.artist.name)
        .appendPath(album.name)
        .appendPath(fileName)
        .appendQueryParameter("id", id.toString())
        .build()
        .toString()

    private fun durationFor(random: Random): Long = when (random.nextInt(100)) {
        in 0..4 -> random.nextLong(20_000, 90_000)
        in 5..89 -> random.nextLong(150_000, 330_000)
        in 90..97 -> random.nextLong(330_000, 720_000)
        else -> random.nextLong(720_000, 2_400_000)
    }

    private suspend fun checkCancelled() = currentCoroutineContext().ensureActive()

    private enum class AudioFormat(val mime: String, val extension: String) {
        MP3("audio/mpeg", "mp3"),
        FLAC("audio/flac", "flac"),
        AAC("audio/mp4", "m4a"),
        OPUS("audio/ogg", "opus"),
        HIRES_FLAC("audio/flac", "flac"),
        WAV("audio/wav", "wav"),
        ;

        fun bitrate(random: Random): Int = when (this) {
            MP3 -> intArrayOf(128, 192, 256, 320, 320)[random.nextInt(5)]
            FLAC -> random.nextInt(700, 1100)
            AAC -> intArrayOf(128, 256, 256)[random.nextInt(3)]
            OPUS -> intArrayOf(96, 128, 160)[random.nextInt(3)]
            HIRES_FLAC -> random.nextInt(2500, 5600)
            WAV -> 1411
        }

        fun sampleRate(random: Random): Int = when (this) {
            OPUS -> 48_000
            HIRES_FLAC -> intArrayOf(96_000, 192_000, 88_200)[random.nextInt(3)]
            FLAC -> if (random.nextInt(4) == 0) 48_000 else 44_100
            else -> 44_100
        }
    }

    private companion object {
        const val MAX_SONGS = 100_000
        const val SONGS_PER_ARTIST = 38
        const val MAX_ARTISTS = 5_000
        const val SONG_CHUNK = 2_000
        const val PLAY_CHUNK = 5_000
        const val DELETE_CHUNK = 500
        const val MAX_PLAYS_PER_SONG_AVERAGE = 8
        const val PLAYLIST_BASE = 12
        const val MAX_PLAYLISTS = 60
        const val MAX_PLAYLIST_SIZE = 800
        const val MAX_PAINT_WORKERS = 6
        const val DAY_SEC = 86_400L
        const val FOUR_YEARS_SEC = 4 * 365 * DAY_SEC
    }
}
