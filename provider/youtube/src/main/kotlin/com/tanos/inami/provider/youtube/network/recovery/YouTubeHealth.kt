package com.tanos.inami.provider.youtube.network.recovery

import com.tanos.inami.network.youtubeVideoIdOf
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

internal enum class YouTubeAlarm {
    /** No source could play the last few songs. */
    SONGS,

    /** Only yt-dlp keeps failing: songs still play, downloads and imports don't. */
    TOOL,
}

/**
 * Notices when YouTube itself broke something: several different songs in a row fail, none works in between, and
 * neither the songs nor the connection explain it.
 */
@Singleton
class YouTubeHealth internal constructor(private val now: () -> Long) {
    @Inject
    constructor() : this(System::currentTimeMillis)

    private val songs = LinkedHashMap<String, Long>()
    private val tool = LinkedHashMap<String, Long>()

    /**
     * Songs whose addresses were found but refused while playing. Finding the next address says nothing about them, so
     * only time or a repair clears these.
     */
    private val blocked = LinkedHashMap<String, Long>()
    private val refusals = smallMap<Int>()

    /** Queue addresses of songs that play from another page, such as one queued by name only. */
    private val queuedAs = smallMap<String>()

    /** What went wrong per song so far; a lookup that runs out of time has no result of its own to judge. */
    private val sourceErrors = smallMap<List<Throwable>>()
    private val mutableAlarms = MutableSharedFlow<YouTubeAlarm>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    internal val alarms: SharedFlow<YouTubeAlarm> = mutableAlarms.asSharedFlow()

    /** The last song YouTube gave an address for; a good one to test with. */
    @Volatile
    internal var lastPlayedId: String? = null
        private set

    /** Set while Inami tests on purpose; those failures must not raise the next alarm. */
    @Volatile
    internal var testing = false

    /** Called after a repair, so sources that were resting get asked again. */
    @Volatile
    internal var onRepaired: () -> Unit = {}

    /** Newest first. */
    internal val failedSongs: List<String>
        @Synchronized get() = (blocked.entries + songs.entries).reversed().sortedByDescending { it.value }.map { it.key }.distinct()

    @Synchronized
    internal fun queued(videoId: String, address: String) {
        queuedAs[videoId] = address
    }

    @Synchronized
    internal fun isOneOf(videoIds: Collection<String>, address: String): Boolean =
        youtubeVideoIdOf(address) in videoIds || videoIds.any { queuedAs[it] == address }

    @Synchronized
    internal fun addressFound(videoId: String) {
        lastPlayedId = videoId
        songs.clear()
        sourceErrors.clear()
    }

    @Synchronized
    internal fun sourceFailed(videoId: String, error: Throwable) {
        sourceErrors[videoId] = sourceErrors[videoId].orEmpty() + error
    }

    /** Every source that got to answer for [videoId] has failed. */
    @Synchronized
    internal fun songFailed(videoId: String) {
        if (youTubeIsToBlame(sourceErrors.remove(videoId).orEmpty())) count(songs, videoId, YouTubeAlarm.SONGS)
    }

    /** YouTube refused an address of [videoId] while it played. Once is normal, the next source takes over. */
    @Synchronized
    internal fun playbackRefused(videoId: String) {
        val times = (refusals[videoId] ?: 0) + 1
        refusals[videoId] = times
        if (times >= REFUSALS_FOR_FAILURE) count(blocked, videoId, YouTubeAlarm.SONGS)
    }

    @Synchronized
    internal fun toolWorked() = tool.clear()

    internal fun toolFailed(address: String, error: Throwable) {
        if (!testing && youTubeIsToBlame(listOf(error))) count(tool, address, YouTubeAlarm.TOOL)
    }

    internal fun repaired() {
        synchronized(this) {
            songs.clear()
            blocked.clear()
            refusals.clear()
            tool.clear()
        }
        onRepaired()
    }

    @Synchronized
    private fun count(failures: LinkedHashMap<String, Long>, id: String, alarm: YouTubeAlarm) {
        val at = now()
        failures.values.removeAll { at - it !in 0..STREAK_SPAN_MS }
        failures.remove(id)
        failures[id] = at
        while (failures.size > MAX_REMEMBERED) failures.remove(failures.keys.first())
        if (failures.size >= FAILURES_FOR_ALARM) mutableAlarms.tryEmit(alarm)
    }

    companion object {
        const val FAILURES_FOR_ALARM = 3
        private const val REFUSALS_FOR_FAILURE = 2
        private const val MAX_REMEMBERED = 10
        private const val SMALL_MAP_SIZE = 64
        private const val STREAK_SPAN_MS = 6 * 60 * 60_000L

        private fun <V> smallMap() = object : LinkedHashMap<String, V>() {
            override fun removeEldestEntry(eldest: Map.Entry<String, V>): Boolean = size > SMALL_MAP_SIZE
        }
    }
}

/** One source that knows the song is gone speaks for all; a connection problem has to be everybody's. */
internal fun youTubeIsToBlame(errors: List<Throwable>): Boolean =
    errors.none { it.says(SONG_MARKERS) } && errors.any { !it.isConnectionProblem() }

private fun Throwable.isConnectionProblem(): Boolean =
    causes().any {
        it is UnknownHostException || it is ConnectException || it is NoRouteToHostException ||
            it is InterruptedIOException || it is InterruptedException
    } || says(CONNECTION_MARKERS)

private fun Throwable.says(markers: List<String>): Boolean =
    causes().any { error -> markers.any { error.message.orEmpty().contains(it, ignoreCase = true) } }

private fun Throwable.causes(): Sequence<Throwable> = generateSequence(this) { it.cause }.take(8)

private val SONG_MARKERS = listOf(
    "private video", "video is private", "has been removed", "been terminated", "in your country", "your region", "copyright",
    "confirm your age", "age-restricted", "inappropriate for some users", "members-only", "members only", "premieres in", "live event",
)
private val CONNECTION_MARKERS = listOf(
    "timed out", "stopped after", "offline mode", "unable to resolve host", "getaddrinfo", "network is unreachable", "no address associated",
    "connection reset", "connection refused", "canceled", "cancelled",
)
