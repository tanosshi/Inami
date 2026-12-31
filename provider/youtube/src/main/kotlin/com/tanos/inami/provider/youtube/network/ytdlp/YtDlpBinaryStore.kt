package com.tanos.inami.provider.youtube.network.ytdlp

import android.content.Context
import com.tanos.inami.network.YtDlpVersions
import com.tanos.inami.provider.youtube.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The yt-dlp file youtubedl-android runs, and which version it is. The library extracts its bundled copy only when
 * the file is missing, so an app update alone would keep running the old one; [syncBundled] swaps it for the copy
 * the app ships unless the user already installed something newer.
 */
@Singleton
class YtDlpBinaryStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    /** Held while the file is swapped or the runtime starts, so neither sees half a file. */
    val lock = Any()

    val binary: File get() = File(File(File(context.noBackupFilesDir, LIBRARY_DIR), BINARY_DIR), BINARY_NAME)

    val bundledVersion: String? by lazy {
        context.getString(R.string.inami_ytdlp_bundled_version).trim().takeIf { YtDlpVersions.parse(it) != null }
    }

    val installedVersion: String? get() = prefs.getString(KEY_VERSION, null)

    val userInstalled: Boolean get() = prefs.getBoolean(KEY_USER, false)

    /** Call before youtubedl-android starts. */
    fun syncBundled() = synchronized(lock) {
        val bundled = bundledVersion ?: return@synchronized
        val file = binary
        if (!file.exists()) {
            record(bundled, user = false)
            return@synchronized
        }
        val installed = installedVersion
        val stale = installed == null || YtDlpVersions.isNewer(bundled, installed)
        if (stale && file.delete()) record(bundled, user = false)
    }

    val automatic: Boolean get() = prefs.getBoolean(KEY_AUTOMATIC, false)

    /** A release that couldn't play songs, or that the user went back from. Only a tap on Update installs it again. */
    var turnedDownVersion: String?
        get() = prefs.getString(KEY_TURNED_DOWN, null)
        set(version) = prefs.edit().putString(KEY_TURNED_DOWN, version).apply()

    fun record(version: String?, user: Boolean, automatic: Boolean = false) {
        prefs.edit().putString(KEY_VERSION, version).putBoolean(KEY_USER, user).putBoolean(KEY_AUTOMATIC, automatic).apply()
    }

    private companion object {
        const val PREFS = "inami_ytdlp"
        const val KEY_VERSION = "version"
        const val KEY_USER = "userInstalled"
        const val KEY_AUTOMATIC = "automatic"
        const val KEY_TURNED_DOWN = "turnedDown"
        const val LIBRARY_DIR = "youtubedl-android"
        const val BINARY_DIR = "yt-dlp"
        const val BINARY_NAME = "yt-dlp"
    }
}
