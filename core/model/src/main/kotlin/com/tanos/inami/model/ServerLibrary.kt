package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** What the library does with the music of one of the user's servers, or of Taildrive. */
@Serializable
enum class ServerLibraryMode {
    /** It stays on the server's own page. */
    OFF,

    /** Its songs are library songs that stream when played. */
    STREAM,

    /** They are saved to the download folder too; each file takes the place of its online song. */
    DOWNLOAD,
}

/** How far a server's music is in the library. */
data class ServerLibraryStatus(
    val mode: ServerLibraryMode = ServerLibraryMode.OFF,
    val running: Boolean = false,
    /** An update was asked for and waits for its turn or a connection. */
    val waiting: Boolean = false,
    /** The songs that switching off took out are still being removed. */
    val removing: Boolean = false,
    val checked: Int = 0,
    /** 0 while the server hasn't said how much there is. */
    val total: Int = 0,
    val songCount: Int = 0,
    val lastRunAtMs: Long? = null,
    val failure: String? = null,
    val needsDownloadFolder: Boolean = false,
) {
    val enabled: Boolean get() = mode != ServerLibraryMode.OFF
    val busy: Boolean get() = running || waiting || removing
}
