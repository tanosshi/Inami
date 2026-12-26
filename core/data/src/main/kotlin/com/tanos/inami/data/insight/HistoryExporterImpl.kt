package com.tanos.inami.data.insight

import android.content.Context
import android.net.Uri
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.HistoryExporter
import com.tanos.inami.database.HistoryExportRow
import com.tanos.inami.database.MusicInsightDao
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal class HistoryExporterImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: MusicInsightDao,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : HistoryExporter {
    override suspend fun export(uri: String): Result<Int> = withContext(ioDispatcher) {
        try {
            // "wt" empties a file that is being replaced; plain "w" would leave the end of a longer old one.
            val stream = context.contentResolver.openOutputStream(Uri.parse(uri), "wt") ?: throw IOException("No stream for $uri")
            stream.bufferedWriter().use { Result.success(writeHistory(it, ZoneId.systemDefault(), dao::historyAfter)) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }
}

private const val PAGE = 1_000
private const val HEADER = "played_at,title,artist,album,seconds_played,song_seconds,finished,link"

internal suspend fun writeHistory(
    out: Appendable,
    zone: ZoneId,
    page: suspend (afterId: Long, limit: Int) -> List<HistoryExportRow>,
): Int {
    // The mark tells Excel that the text is UTF-8.
    out.append('\uFEFF').append(HEADER).append("\r\n")
    var written = 0
    var lastId = 0L
    while (true) {
        val rows = page(lastId, PAGE)
        rows.forEach { row -> out.append(row.csv(zone)).append("\r\n") }
        written += rows.size
        if (rows.size < PAGE) return written
        lastId = rows.last().id
    }
}

private fun HistoryExportRow.csv(zone: ZoneId): String = listOf(
    Instant.ofEpochSecond(playedAtSec).atZone(zone).toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
    title.orEmpty(),
    artist.orEmpty(),
    album.orEmpty(),
    (msPlayed / 1_000).toString(),
    durationMs?.let { (it / 1_000).toString() }.orEmpty(),
    if (completed) "yes" else "no",
    sourceUrl.orEmpty(),
).joinToString(",", transform = ::csvField)

private fun csvField(text: String): String =
    if (text.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"${text.replace("\"", "\"\"")}\"" else text
