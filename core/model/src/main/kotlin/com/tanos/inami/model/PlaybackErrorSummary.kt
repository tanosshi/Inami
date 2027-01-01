package com.tanos.inami.model

/** A plain-language reading of a raw playback error such as "ERROR_CODE_IO_BAD_HTTP_STATUS: HTTP 403". */
data class PlaybackErrorSummary(
    val title: String,
    val message: String,
    val hint: String,
    val canRetry: Boolean,
) {
    companion object {
        const val SOULSEEK_PREFIX = "Soulseek: "

        private val expiredStream = PlaybackErrorSummary(
            title = "This stream has expired",
            message = "The link to this song stopped working and a fresh one couldn't be found.",
            hint = "Try again in a moment, or pick another version of the song.",
            canRetry = true,
        )

        fun from(raw: String): PlaybackErrorSummary {
            val text = raw.uppercase()
            val http = Regex("""HTTP (\d{3})""").find(raw)?.groupValues?.get(1)?.toIntOrNull()
            return when {
                raw.startsWith(SOULSEEK_PREFIX) -> PlaybackErrorSummary(
                    title = "No uploader could send this song",
                    message = "Every uploader sharing it was busy, offline or refused: " +
                        raw.removePrefix(SOULSEEK_PREFIX).replaceFirstChar(Char::lowercase) + ".",
                    hint = "Pick another result for this song, ideally one with a free slot.",
                    canRetry = false,
                )
                "AI MUSIC LISTS" in text -> PlaybackErrorSummary(
                    title = "AI music is hidden",
                    message = raw,
                    hint = "Change this in Settings › Accounts & sources › Hide AI music.",
                    canRetry = false,
                )
                "ONLINE SOURCES DIDN'T ANSWER" in text -> PlaybackErrorSummary(
                    title = "Your online sources didn't answer",
                    message = "Inami couldn't search for this song.",
                    hint = "Check your connection, then try again.",
                    canRetry = true,
                )
                "COULDN'T FIND" in text && "ONLINE" in text -> PlaybackErrorSummary(
                    title = "Couldn't find this song online",
                    message = "None of your online sources has a matching version of this song.",
                    hint = "Try again, or look for another version in Search.",
                    canRetry = true,
                )
                "SECURITYEXCEPTION" in text -> PlaybackErrorSummary(
                    title = "Inami can't open this file",
                    message = "Android no longer lets Inami read the place this song is stored in.",
                    hint = "Allow music access, or add the song's folder again in Settings › Library.",
                    canRetry = true,
                )
                "SAME UNPLAYABLE" in text -> expiredStream
                http == 403 || http == 401 -> PlaybackErrorSummary(
                    title = "The stream was refused",
                    message = "The provider blocked this stream (HTTP $http). This usually means the link expired or the region is restricted.",
                    hint = "Retry to fetch a new link, or pick other sources to try in Settings › Accounts & sources › If a song won't play.",
                    canRetry = true,
                )
                http == 404 || http == 410 || "FILE_NOT_FOUND" in text -> PlaybackErrorSummary(
                    title = "Song not found",
                    message = "The file or stream for this song no longer exists.",
                    hint = "Skip it, or rescan your library if it's a local file.",
                    canRetry = false,
                )
                http == 429 -> PlaybackErrorSummary(
                    title = "Too many requests",
                    message = "The provider asked Inami to slow down (HTTP 429).",
                    hint = "Wait a minute before trying again.",
                    canRetry = true,
                )
                http != null && http >= 500 -> PlaybackErrorSummary(
                    title = "The provider is having trouble",
                    message = "The streaming server answered with an error (HTTP $http).",
                    hint = "It's usually temporary. Try again shortly.",
                    canRetry = true,
                )
                "NETWORK" in text || "TIMEOUT" in text || "UNKNOWNHOST" in text || "UNABLE TO RESOLVE" in text -> PlaybackErrorSummary(
                    title = "Connection problem",
                    message = "Inami couldn't reach the stream. Your connection may be slow or offline.",
                    hint = "Check your connection, then try again.",
                    canRetry = true,
                )
                "REFRESH" in text -> PlaybackErrorSummary(
                    title = "Couldn't load this song",
                    message = "None of your online sources sent its audio.",
                    hint = "Try again in a moment, or pick another version of the song.",
                    canRetry = true,
                )
                "DECOD" in text || "PARSING" in text || "UNSUPPORTED" in text || "FORMAT" in text -> PlaybackErrorSummary(
                    title = "This format can't be played",
                    message = "The audio couldn't be decoded on this device.",
                    hint = "Try another version of the song, or a different output in External Audio.",
                    canRetry = false,
                )
                "REMOTE" in text && "ERROR_CODE" !in text -> PlaybackErrorSummary(
                    title = "Remote playback unavailable",
                    message = raw,
                    hint = "Make sure the other device is online and still sharing its library.",
                    canRetry = true,
                )
                else -> PlaybackErrorSummary(
                    title = "Couldn't play this song",
                    message = "Something went wrong while starting playback.",
                    hint = "Try again, or skip to the next song.",
                    canRetry = true,
                )
            }
        }
    }
}
