package com.tanos.inami.data.perflab

import androidx.sqlite.db.SimpleSQLiteQuery
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.data.QueryBenchmarkResult
import com.tanos.inami.database.InamiDatabase
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Runs the query shapes the library screens depend on against the real database (fake rows included) and reports
 * per-shape timing. Every row is read, so cursor window fills count like they do in the app.
 */
internal class PerfLabQueryBenchmark(private val database: InamiDatabase) {

    private class Case(val name: String, val sql: String, val args: () -> Array<Any?> = { emptyArray() })

    suspend fun run(rounds: Int, onProgress: (Int, Int) -> Unit): List<QueryBenchmarkResult> {
        val term = scalar("SELECT title FROM songs WHERE isDeleted = 0 ORDER BY RANDOM() LIMIT 1")
            ?.split(' ')?.firstOrNull { it.length >= 3 && it.all(Char::isLetter) }?.take(4) ?: "love"
        val albumId = scalar("SELECT id FROM albums ORDER BY RANDOM() LIMIT 1")?.toLongOrNull() ?: 0L
        val monthAgo = System.currentTimeMillis() / 1000 - 30L * 86_400
        val cases = listOf(
            Case("Songs by title", "SELECT * FROM songs WHERE isDeleted = 0 AND isUnavailable = 0 ORDER BY sortTitle ASC, id ASC"),
            Case("Recently added (200)", "SELECT * FROM songs WHERE isDeleted = 0 AND isUnavailable = 0 ORDER BY dateAddedSec DESC, id DESC LIMIT 200"),
            Case("Page at offset 5,000", "SELECT * FROM songs WHERE isDeleted = 0 AND isUnavailable = 0 ORDER BY sortTitle ASC, id ASC LIMIT 60 OFFSET 5000"),
            Case(
                "Albums with counts",
                "SELECT a.id, a.name, a.artworkUri, COUNT(s.id) FROM albums a LEFT JOIN songs s ON s.albumId = a.id " +
                    "AND s.isDeleted = 0 GROUP BY a.id ORDER BY a.name COLLATE NOCASE",
            ),
            Case(
                "Artists with counts",
                "SELECT r.id, r.name, r.imageUri, COUNT(s.id) FROM artists r LEFT JOIN songs s ON s.artistId = r.id " +
                    "AND s.isDeleted = 0 GROUP BY r.id ORDER BY r.name COLLATE NOCASE",
            ),
            Case(
                "Genres with counts",
                "SELECT g.id, g.name, COUNT(DISTINCT sg.songId) FROM genres g JOIN song_genres sg ON sg.genreId = g.id " +
                    "GROUP BY g.id ORDER BY g.name COLLATE NOCASE",
            ),
            Case("Album page", "SELECT * FROM songs WHERE albumId = ? AND isDeleted = 0 ORDER BY discNumber, trackNumber") { arrayOf(albumId) },
            Case(
                "Full-text search \"$term*\"",
                "SELECT s.* FROM songs s WHERE s.id IN (SELECT docid FROM songs_fts WHERE songs_fts MATCH ?) " +
                    "AND s.isDeleted = 0 LIMIT 100",
            ) { arrayOf("$term*") },
            Case(
                "LIKE search \"%${term.take(3)}%\"",
                "SELECT * FROM songs WHERE isDeleted = 0 AND (title LIKE ? OR artist LIKE ? OR album LIKE ?) LIMIT 100",
            ) { Array(3) { "%${term.take(3)}%" } },
            Case(
                "Folder counts",
                "SELECT rtrim(mediaUri, replace(mediaUri, '/', '')) AS folderUri, COUNT(*) FROM songs " +
                    "WHERE isDeleted = 0 AND isUnavailable = 0 AND mediaUri <> '' GROUP BY folderUri",
            ),
            Case("Letter index", "SELECT UPPER(SUBSTR(sortTitle, 1, 1)) AS letter, COUNT(*) FROM songs WHERE isDeleted = 0 GROUP BY letter"),
            Case(
                "Duplicate candidates",
                "SELECT title COLLATE NOCASE, artist COLLATE NOCASE, COUNT(*) FROM songs WHERE isDeleted = 0 " +
                    "GROUP BY 1, 2 HAVING COUNT(*) > 1",
            ),
            Case("Top played (all time)", "SELECT songId, COUNT(*) AS plays FROM play_events GROUP BY songId ORDER BY plays DESC LIMIT 50"),
            Case(
                "Top played (30 days)",
                "SELECT songId, COUNT(*) AS plays FROM play_events WHERE playedAtSec >= ? GROUP BY songId ORDER BY plays DESC LIMIT 50",
            ) { arrayOf(monthAgo) },
            Case(
                "Playlists with counts",
                "SELECT p.id, p.name, COUNT(ps.songId) FROM playlists p LEFT JOIN playlist_songs ps ON ps.playlistId = p.id GROUP BY p.id",
            ),
            Case("Count active songs", "SELECT COUNT(*) FROM songs WHERE isDeleted = 0 AND isUnavailable = 0 AND duplicateOfId IS NULL"),
        )
        val safeRounds = rounds.coerceIn(1, 20)
        val total = cases.size * (safeRounds + 1)
        var done = 0
        return cases.map { case ->
            val timings = DoubleArray(safeRounds)
            var rows = 0
            for (round in -1 until safeRounds) {
                currentCoroutineContext().ensureActive()
                val start = System.nanoTime()
                rows = drain(case.sql, case.args())
                if (round >= 0) timings[round] = (System.nanoTime() - start) / 1_000_000.0
                onProgress(++done, total)
            }
            timings.sort()
            QueryBenchmarkResult(
                name = case.name,
                medianMs = timings[timings.size / 2],
                p95Ms = timings[((timings.size - 1) * 0.95).toInt()],
                maxMs = timings.last(),
                rows = rows,
            ).also { result ->
                PerfDiagnostics.event("lab_query") {
                    "name=${PerfDiagnostics.quote(result.name)} medianMs=${msText(result.medianMs)} " +
                        "p95Ms=${msText(result.p95Ms)} maxMs=${msText(result.maxMs)} rows=${result.rows}"
                }
            }
        }
    }

    private fun drain(sql: String, args: Array<Any?>): Int {
        database.query(SimpleSQLiteQuery(sql, args), null).use { cursor ->
            var rows = 0
            val columns = cursor.columnCount
            while (cursor.moveToNext()) {
                for (column in 0 until columns) cursor.getString(column)
                rows++
            }
            return rows
        }
    }

    private fun msText(ms: Double): String = PerfDiagnostics.ms((ms * 1_000_000).toLong())

    private fun scalar(sql: String): String? = database.query(SimpleSQLiteQuery(sql), null).use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}
