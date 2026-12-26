package com.tanos.inami.data

import com.tanos.inami.common.MusicServerUris

/** Music that sits on the user's own machines: their servers and Taildrive. It plays from its address as it is. */
object OwnNetwork {
    fun isOwn(uri: String?): Boolean = MusicServerUris.isServer(uri) || TaildriveUris.isTaildrive(uri)

    fun nameOf(uri: String?): String = if (TaildriveUris.isTaildrive(uri)) "Taildrive" else "Your server"
}
