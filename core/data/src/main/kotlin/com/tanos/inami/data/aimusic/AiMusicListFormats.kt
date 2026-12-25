package com.tanos.inami.data.aimusic

import com.tanos.inami.common.unescapeHtml
import com.tanos.inami.model.AiArtist
import com.tanos.inami.model.AiMusicList
import java.io.IOException
import java.io.InputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream

/** Reads the lists as their sites publish them, and the short form Inami keeps: one "channel, tab, name" line each. */
internal object AiMusicListFormats {
    private val json = Json { ignoreUnknownKeys = true }
    private val spotAiRow = Regex("""<tr data-name="[^"]*">\s*<td>([^<]+)</td>""")

    /** A page that changed its layout or an error page must not replace a working list with next to nothing. */
    private const val FEWEST_ARTISTS = 100

    fun url(list: AiMusicList): String = when (list) {
        AiMusicList.SPOT_AI -> "https://spot-the-ai.com/list/"
        AiMusicList.AIMUSIC_BLOCKLIST -> "https://raw.githubusercontent.com/mankidev/aimusic-blocklist/main/data/blocklist.json"
        AiMusicList.SURASSHU -> error("The surasshu list ships with the app")
    }

    @OptIn(ExperimentalSerializationApi::class)
    fun parseDownload(list: AiMusicList, body: InputStream): List<AiArtist> {
        val artists = when (list) {
            AiMusicList.SPOT_AI -> spotAiRow.findAll(body.bufferedReader().readText())
                .map { AiArtist(it.groupValues[1].unescapeHtml().trim(), channelId = null) }
                .toList()
            AiMusicList.AIMUSIC_BLOCKLIST -> json.decodeFromStream<PublishedBlocklist>(body).artists
                .map { AiArtist(it.name, it.channelId.ifBlank { null }) }
            AiMusicList.SURASSHU -> error("The surasshu list ships with the app")
        }
        if (artists.size < FEWEST_ARTISTS) throw IOException("$list has only ${artists.size} artists; its format may have changed")
        return artists
    }

    fun encode(artists: List<AiArtist>): String = buildString {
        artists.forEach { artist ->
            append(artist.channelId.orEmpty()).append('\t')
            append(artist.name.replace('\n', ' ').replace('\r', ' ')).append('\n')
        }
    }

    fun decode(lines: Sequence<String>): List<AiArtist> = lines.mapNotNull { line ->
        val tab = line.indexOf('\t')
        if (tab < 0) null else AiArtist(name = line.substring(tab + 1), channelId = line.substring(0, tab).ifEmpty { null })
    }.toList()

    @Serializable
    private data class PublishedBlocklist(val artists: List<PublishedArtist>)

    @Serializable
    private data class PublishedArtist(val name: String = "", val channelId: String = "")
}
