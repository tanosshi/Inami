package com.tanos.inami.data.impl

import com.tanos.inami.data.canOnlyFollow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import com.tanos.inami.data.findRecording
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.database.CrossSyncOutgoingEntity
import com.tanos.inami.database.CrossSyncPlaylistLinkEntity
import com.tanos.inami.database.CrossSyncRemoteItemEntity
import com.tanos.inami.database.OutgoingKind
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.YouTubeMusicLibrary
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Sends playlist changes made on this phone to the linked online playlists. They wait in the database, so the phone's
 * list changes at once and nothing is lost when the app closes or the network is gone.
 */
@Singleton
internal class PlaylistChangePusher @Inject constructor(
    private val youtubeMusic: YouTubeMusicRepository,
    private val playlistDao: PlaylistDao,
    private val songDao: SongDao,
    private val settingsRepository: SettingsRepository,
    private val linkedPlaylists: LinkedPlaylistStore,
    @param:ApplicationScope private val appScope: CoroutineScope,
) {
    data class Outcome(val pushed: Int = 0, val failed: Int = 0)

    private val started = AtomicBoolean(false)
    private val syncEnabled = settingsRepository.observeSettings().map { it.crossSyncEnabled }.distinctUntilChanged()
    private val locks = ConcurrentHashMap<Long, Mutex>()
    private val _problems = MutableStateFlow<Map<Long, String>>(emptyMap())

    /** Why a new name or order could not go online. Songs keep their own reasons. */
    val problems: StateFlow<Map<Long, String>> = _problems.asStateFlow()

    fun start() {
        if (!started.compareAndSet(false, true)) return
        appScope.launch {
            playlistDao.requeueOutgoing(playlistId = null, includeNoMatch = false)
            combine(playlistDao.observeAllOutgoing(), playlistDao.observeYouTubeMusicLinks(), syncEnabled) { items, links, enabled ->
                if (!enabled) {
                    emptyMap()
                } else {
                    items.filter { it.waits }.groupBy({ it.playlistId }, { it.itemKey to it.kind }) +
                        links.filter { it.hasUnsentDetails }.associate { link ->
                            link.localPlaylistId to listOf(link.nameChangedAtMs to link.orderChangedAtMs) +
                                items.filter { it.playlistId == link.localPlaylistId && it.waits }.map { it.itemKey to it.kind }
                        }
                }
            }
                .distinctUntilChanged()
                .collectLatest { waiting ->
                    if (waiting.isEmpty()) return@collectLatest
                    // Several quick adds become one request. A push that already runs is not cancelled by the next add.
                    delay(SETTLE_MS)
                    waiting.keys.forEach { playlistId -> appScope.launch { push(playlistId) } }
                }
        }
        appScope.launch {
            youtubeMusic.connection.map { it is YouTubeMusicConnection.Connected }.distinctUntilChanged()
                .drop(1).filter { it }
                .collect {
                    playlistDao.requeueOutgoing(playlistId = null, includeNoMatch = false)
                    playlistDao.youtubeMusicLinks().filter { it.hasUnsentDetails }.forEach { link ->
                        appScope.launch { push(link.localPlaylistId) }
                    }
                }
        }
    }

    suspend fun push(playlistId: Long): Outcome = locks.getOrPut(playlistId) { Mutex() }.withLock {
        // Changes wait while playlist sync is off and go out once it is on again.
        if (!syncEnabled.first()) {
            CrossSyncLog.step("push playlist=$playlistId waits: playlist sync is off")
            return@withLock Outcome()
        }
        val waiting = playlistDao.outgoing(playlistId).filter { it.waits }
        val linked = playlistDao.youtubeMusicLink(playlistId)
        if (waiting.isEmpty() && linked?.hasUnsentDetails != true) return@withLock Outcome()
        val link = linked ?: run {
            CrossSyncLog.step("push playlist=$playlistId dropped ${waiting.size} changes: no online playlist")
            playlistDao.clearOutgoing(playlistId)
            return@withLock Outcome()
        }
        val library = accountLibrary().getOrElse { error ->
            CrossSyncLog.problem("push playlist=$playlistId: no account library", error)
            val reason = error.toUserMessage("Connect YouTube Music to update this playlist online.")
            if (link.hasUnsentDetails) _problems.update { it + (playlistId to reason) }
            return@withLock fail(waiting, reason)
        }
        if (library.canOnlyFollow(link.remotePlaylistId)) {
            CrossSyncLog.step("push playlist=$playlistId kept ${waiting.size} changes here: online=${link.remotePlaylistId} can't be edited")
            playlistDao.setLinkFollowOnly(playlistId, true)
            playlistDao.clearNameChange(playlistId, link.nameChangedAtMs)
            playlistDao.clearOrderChange(playlistId, link.orderChangedAtMs)
            _problems.update { it - playlistId }
            playlistDao.deleteOutgoing(playlistId, waiting.filter { it.kind == OutgoingKind.ADD.name }.map { it.itemKey })
            playlistDao.upsertOutgoing(
                waiting.filter { it.kind == OutgoingKind.REMOVE.name }.map { it.copy(kind = OutgoingKind.HIDDEN.name) },
            )
            return@withLock Outcome()
        }
        val removed = sendRemovals(link, waiting.filter { it.kind == OutgoingKind.REMOVE.name })
        val added = sendAdditions(link, waiting.filter { it.kind == OutgoingKind.ADD.name })
        if (link.hasUnsentDetails) sendDetails(playlistId)
        CrossSyncLog.step(
            "push playlist=$playlistId online=${link.remotePlaylistId}: ${waiting.groupingBy { it.kind }.eachCount()}, " +
                "added=${added.pushed} addFailed=${added.failed} removed=${removed.pushed} removeFailed=${removed.failed}",
        )
        Outcome(pushed = added.pushed, failed = added.failed + removed.failed)
    }

    /** The order goes last, so songs that were just added or removed are part of it. */
    private suspend fun sendDetails(playlistId: Long) {
        val link = playlistDao.youtubeMusicLink(playlistId) ?: return
        val remoteId = link.remotePlaylistId
        var problem: String? = null
        if (link.nameChangedAtMs > 0) {
            val name = playlistDao.observePlaylist(playlistId).first()?.name.orEmpty()
            youtubeMusic.renamePlaylist(remoteId, name)
                .onSuccess {
                    linkedPlaylists.noteNameSent(remoteId)
                    playlistDao.clearNameChange(playlistId, link.nameChangedAtMs)
                }
                .onFailure { error ->
                    CrossSyncLog.problem("rename online=$remoteId failed", error)
                    problem = error.toUserMessage("Couldn't change the name on YouTube Music.")
                }
        }
        if (link.orderChangedAtMs > 0) {
            youtubeMusic.reorderPlaylist(remoteId, playlistDao.youtubeMusicRemoteItems(remoteId).map { it.remoteTrackId })
                .onSuccess {
                    linkedPlaylists.noteOrderSent(remoteId)
                    playlistDao.clearOrderChange(playlistId, link.orderChangedAtMs)
                }
                .onFailure { error ->
                    CrossSyncLog.problem("reorder online=$remoteId failed", error)
                    problem = error.toUserMessage("Couldn't change the order on YouTube Music.")
                }
        }
        CrossSyncLog.step(
            "push playlist=$playlistId online=$remoteId: name=${link.nameChangedAtMs > 0} order=${link.orderChangedAtMs > 0} " +
                "failed=${problem != null}",
        )
        _problems.update { current -> problem?.let { current + (playlistId to it) } ?: (current - playlistId) }
    }

    private suspend fun accountLibrary(): Result<YouTubeMusicLibrary> =
        (youtubeMusic.connection.value as? YouTubeMusicConnection.Connected)?.let { Result.success(it.library) }
            ?: youtubeMusic.refreshLibrary()

    private suspend fun sendRemovals(link: CrossSyncPlaylistLinkEntity, items: List<CrossSyncOutgoingEntity>): Outcome {
        if (items.isEmpty()) return Outcome()
        val ids = items.mapNotNullTo(HashSet()) { it.remoteTrackId }
        return youtubeMusic.removeFromPlaylist(link.remotePlaylistId, ids).fold(
            onSuccess = {
                linkedPlaylists.noteSent(link.remotePlaylistId, ids, added = false)
                playlistDao.deleteOutgoing(link.localPlaylistId, items.map { it.itemKey })
                Outcome(pushed = items.size)
            },
            onFailure = { error ->
                CrossSyncLog.problem("remove $ids from online=${link.remotePlaylistId} failed", error)
                fail(items, error.toUserMessage("Couldn't remove the song online."))
            },
        )
    }

    private class Ready(val item: CrossSyncOutgoingEntity, val row: CrossSyncRemoteItemEntity, val streamSongId: Long?)

    private suspend fun sendAdditions(link: CrossSyncPlaylistLinkEntity, items: List<CrossSyncOutgoingEntity>): Outcome {
        if (items.isEmpty()) return Outcome()
        val playlistId = link.localPlaylistId
        val members = playlistDao.playlistSongIds(playlistId).toHashSet()
        val songs = items.mapNotNull { it.songId }.chunked(LOOKUP_CHUNK).flatMap { songDao.getByIds(it) }.associateBy { it.id }
        var failed = 0
        val ready = ArrayList<Ready>(items.size)
        for (item in items) {
            val prepared = try {
                if (item.songId != null) {
                    val song = songs[item.songId]?.takeIf { it.id in members }
                    if (song == null) {
                        playlistDao.deleteOutgoing(playlistId, listOf(item.itemKey))
                        null
                    } else {
                        prepareSong(link, item, song)
                    }
                } else {
                    prepareOnlineRow(link, item)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                CrossSyncLog.problem("lookup for ${item.itemKey} failed", error)
                failed += fail(listOf(item), error.toUserMessage("Couldn't look this song up online.")).failed
                null
            }
            prepared?.let(ready::add)
        }
        var pushed = 0
        ready.chunked(PUSH_CHUNK).forEach { batch ->
            youtubeMusic.addToPlaylist(link.remotePlaylistId, batch.map { it.row.remoteTrackId }.distinct()).fold(
                onSuccess = {
                    linkedPlaylists.noteSent(link.remotePlaylistId, batch.map { it.row.remoteTrackId }, added = true)
                    batch.forEach { complete(it) }
                    pushed += batch.size
                },
                onFailure = { error ->
                    CrossSyncLog.problem("add ${batch.map { it.row.remoteTrackId }} to online=${link.remotePlaylistId} failed", error)
                    failed += fail(batch.map { it.item }, error.toUserMessage("Couldn't add the song online.")).failed
                },
            )
        }
        return Outcome(pushed, failed)
    }

    /** Null when the song needs no upload: the online playlist has it already, or nothing online matches it. */
    private suspend fun prepareSong(
        link: CrossSyncPlaylistLinkEntity,
        item: CrossSyncOutgoingEntity,
        song: SongEntity,
    ): Ready? {
        val stream = LibraryStreams.parse(song.mediaUri)
        val embedded = youTubeVideoIdIn(stream?.sourceUrl) ?: VideoIdInName.find(song.displayName)?.groupValues?.get(1)
        val linked = playlistDao.youtubeMusicRemoteItems(link.remotePlaylistId)
        val listed = linked.firstOrNull { it.remoteTrackId == embedded } ?: song.sameRecordingIn(linked.map { it.toRemoteTrack() })
            ?.let { match -> linked.first { it.remoteTrackId == match.sourceId } }
        if (listed != null) {
            CrossSyncLog.step("song=${song.id} is online already as ${listed.remoteTrackId}")
            settle(item, listed.copy(localSongId = song.id.takeIf { stream == null }), song.id.takeIf { stream != null })
            return null
        }
        val track = if (embedded != null) null else findOnline(song)
        if (embedded == null && track == null) {
            CrossSyncLog.step("song=${song.id} has no match online")
            playlistDao.upsertOutgoing(listOf(item.copy(kind = OutgoingKind.NO_MATCH.name, errorReason = null)))
            return null
        }
        val videoId = embedded ?: track!!.sourceId
        val row = CrossSyncRemoteItemEntity(
            provider = LINKED_PROVIDER,
            remotePlaylistId = link.remotePlaylistId,
            remoteTrackId = videoId,
            position = 0,
            addedAtSec = Instant.now().epochSecond,
            sourceUrl = "https://music.youtube.com/watch?v=$videoId",
            title = track?.title ?: song.title,
            artist = track?.artist ?: song.artist,
            durationMs = track?.durationMs?.takeIf { it > 0 } ?: song.durationMs,
            thumbnailUrl = track?.thumbnailUrl ?: song.artworkUri?.takeIf { it.startsWith("https://") },
            localSongId = song.id.takeIf { stream == null },
        )
        return Ready(item, row, song.id.takeIf { stream != null })
    }

    private suspend fun prepareOnlineRow(link: CrossSyncPlaylistLinkEntity, item: CrossSyncOutgoingEntity): Ready? {
        val own = playlistDao.onlineItems(link.localPlaylistId)
            .firstOrNull { it.provider != LINKED_PROVIDER && it.remoteTrackId == item.remoteTrackId }
        if (own == null) {
            playlistDao.deleteOutgoing(link.localPlaylistId, listOf(item.itemKey))
            return null
        }
        return Ready(
            item = item,
            row = own.copy(
                provider = LINKED_PROVIDER,
                remotePlaylistId = link.remotePlaylistId,
                addedAtSec = Instant.now().epochSecond,
            ),
            streamSongId = null,
        )
    }

    private suspend fun findOnline(song: SongEntity): RemoteTrack? =
        youtubeMusic.findRecording(song.title, song.artist, song.durationMs).getOrThrow()?.takeIf { it.isYouTubeVideo() }

    private suspend fun complete(ready: Ready) = settle(ready.item, ready.row, ready.streamSongId)

    private suspend fun settle(item: CrossSyncOutgoingEntity, row: CrossSyncRemoteItemEntity, streamSongId: Long?) {
        playlistDao.completeOutgoingAdd(item, row)
        // A saved stream has no file of its own; the online row it became plays the same song.
        streamSongId?.let { playlistDao.removeMember(item.playlistId, it) }
    }

    private suspend fun fail(items: List<CrossSyncOutgoingEntity>, reason: String): Outcome {
        playlistDao.upsertOutgoing(
            items.map { item ->
                item.copy(
                    kind = if (item.kind == OutgoingKind.ADD.name) OutgoingKind.ADD_FAILED.name else item.kind,
                    errorReason = reason,
                )
            },
        )
        return Outcome(failed = items.size)
    }

    private fun SongEntity.sameRecordingIn(candidates: List<RemoteTrack>): RemoteTrack? = TrackMatching.best(
        targetTitle = title,
        targetArtist = artist,
        targetDurationMs = durationMs,
        candidates = candidates,
        title = RemoteTrack::title,
        artist = RemoteTrack::artist,
        durationMs = RemoteTrack::durationMs,
        minimum = TrackMatching.SameRecording,
    )

    private val CrossSyncPlaylistLinkEntity.hasUnsentDetails: Boolean
        get() = nameChangedAtMs > 0 || orderChangedAtMs > 0

    private val CrossSyncOutgoingEntity.waits: Boolean
        get() = kind == OutgoingKind.ADD.name || (kind == OutgoingKind.REMOVE.name && errorReason == null)

    private companion object {
        const val SETTLE_MS = 600L
        const val PUSH_CHUNK = 50
        const val LOOKUP_CHUNK = 500
        const val LINKED_PROVIDER = "YOUTUBE_MUSIC"
        val VideoIdInName = Regex("""\[([A-Za-z0-9_-]{11})]""")
    }
}
