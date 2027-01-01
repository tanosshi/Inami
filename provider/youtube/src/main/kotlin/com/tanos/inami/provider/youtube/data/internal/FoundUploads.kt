package com.tanos.inami.provider.youtube.data.internal

import android.content.Context
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** An upload that plays for a song known by name. [releasedMs] is the song's own length when the upload has another one. */
internal data class FoundUpload(val track: RemoteTrack, val releasedMs: Long = 0L) {
    val isOfficial: Boolean get() = track.youtubeInfo?.resultType.equals("song", ignoreCase = true)

    /** Said when it starts, so a longer cut or an altered copy never passes for the released song. */
    fun notice(title: String): String? =
        if (releasedMs <= 0L) null else "“$title” plays from a ${clock(track.durationMs)} upload. The released song is ${clock(releasedMs)}."

    private fun clock(ms: Long): String = (ms / 1_000L).let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" }
}

/** The uploads found for songs known only by name, kept on disk so playing one again doesn't search again. */
@Singleton
internal class FoundUploads(
    private val file: File,
    private val ioDispatcher: CoroutineDispatcher,
    private val nowMs: () -> Long,
    /** Uploads found by an older version of the app are searched for again, so better matching reaches them. */
    private val validSinceMs: Long = 0L,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @Dispatcher(InamiDispatcher.IO) ioDispatcher: CoroutineDispatcher,
    ) : this(
        File(context.cacheDir, FILE_NAME),
        ioDispatcher,
        System::currentTimeMillis,
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime,
    )

    private val mutex = Mutex()
    private var entries: LinkedHashMap<String, JSONObject>? = null

    suspend fun get(lookup: String): FoundUpload? = locked { known ->
        known[lookup]?.takeIf { it.optLong(UNTIL) > nowMs() }?.toUpload()
    }

    /** The official song stays right for long; another upload may only be there because the official one didn't answer. */
    suspend fun put(lookup: String, upload: FoundUpload) = locked { known ->
        known.remove(lookup)
        known[lookup] = upload.toJson(until = nowMs() + if (upload.isOfficial) OFFICIAL_FOR_MS else OTHER_FOR_MS)
        while (known.size > MAX_ENTRIES) known.remove(known.keys.first())
        save(known)
    }

    private suspend fun <T> locked(block: (LinkedHashMap<String, JSONObject>) -> T): T = withContext(ioDispatcher) {
        mutex.withLock { block(entries ?: load().also { entries = it }) }
    }

    private fun load(): LinkedHashMap<String, JSONObject> {
        val known = LinkedHashMap<String, JSONObject>()
        if (file.lastModified() < validSinceMs) return known
        val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return known
        json.keys().asSequence()
            .mapNotNull { key -> json.optJSONObject(key)?.let { key to it } }
            .sortedBy { (_, upload) -> upload.optLong(UNTIL) }
            .forEach { (key, upload) -> known[key] = upload }
        return known
    }

    private fun save(known: Map<String, JSONObject>) {
        runCatching {
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(JSONObject(known).toString())
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
        }
    }

    private fun FoundUpload.toJson(until: Long): JSONObject = track.toJson().put(RELEASED_MS, releasedMs).put(UNTIL, until)

    private fun RemoteTrack.toJson(): JSONObject = JSONObject()
        .put("id", sourceId)
        .put("url", sourceUrl)
        .put("title", title)
        .putOpt("artist", artist)
        .putOpt("cover", thumbnailUrl)
        .put("ms", durationMs)
        .put("source", backend.name)

    private fun JSONObject.toUpload(): FoundUpload? = toTrack()?.let { FoundUpload(it, optLong(RELEASED_MS)) }

    private fun JSONObject.toTrack(): RemoteTrack? {
        val url = optString("url").ifBlank { return null }
        val source = StreamSource.entries.firstOrNull { it.name == optString("source") } ?: return null
        return RemoteTrack(
            sourceId = optString("id"),
            sourceUrl = url,
            title = optString("title"),
            artist = optString("artist").ifBlank { null },
            thumbnailUrl = optString("cover").ifBlank { null },
            durationMs = optLong("ms"),
            backend = source,
        )
    }

    private companion object {
        const val FILE_NAME = "found_uploads.json"
        const val UNTIL = "until"
        const val RELEASED_MS = "releasedMs"
        const val MAX_ENTRIES = 500
        const val OFFICIAL_FOR_MS = 30L * 24 * 60 * 60 * 1_000
        const val OTHER_FOR_MS = 24L * 60 * 60 * 1_000
    }
}
