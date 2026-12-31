package com.tanos.inami.provider.youtube.network.ytdlp

import android.util.Log
import com.tanos.inami.provider.youtube.network.recovery.YouTubeTrial
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton

/** Which yt-dlp a file is and who put it there. */
internal data class YtDlpCopy(val version: String?, val user: Boolean, val automatic: Boolean = false)

/** Swaps the yt-dlp file and keeps the previous one until the new one has proven itself. */
@Singleton
class YtDlpCopies @Inject constructor(
    private val store: YtDlpBinaryStore,
    private val trial: YouTubeTrial,
) {
    private val previous: File get() = File(store.binary.parentFile, PREVIOUS_NAME)
    private val newer: File get() = File(store.binary.parentFile, NEWER_NAME)

    internal val current: YtDlpCopy get() = YtDlpCopy(store.installedVersion, store.userInstalled, store.automatic)

    /**
     * Swaps [candidate] in place of the running copy in one atomic rename; running yt-dlp processes keep the file they
     * opened. The new copy must report its version, or the previous one is put back. The previous copy is left for
     * [keepTheOneThatPlays] or [dropPrevious].
     */
    internal suspend fun install(candidate: File, copy: YtDlpCopy, reportedVersion: suspend () -> String?) {
        synchronized(store.lock) {
            if (store.binary.exists()) Files.copy(store.binary.toPath(), previous.toPath(), StandardCopyOption.REPLACE_EXISTING)
            use(candidate)
        }
        val reported = runCatching { reportedVersion() }.getOrNull()
        if (copy.version != null && reported != copy.version) {
            synchronized(store.lock) { if (previous.exists()) use(previous) }
            throw IOException("The new yt-dlp didn't start, kept the previous one")
        }
        store.record(copy.version ?: reported, copy.user, copy.automatic)
    }

    /**
     * False when the previous copy came back, which takes both: it plays songs and the new one doesn't. When neither
     * does, YouTube or the connection is the problem, and the newer copy is the likelier one to recover.
     */
    internal suspend fun keepTheOneThatPlays(before: YtDlpCopy, after: YtDlpCopy): Boolean {
        if (!previous.exists() || trial.toolWorks()) {
            dropPrevious()
            return true
        }
        synchronized(store.lock) {
            Files.copy(store.binary.toPath(), newer.toPath(), StandardCopyOption.REPLACE_EXISTING)
            use(previous)
            store.record(before.version, before.user, before.automatic)
        }
        if (trial.toolWorks()) {
            newer.delete()
            store.turnedDownVersion = after.version
            Log.w(TAG, "yt-dlp ${after.version} can't play songs, back to ${before.version}")
            return false
        }
        synchronized(store.lock) {
            use(newer)
            store.record(after.version, after.user, after.automatic)
        }
        return true
    }

    internal fun dropPrevious() {
        previous.delete()
    }

    private fun use(copy: File) {
        Files.move(copy.toPath(), store.binary.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private companion object {
        const val TAG = "YtDlpCopies"
        const val PREVIOUS_NAME = "yt-dlp.previous"
        const val NEWER_NAME = "yt-dlp.newer"
    }
}
