package com.tanos.inami.common.diagnostics

import android.content.Context
import java.io.File

/**
 * Generated test songs from the Performance lab. Their media URIs use [SCHEME] (`inami-fake://library/<artist>/<album>/<file>?id=`),
 * so scans never remove them, the enricher and Last.fm skip them, and playback maps them to [toneFile].
 */
object FakeLibrary {
    const val SCHEME = "inami-fake"
    const val AUTHORITY = "library"
    const val URI_PREFIX = "$SCHEME://"

    /** Fake song ids start here so they never meet MediaStore ids (positive, small) or SAF ids (negative). */
    const val ID_BASE = 7_000_000_000_000L

    /** Lower and upper bound for an indexed `mediaUri` range scan over fake rows. */
    const val URI_LOW = "$SCHEME:"
    const val URI_HIGH = "$SCHEME;"

    fun isFake(uri: String?): Boolean = uri != null && uri.startsWith(URI_PREFIX)

    fun root(context: Context): File = File(context.filesDir, "fake_library")

    fun artworkDir(context: Context): File = File(root(context), "art")

    fun artistArtDir(context: Context): File = File(root(context), "artists")

    fun toneFile(context: Context): File = File(root(context), "tone.wav")

    fun catalogFile(context: Context): File = File(root(context), "catalog.txt")
}
