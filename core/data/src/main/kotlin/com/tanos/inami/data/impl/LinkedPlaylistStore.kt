package com.tanos.inami.data.impl

import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.data.servers.MusicServerStore
import com.tanos.inami.model.spotifyUri
import com.tanos.inami.model.SpotifyIds
import com.tanos.inami.model.OnlineService
import com.tanos.inami.database.CrossSyncPlaylistLinkEntity
import com.tanos.inami.database.CrossSyncRemoteItemEntity
import java.util.concurrent.ConcurrentHashMap
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.CrossSyncDownloadRequest
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.RemoteTrack
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Keeps the online rows of playlists tied to the library songs that play in their place. */
@Singleton
internal class LinkedPlaylistStore @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val songDao: SongDao,
    private val musicServers: MusicServerStore,
    @param:Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
) {
    private class SentChange(val added: Boolean, val atMs: Long)

    private val sentChanges = ConcurrentHashMap<Pair<String, String>, SentChange>()
    private val sentNames = ConcurrentHashMap<String, Long>()
    private val sentOrders = ConcurrentHashMap<String, Long>()

    /** The service can go on listing a playlist as it was before a change it just accepted. */
    fun noteSent(remotePlaylistId: String, trackIds: Collection<String>, added: Boolean) {
        val nowMs = System.currentTimeMillis()
        sentChanges.values.removeAll { nowMs - it.atMs > STALE_LISTING_MS }
        trackIds.forEach { sentChanges[remotePlaylistId to it] = SentChange(added, nowMs) }
    }

    fun noteNameSent(remotePlaylistId: String) {
        sentNames[remotePlaylistId.removePrefix("VL")] = System.currentTimeMillis()
    }

    /** YouTube Music can still list the old name for a while. */
    fun nameJustSent(remotePlaylistId: String): Boolean =
        sentNames[remotePlaylistId.removePrefix("VL")]?.let { System.currentTimeMillis() - it <= STALE_LISTING_MS } == true

    fun noteOrderSent(remotePlaylistId: String) {
        sentOrders[remotePlaylistId] = System.currentTimeMillis()
    }

    /** Saves what the online playlist lists now, except for changes from this phone it doesn't show yet. */
    suspend fun recordListing(remotePlaylistId: String, tracks: List<RemoteTrack>, firstLoad: Boolean, loadedAtSec: Long) {
        val nowMs = System.currentTimeMillis()
        val recent = sentChanges.entries.filter { (key, change) ->
            key.first == remotePlaylistId && nowMs - change.atMs <= STALE_LISTING_MS
        }
        playlistDao.recordYouTubeMusicRemoteItems(
            remotePlaylistId = remotePlaylistId,
            incoming = tracks.mapIndexed { index, track ->
                CrossSyncRemoteItemEntity(
                    provider = "YOUTUBE_MUSIC",
                    remotePlaylistId = remotePlaylistId,
                    remoteTrackId = track.sourceId,
                    position = index,
                    addedAtSec = loadedAtSec,
                    sourceUrl = track.sourceUrl,
                    title = track.title,
                    artist = track.artist,
                    durationMs = track.durationMs,
                    thumbnailUrl = track.thumbnailUrl,
                )
            },
            firstLoad = firstLoad,
            loadedAtSec = loadedAtSec,
            justAddedIds = recent.filter { it.value.added }.mapTo(HashSet()) { it.key.second },
            justRemovedIds = recent.filterNot { it.value.added }.mapTo(HashSet()) { it.key.second },
            orderJustSent = sentOrders[remotePlaylistId]?.let { nowMs - it <= STALE_LISTING_MS } == true,
        )
    }

    /** Reads the whole library; one matcher serves every playlist of a run. */
    suspend fun libraryMatcher(): OwnedSongMatcher {
        val songs = songDao.getAllActive()
        return withContext(defaultDispatcher) { OwnedSongMatcher(songs) }
    }

    /** Finds songs already on the phone for rows without one, and returns how many it found. */
    suspend fun backOwnedSongs(
        playlistId: Long,
        matcher: OwnedSongMatcher,
        onlyTrackIds: Set<String>? = null,
    ): Int {
        val members = playlistDao.playlistSongIds(playlistId).toHashSet()
        val open = playlistDao.onlineItems(playlistId).filter { item ->
            (onlyTrackIds == null || item.remoteTrackId in onlyTrackIds) &&
                (item.localSongId !in matcher.fileIds || item.localSongId !in members)
        }
        if (open.isEmpty()) return 0
        val matches = withContext(defaultDispatcher) {
            buildMap {
                open.forEach { item -> matcher.find(item.toRemoteTrack())?.let { put(item.remoteTrackId, it.id) } }
            }
        }
        playlistDao.backOnlineItems(playlistId, matches, Instant.now().epochSecond)
        return matches.size
    }

    suspend fun missingFiles(playlistId: Long): List<CrossSyncDownloadRequest> {
        val items = playlistDao.onlineItems(playlistId).distinctBy { it.remoteTrackId }
        val members = playlistDao.playlistSongIds(playlistId).toHashSet()
        val present = items.mapNotNull { it.localSongId }.filter { it in members }.distinct()
            .chunked(LOOKUP_CHUNK).flatMap { songDao.getByIds(it) }
            .filterNot { it.isUnavailable || (it.isDeleted && it.duplicateOfId == null) }
            .mapTo(HashSet()) { it.id }
        return items.mapIndexedNotNull { index, item ->
            if (item.localSongId in present) null else CrossSyncDownloadRequest(item.toRemoteTrack(), index)
        }
    }

    /** Leaves out songs whose server was removed, since nothing is left to download them from. */
    fun withoutRemovedServers(requests: List<CrossSyncDownloadRequest>): List<CrossSyncDownloadRequest> {
        val signedIn = musicServers.connections.value?.map { it.id }
        return requests.filterNot { MusicServerUris.isOnRemovedServer(it.track.sourceUrl, signedIn) }
    }

    suspend fun downloadedSongs(): DownloadedSongs {
        val songs = songDao.getDuplicateCandidates()
        return withContext(defaultDispatcher) { DownloadedSongs(songs) }
    }

    private companion object {
        const val LOOKUP_CHUNK = 500
        const val STALE_LISTING_MS = 300_000L
    }
}

/**
 * The library song a finished download became: the file itself when it can be told, else the same recording.
 * [library] includes hidden duplicates, since the saved file may be hidden behind another copy of the song.
 */
internal class DownloadedSongs(library: List<SongEntity>) {
    private val byUri = library.filterNot { it.isUnavailable }.associateBy { it.mediaUri }
    private val shown = library.filterNot { it.isDeleted }
    private val shownById = shown.associateBy { it.id }
    private val matcher = OwnedSongMatcher(shown)

    fun find(libraryUri: String?, downloaded: RemoteTrack): SongEntity? =
        byUri[libraryUri]?.let { file -> file.duplicateOfId?.let(shownById::get) ?: file } ?: matcher.find(downloaded)
}

/** Finds the file of an online song. Only words shared with the title are scored, so large libraries stay cheap. */
internal class OwnedSongMatcher(library: List<SongEntity>) {
    private val files = library.filterNot { it.isUnavailable || LibraryStreams.isStream(it.mediaUri) }
    val fileIds: Set<Long> = files.mapTo(HashSet()) { it.id }

    private val byVideoId = HashMap<String, SongEntity>()
    private val byWord = HashMap<String, MutableList<SongEntity>>()

    init {
        files.forEach { song ->
            VideoIdInName.find(song.displayName)?.let { byVideoId[it.groupValues[1]] = song }
            titleWords(song.title).forEach { word -> byWord.getOrPut(word) { ArrayList(2) } += song }
        }
    }

    fun find(track: RemoteTrack): SongEntity? {
        byVideoId[track.sourceId]?.let { return it }
        val candidates = titleWords(track.title).mapNotNull(byWord::get).minByOrNull { it.size } ?: return null
        return TrackMatching.best(
            targetTitle = track.title,
            targetArtist = track.artist,
            targetDurationMs = track.durationMs,
            candidates = candidates,
            title = SongEntity::title,
            artist = SongEntity::artist,
            durationMs = SongEntity::durationMs,
            minimum = TrackMatching.SameRecording,
        )
    }

    private fun titleWords(title: String): Set<String> =
        TrackMatching.normalize(title).split(NonWord).filterTo(HashSet()) { it.isNotBlank() }

    companion object {
        private val VideoIdInName = Regex("""\[([A-Za-z0-9_-]{11})]""")
        private val NonWord = Regex("""[^\p{L}\p{N}]+""")
    }
}

internal val CrossSyncPlaylistLinkEntity.service: OnlineService get() = OnlineService.ofPlaylist(remotePlaylistId)

internal fun OnlineService.trackIdIn(url: String?): String? = when (this) {
    OnlineService.YOUTUBE_MUSIC -> youTubeVideoIdIn(url)
    OnlineService.SPOTIFY -> SpotifyIds.trackUriIn(url)
}

internal fun OnlineService.trackPage(trackId: String): String = when (this) {
    OnlineService.YOUTUBE_MUSIC -> "https://music.youtube.com/watch?v=$trackId"
    OnlineService.SPOTIFY -> SpotifyIds.trackPage(trackId)
}

/** The online song is on the service itself, or has the names of a music catalog to look it up by there. */
internal fun RemoteTrack.canGoTo(service: OnlineService): Boolean =
    isYouTubeVideo() || service.trackIdIn(sourceUrl) != null || spotifyUri != null

private val YouTubeVideoId = Regex("""[A-Za-z0-9_-]{11}""")

internal fun RemoteTrack.isYouTubeVideo(): Boolean =
    YouTubeVideoId.matches(sourceId) && ("youtube.com/" in sourceUrl || "youtu.be/" in sourceUrl)

internal fun youTubeVideoIdIn(url: String?): String? =
    url?.substringAfter("watch?v=", "")?.substringBefore('&')?.takeIf(YouTubeVideoId::matches)
