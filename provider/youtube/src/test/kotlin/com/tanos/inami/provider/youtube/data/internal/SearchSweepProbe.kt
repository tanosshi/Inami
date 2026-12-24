package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.common.focusResults
import com.tanos.inami.common.groupTrackVersions
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.model.searchFold
import com.tanos.inami.model.searchWordsMatch
import com.tanos.inami.model.uploaderArtistOrNull
import com.tanos.inami.model.visibleTextOrNull
import com.tanos.inami.provider.newpipe.NewPipeInitializer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Live search sweep: every "artist - title" line of a list goes through the app's own search (NewPipe YouTube and
 * SoundCloud, [SearchPipeline], catalog naming through LyricsPlus and Spotify with [TrackNamer.accepts]) and the
 * outcome lands in one report. Skipped unless INAMI_SWEEP_FILE names the list; INAMI_SWEEP_OUT names the report.
 *
 * INAMI_SWEEP_FILE takes several lists separated by ';' (then INAMI_SWEEP_OUT is a folder). INAMI_SWEEP_CACHE names a
 * folder of recorded provider answers: a rerun reads them back, so two versions of the code see the same rows.
 *
 * iTunes is not asked (the app uses it as a race partner and fallback), so a few renames may differ from the app.
 */
class SearchSweepProbe {

    private data class Case(val line: String, val artist: String?, val title: String) {
        val query = listOfNotNull(artist, title).joinToString(" ")
    }

    private val client = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
    private val recorded = System.getenv("INAMI_SWEEP_CACHE")?.takeIf(String::isNotBlank)?.let { File(it).apply(File::mkdirs) }
    private val spotifyLive = SpotifyNameSource(client, Dispatchers.IO)
    private val spotifyGate = Semaphore(6)
    private val spotifyFailures = AtomicInteger()
    private val spotify = object : CatalogNameSource {
        override val label = spotifyLive.label

        override suspend fun search(query: String): List<CoverMatch> = recorded("spotify|$query", ::coverToJson, ::coverFromJson) {
            spotifyGate.withPermit {
                runCatching { spotifyLive.search(query) }.onFailure { spotifyFailures.incrementAndGet() }.getOrThrow()
            }
        }
    }
    private val names = ConcurrentHashMap<String, Result<CoverMatch?>>()

    @Test
    fun sweep() {
        val input = System.getenv("INAMI_SWEEP_FILE")
        assumeTrue("set INAMI_SWEEP_FILE to run the sweep", !input.isNullOrBlank())
        val output = File(System.getenv("INAMI_SWEEP_OUT") ?: "search-sweep.md")
        val lists = input!!.split(';').filter(String::isNotBlank).map { File(it.trim()) }
        NewPipeInitializer.ensureInitialized(client)
        val gate = Semaphore(6)
        runBlocking(Dispatchers.IO) {
            lists.map { list ->
                async {
                    val cases = list.readLines().mapNotNull(::parse)
                    val reports = cases.map { case ->
                        async { gate.withPermit { runCatching { check(case) }.getOrElse { "ERROR ${it.javaClass.simpleName}: ${it.message}" } } }
                    }.awaitAll()
                    write(if (lists.size == 1) output else File(output.apply(File::mkdirs), "${list.nameWithoutExtension}.md"), cases, reports)
                }
            }.awaitAll()
        }
        println("Spotify failures: ${spotifyFailures.get()}")
    }

    private fun write(output: File, cases: List<Case>, reports: List<String>) {
        val ordered = cases.zip(reports).sortedBy { (_, report) -> STATUS_ORDER.indexOfFirst { report.startsWith(it) }.let { if (it < 0) 99 else it } }
        output.writeText(buildString {
            append("# Search sweep (${cases.size} queries)\n\n")
            STATUS_ORDER.forEach { status -> append("- $status: ${reports.count { it.startsWith(status) }}\n") }
            append('\n')
            ordered.forEach { (case, report) -> append("## ${case.line}\nquery: `${case.query}`\n$report\n\n") }
        })
    }

    private suspend fun check(case: Case): String {
        val youtube = SearchPipeline.withCatalogSongs(
            runCatching { fetch(ServiceList.YouTube, StreamSource.NEWPIPE, case.query) }.getOrDefault(emptyList()),
            runCatching { fetch(ServiceList.YouTube, StreamSource.NEWPIPE, case.query, musicSongs = true) }.getOrDefault(emptyList()),
        )
        val soundCloud = runCatching { fetch(ServiceList.SoundCloud, StreamSource.SOUNDCLOUD, case.query) }.getOrDefault(emptyList())
        val cleaned = mapOf(
            StreamSource.NEWPIPE to SearchPipeline.cleanProviderRows(case.query, youtube, strict = true, musicOnly = true),
            StreamSource.SOUNDCLOUD to SearchPipeline.cleanProviderRows(case.query, soundCloud, strict = true, musicOnly = true),
        )
        val covers = HashMap<String, CoverMatch>()
        SearchPipeline.agreed(cleaned).values.flatten().forEach { track ->
            val info = SearchNaming.lookupInfo(track) ?: return@forEach
            val key = SearchNaming.keyOf(info) ?: return@forEach
            val seconds = (track.durationMs / 1000).toInt().takeIf { it > 0 }
            name(key, info, seconds)?.let { covers[key] = it.copy(artworkUrl = it.artworkUrl ?: "cover") }
        }
        val ranked = SearchPipeline.rank(case.query, cleaned, covers, if (System.getenv("INAMI_SWEEP_SPOTIFY") == "off") emptyList() else spotify.search(case.query))
        val rawById = (youtube + soundCloud).associate { it.sourceId to "${it.title} ‖ ${it.artist.orEmpty()}" }
        val shown = System.getenv("INAMI_SWEEP_TOP")?.toIntOrNull() ?: TOP_SHOWN
        val showRaw = System.getenv("INAMI_SWEEP_RAW") != null
        val focus = focusResults(case.query, groupTrackVersions(ranked))
        val grouped = focus.shown + focus.tail
        val shownFamilies = focus.shown.flatMap { group -> listOf(group.lead) + group.versions }.toSet()
        val flat = grouped.flatMap { group -> listOf(group.lead) + group.versions }
        val rows = grouped.take(shown).mapIndexed { index, group ->
            val track = group.lead
            val family = listOf(group.lead) + group.versions
            val mark = when {
                case.artist != null && family.any { isFlipped(case, it) } -> " ⟲FLIPPED  raw: ${rawById[track.sourceId]}"
                family.any { isWanted(case, it) } -> " ✓"
                else -> ""
            } + if (showRaw) "  raw: ${rawById[track.sourceId]}" else ""
            val versions = if (group.versions.isEmpty()) "" else " +${group.versions.size} versions"
            val cut = if (focus.tail.isNotEmpty() && index == focus.shown.size) "■■■ CUT (${focus.shown.size} shown, ${focus.tail.size} folded away) ■■■\n" else ""
            "$cut${index + 1}. ${track.title} — ${track.artist.orEmpty()} (${track.durationMs / 1000}s, ${track.viewCount}v, ${track.backend}${if (track.namedByCatalog) ", catalog" else ""})$versions$mark"
        }
        val wanted = flat.indexOfFirst { isWanted(case, it) }
        val flipped = case.artist != null && flat.take(TOP_SHOWN).any { isFlipped(case, it) }
        val status = when {
            ranked.isEmpty() -> "NO RESULTS"
            flipped -> "FLIPPED"
            case.artist != null && wanted >= 0 && flat[wanted] !in shownFamilies && flat.none { it in shownFamilies && isWanted(case, it) } -> "HIDDEN"
            case.artist == null -> "NO ARTIST GIVEN"
            wanted == 0 -> "TOP 1"
            wanted in 1..2 -> "TOP 3"
            wanted in 3 until TOP_SHOWN -> "LOW"
            else -> "MISSING"
        }
        return "$status${if (wanted >= 0) " (#${wanted + 1})" else ""}\n" + rows.joinToString("\n")
    }

    // INAMI_SWEEP_SPOTIFY=off shows the app with Spotify benched: iTunes rarely renames an upload, so rows keep their own credit.
    private suspend fun name(key: String, info: com.tanos.inami.data.internal.SoulseekTrackInfo, seconds: Int?): CoverMatch? =
        if (System.getenv("INAMI_SWEEP_SPOTIFY") == "off") null else names.getOrPut(key) {
            runCatching {
                val query = TrackNamer.catalogQuery(info)
                suspend fun ask(source: CatalogNameSource, q: String) =
                    runCatching { source.search(q) }.getOrDefault(emptyList()).firstOrNull { TrackNamer.accepts(info, seconds, it) }
                val versioned = Regex("\\s[-–—]\\s|[(\\[]")
                val found = ask(spotify, query)
                if (found != null && found.displayTitle == null && versioned.containsMatchIn(found.title)) {
                    ask(spotify, "${com.tanos.inami.model.ArtistCredit.primary(found.artist)} ${found.title}") ?: found
                } else {
                    found
                }
            }
        }.getOrNull()

    private suspend fun <T> recorded(key: String, write: (T) -> JSONObject, read: (JSONObject) -> T, fetch: suspend () -> List<T>): List<T> {
        val file = recorded?.let { File(it, UUID.nameUUIDFromBytes(key.toByteArray()).toString() + ".json") }
        if (file?.exists() == true) return JSONArray(file.readText()).let { rows -> List(rows.length()) { read(rows.getJSONObject(it)) } }
        return fetch().also { rows -> file?.writeText(JSONArray(rows.map(write)).toString()) }
    }

    private fun coverToJson(match: CoverMatch) = JSONObject().put("artist", match.artist).put("title", match.title)
        .putOpt("display", match.displayTitle).putOpt("album", match.album).putOpt("art", match.artworkUrl).put("ms", match.durationMs)

    private fun coverFromJson(row: JSONObject) = CoverMatch(
        artist = row.getString("artist"), title = row.getString("title"), album = row.opt("album") as String?,
        artworkUrl = row.opt("art") as String?, durationMs = row.getLong("ms"), displayTitle = row.opt("display") as String?,
    )

    private data class Upload(val name: String, val uploader: String?, val url: String, val duration: Long, val views: Long)

    private suspend fun uploads(service: StreamingService, query: String, musicSongs: Boolean): List<Upload> = recorded(
        "${service.serviceInfo.name}|$musicSongs|$query",
        { JSONObject().put("name", it.name).putOpt("uploader", it.uploader).put("url", it.url).put("duration", it.duration).put("views", it.views) },
        { Upload(it.getString("name"), it.opt("uploader") as String?, it.getString("url"), it.getLong("duration"), it.getLong("views")) },
    ) {
        (if (musicSongs) service.getSearchExtractor(query, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS), "") else service.getSearchExtractor(query))
            .also { it.fetchPage() }.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .take(SEARCH_LIMIT)
            .map { Upload(it.name.orEmpty(), it.uploaderName, it.url, it.duration, it.viewCount) }
    }

    private suspend fun fetch(service: StreamingService, backend: StreamSource, query: String, musicSongs: Boolean = false): List<RemoteTrack> =
        uploads(service, query, musicSongs)
            .mapIndexed { index, item ->
                RemoteTrack(
                    sourceId = if (musicSongs) "$backend:m$index:${item.url}" else "$backend:$index:${item.url}",
                    sourceUrl = item.url,
                    title = item.name,
                    artist = if (backend == StreamSource.NEWPIPE) item.uploader?.uploaderArtistOrNull() else item.uploader?.visibleTextOrNull(),
                    durationMs = item.duration.coerceAtLeast(0) * 1000L,
                    backend = backend,
                    viewCount = item.views.coerceAtLeast(0L),
                    youtubeInfo = YouTubeMusicResultInfo(resultType = "song".takeIf { musicSongs }, videoId = item.url.substringAfter("v=").substringBefore('&'))
                        .takeIf { backend == StreamSource.NEWPIPE },
                )
            }

    private fun isWanted(case: Case, track: RemoteTrack): Boolean {
        val titleOk = covers(words(case.title), words(track.title))
        val artistOk = case.artist == null || covers(words(case.artist), words(track.artist.orEmpty()))
        return titleOk && artistOk
    }

    private fun isFlipped(case: Case, track: RemoteTrack): Boolean =
        covers(words(case.artist.orEmpty()), words(track.title)) && covers(words(case.title), words(track.artist.orEmpty())) &&
            !covers(words(case.title), words(track.title))

    /** Most of [wanted] (at least 80 %, one-letter slips allowed) appears in [found]. */
    private fun covers(wanted: List<String>, found: List<String>): Boolean {
        if (wanted.isEmpty()) return false
        val hits = wanted.count { w -> found.any { it == w || searchWordsMatch(w, it) } }
        return hits.toDouble() / wanted.size >= 0.8
    }

    private fun words(text: String): List<String> =
        searchFold(text.lowercase()).split(NON_WORD).filter(String::isNotEmpty)

    private fun parse(raw: String): Case? {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("##")) return null
        val body = line.replace(LEADING_NUMBER, "").replace(TRAILING_PLAYS, "").trim()
        val dash = body.indexOf(" - ")
        return if (dash < 0) Case(line, null, body) else Case(line, body.substring(0, dash).trim(), body.substring(dash + 3).trim())
    }

    private companion object {
        const val SEARCH_LIMIT = 12
        const val TOP_SHOWN = 8
        val STATUS_ORDER = listOf("ERROR", "NO RESULTS", "FLIPPED", "HIDDEN", "MISSING", "LOW", "TOP 3", "TOP 1", "NO ARTIST GIVEN")
        val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
        val LEADING_NUMBER = Regex("^#\\d+\\s+")
        val TRAILING_PLAYS = Regex("\\s+-\\s+\\d+\\s+plays?$")
    }
}
