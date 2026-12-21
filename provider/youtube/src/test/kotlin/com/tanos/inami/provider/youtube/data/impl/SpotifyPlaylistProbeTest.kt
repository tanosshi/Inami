package com.tanos.inami.provider.youtube.data.impl

import android.util.Log
import com.tanos.inami.data.impl.SpotifyPlaylistSourceImpl
import com.tanos.inami.feature.library.playlist.SpotifyMatchAttempt
import com.tanos.inami.feature.library.playlist.SpotifyTrackMatcher
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SpotifyImportTrack
import com.tanos.inami.model.StreamingFallbackSettings
import com.tanos.inami.provider.youtube.data.internal.SearchPipeline
import com.tanos.inami.provider.youtube.network.newpipe.NewPipePoTokenProvider
import com.tanos.inami.provider.youtube.network.newpipe.NewPipeStreamExtractor
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Reads a Spotify playlist and matches it onto YouTube Music with the app's own reader, search and matcher, so
 * matching can be checked from the desktop without the emulator. Skipped unless a playlist is passed:
 *
 * ./gradlew :provider:youtube:testDebugUnitTest --tests "*SpotifyPlaylistProbeTest*" -PspotifyProbe=<link or id> --rerun
 *
 * The report lands in provider/youtube/build/spotify-probe/<id>.txt.
 */
class SpotifyPlaylistProbeTest {

    @Before
    fun silenceAndroidLog() {
        mockkStatic(Log::class)
        every { Log.i(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
    }

    @After
    fun restoreAndroidLog() = unmockkStatic(Log::class)

    @Test
    fun matchPlaylist() = runBlocking {
        val target = System.getProperty("spotifyProbe")?.trim()
        assumeTrue("Pass -PspotifyProbe=<playlist link or id>", !target.isNullOrEmpty())
        val playlistId = PLAYLIST_ID.find(target!!)?.groupValues?.get(1) ?: target

        val client = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
        val spotify = SpotifyPlaylistSourceImpl(client, Dispatchers.IO)
        val youtube = NewPipeStreamExtractor(
            client = client,
            ioDispatcher = Dispatchers.IO,
            fallbackSettings = { StreamingFallbackSettings() },
            poTokens = NewPipePoTokenProvider(mockk(relaxed = true)),
        )
        // Same as StreamingRepositoryImpl.searchSongsResult / searchVideosResult.
        val matcher = SpotifyTrackMatcher(
            searchSongs = { query, limit ->
                runCatching { youtube.searchSongs(query, limit).map(SearchPipeline::normalizedDisplay) }
            },
            searchVideos = { query, limit ->
                runCatching { SearchPipeline.cleanVideoRows(query, youtube.search(query, limit)) }
            },
        )

        val readStart = System.nanoTime()
        val snapshot = spotify.readPlaylist(playlistId).getOrThrow()
        val readMs = (System.nanoTime() - readStart) / 1_000_000

        val matchStart = System.nanoTime()
        val gate = Semaphore(SpotifyTrackMatcher.PARALLEL_SEARCHES)
        val rows = snapshot.tracks.map { track ->
            async {
                gate.withPermit {
                    val attempts = mutableListOf<SpotifyMatchAttempt>()
                    val started = System.nanoTime()
                    val result = matcher.match(track) { attempts += it }
                    ProbeRow(track, result, attempts, (System.nanoTime() - started) / 1_000_000)
                }
            }
        }.awaitAll()
        val matchMs = (System.nanoTime() - matchStart) / 1_000_000

        val report = buildString {
            val matched = rows.count { it.result.getOrNull() != null }
            val failed = rows.count { it.result.isFailure }
            appendLine("${snapshot.title} by ${snapshot.owner ?: "unknown"} (spotify:playlist:${snapshot.id})")
            appendLine(
                "${snapshot.tracks.size} songs read in $readMs ms" +
                    if (snapshot.skippedTracks > 0) ", ${snapshot.skippedTracks} unreadable" else "",
            )
            appendLine(
                "MATCHED $matched/${snapshot.tracks.size}, missed ${rows.size - matched - failed}, " +
                    "search failed $failed, in $matchMs ms",
            )
            rows.forEachIndexed { index, row -> appendRow(index + 1, row) }
        }
        val file = File("build/spotify-probe/$playlistId.txt").apply {
            parentFile?.mkdirs()
            writeText(report)
        }
        println(report)
        println("Report: ${file.absolutePath}")
    }

    private fun StringBuilder.appendRow(position: Int, row: ProbeRow) {
        appendLine()
        val wanted = "${row.track.artist} - ${row.track.title} (${row.track.durationMs.clock()})"
        val match = row.result.getOrNull()
        val status = when {
            row.result.isFailure -> "FAIL"
            match != null -> "OK  "
            else -> "MISS"
        }
        appendLine("${position.toString().padStart(3)} $status $wanted  [${row.elapsedMs} ms]")
        row.result.exceptionOrNull()?.let { appendLine("        error: $it") }
        if (match != null) {
            val attempt = row.attempts.last()
            val (found, score) = attempt.scored.first { it.first.sourceId == match.sourceId }
            val kind = if (attempt.videos) "video" else "song"
            appendLine("        -> $kind ${found.describe()} score $score  ${match.sourceUrl}")
        } else {
            row.attempts.forEach { attempt ->
                appendLine("        ${if (attempt.videos) "videos" else "songs "} \"${attempt.query}\"")
                if (attempt.scored.isEmpty()) appendLine("            no results")
                attempt.scored.forEach { (candidate, score) ->
                    appendLine("            ${score.toString().padStart(3)}  ${candidate.describe()}")
                }
            }
        }
    }

    private fun RemoteTrack.describe() = "$title - ${artist ?: "?"} (${durationMs.clock()})"

    private fun Long.clock(): String {
        val seconds = this / 1_000
        return "%d:%02d".format(seconds / 60, seconds % 60)
    }

    private class ProbeRow(
        val track: SpotifyImportTrack,
        val result: Result<RemoteTrack?>,
        val attempts: List<SpotifyMatchAttempt>,
        val elapsedMs: Long,
    )

    private companion object {
        val PLAYLIST_ID = Regex("""playlist[/:]([A-Za-z0-9]{22})""")
    }
}
