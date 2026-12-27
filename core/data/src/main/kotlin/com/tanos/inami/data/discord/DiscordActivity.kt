package com.tanos.inami.data.discord

import com.tanos.inami.model.Song
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.Locale
import kotlin.math.abs

/** The current song as Discord needs it; [startedAtMs] is wall-clock time of position zero, null while paused. */
internal data class DiscordTrack(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val playing: Boolean,
    val startedAtMs: Long?,
    /** The cover Inami shows for the song, when it already sits on a public picture host. */
    val webCover: String? = null,
    /** The picture of the YouTube upload the song plays from: right for the song, but a video still. */
    val uploadStill: String? = null,
) {
    val coverKey: String = listOf(artist, title, album).joinToString("\u001f") { it.trim().lowercase(Locale.ROOT) }

    companion object {
        fun of(song: Song, durationMs: Long, playing: Boolean, positionMs: Long, nowMs: Long) = DiscordTrack(
            title = song.title,
            artist = song.artist,
            album = song.album.takeUnless { it.trim().lowercase(Locale.ROOT) in UNKNOWN_ALBUMS }.orEmpty(),
            durationMs = durationMs.takeIf { it > 0L } ?: song.durationMs,
            playing = playing,
            startedAtMs = if (playing) nowMs - positionMs.coerceAtLeast(0L) else null,
            webCover = DiscordCoverLinks.webCover(song.artworkUri),
            uploadStill = DiscordCoverLinks.uploadStill(song),
        )

        private val UNKNOWN_ALBUMS = setOf("<unknown>", "unknown", "unknown album")
    }
}

/** One activity as sent, compared loosely so position drift never counts as a change; a seek does. */
internal data class DiscordCard(
    val name: String,
    val details: String,
    val state: String?,
    val largeImage: String?,
    val largeText: String?,
    val startMs: Long?,
    val endMs: Long?,
) {
    fun looksLike(other: DiscordCard?): Boolean {
        if (other == null) return false
        fun near(a: Long?, b: Long?) = a == b || (a != null && b != null && abs(a - b) < TIME_SLACK_MS)
        return copy(startMs = null, endMs = null) == other.copy(startMs = null, endMs = null) &&
            near(startMs, other.startMs) && near(endMs, other.endMs)
    }

    fun toJson(): JsonObject = buildJsonObject {
        put("application_id", DiscordConfig.APPLICATION_ID)
        put("type", TYPE_LISTENING)
        put("name", name)
        put("status_display_type", DISPLAY_NAME)
        put("details", details)
        state?.let { put("state", it) }
        if (startMs != null) {
            putJsonObject("timestamps") {
                put("start", startMs)
                endMs?.let { put("end", it) }
            }
        }
        if (largeImage != null) {
            putJsonObject("assets") {
                put("large_image", largeImage)
                largeText?.let { put("large_text", it) }
            }
        }
    }

    companion object {
        const val TIME_SLACK_MS = 2_500L
        private const val TYPE_LISTENING = 2
        private const val DISPLAY_NAME = 0
        private const val MAX_TEXT = 128
        private const val FALLBACK_NAME = "Inami"

        /**
         * "Listening to <Artist>": the activity name is what Discord prints after "Listening to", so the artist takes it
         * the song and artist fill the lines below, and the album shows on hovering the cover, its only picture.
         */
        fun of(track: DiscordTrack, coverAsset: String?): DiscordCard {
            val artist = artistLine(track.artist)
            val album = fit(track.album)
            val start = track.startedAtMs
            return DiscordCard(
                name = artist ?: FALLBACK_NAME,
                details = fit(track.title) ?: "Unknown song",
                state = artist,
                largeImage = coverAsset,
                largeText = album ?: fit(track.title),
                startMs = start,
                endMs = if (start != null && track.durationMs > 0L) start + track.durationMs else null,
            )
        }

        /** Multi-value tag separators read badly on a profile; "A; B" becomes "A, B". Slashes stay, for AC/DC. */
        fun artistLine(raw: String): String? {
            val names = raw.split(';', '\u0000')
                .map(String::trim)
                .filter(String::isNotEmpty)
                .distinctBy { it.lowercase(Locale.ROOT) }
            if (names.isEmpty() || names.singleOrNull()?.lowercase(Locale.ROOT) in UNKNOWN_ARTISTS) return null
            return fit(names.joinToString(", "))
        }

        /** Discord takes 2 to 128 characters per line: one letter gets a blank pad, overflow gets an ellipsis. */
        fun fit(raw: String): String? {
            val text = raw.replace(WHITESPACE, " ").trim()
            return when {
                text.isEmpty() -> null
                text.length == 1 -> "$text\u2800"
                text.length > MAX_TEXT -> text.take(MAX_TEXT - 1).trimEnd() + "…"
                else -> text
            }
        }

        private val WHITESPACE = Regex("\\s+")
        private val UNKNOWN_ARTISTS = setOf("<unknown>", "unknown", "unknown artist")
    }
}

/** Discord drops presence updates past roughly one per second and five per twenty seconds. */
internal class DiscordSendWindow(
    private val minGapMs: Long = 1_200L,
    private val burstWindowMs: Long = 20_000L,
    private val burstLimit: Int = 5,
) {
    private val sent = ArrayDeque<Long>()

    /** Milliseconds to wait before the next send, or 0 after taking a slot at [nowMs]. */
    @Synchronized
    fun reserve(nowMs: Long): Long {
        while (sent.isNotEmpty() && nowMs - sent.first() >= burstWindowMs) sent.removeFirst()
        var allowedAt = sent.lastOrNull()?.plus(minGapMs) ?: 0L
        if (sent.size >= burstLimit) allowedAt = maxOf(allowedAt, sent.first() + burstWindowMs)
        if (nowMs < allowedAt) return allowedAt - nowMs
        sent.addLast(nowMs)
        return 0L
    }

    @Synchronized
    fun reset() = sent.clear()
}
