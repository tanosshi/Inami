package com.tanos.inami.playback.session

import android.content.ContentResolver
import android.net.Uri
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * The player the media session publishes. Its cover already travels to the platform session as a bitmap, but a
 * `content://` artwork address makes system_server check grant permissions through MediaProvider inside every
 * `setMetadata` binder call, which blocked the main thread for up to ~90 ms per track change. The address is
 * re-encoded under a private scheme the platform does not validate; [SessionArtworkBitmapLoader] decodes it back.
 * `file://` covers in app storage are wrapped too: System UI can't open them and logged ENOENT on every frame
 * instead of using the bitmap it was given.
 */
@UnstableApi
internal class SessionArtworkPlayer(player: Player) : ForwardingPlayer(player) {
    private var lastSource: MediaMetadata? = null
    private var lastPublished: MediaMetadata = MediaMetadata.EMPTY

    override fun getMediaMetadata(): MediaMetadata {
        val source = super.getMediaMetadata()
        if (source === lastSource) return lastPublished
        val artwork = source.artworkUri
        val published = if (artwork != null && artwork.scheme in PrivateSchemes) {
            source.buildUpon().setArtworkUri(SessionArtworkUri.wrap(artwork)).build()
        } else {
            source
        }
        lastSource = source
        lastPublished = published
        return published
    }

    private companion object {
        val PrivateSchemes = setOf(ContentResolver.SCHEME_CONTENT, ContentResolver.SCHEME_FILE)
    }
}

internal object SessionArtworkUri {
    private const val SCHEME = "inami-session-art"
    private const val AUTHORITY = "cover"
    private const val SOURCE_PARAM = "source"

    fun wrap(uri: Uri): Uri = Uri.Builder()
        .scheme(SCHEME)
        .authority(AUTHORITY)
        .appendQueryParameter(SOURCE_PARAM, uri.toString())
        .build()

    fun unwrap(uri: Uri): Uri {
        if (uri.scheme != SCHEME) return uri
        return uri.getQueryParameter(SOURCE_PARAM)?.let(Uri::parse) ?: uri
    }
}
