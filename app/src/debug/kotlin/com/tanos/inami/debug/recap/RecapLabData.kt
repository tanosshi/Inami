package com.tanos.inami.debug.recap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.room.Room
import androidx.room.withTransaction
import com.tanos.inami.data.RecapRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.TelemetryTotal
import com.tanos.inami.data.impl.PlayStatsRepositoryImpl
import com.tanos.inami.data.recap.RecapStoryBuilder
import com.tanos.inami.database.INAMI_DATABASE_CALLBACK
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.RecapStory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

enum class LabTelemetry { RETAINED_365, OFF }

enum class LabProfile(val title: String, val note: String) {
    FULL("Two full years", "2025 complete and 2026 so far. Telemetry kept 365 days, so 2025 has no habits."),
    TELEMETRY_OFF("Telemetry off", "Same listening as above with the activity log disabled."),
    NEW_LISTENER("New listener", "First plays four weeks ago, mostly missing artwork, nothing earlier."),
    EXTREME("Extreme", "One relentless year, very long names, broken artwork paths."),
    QUIET("Barely started", "Four plays in total."),
    EMPTY("Empty", "No listening at all."),
    ;

    val telemetry: LabTelemetry get() = if (this == TELEMETRY_OFF) LabTelemetry.OFF else LabTelemetry.RETAINED_365
}

class LabRecapRepository(
    private val context: Context,
    private val profile: LabProfile,
    private val today: LocalDate = LocalDate.now(),
) : RecapRepository {

    private val zone = ZoneId.systemDefault()
    private val db = Room.inMemoryDatabaseBuilder(context, InamiDatabase::class.java)
        .addCallback(INAMI_DATABASE_CALLBACK)
        .build()
    private val telemetry = LabTelemetryLog()
    private val builder = RecapStoryBuilder(
        playStats = PlayStatsRepositoryImpl(db.playStatsDao(), db.recapDao(), Dispatchers.IO),
        insights = db.recapInsightsDao(),
        telemetry = telemetry,
        telemetryEnabled = { profile.telemetry != LabTelemetry.OFF },
        zone = { zone },
        today = { today },
    )
    private val seedLock = Mutex()
    private var seeded = false

    override suspend fun years(): List<Int> = ensureSeeded { builder.years() }

    override suspend fun story(year: Int): RecapStory = ensureSeeded { builder.build(year) }

    fun close() = db.close()

    private suspend fun <T> ensureSeeded(block: suspend () -> T): T {
        seedLock.withLock {
            if (!seeded) {
                withContext(Dispatchers.IO) { LabSeeder(context, db, telemetry, zone, today).seed(profile) }
                seeded = true
            }
        }
        return withContext(Dispatchers.IO) { block() }
    }
}

private class LabTelemetryLog : TelemetryRepository {
    private data class Event(val atMs: Long, val category: String, val key: String, val count: Long, val value: Long)

    private val events = ArrayList<Event>()

    fun add(atMs: Long, category: String, key: String, count: Long = 1, value: Long = 0) {
        synchronized(events) { events += Event(atMs, category, key, count, value) }
    }

    override fun record(category: String, key: String, delta: Long) = Unit
    override fun recordDuration(category: String, key: String, ms: Long) = Unit
    override suspend fun rawReport(): String = ""
    override suspend fun reset() = synchronized(events) { events.clear() }

    override suspend fun oldestEventAtMs(): Long? = synchronized(events) { events.minOfOrNull { it.atMs } }

    override suspend fun totalsBetween(sinceMs: Long, untilMs: Long, categories: Set<String>): List<TelemetryTotal> =
        synchronized(events) {
            events.filter { it.atMs in sinceMs until untilMs && it.category in categories }
                .groupBy { it.category to it.key }
                .map { (k, rows) -> TelemetryTotal(k.first, k.second, rows.sumOf { it.count }, rows.sumOf { it.value }) }
        }
}

private enum class Kind { LOCAL, SAF, STREAM, LIBRARY_STREAM, RECYCLED, PURGED }

private class LabSong(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val genre: String?,
    val kind: Kind,
    val finishRate: Float,
    val weight: Float,
)

private class LabArtist(
    val name: String,
    val genre: String,
    val hue: Float,
    val months: (Int) -> Float,
    val sinceYear: Int = 0,
    val songs: List<Triple<String, String, Int>>,
)

private class LabSeeder(
    private val context: Context,
    private val db: InamiDatabase,
    private val telemetry: LabTelemetryLog,
    private val zone: ZoneId,
    private val today: LocalDate,
) {
    private val random = Random(20261218)
    private val artDir = File(context.cacheDir, "recap_lab_art").apply { mkdirs() }
    private val sql get() = db.openHelper.writableDatabase
    private val telemetryFromMs = today.minusDays(365).atStartOfDay(zone).toInstant().toEpochMilli()

    suspend fun seed(profile: LabProfile) {
        when (profile) {
            LabProfile.EMPTY -> Unit
            LabProfile.QUIET -> quiet()
            LabProfile.NEW_LISTENER -> newListener()
            LabProfile.EXTREME -> extreme()
            LabProfile.FULL, LabProfile.TELEMETRY_OFF -> fullYears()
        }
    }

    private suspend fun fullYears() {
        val songs = catalog(roster(), artworkChance = 0.85f, brokenArt = false)
        val start = LocalDate.of(today.year - 1, 1, 1)
        db.withTransaction {
            listen(songs, start, today, playsPerDay = 11, activeChance = 0.8f)
            val lantern = songs.first { it.title == "Lantern" }
            val repeatDay = LocalDate.of(today.year, 3, 14)
            repeat(11) { play(lantern, repeatDay.atTime(21, 0).plusMinutes(it * 5L).atZone(zone).toEpochSecond(), true) }
            habits()
            purge(songs)
        }
    }

    private suspend fun newListener() {
        val songs = catalog(roster().take(6), artworkChance = 0.2f, brokenArt = false)
        db.withTransaction {
            listen(songs, today.minusDays(27), today, playsPerDay = 9, activeChance = 0.9f)
            habits(scale = 0.15f)
        }
    }

    private suspend fun quiet() {
        val songs = catalog(roster().take(2), artworkChance = 1f, brokenArt = false)
        db.withTransaction {
            songs.take(4).forEachIndexed { i, song ->
                play(song, today.minusDays(i.toLong() + 1).atTime(20, 15).atZone(zone).toEpochSecond(), i != 2)
            }
        }
    }

    private suspend fun extreme() {
        val long = LabArtist(
            name = "The Extraordinarily Long-Named Philharmonic Collective of Northern Lights and Distant Shores",
            genre = "Orchestral Post-Minimalist Ambient Crossover",
            hue = 12f,
            months = { 9f },
            songs = listOf(
                Triple("A Song Whose Title Keeps Going Well Past Any Reasonable Line Length For A Single", "An Album Named At Equal Length For Symmetry", 412),
                Triple("終わらない夏の夜の長い長い歌", "夜の記録", 365),
                Triple("x", "y", 31),
                Triple("Sixty Minute Drone", "Endurance", 3600),
            ),
        )
        monthWeights[long.name] = long.months
        val songs = catalog(listOf(long) + roster().take(3), artworkChance = 1f, brokenArt = true)
        db.withTransaction {
            listen(songs, LocalDate.of(today.year - 1, 1, 1), LocalDate.of(today.year - 1, 12, 31), playsPerDay = 38, activeChance = 1f)
            habits(scale = 6f)
        }
    }

    private fun roster(): List<LabArtist> {
        val year = today.year
        return listOf(
            LabArtist("Harbor Lights", "Indie Pop", 205f, { m -> if (m in 5..8) 0.5f else 3.2f }, songs = listOf(
                Triple("Lantern", "Low Tide", 214), Triple("Paper Boats", "Low Tide", 198), Triple("Signal Fires", "Low Tide", 241),
                Triple("Breakwater", "Night Ferry", 263), Triple("Salt", "Night Ferry", 187),
            )),
            LabArtist("Mira Solenne", "Dream Pop", 320f, { m -> if (m in 5..8) 3.6f else 0.6f }, songs = listOf(
                Triple("Velour", "Soft Focus", 232), Triple("Afterimage", "Soft Focus", 276), Triple("Glasshouse", "Soft Focus", 254),
            )),
            LabArtist("The Quiet Engines", "Post-Rock", 25f, { 1.1f }, songs = listOf(
                Triple("Long Haul", "Distance", 412), Triple("Overpass", "Distance", 355),
            )),
            LabArtist("Kōji Arata", "City Pop", 45f, { m -> if (m in 9..11) 2.2f else 0.8f }, songs = listOf(
                Triple("Neon Rain", "Midnight Line", 248), Triple("Shibaura", "Midnight Line", 261),
            )),
            LabArtist("Velvet Static", "Shoegaze", 280f, { 0.9f }, songs = listOf(
                Triple("Haze Machine", "Fuzzbloom", 301), Triple("Undertow", "Fuzzbloom", 284),
            )),
            LabArtist("Ana Lúcia Prado", "MPB", 140f, { 0.7f }, songs = listOf(
                Triple("Maré Alta", "Varanda", 223), Triple("Café Frio", "Varanda", 190),
            )),
            LabArtist("Northbound Choir", "Ambient", 180f, { m -> if (m == 12 || m <= 2) 1.6f else 0.6f }, songs = listOf(
                Triple("Snowfield", "Polar", 488), Triple("Low Sun", "Polar", 512),
            )),
            LabArtist("DJ Paperplane", "Electronic", 95f, { 0.8f }, songs = listOf(
                Triple("Takeoff", "Runway", 215), Triple("Holding Pattern", "Runway", 238),
            )),
            LabArtist("Cinder Bloom", "Alt Rock", 5f, { m -> if (m >= 6) 2.0f else 0.2f }, sinceYear = year, songs = listOf(
                Triple("Ember Lines", "Kindling", 226), Triple("Ashfall", "Kindling", 209),
            )),
            LabArtist("Glass Atlas", "Synthwave", 260f, { 0.9f }, sinceYear = year, songs = listOf(
                Triple("Cartography", "Projections", 271),
            )),
            LabArtist("Rue Morel", "Chanson", 340f, { m -> if (m >= 10) 1.4f else 0.3f }, sinceYear = year, songs = listOf(
                Triple("Pluie Douce", "Rue Morel", 199),
            )),
            LabArtist("<unknown>", "", 0f, { 0.25f }, songs = listOf(Triple("Track 04", "<unknown>", 180))),
        )
    }

    private var safId = -5L
    private var streamId = -1_000_000_000_100L
    private var libraryStreamId = 8_000_000_000_100L
    private var localId = 1_000L

    private suspend fun catalog(artists: List<LabArtist>, artworkChance: Float, brokenArt: Boolean): List<LabSong> {
        val out = ArrayList<LabSong>()
        val rows = ArrayList<SongEntity>()
        artists.forEachIndexed { a, artist ->
            if (artist.name != "<unknown>") {
                val image = if (random.nextFloat() < artworkChance * 0.7f) art("artist_$a", artist.hue, brokenArt, round = true) else null
                sql.execSQL("INSERT INTO artists(name, imageUri) VALUES(?, ?)", arrayOf<Any?>(artist.name, image))
            }
            artist.songs.forEachIndexed { s, (title, album, seconds) ->
                val kind = when {
                    a == 2 && s == 1 -> Kind.PURGED
                    a == 4 && s == 1 -> Kind.RECYCLED
                    a == 5 -> Kind.STREAM
                    a == 7 && s == 0 -> Kind.LIBRARY_STREAM
                    a == 3 -> Kind.SAF
                    else -> Kind.LOCAL
                }
                val id = when (kind) {
                    Kind.SAF -> safId--
                    Kind.STREAM -> streamId--
                    Kind.LIBRARY_STREAM -> libraryStreamId++
                    else -> localId++
                }
                val finish = when {
                    title == "Overpass" || title == "Salt" || title == "Holding Pattern" -> 0.22f
                    else -> 0.82f + random.nextFloat() * 0.15f
                }
                val song = LabSong(
                    id, title, artist.name, album, seconds * 1000L, artist.genre.ifBlank { null }, kind, finish,
                    weight = 1f / (s + 1),
                )
                out += song
                if (kind != Kind.STREAM) {
                    val cover = if (random.nextFloat() < artworkChance) art("album_${a}_${album.hashCode()}", artist.hue + s * 9f, brokenArt, round = false) else null
                    rows += SongEntity(
                        id = id,
                        mediaUri = if (kind == Kind.LIBRARY_STREAM) "inami-stream://lab/$id" else "content://lab/$id",
                        isSafSourced = kind == Kind.SAF,
                        displayName = "$title.flac",
                        title = title,
                        artist = artist.name,
                        album = album,
                        durationMs = seconds * 1000L,
                        artworkUri = cover,
                        isDeleted = kind == Kind.RECYCLED,
                        dateDeletedSec = if (kind == Kind.RECYCLED) today.atStartOfDay(zone).toEpochSecond() else null,
                    )
                }
            }
        }
        db.songDao().upsert(rows)
        out.filter { it.genre != null && it.kind != Kind.STREAM }.forEach { song ->
            sql.execSQL("INSERT OR IGNORE INTO genres(name) VALUES(?)", arrayOf<Any?>(song.genre))
            sql.execSQL("INSERT INTO song_genres(songId, genreId) SELECT ?, id FROM genres WHERE name = ?", arrayOf<Any?>(song.id, song.genre))
        }
        return out
    }

    private fun purge(songs: List<LabSong>) {
        songs.filter { it.kind == Kind.PURGED }.forEach { sql.execSQL("DELETE FROM songs WHERE id = ?", arrayOf<Any?>(it.id)) }
    }

    private val hourWeights = floatArrayOf(
        0.5f, 0.3f, 0.15f, 0.05f, 0.05f, 0.1f, 0.4f, 1.2f, 1.6f, 1.0f, 0.8f, 0.8f,
        1.0f, 0.9f, 0.8f, 0.9f, 1.1f, 1.5f, 1.9f, 2.2f, 2.6f, 2.8f, 2.0f, 1.0f,
    )

    private suspend fun listen(songs: List<LabSong>, from: LocalDate, to: LocalDate, playsPerDay: Int, activeChance: Float) {
        var day = from
        while (!day.isAfter(to)) {
            val weekend = day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY
            if (random.nextFloat() < activeChance + if (weekend) 0.1f else 0f) {
                val count = (playsPerDay * (0.4f + random.nextFloat() * 1.2f) * if (weekend) 1.3f else 1f).toInt().coerceAtLeast(1)
                val pool = songs.filter { s -> artistSince(s) <= day.year }
                repeat(count) {
                    val hour = pickIndex(hourWeights)
                    val at = day.atTime(hour, random.nextInt(60), random.nextInt(60)).atZone(zone).toEpochSecond()
                    val song = pickSong(pool, day.monthValue)
                    play(song, at, random.nextFloat() < song.finishRate)
                }
            }
            day = day.plusDays(1)
        }
    }

    private val sinceByArtist = HashMap<String, Int>()

    private fun artistSince(song: LabSong): Int = sinceByArtist[song.artist] ?: 0

    private val monthWeights = HashMap<String, (Int) -> Float>()

    private fun pickSong(pool: List<LabSong>, month: Int): LabSong {
        val weights = FloatArray(pool.size) { i -> pool[i].weight * (monthWeights[pool[i].artist]?.invoke(month) ?: 1f) }
        return pool[pickIndex(weights)]
    }

    private fun pickIndex(weights: FloatArray): Int {
        var roll = random.nextFloat() * weights.sum()
        weights.forEachIndexed { i, w ->
            roll -= w
            if (roll <= 0f) return i
        }
        return weights.lastIndex
    }

    private suspend fun play(song: LabSong, atSec: Long, completed: Boolean) {
        val ms = if (completed) song.durationMs else (song.durationMs * (0.03f + random.nextFloat() * 0.35f)).toLong()
        val inLibrary = song.kind != Kind.STREAM
        db.playStatsDao().recordPlay(
            PlayEventEntity(
                songId = song.id,
                playedAtSec = atSec,
                msPlayed = ms,
                completed = completed,
                title = if (inLibrary) null else song.title,
                artist = if (inLibrary) null else song.artist,
                durationMs = if (inLibrary) null else song.durationMs,
                sourceUrl = if (inLibrary) null else "https://lab.invalid/${song.id}",
            ),
        )
        val atMs = atSec * 1000L
        if (atMs >= telemetryFromMs) {
            val source = when (song.kind) {
                Kind.STREAM, Kind.LIBRARY_STREAM -> "STREAM"
                else -> if (song.id % 11 == 0L) "REMOTE" else "LOCAL"
            }
            telemetry.add(atMs, "listen", "source:$source", value = ms)
        }
    }

    private fun habits(scale: Float = 1f) {
        val from = telemetryFromMs
        val span = today.atStartOfDay(zone).toInstant().toEpochMilli() - from
        fun at() = from + (random.nextDouble() * span).toLong()
        fun times(n: Int) = (n * scale).toInt().coerceAtLeast(0)
        repeat(times(46)) { telemetry.add(at(), "playerMode", "shuffleOn") }
        repeat(times(14)) { telemetry.add(at(), "playerMode", "repeat:ONE") }
        repeat(times(19)) { i -> telemetry.add(at(), "sleepTimer", if (i % 4 == 0) "minutes:45" else "minutes:30") }
        repeat(times(15)) { i -> telemetry.add(at(), "sleepTimer", if (i % 5 == 0) "genre:Unknown" else "genre:Ambient") }
        repeat(times(24)) { telemetry.add(at(), "ambience", "playingMs", value = 38 * 60_000L) }
        repeat(times(18)) { i -> telemetry.add(at(), "ambienceSound", if (i % 3 == 0) "OCEAN" else "RAIN") }
        repeat(times(9)) { telemetry.add(at(), "eqPreset", "Bass boost:manual") }
        repeat(times(30)) { telemetry.add(at(), "eqPreset", "Headphones:auto") }
        telemetry.add(at(), "headGesture", "calibrated")
    }

    private fun art(name: String, hue: Float, broken: Boolean, round: Boolean): String {
        val file = File(artDir, "$name.png")
        if (broken) return File(artDir, "missing_$name.png").absolutePath
        if (!file.exists()) {
            val size = 320
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            canvas.drawColor(android.graphics.Color.HSVToColor(floatArrayOf(hue % 360f, 0.55f, 0.55f)))
            paint.color = android.graphics.Color.HSVToColor(floatArrayOf((hue + 40f) % 360f, 0.7f, 0.9f))
            if (round) {
                canvas.drawCircle(size * 0.5f, size * 0.42f, size * 0.2f, paint)
                canvas.drawCircle(size * 0.5f, size * 1.05f, size * 0.45f, paint)
            } else {
                canvas.drawCircle(size * 0.68f, size * 0.32f, size * 0.24f, paint)
                paint.color = android.graphics.Color.HSVToColor(floatArrayOf((hue + 200f) % 360f, 0.4f, 0.95f))
                canvas.drawRect(0f, size * 0.7f, size.toFloat(), size * 0.78f, paint)
            }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        return file.absolutePath
    }

    init {
        roster().forEach { artist ->
            sinceByArtist[artist.name] = artist.sinceYear
            monthWeights[artist.name] = artist.months
        }
    }
}
