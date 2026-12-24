package com.tanos.inami.data

import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SoulseekSearchItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class SoulseekPickerState(
    val track: RemoteTrack,
    val format: DownloadFormat,
    val embedThumbnail: Boolean,
    val query: String,
    val items: List<SoulseekSearchItem>,
    val isSearching: Boolean,
    /** Why the last search failed; null when it worked. */
    val error: String? = null,
)

enum class SoulseekTransferPhase { WAITING_FOR_WIFI, SEARCHING, DOWNLOADING, SAVED, FAILED }

data class SoulseekTransfer(
    val id: Long,
    val title: String,
    val phase: SoulseekTransferPhase,
    val message: String? = null,
)

/** What became of a download that was asked for. */
sealed interface TrackDownloadStart {
    /** Runs in the download list under [downloadId]. */
    data class Queued(val downloadId: String) : TrackDownloadStart

    /** Finished: Soulseek transfers are over by the time they are reported. */
    data class Saved(val libraryUri: String?) : TrackDownloadStart

    data class Failed(val reason: String) : TrackDownloadStart

    /** It starts by itself on Wi-Fi, or once the person allows mobile data. */
    data object WaitingForWifi : TrackDownloadStart

    /** The person is asked something first: which file to take, or what the download still needs. */
    data object Asked : TrackDownloadStart
}

/**
 * Routes song downloads (Soulseek or yt-dlp) and Soulseek streams. Only the full build provides one; callers get it
 * as an `Optional` and hide downloads when it is missing.
 */
interface SoulseekDownloadController {
    val picker: StateFlow<SoulseekPickerState?>

    val status: StateFlow<String?>

    /** Uploader of the song whose stream just failed, offered to the user to ignore or block. */
    val failedUploader: StateFlow<String?>

    /** The signed-in Soulseek account, or null while signed out. */
    val soulseekAccount: Flow<String?>

    /** Lowercased uploaders to leave out of results shown right now. */
    val hiddenUploaders: StateFlow<Set<String>>

    /** Searches and downloads this controller runs, newest last; finished ones stay until dismissed. */
    val transfers: StateFlow<List<SoulseekTransfer>>

    /** Signs in and remembers the account; failures are [com.tanos.inami.common.UserFacingException]s. */
    suspend fun signIn(username: String, password: String): String

    fun consumeStatus()

    fun dismissFinishedTransfers()

    fun dismiss()

    fun warmUp()

    suspend fun streamItem(
        item: SoulseekSearchItem,
        title: String,
        artist: String?,
        pool: List<SoulseekSearchItem> = emptyList(),
        album: String? = null,
        artworkUri: String? = null,
    )

    fun stopStream()

    /**
     * Tells the person how it goes and asks when something is missing. A Soulseek transfer goes on when the caller is
     * cancelled, so leaving a page doesn't stop it.
     */
    suspend fun startDownload(
        track: RemoteTrack,
        format: DownloadFormat,
        embedThumbnail: Boolean = true,
        fallbackToYtDlpIfNoMatch: Boolean = false,
        pickFirstMatch: Boolean = false,
    ): TrackDownloadStart

    /** Downloads without toasts or a picker and says how it went. A Soulseek transfer suspends until it ends. */
    suspend fun startQuietDownload(track: RemoteTrack, format: DownloadFormat): TrackDownloadStart

    /** Starts downloads that wait for Wi-Fi right away. */
    fun useMobileData()

    /** Gives up on downloads that wait for Wi-Fi. */
    fun dropWaiting()

    suspend fun research(query: String)

    suspend fun pick(item: SoulseekSearchItem)

    suspend fun useYtDlp()
}
