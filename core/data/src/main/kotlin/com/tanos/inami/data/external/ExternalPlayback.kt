package com.tanos.inami.data.external

import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import java.io.File
import kotlin.math.absoluteValue
import android.widget.Toast
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.EXTERNAL_MEDIA_ID_PREFIX
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ExternalPlayRequest {
    data class Files(val uris: List<Uri>) : ExternalPlayRequest

    data class YouTube(val videoId: String) : ExternalPlayRequest

    data class Search(
        val query: String,
        val focus: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val title: String? = null,
    ) : ExternalPlayRequest
}

object ExternalPlayIntents {
    private val AUDIO_EXTENSIONS = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "wma", "alac", "aiff", "aif", "ape", "wv", "dsf", "dff", "mka")

    fun parse(intent: Intent?): ExternalPlayRequest? {
        intent ?: return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> parseView(intent)
            Intent.ACTION_SEND -> parseSend(intent)
            Intent.ACTION_SEND_MULTIPLE -> intent.streams().filter(::isAudio).takeIf { it.isNotEmpty() }
                ?.let(ExternalPlayRequest::Files)
            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> ExternalPlayRequest.Search(
                query = intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty().trim(),
                focus = intent.getStringExtra(MediaStore.EXTRA_MEDIA_FOCUS),
                artist = intent.getStringExtra(MediaStore.EXTRA_MEDIA_ARTIST),
                album = intent.getStringExtra(MediaStore.EXTRA_MEDIA_ALBUM),
                title = intent.getStringExtra(MediaStore.EXTRA_MEDIA_TITLE),
            )
            else -> null
        }
    }

    private fun parseView(intent: Intent): ExternalPlayRequest? {
        val uri = intent.data ?: return null
        if (uri.scheme == "https" || uri.scheme == "http") {
            return youtubeVideoId(uri.toString())?.let(ExternalPlayRequest::YouTube)
        }
        if (uri.scheme != "content" && uri.scheme != "file") return null
        val type = intent.type
        if (type != null && !isAudioType(type)) return null
        return ExternalPlayRequest.Files(listOf(uri))
    }

    private fun parseSend(intent: Intent): ExternalPlayRequest? {
        if (intent.type == "text/plain") {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            return LINK.findAll(text).firstNotNullOfOrNull { youtubeVideoId(it.value) }?.let(ExternalPlayRequest::YouTube)
        }
        return intent.streams().filter(::isAudio).takeIf { it.isNotEmpty() }?.let(ExternalPlayRequest::Files)
    }

    @Suppress("DEPRECATION")
    private fun Intent.streams(): List<Uri> {
        val many = if (Build.VERSION.SDK_INT >= 33) {
            getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
        }
        if (many != null) return many.filterNotNull()
        val one = if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else getParcelableExtra(Intent.EXTRA_STREAM)
        return listOfNotNull(one)
    }

    private fun isAudio(uri: Uri): Boolean =
        uri.scheme == "content" || uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS

    private fun isAudioType(type: String): Boolean =
        type.startsWith("audio/") || type == "application/ogg" || type == "application/x-flac" || type == "*/*"

    private val LINK = Regex("https?://\\S+")
    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    private val YOUTUBE_HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")

    fun youtubeVideoId(link: String): String? {
        val withoutScheme = link.trim().substringAfter("://", "")
        if (withoutScheme.isEmpty()) return null
        val host = withoutScheme.substringBefore('/').substringBefore('?').substringBefore(':').lowercase()
        val path = withoutScheme.substringAfter('/', "").substringBefore('#')
        val candidate = when {
            host == "youtu.be" -> path.substringBefore('?').substringBefore('/')
            host in YOUTUBE_HOSTS && path.startsWith("watch") -> path.substringAfter('?', "")
                .split('&')
                .firstOrNull { it.startsWith("v=") }
                ?.removePrefix("v=")
            host in YOUTUBE_HOSTS && path.startsWith("shorts/") -> path.removePrefix("shorts/").substringBefore('?').substringBefore('/')
            else -> null
        }
        return candidate?.takeIf(VIDEO_ID::matches)
    }
}

/**
 * Plays what another app handed over. Files play in the order given, a YouTube link plays the video's song, and a
 * voice search plays the best library match, then the first online result when the library has none. The newest
 * request wins; each failure says why instead of leaving the player silent.
 */
@Singleton
class ExternalPlayback @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playerController: PlayerController,
    @param:LocalBackend private val musicRepository: MusicRepository,
    private val youtube: YouTubeMusicRepository,
    private val settingsRepository: SettingsRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private var current: Job? = null

    fun handle(request: ExternalPlayRequest) {
        current?.cancel()
        current = appScope.launch {
            try {
                when (request) {
                    is ExternalPlayRequest.Files -> playFiles(request.uris)
                    is ExternalPlayRequest.YouTube -> playVideo(request.videoId)
                    is ExternalPlayRequest.Search -> playSearch(request)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "External play failed", error)
                notify("Inami couldn't play that")
            }
        }
    }

    private suspend fun playFiles(uris: List<Uri>) {
        val specs = withContext(ioDispatcher) { uris.distinct().take(MAX_FILES).mapNotNull { fileSpec(it) } }
        if (specs.isEmpty()) {
            notify(if (uris.size == 1) "Inami can't read that file" else "Inami can't read those files")
            return
        }
        playerController.setQueue(specs, startIndex = 0)
        if (specs.size < uris.size) notify("Skipped ${uris.size - specs.size} unreadable files")
    }

    private suspend fun fileSpec(uri: Uri): MediaItemSpec? {
        val resolver = context.contentResolver
        runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val readable = runCatching { resolver.openFileDescriptor(uri, "r")?.use { true } ?: false }.getOrDefault(false)
        if (!readable) return null
        librarySong(uri)?.let { return it.toSpec() }
        val displayName = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var durationMs = 0L
        var artworkUri: String? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            artworkUri = retriever.embeddedPicture?.let { saveArtwork(it, uri) }
        } catch (error: Exception) {
            Log.d(TAG, "No tags in $uri", error)
        } finally {
            runCatching { retriever.release() }
        }
        return MediaItemSpec(
            id = "$EXTERNAL_MEDIA_ID_PREFIX$uri",
            uri = uri.toString(),
            title = title?.takeIf { it.isNotBlank() } ?: displayName?.substringBeforeLast('.').orEmpty().ifBlank { "Audio file" },
            artist = artist?.takeIf { it.isNotBlank() }.orEmpty(),
            album = album.orEmpty(),
            artworkUri = artworkUri,
            source = SongSource.LOCAL,
            mimeType = resolver.getType(uri),
            durationMs = durationMs,
        )
    }

    private suspend fun librarySong(uri: Uri): Song? {
        val mediaId = mediaStoreId(uri) ?: return null
        val song = runCatching { musicRepository.getSong(mediaId) }.getOrNull() ?: return null
        return song.takeIf { it.sourceUri.startsWith("content://media/") && it.sourceUri.endsWith("/$mediaId") }
    }

    private fun mediaStoreId(uri: Uri): Long? {
        val mediaUri = when {
            uri.authority == MediaStore.AUTHORITY -> uri
            uri.scheme == "file" -> return uri.path?.let(::mediaStoreIdForPath)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && DocumentsContract.isDocumentUri(context, uri) ->
                runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull()
            else -> null
        } ?: return null
        return runCatching { ContentUris.parseId(mediaUri) }.getOrNull()?.takeIf { it > 0 }
    }

    @Suppress("DEPRECATION")
    private fun mediaStoreIdForPath(path: String): Long? = runCatching {
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media._ID),
            "${MediaStore.Audio.Media.DATA} = ?",
            arrayOf(path),
            null,
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
    }.getOrNull()

    private fun saveArtwork(bytes: ByteArray, uri: Uri): String? = runCatching {
        val dir = File(context.cacheDir, "external_artwork").apply { mkdirs() }
        val file = File(dir, "art_${uri.toString().hashCode().toLong().absoluteValue}_${bytes.size}.jpg")
        if (file.length() != bytes.size.toLong()) file.writeBytes(bytes)
        Uri.fromFile(file).toString()
    }.getOrNull()

    private suspend fun playVideo(videoId: String) {
        if (!settingsRepository.observeSettings().first().streamingEnabled) {
            notify("Turn on YouTube in Settings › Accounts & sources to play YouTube links")
            return
        }
        val track = sayingSo("Opening the YouTube link…") { withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { youtube.trackInfo(videoId) } }
            ?: RemoteTrack(
                sourceId = videoId,
                sourceUrl = "https://music.youtube.com/watch?v=$videoId",
                title = "YouTube link",
                backend = StreamSource.NEWPIPE,
            )
        playerController.setPendingStreamQueue(listOf(track.toSpec()), startIndex = 0)
    }

    private suspend fun playSearch(request: ExternalPlayRequest.Search) {
        if (request.query.isBlank() && request.artist.isNullOrBlank() && request.title.isNullOrBlank()) {
            playerController.play()
            return
        }
        val local = withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { localMatches(request) }.orEmpty()
        if (local.isNotEmpty()) {
            playerController.setQueue(local.map { it.toSpec() }, startIndex = 0)
            return
        }
        if (!settingsRepository.observeSettings().first().streamingEnabled) {
            notify("Nothing in your library matches \"${request.query}\"")
            return
        }
        val online = sayingSo("Searching online for \"${request.query}\"…") {
            withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { youtube.searchTrack(request.query).getOrNull() }
        }
        if (online == null) {
            notify("Couldn't find \"${request.query}\"")
            return
        }
        playerController.setPendingStreamQueue(listOf(online.toSpec()), startIndex = 0)
        notify("Playing from online search")
    }

    private suspend fun localMatches(request: ExternalPlayRequest.Search): List<Song> {
        val query = request.title ?: request.album ?: request.artist ?: request.query
        val found = musicRepository.search(query).first()
        return rankExternalSearch(found, request).take(MAX_SEARCH_QUEUE)
    }

    private fun Song.toSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        album = album,
        artworkUri = artworkUri,
        source = source,
        sourceUrl = streamSourceUrl,
        sourceBackend = streamSourceBackend?.name,
        durationMs = durationMs,
    )

    private fun RemoteTrack.toSpec() = MediaItemSpec(
        id = sourceId,
        uri = sourceUrl,
        title = title,
        artist = artist.orEmpty(),
        album = album.orEmpty(),
        artworkUri = thumbnailUrl,
        source = SongSource.STREAM,
        sourceUrl = sourceUrl,
        sourceBackend = backend.name,
        durationMs = durationMs,
    )

    /** Runs [lookup] and shows [message] when the answer isn't there almost at once. */
    private suspend fun <T> sayingSo(message: String, lookup: suspend () -> T): T = coroutineScope {
        val hint = launch {
            delay(QUIET_LOOKUP_MS)
            notify(message)
        }
        try {
            lookup()
        } finally {
            hint.cancel()
        }
    }

    private suspend fun notify(message: String) = withContext(kotlinx.coroutines.Dispatchers.Main) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val TAG = "InamiExternalPlay"
        const val MAX_FILES = 200
        const val MAX_SEARCH_QUEUE = 100
        const val LOOKUP_TIMEOUT_MS = 6_000L
        const val QUIET_LOOKUP_MS = 400L
    }
}

fun rankExternalSearch(songs: List<Song>, request: ExternalPlayRequest.Search): List<Song> {
    fun String.norm() = lowercase().filter(Char::isLetterOrDigit)
    val artist = request.artist?.norm()?.takeIf { it.isNotEmpty() }
    val album = request.album?.norm()?.takeIf { it.isNotEmpty() }
    val title = (request.title ?: request.query).norm()
    val focus = request.focus.orEmpty()
    return when {
        focus == MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE || (artist != null && request.title == null && album == null) -> {
            val wanted = artist ?: request.query.norm()
            songs.filter { it.artist.norm().contains(wanted) }.sortedWith(compareBy({ it.album }, { it.trackNumber }))
        }
        focus == MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE || (album != null && request.title == null) -> {
            val wanted = album ?: request.query.norm()
            songs.filter { it.album.norm().contains(wanted) }.sortedBy { it.trackNumber }
        }
        else -> songs
            .filter { artist == null || it.artist.norm().contains(artist) }
            .sortedByDescending { song ->
                val songTitle = song.title.norm()
                when {
                    songTitle == title -> 2
                    songTitle.startsWith(title) -> 1
                    else -> 0
                }
            }
    }
}
