package com.tanos.inami.provider.youtube.network.ytdlp

import com.tanos.inami.network.YtDlpAddress
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * What yt-dlp would have found out by itself, for `--load-info-json`. There is no `webpage_url` on purpose: with one,
 * a failed transfer sends yt-dlp back to the YouTube page that had already turned it away.
 */
internal fun YtDlpAddress.toInfoJson(): String {
    val webm = mimeType?.contains("webm", ignoreCase = true) == true
    return buildJsonObject {
        put("_type", "video")
        put("id", videoId)
        put("title", title)
        if (artist.isNotBlank()) put("artist", artist)
        put("extractor", "youtube")
        put("extractor_key", "Youtube")
        // yt-dlp takes the last one that loads.
        putJsonArray("thumbnails") {
            listOfNotNull("https://i.ytimg.com/vi/$videoId/hqdefault.jpg", thumbnailUrl).distinct().forEachIndexed { index, url ->
                addJsonObject {
                    put("id", index.toString())
                    put("url", url)
                    put("preference", index)
                }
            }
        }
        putJsonArray("formats") {
            addJsonObject {
                put("format_id", "inami")
                put("url", this@toInfoJson.url)
                put("ext", if (webm) "webm" else "m4a")
                put("vcodec", "none")
                put("acodec", if (webm) "opus" else "mp4a.40.2")
                put("protocol", "https")
                putJsonObject("http_headers") { httpHeaders.forEach { (name, value) -> put(name, value) } }
                // YouTube slows down requests for a whole file.
                putJsonObject("downloader_options") { put("http_chunk_size", CHUNK_BYTES) }
            }
        }
    }.toString()
}

private const val CHUNK_BYTES = 10L * 1024 * 1024
