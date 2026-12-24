package com.tanos.inami.data

import com.tanos.inami.common.UserFacingException
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.TaildriveFile
import com.tanos.inami.model.TaildriveListing
import com.tanos.inami.model.TaildrivePath
import com.tanos.inami.model.TaildriveSettings
import com.tanos.inami.model.TaildriveTapAction
import com.tanos.inami.model.TaildriveTransfer
import kotlinx.coroutines.flow.Flow
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

interface TaildriveRepository {
    fun observeSettings(): Flow<TaildriveSettings>

    suspend fun setStartFolder(path: TaildrivePath?)

    suspend fun setTapAction(action: TaildriveTapAction)

    suspend fun list(path: TaildrivePath): TaildriveListing

    suspend fun prepareStreaming(songs: List<TaildriveFile>, artworkUrl: String?): List<MediaItemSpec>

    fun prepareDownload(song: TaildriveFile): Flow<TaildriveTransfer>

    suspend fun download(song: TaildriveFile)

    suspend fun downloadFolder(folder: TaildrivePath)

    fun observeTransfers(): Flow<Map<String, TaildriveTransfer>>

    fun observeSavedSongs(): Flow<Set<String>>

    suspend fun cancelTransfer(path: TaildrivePath)
}

enum class TaildriveFailure {
    OFFLINE_MODE,
    UNREACHABLE,
    TIMEOUT,
    DEVICE_OFFLINE,
    NOT_FOUND,
    ACCESS_DENIED,
    SERVER,
    BAD_RESPONSE,
    NO_DOWNLOAD_FOLDER,
}

class TaildriveException(
    val failure: TaildriveFailure,
    cause: Throwable? = null,
    detail: String? = null,
) : UserFacingException(detail ?: failure.message, cause)

val TaildriveFailure.message: String
    get() = when (this) {
        TaildriveFailure.OFFLINE_MODE -> "Offline mode is on. Turn it off in Settings › Data & offline to reach Taildrive."
        TaildriveFailure.UNREACHABLE ->
            "Can't reach Taildrive. Check that Tailscale is connected and Inami isn't excluded from the VPN."
        TaildriveFailure.TIMEOUT -> "Taildrive took too long to answer. Check your connection and try again."
        TaildriveFailure.DEVICE_OFFLINE ->
            "The sharing device didn't answer. It may be offline, or your tailnet policy doesn't grant this phone " +
                "tailscale.com/cap/drive access to its shares."
        TaildriveFailure.NOT_FOUND -> "This folder or song no longer exists on Taildrive."
        TaildriveFailure.ACCESS_DENIED -> "Your tailnet policy doesn't let this device open this share."
        TaildriveFailure.SERVER -> "The sharing device couldn't open this folder."
        TaildriveFailure.BAD_RESPONSE -> "Taildrive sent a reply Inami couldn't read."
        TaildriveFailure.NO_DOWNLOAD_FOLDER -> "Choose a download folder to save songs from Taildrive."
    }

object TaildriveUris {
    const val HOST = "100.100.100.100"
    const val PORT = 8080
    private val ROOT = "http://$HOST:$PORT/".toHttpUrl()

    fun mediaId(path: TaildrivePath): String = "taildrive:${path.key}"

    fun isTaildrive(uri: String?): Boolean = uri?.toHttpUrlOrNull()?.let { it.host == HOST && it.port == PORT } == true

    fun urlOf(path: TaildrivePath, folder: Boolean = false): String = ROOT.newBuilder().apply {
        path.segments.forEach(::addPathSegment)
        if (folder) addPathSegment("")
    }.build().toString()

    fun parse(input: String): TaildrivePath? {
        val trimmed = input.trim().ifEmpty { return null }
        val url = trimmed.toHttpUrlOrNull()?.takeIf { it.host == HOST }
            ?: ROOT.resolve(trimmed.trimStart('/'))
            ?: return null
        return TaildrivePath(url.pathSegments.filter(String::isNotEmpty))
    }
}
