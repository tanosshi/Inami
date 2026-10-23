package com.tanos.inami.data.migration

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads the playlist exports of other music apps and services: M3U/M3U8 (Poweramp, Samsung Music, Musicolet,
 * Auxio, VLC…), PLS, XSPF, WPL/ZPL, ASX, Apple Music / iTunes library XML, Apple Music text exports, CSV from
 * Exportify, TuneMyMusic, Soundiiz and Google Takeout, Spotify account data JSON, plain song lists, and ZIP
 * archives holding any of these.
 */
object ForeignPlaylistParser {
    const val MAX_FILE_BYTES = 64L * 1024 * 1024
    private const val MAX_ARCHIVE_ENTRY_BYTES = 32L * 1024 * 1024
    private const val MAX_ARCHIVE_ENTRIES = 4_000
    private const val HEADER_SEARCH_ROWS = 25

    private val playlistExtensions = setOf("m3u", "m3u8", "pls", "xspf", "wpl", "zpl", "asx", "xml", "csv", "tsv", "json")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(fileName: String, bytes: ByteArray): ForeignParseResult =
        if (bytes.isZip()) parseArchive(bytes) else parseSingle(fileName, bytes)

    private fun parseSingle(fileName: String, bytes: ByteArray): ForeignParseResult {
        val text = decodeText(bytes)
        val extension = fileName.substringAfterLast('.', "").lowercase()
        val head = text.take(4096).trimStart('﻿').trimStart()
        val name = playlistNameFrom(fileName)
        return when {
            head.startsWith("<") -> parseXml(text, head, name)
            head.startsWith("{") || (head.startsWith("[") && extension == "json") -> parseJson(text)
            extension == "pls" || head.startsWith("[playlist]", ignoreCase = true) -> parsePls(text, name)
            extension == "m3u" || extension == "m3u8" || head.startsWith("#EXTM3U", ignoreCase = true) ->
                parseM3u(text, name)
            extension == "csv" || extension == "tsv" -> parseDelimited(text, name)
            extension == "txt" || extension.isEmpty() ->
                parseDelimited(text, name).takeIf { it.playlists.isNotEmpty() } ?: parseSongList(text, name)
            else -> ForeignParseResult(null, emptyList())
        }
    }

    private fun parseArchive(bytes: ByteArray): ForeignParseResult {
        val results = mutableListOf<ForeignParseResult>()
        var budget = MAX_FILE_BYTES
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entries = 0
            while (entries++ < MAX_ARCHIVE_ENTRIES && budget > 0) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val path = entry.name.replace('\\', '/')
                val fileName = path.substringAfterLast('/')
                val extension = fileName.substringAfterLast('.', "").lowercase()
                if (extension !in playlistExtensions || fileName.startsWith(".")) continue
                if (extension == "json" && !fileName.isSpotifyPlaylistJson()) continue
                val data = zip.readCapped(minOf(MAX_ARCHIVE_ENTRY_BYTES, budget)) ?: continue
                budget -= data.size
                results += parseSingle(fileName, data)
            }
        }
        val playlists = results.flatMap { it.playlists }
        val formats = results.mapNotNull { it.format }.toSet()
        val format = when {
            ForeignFormat.SPOTIFY_JSON in formats -> ForeignFormat.SPOTIFY_JSON
            ForeignFormat.TAKEOUT in formats -> ForeignFormat.TAKEOUT
            else -> formats.firstOrNull()
        }
        return ForeignParseResult(format, playlists)
    }

    private fun parseM3u(text: String, fallbackName: String): ForeignParseResult {
        var name = fallbackName
        var display: String? = null
        val tracks = mutableListOf<ForeignTrack>()
        text.lineSequence().forEach { raw ->
            val line = raw.trim().trimStart('﻿')
            when {
                line.isEmpty() -> Unit
                line.startsWith("#PLAYLIST:", ignoreCase = true) ->
                    name = line.substringAfter(':').trim().ifEmpty { name }
                line.startsWith("#EXTINF:", ignoreCase = true) ->
                    display = line.substringAfter(',', "").trim().takeIf(String::isNotEmpty)
                line.startsWith('#') -> Unit
                else -> {
                    tracks += trackFromDisplay(display, location = line)
                    display = null
                }
            }
        }
        return single(ForeignFormat.M3U, name, tracks)
    }

    private fun parseSongList(text: String, name: String): ForeignParseResult {
        val tracks = text.lineSequence()
            .map { it.trim().trimStart('﻿') }
            .filter { it.isNotEmpty() && !it.startsWith('#') }
            .map { trackFromDisplay(it, location = null) }
            .toList()
        return single(ForeignFormat.TEXT, name, tracks)
    }

    private fun parsePls(text: String, name: String): ForeignParseResult {
        val files = sortedMapOf<Int, String>()
        val titles = HashMap<Int, String>()
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            val key = line.substringBefore('=', "").trim().lowercase()
            val value = line.substringAfter('=', "").trim()
            if (value.isEmpty()) return@forEach
            val index = key.dropWhile(Char::isLetter).toIntOrNull() ?: return@forEach
            when {
                key.startsWith("file") -> files[index] = value
                key.startsWith("title") -> titles[index] = value
            }
        }
        return single(ForeignFormat.PLS, name, files.map { (index, file) -> trackFromDisplay(titles[index], file) })
    }

    private fun parseDelimited(text: String, fallbackName: String): ForeignParseResult {
        val delimiter = detectDelimiter(text)
        val rows = readDelimited(text, delimiter)
        val headerIndex = rows.take(HEADER_SEARCH_ROWS).indexOfFirst { DelimitedColumns.from(it) != null }
        if (headerIndex < 0) return ForeignParseResult(null, emptyList())
        val columns = DelimitedColumns.from(rows[headerIndex]) ?: return ForeignParseResult(null, emptyList())
        val grouped = LinkedHashMap<String, MutableList<ForeignTrack>>()
        for (row in rows.subList(headerIndex + 1, rows.size)) {
            val track = columns.track(row) ?: continue
            val playlist = columns.playlist(row) ?: fallbackName
            grouped.getOrPut(playlist) { mutableListOf() } += track
        }
        val format = when {
            columns.videoOnly -> ForeignFormat.TAKEOUT
            delimiter == '\t' -> ForeignFormat.APPLE_TEXT
            else -> ForeignFormat.CSV
        }
        return ForeignParseResult(format, grouped.map { (name, tracks) -> ForeignPlaylist(name, tracks) })
    }

    private fun parseJson(text: String): ForeignParseResult {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject
            ?: return ForeignParseResult(null, emptyList())
        val playlists = (root["playlists"] as? JsonArray)?.mapNotNull { element ->
            val playlist = element as? JsonObject ?: return@mapNotNull null
            val name = playlist.string("name") ?: return@mapNotNull null
            val tracks = (playlist["items"] as? JsonArray).orEmpty().mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                (obj["track"] as? JsonObject)?.let { track ->
                    ForeignTrack(
                        title = track.string("trackName"),
                        artist = track.string("artistName"),
                        album = track.string("albumName"),
                    ).takeIf { it.title != null }
                } ?: (obj["localTrack"] as? JsonObject)?.string("uri")?.let(::spotifyLocalTrack)
            }
            ForeignPlaylist(name, tracks).takeIf { tracks.isNotEmpty() }
        }.orEmpty()
        val liked = (root["tracks"] as? JsonArray)?.mapNotNull { element ->
            val track = element as? JsonObject ?: return@mapNotNull null
            ForeignTrack(
                title = track.string("track"),
                artist = track.string("artist"),
                album = track.string("album"),
            ).takeIf { it.title != null }
        }.orEmpty()
        val all = playlists + listOfNotNull(liked.takeIf { it.isNotEmpty() }?.let { ForeignPlaylist("Liked Songs", it) })
        return ForeignParseResult(ForeignFormat.SPOTIFY_JSON.takeIf { all.isNotEmpty() }, all)
    }

    private fun parseXml(text: String, head: String, fallbackName: String): ForeignParseResult {
        val lowerHead = head.lowercase()
        return when {
            "<plist" in lowerHead -> parseItunes(text)
            "<smil" in lowerHead -> parseWpl(text, fallbackName)
            "<asx" in lowerHead -> parseAsx(text, fallbackName)
            "<playlist" in lowerHead -> parseXspf(text, fallbackName)
            else -> ForeignParseResult(null, emptyList())
        }
    }

    private fun parseItunes(text: String): ForeignParseResult {
        @Suppress("UNCHECKED_CAST")
        val root = SafeXml.readPlist(text) as? Map<String, Any?> ?: return ForeignParseResult(null, emptyList())
        val tracks = (root["Tracks"] as? Map<*, *>).orEmpty().entries.mapNotNull { (id, value) ->
            val dict = value as? Map<*, *> ?: return@mapNotNull null
            val track = ForeignTrack(
                title = dict["Name"] as? String,
                artist = dict["Artist"] as? String,
                album = dict["Album"] as? String,
                location = dict["Location"] as? String,
            )
            (id as? String)?.let { it to track }
        }.toMap()
        val playlists = (root["Playlists"] as? List<*>).orEmpty().mapNotNull { value ->
            val dict = value as? Map<*, *> ?: return@mapNotNull null
            val builtIn = dict["Master"] == true || dict["Distinguished Kind"] != null ||
                dict["Folder"] == true || dict["Visible"] == false
            if (builtIn) return@mapNotNull null
            val name = (dict["Name"] as? String)?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val items = (dict["Playlist Items"] as? List<*>).orEmpty().mapNotNull { item ->
                ((item as? Map<*, *>)?.get("Track ID") as? String)?.let(tracks::get)
            }
            ForeignPlaylist(name, items).takeIf { items.isNotEmpty() }
        }
        return ForeignParseResult(ForeignFormat.ITUNES_XML.takeIf { playlists.isNotEmpty() }, playlists)
    }

    private fun parseXspf(text: String, fallbackName: String): ForeignParseResult {
        val root = SafeXml.readTree(text) ?: return ForeignParseResult(null, emptyList())
        val name = root.child("title")?.text?.takeIf(String::isNotBlank) ?: fallbackName
        val tracks = root.child("tracklist")?.children("track").orEmpty().map { track ->
            ForeignTrack(
                title = track.child("title")?.text,
                artist = track.child("creator")?.text,
                album = track.child("album")?.text,
                location = track.child("location")?.text,
            )
        }.filter { it.title != null || it.location != null }
        return single(ForeignFormat.XSPF, name, tracks)
    }

    private fun parseWpl(text: String, fallbackName: String): ForeignParseResult {
        val root = SafeXml.readTree(text) ?: return ForeignParseResult(null, emptyList())
        val name = root.child("head")?.child("title")?.text?.takeIf(String::isNotBlank) ?: fallbackName
        val tracks = root.descendants("media").mapNotNull { media ->
            val src = media.attributes["src"]?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            ForeignTrack(
                title = media.attributes["tracktitle"],
                artist = media.attributes["trackartist"] ?: media.attributes["albumartist"],
                album = media.attributes["albumtitle"],
                location = src,
            )
        }
        return single(ForeignFormat.WPL, name, tracks)
    }

    private fun parseAsx(text: String, fallbackName: String): ForeignParseResult {
        val root = SafeXml.readTree(text) ?: return ForeignParseResult(null, emptyList())
        val name = root.child("title")?.text?.takeIf(String::isNotBlank) ?: fallbackName
        val tracks = root.children("entry").mapNotNull { entry ->
            val href = entry.child("ref")?.attributes?.get("href")
            val title = entry.child("title")?.text
            if (href.isNullOrBlank() && title.isNullOrBlank()) return@mapNotNull null
            ForeignTrack(title = title, artist = entry.child("author")?.text, location = href)
        }
        return single(ForeignFormat.ASX, name, tracks)
    }

    private fun single(format: ForeignFormat, name: String, tracks: List<ForeignTrack>) =
        if (tracks.isEmpty()) ForeignParseResult(null, emptyList())
        else ForeignParseResult(format, listOf(ForeignPlaylist(name, tracks)))

    private fun trackFromDisplay(display: String?, location: String?): ForeignTrack {
        val split = display?.let(::splitArtistTitle)
        return ForeignTrack(title = split?.second ?: display, artist = split?.first, location = location)
    }

    private fun spotifyLocalTrack(uri: String): ForeignTrack? {
        val parts = uri.removePrefix("spotify:local:").split(':').map {
            runCatching { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }.getOrDefault(it).trim()
        }
        val title = parts.getOrNull(2)?.takeIf(String::isNotEmpty) ?: return null
        return ForeignTrack(title = title, artist = parts.getOrNull(0)?.ifEmpty { null }, album = parts.getOrNull(1)?.ifEmpty { null })
    }

    private fun playlistNameFrom(fileName: String): String {
        val stem = fileName.substringAfterLast('/').substringBeforeLast('.').removeSuffix("-videos").trim()
        return when {
            stem.equals("music library songs", ignoreCase = true) -> "YouTube Music library"
            stem.isEmpty() -> "Imported playlist"
            else -> stem
        }
    }

    private fun String.isSpotifyPlaylistJson(): Boolean =
        startsWith("Playlist", ignoreCase = true) || startsWith("YourLibrary", ignoreCase = true)

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.trim()?.takeIf(String::isNotEmpty)
}

internal fun splitArtistTitle(value: String): Pair<String, String>? {
    val delimiter = listOf(" - ", " – ", " — ").firstOrNull(value::contains) ?: return null
    val artist = value.substringBefore(delimiter).trim()
    val title = value.substringAfter(delimiter).trim()
    return (artist to title).takeIf { artist.isNotEmpty() && title.isNotEmpty() }
}

/** Header of a spreadsheet export: which column holds which field, matched by the names services use. */
internal class DelimitedColumns private constructor(
    private val title: Int,
    private val artist: Int,
    private val album: Int,
    private val playlist: Int,
    private val location: Int,
    private val videoId: Int,
) {
    val videoOnly: Boolean get() = title < 0 && videoId >= 0

    fun track(row: List<String>): ForeignTrack? {
        val video = row.cell(videoId)?.takeIf(youTubeVideoId::matches)
        val track = ForeignTrack(
            title = row.cell(title),
            artist = row.cell(artist),
            album = row.cell(album),
            location = row.cell(location),
            videoId = video,
        )
        return track.takeIf { it.title != null || it.videoId != null || it.location != null }
    }

    fun playlist(row: List<String>): String? = row.cell(playlist)

    private fun List<String>.cell(index: Int): String? =
        if (index < 0) null else getOrNull(index)?.trim()?.takeIf(String::isNotEmpty)

    companion object {
        private val titleNames = listOf("trackname", "tracktitle", "songtitle", "songname", "title", "track", "song", "name")
        private val artistNames = listOf("artistnames", "artistname", "artists", "artist", "trackartist", "creator", "performer", "albumartist")
        private val albumNames = listOf("albumname", "albumtitle", "album", "release")
        private val playlistNames = listOf("playlistname", "playlisttitle", "playlist")
        private val locationNames = listOf("location", "filepath", "path", "file", "filename")
        private val videoNames = listOf("videoid")

        fun from(header: List<String>): DelimitedColumns? {
            val normalized = header.map { cell -> cell.lowercase().filter(Char::isLetterOrDigit) }
            fun find(names: List<String>): Int = names.firstNotNullOfOrNull { name ->
                normalized.indexOf(name).takeIf { it >= 0 }
            } ?: -1
            val columns = DelimitedColumns(
                title = find(titleNames),
                artist = find(artistNames),
                album = find(albumNames),
                playlist = find(playlistNames),
                location = find(locationNames),
                videoId = find(videoNames),
            )
            // Takeout playlist files are only a video id and a timestamp; wider id-only tables are comments or uploads.
            val usable = columns.title >= 0 || (columns.videoId >= 0 && normalized.count(String::isNotEmpty) <= 3)
            return columns.takeIf { usable }
        }
    }
}

internal fun detectDelimiter(text: String): Char {
    val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
    var inQuotes = false
    val counts = HashMap<Char, Int>()
    for (char in firstLine) {
        if (char == '"') inQuotes = !inQuotes
        if (!inQuotes && (char == ',' || char == '\t' || char == ';')) counts[char] = (counts[char] ?: 0) + 1
    }
    return counts.maxByOrNull { it.value }?.key ?: ','
}

internal fun readDelimited(text: String, delimiter: Char): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cell = StringBuilder()
    var inQuotes = false
    var index = 0
    val source = text.trimStart('﻿')
    while (index < source.length) {
        val char = source[index]
        when {
            inQuotes && char == '"' && source.getOrNull(index + 1) == '"' -> { cell.append('"'); index++ }
            char == '"' && (inQuotes || cell.isEmpty()) -> inQuotes = !inQuotes
            !inQuotes && char == delimiter -> { row += cell.toString(); cell.setLength(0) }
            !inQuotes && (char == '\n' || char == '\r') -> {
                if (char == '\r' && source.getOrNull(index + 1) == '\n') index++
                row += cell.toString()
                cell.setLength(0)
                if (row.any(String::isNotBlank)) rows += row
                row = mutableListOf()
            }
            else -> cell.append(char)
        }
        index++
    }
    row += cell.toString()
    if (row.any(String::isNotBlank)) rows += row
    return rows
}

internal fun decodeText(bytes: ByteArray): String {
    fun at(index: Int) = bytes.getOrNull(index)?.toInt()?.and(0xFF)
    return when {
        at(0) == 0xFF && at(1) == 0xFE -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        at(0) == 0xFE && at(1) == 0xFF -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        bytes.size >= 4 && at(1) == 0 && at(3) == 0 && at(0) != 0 -> String(bytes, Charsets.UTF_16LE)
        else -> runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        }.getOrElse { String(bytes, charset("windows-1252")) }
    }
}

private fun ByteArray.isZip(): Boolean =
    size >= 4 && this[0] == 0x50.toByte() && this[1] == 0x4B.toByte() && this[2] == 0x03.toByte() && this[3] == 0x04.toByte()

/** Reads at most [limit] bytes; null when the entry is larger, so an oversized entry is skipped instead of cut. */
internal fun InputStream.readCapped(limit: Long): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        total += read
        if (total > limit) return null
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}
