package com.tanos.inami.model

/** One slice of the space Inami itself takes on the device. */
enum class StorageArea {
    APP,
    LIBRARY_DATA,
    ARTWORK_CACHE,
    SAVED_ARTWORK,
    STREAM_CACHE,
    WAVEFORMS,
    LAST_FM,
    YOUTUBE,
    SOULSEEK,
    TEMPORARY,
    CRASH_REPORTS,
    OTHER,
}

/** How much a clean costs the user; drives the warning shown before it runs. */
enum class CleanRisk {
    /** Rebuilt on demand with no visible loss. */
    SAFE,

    /** Rebuilt, but slower, online-only or with a short visible gap. */
    CAUTION,

    /** Gone for good, or takes a long download to get back. */
    DESTRUCTIVE,
}

enum class StorageCleanTarget(val area: StorageArea, val risk: CleanRisk) {
    ARTWORK_CACHE(StorageArea.ARTWORK_CACHE, CleanRisk.SAFE),
    STREAM_CACHE(StorageArea.STREAM_CACHE, CleanRisk.SAFE),
    WAVEFORMS(StorageArea.WAVEFORMS, CleanRisk.SAFE),
    TEMPORARY_FILES(StorageArea.TEMPORARY, CleanRisk.SAFE),
    EXPIRED_STREAM_LINKS(StorageArea.LIBRARY_DATA, CleanRisk.SAFE),
    CRASH_REPORTS(StorageArea.CRASH_REPORTS, CleanRisk.CAUTION),
    TELEMETRY(StorageArea.LIBRARY_DATA, CleanRisk.DESTRUCTIVE),
    LAST_FM_HISTORY(StorageArea.LAST_FM, CleanRisk.DESTRUCTIVE),
}

data class StorageAreaUsage(
    val area: StorageArea,
    val bytes: Long,
)

data class CleanableItem(
    val target: StorageCleanTarget,
    /** Null when the data lives in database rows that have no file size of their own. */
    val bytes: Long?,
    /** Rows or files, for items better described by a count than by a size. */
    val entries: Int?,
)

data class DeviceStorage(
    val totalBytes: Long,
    val freeBytes: Long,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedFraction: Float get() = if (totalBytes > 0L) usedBytes.toFloat() / totalBytes else 0f
}

data class InamiFootprint(
    val totalBytes: Long,
    val areas: List<StorageAreaUsage>,
    val cleanable: List<CleanableItem>,
    /** True when Android's own per-app statistics were readable; false means the total is a folder sum. */
    val systemMeasured: Boolean,
)

data class LibraryFormatUsage(
    val mimeType: String,
    val songs: Int,
    val bytes: Long,
    val hiResSongs: Int,
    val maxSampleRate: Int?,
)

data class MusicFootprint(
    val songs: Int,
    val bytes: Long,
    val durationMs: Long,
    val downloadedSongs: Int,
    val downloadedBytes: Long,
    val recycledSongs: Int,
    val recycledBytes: Long,
    val onlineSongs: Int,
    val unavailableSongs: Int,
    val formats: List<LibraryFormatUsage>,
)

data class StorageSnapshot(
    val device: DeviceStorage,
    val inami: InamiFootprint,
    val music: MusicFootprint,
    val measuredAtMs: Long,
)

/** Why a track looks forgotten; several can apply at once. */
sealed interface ForgottenReason {
    data class LastActive(val epochSec: Long) : ForgottenReason
    data class NeverPlayed(val addedEpochSec: Long) : ForgottenReason
    data class MostlySkipped(val skips: Int, val starts: Int) : ForgottenReason
}

enum class ForgottenSignalSource { LIBRARY, STREAMING, LAST_FM, TELEMETRY }

data class ForgottenTrack(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUri: String?,
    val mimeType: String?,
    val sizeBytes: Long,
    val durationMs: Long,
    val dateAddedSec: Long,
    /** Newest sign of life from any source, in epoch seconds; null when nothing ever happened. */
    val lastActiveSec: Long?,
    /** Which source supplied [lastActiveSec]. */
    val lastActiveSource: ForgottenSignalSource?,
    val completedPlays: Int,
    val scrobbles: Long,
    val playlistCount: Int,
    val downloadedByInami: Boolean,
    val reasons: List<ForgottenReason>,
)

enum class ForgottenWindow(val days: Int, val label: String) {
    THREE_MONTHS(90, "3 months"),
    SIX_MONTHS(182, "6 months"),
    ONE_YEAR(365, "1 year"),
    TWO_YEARS(730, "2 years"),
}

enum class ForgottenSort { LARGEST, OLDEST, NAME }

data class ForgottenQuery(
    val window: ForgottenWindow = ForgottenWindow.SIX_MONTHS,
    val includePlaylistTracks: Boolean = false,
    val onlyDownloadedByInami: Boolean = false,
    val sort: ForgottenSort = ForgottenSort.LARGEST,
)

data class ForgottenTracksResult(
    val tracks: List<ForgottenTrack>,
    val totalBytes: Long,
    /** Tracks the user chose to keep; hidden from [tracks]. */
    val keptCount: Int,
    /** Liked or loved tracks that would have matched; always hidden. */
    val protectedCount: Int,
    /** True when any Last.fm history, finished or not, fed into the signals. */
    val lastFmLinked: Boolean,
    /** True while a history download is unfinished; what arrived so far is still used. */
    val lastFmPartial: Boolean = false,
    /** True when telemetry counters fed into the signals. */
    val telemetryUsed: Boolean,
)
