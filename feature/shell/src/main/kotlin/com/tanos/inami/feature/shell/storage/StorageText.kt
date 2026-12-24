package com.tanos.inami.feature.shell.storage

import com.tanos.inami.feature.shell.settings.LastFmLogo
import com.tanos.inami.feature.shell.settings.SoulseekLogo
import com.tanos.inami.feature.shell.settings.YouTubeLogo
import android.content.Context
import android.text.format.Formatter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material.icons.filled.Waves
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.model.CleanRisk
import com.tanos.inami.model.ForgottenReason
import com.tanos.inami.model.ForgottenSignalSource
import com.tanos.inami.model.StorageArea
import com.tanos.inami.model.StorageCleanTarget
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

internal fun formatBytes(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes.coerceAtLeast(0L))

internal fun StorageArea.label(): String = when (this) {
    StorageArea.APP -> "App"
    StorageArea.LIBRARY_DATA -> "Library & settings"
    StorageArea.ARTWORK_CACHE -> "Artwork cache"
    StorageArea.SAVED_ARTWORK -> "Saved artwork"
    StorageArea.STREAM_CACHE -> "Stream cache"
    StorageArea.WAVEFORMS -> "Waveforms"
    StorageArea.LAST_FM -> "Last.fm"
    StorageArea.YOUTUBE -> "YouTube & yt-dlp"
    StorageArea.SOULSEEK -> "Soulseek"
    StorageArea.TEMPORARY -> "Temporary files"
    StorageArea.CRASH_REPORTS -> "Crash reports"
    StorageArea.OTHER -> "Other"
}

internal fun StorageArea.description(): String = when (this) {
    StorageArea.APP -> "Inami itself and its audio engine"
    StorageArea.LIBRARY_DATA -> "Songs, plays, lyrics, playlists and settings"
    StorageArea.ARTWORK_CACHE -> "Covers kept for fast scrolling"
    StorageArea.SAVED_ARTWORK -> "Fetched, embedded and edited covers"
    StorageArea.STREAM_CACHE -> "Audio kept from songs you streamed"
    StorageArea.WAVEFORMS -> "Seek bar shapes"
    StorageArea.LAST_FM -> "Downloaded scrobble history and profile"
    StorageArea.YOUTUBE -> "Downloader and search data"
    StorageArea.SOULSEEK -> "Files saved by Soulseek"
    StorageArea.TEMPORARY -> "Leftovers from downloads and edits"
    StorageArea.CRASH_REPORTS -> "Saved crash details"
    StorageArea.OTHER -> "Fonts, plugins, queue and smaller caches"
}

internal fun StorageArea.icon(): ImageVector = when (this) {
    StorageArea.APP -> Icons.Filled.Android
    StorageArea.LIBRARY_DATA -> Icons.Filled.Storage
    StorageArea.ARTWORK_CACHE -> Icons.Filled.Image
    StorageArea.SAVED_ARTWORK -> Icons.Filled.PhotoLibrary
    StorageArea.STREAM_CACHE -> Icons.Filled.Stream
    StorageArea.WAVEFORMS -> Icons.Filled.Waves
    StorageArea.LAST_FM -> LastFmLogo
    StorageArea.YOUTUBE -> YouTubeLogo
    StorageArea.SOULSEEK -> SoulseekLogo
    StorageArea.TEMPORARY -> Icons.Filled.DeleteSweep
    StorageArea.CRASH_REPORTS -> Icons.Filled.BugReport
    StorageArea.OTHER -> Icons.Filled.Inventory2
}

internal fun StorageCleanTarget.label(): String = when (this) {
    StorageCleanTarget.ARTWORK_CACHE -> "Artwork cache"
    StorageCleanTarget.STREAM_CACHE -> "Stream cache"
    StorageCleanTarget.WAVEFORMS -> "Waveforms"
    StorageCleanTarget.TEMPORARY_FILES -> "Temporary files"
    StorageCleanTarget.EXPIRED_STREAM_LINKS -> "Expired stream links"
    StorageCleanTarget.CRASH_REPORTS -> "Crash reports"
    StorageCleanTarget.TELEMETRY -> "Listening stats"
    StorageCleanTarget.LAST_FM_HISTORY -> "Last.fm history"
}

internal fun StorageCleanTarget.icon(): ImageVector = when (this) {
    StorageCleanTarget.ARTWORK_CACHE -> Icons.Filled.Image
    StorageCleanTarget.STREAM_CACHE -> Icons.Filled.Stream
    StorageCleanTarget.WAVEFORMS -> Icons.Filled.GraphicEq
    StorageCleanTarget.TEMPORARY_FILES -> Icons.Filled.DeleteSweep
    StorageCleanTarget.EXPIRED_STREAM_LINKS -> Icons.Filled.LinkOff
    StorageCleanTarget.CRASH_REPORTS -> Icons.Filled.BugReport
    StorageCleanTarget.TELEMETRY -> Icons.Filled.Analytics
    StorageCleanTarget.LAST_FM_HISTORY -> Icons.Filled.Podcasts
}

/** What the user gets back after the clean; shown in the warning so nothing is lost by surprise. */
internal fun StorageCleanTarget.consequence(): String = when (this) {
    StorageCleanTarget.ARTWORK_CACHE ->
        "Covers load again from your files or the internet as you scroll. Nothing is lost."
    StorageCleanTarget.STREAM_CACHE ->
        "Songs you streamed download again the next time they play, using mobile data if you're not on Wi-Fi."
    StorageCleanTarget.WAVEFORMS -> "Seek bar shapes are drawn again the next time each song plays."
    StorageCleanTarget.TEMPORARY_FILES ->
        "Only files untouched for an hour go. Downloads in progress are left alone."
    StorageCleanTarget.EXPIRED_STREAM_LINKS -> "Old stream addresses that no longer work. Nothing you'd notice."
    StorageCleanTarget.CRASH_REPORTS ->
        "Saved crash details are deleted. If you planned to report a bug, share the report from View logs first."
    StorageCleanTarget.TELEMETRY ->
        "Every local usage counter and the event log are wiped. Your play history and play counts stay."
    StorageCleanTarget.LAST_FM_HISTORY ->
        "Your downloaded scrobble history is deleted. Music Mercy and forgotten tracks lose Last.fm data until you " +
            "download it again from Settings › Accounts & sources › Last.fm, which can take a long time."
}

internal fun CleanRisk.label(): String = when (this) {
    CleanRisk.SAFE -> "Safe"
    CleanRisk.CAUTION -> "Check first"
    CleanRisk.DESTRUCTIVE -> "Can't undo"
}

internal fun ForgottenSignalSource.label(): String = when (this) {
    ForgottenSignalSource.LIBRARY -> "played here"
    ForgottenSignalSource.STREAMING -> "streamed"
    ForgottenSignalSource.LAST_FM -> "scrobbled"
    ForgottenSignalSource.TELEMETRY -> "seen"
}

internal fun ForgottenReason.text(nowSec: Long): String = when (this) {
    is ForgottenReason.LastActive -> "Last heard ${ago(nowSec, epochSec)}"
    is ForgottenReason.NeverPlayed ->
        if (addedEpochSec > 0L) "Never played since added ${ago(nowSec, addedEpochSec)}" else "Never played"
    is ForgottenReason.MostlySkipped -> "Skipped $skips of $starts plays"
}

internal fun ago(nowSec: Long, thenSec: Long): String {
    val days = TimeUnit.SECONDS.toDays((nowSec - thenSec).coerceAtLeast(0L))
    return when {
        days < 1 -> "today"
        days < 2 -> "yesterday"
        days < 31 -> "$days days ago"
        days < 365 -> "${(days / 30.4).roundToInt()} months ago"
        else -> {
            val years = days / 365.0
            if (years < 1.5) "a year ago" else "${years.roundToInt()} years ago"
        }
    }
}

internal fun mimeLabel(mimeType: String?): String {
    val mime = mimeType?.lowercase().orEmpty()
    return when {
        mime.isBlank() || mime == "unknown" -> "Unknown"
        "flac" in mime -> "FLAC"
        "alac" in mime -> "ALAC"
        "mpeg" in mime || "mp3" in mime -> "MP3"
        "mp4" in mime || "m4a" in mime || "aac" in mime -> "AAC"
        "opus" in mime -> "Opus"
        "ogg" in mime || "vorbis" in mime -> "Ogg Vorbis"
        "wav" in mime || "x-wav" in mime -> "WAV"
        "aiff" in mime -> "AIFF"
        "dsf" in mime || "dff" in mime || "dsd" in mime -> "DSD"
        "webm" in mime -> "WebM"
        "ape" in mime -> "APE"
        "wma" in mime || "ms-wma" in mime -> "WMA"
        else -> mime.substringAfter('/').uppercase()
    }
}

internal fun songCount(count: Int): String = if (count == 1) "1 song" else "%,d songs".format(count)
