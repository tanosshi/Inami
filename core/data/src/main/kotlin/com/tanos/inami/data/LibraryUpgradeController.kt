package com.tanos.inami.data

import kotlinx.coroutines.flow.Flow
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.StateFlow

enum class LibraryUpgradePhase { IDLE, SCANNING, READY, UPGRADING, CANCELLING }

enum class LibraryUpgradeBlocker { SOULSEEK_DISABLED, SOULSEEK_SIGNED_OUT, SHARING_OFF, NO_DOWNLOAD_FOLDER, WAITS_FOR_WIFI }

sealed interface LibraryUpgradeStatus {
    data object Waiting : LibraryUpgradeStatus
    data object Searching : LibraryUpgradeStatus
    data class Downloading(val peer: String, val attempt: Int, val attempts: Int) : LibraryUpgradeStatus
    data object Indexing : LibraryUpgradeStatus
    data object Enriching : LibraryUpgradeStatus
    data class Upgraded(val replacement: Song, val originalRecycled: Boolean) : LibraryUpgradeStatus
    data object NotFound : LibraryUpgradeStatus
    data class Failed(val reason: String) : LibraryUpgradeStatus
}

val LibraryUpgradeStatus.isWorking: Boolean
    get() = this is LibraryUpgradeStatus.Searching || this is LibraryUpgradeStatus.Downloading ||
        this is LibraryUpgradeStatus.Indexing || this is LibraryUpgradeStatus.Enriching

val LibraryUpgradeStatus.isUpgradable: Boolean
    get() = this is LibraryUpgradeStatus.Waiting || this is LibraryUpgradeStatus.NotFound ||
        this is LibraryUpgradeStatus.Failed

data class LibraryUpgradeItem(val song: Song, val status: LibraryUpgradeStatus)

data class LibraryUpgradeSummary(val upgraded: Int, val notFound: Int, val failed: Int, val cancelled: Boolean)

data class LibraryUpgradeState(
    val phase: LibraryUpgradePhase = LibraryUpgradePhase.IDLE,
    val items: List<LibraryUpgradeItem> = emptyList(),
    val selectedIds: Set<Long> = emptySet(),
    val librarySize: Int = 0,
    val runTotal: Int = 0,
    val runDone: Int = 0,
    val currentId: Long? = null,
    val lastRun: LibraryUpgradeSummary? = null,
    val blocker: LibraryUpgradeBlocker? = null,
    val scanError: String? = null,
)

/**
 * Finds lossy local songs and swaps each for a lossless copy from an online source. Only the full build has one;
 * the play build has no implementation at all.
 */
interface LibraryUpgradeController {
    val state: StateFlow<LibraryUpgradeState>

    fun scan()

    /** What keeps a run from starting right now; null when nothing does. */
    val blocker: Flow<LibraryUpgradeBlocker?>

    fun toggle(songId: Long)

    fun selectAll()

    fun clearSelection()

    fun dismiss(songId: Long)

    fun dismissLastRun()

    fun retryIssues()

    fun start(onlyIds: Set<Long>? = null)

    fun cancel()
}

val LOSSLESS_AUDIO_EXTENSIONS = setOf("flac", "wav", "wave", "alac", "aiff", "aif", "ape", "dsf", "dff")
private const val LOSSLESS_BITRATE_FLOOR = 700_000

fun Song.needsLosslessUpgrade(): Boolean {
    val mime = mimeType.orEmpty().lowercase()
    val extension = fileExtension()
    val lossless = extension in LOSSLESS_AUDIO_EXTENSIONS ||
        LOSSLESS_AUDIO_EXTENSIONS.any { mime.endsWith("/$it") || mime.endsWith("/x-$it") } ||
        (bitrate ?: 0) >= LOSSLESS_BITRATE_FLOOR
    return !lossless
}

fun Song.audioFormat(): String = fileExtension().uppercase().ifBlank {
    mimeType?.substringAfterLast('/')?.removePrefix("x-")?.uppercase().orEmpty()
}.ifBlank { "Unknown" }

fun Song.audioFormatLabel(): String {
    val kbps = bitrate?.takeIf { it > 0 }?.let { "${it / 1_000} kbps" }
    return listOfNotNull(audioFormat(), kbps).joinToString(" · ")
}

private fun Song.fileExtension(): String {
    val name = sourceUri.substringBefore('?').substringAfterLast('/').substringAfterLast("%2F").substringAfterLast("%2f")
    val extension = name.substringAfterLast('.', "")
    return extension.takeIf { it.length in 1..5 && it.all(Char::isLetterOrDigit) }?.lowercase().orEmpty()
}
