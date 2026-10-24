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
)

enum class SoulseekTransferPhase { SEARCHING, DOWNLOADING, SAVED, FAILED }

data class SoulseekTransfer(
    val id: Long,
    val title: String,
    val phase: SoulseekTransferPhase,
    val message: String? = null,
)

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

    suspend fun startDownload(
        track: RemoteTrack,
        format: DownloadFormat,
        embedThumbnail: Boolean = true,
        fallbackToYtDlpIfNoMatch: Boolean = false,
        pickFirstMatch: Boolean = false,
        quiet: Boolean = false,
    ): String?

    suspend fun research(query: String)

    suspend fun pick(item: SoulseekSearchItem)

    suspend fun useYtDlp()
}
