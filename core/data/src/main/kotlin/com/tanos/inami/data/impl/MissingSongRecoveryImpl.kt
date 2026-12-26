package com.tanos.inami.data.impl

import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MissingSongRecovery
import com.tanos.inami.data.MissingSongRecoveryState
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.TrackDownloadStart
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.effectiveDownloadSource
import com.tanos.inami.model.StreamSource
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Singleton
internal class MissingSongRecoveryImpl @Inject constructor(
    @param:LocalBackend private val playlistRepository: PlaylistRepository,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val streamingRepository: StreamingRepository,
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val downloadControllerSlot: Optional<SoulseekDownloadController>,
    private val downloadRepository: DownloadRepository,
    private val downloadFolder: DownloadFolderAccess,
    private val metadataRepository: MetadataRepository,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : MissingSongRecovery {

    private val _states = MutableStateFlow<Map<Long, MissingSongRecoveryState>>(emptyMap())
    override val states: StateFlow<Map<Long, MissingSongRecoveryState>> = _states.asStateFlow()
    private val jobs = ConcurrentHashMap<Long, Job>()

    override fun recover(song: Song) = launchRecovery(song.id) { runRecovery(song) }

    override fun replaceOnlineEntry(playlistId: Long, key: Long, track: RemoteTrack) = launchRecovery(key) {
        if (settingsRepository.observeSettings().first().networking.isOffline) return@launchRecovery OFFLINE_FAILURE
        val found = findOnlineTrack(track.title, track.artist.orEmpty(), track.durationMs)
            ?: return@launchRecovery "No online match found for this song."
        playlistRepository.replaceOnlineTrack(playlistId, track.sourceId, found)
        null
    }

    override fun addAsOnlineEntry(playlistId: Long, song: Song) = launchRecovery(song.id) {
        if (settingsRepository.observeSettings().first().networking.isOffline) return@launchRecovery OFFLINE_FAILURE
        val track = findOnlineTrack(song) ?: return@launchRecovery "No online match found for this song."
        playlistRepository.addResolvedOnlineTracks(playlistId, listOf(track))
        playlistRepository.removeFromPlaylist(playlistId, song.id)
        null
    }

    private fun launchRecovery(key: Long, block: suspend () -> String?) {
        if (jobs[key]?.isActive == true) return
        setState(key, MissingSongRecoveryState.Searching)
        val job = appScope.launch(start = CoroutineStart.LAZY) {
            try {
                val failure = block()
                if (failure == null) {
                    _states.update { it - key }
                } else {
                    setState(key, MissingSongRecoveryState.Failed(failure))
                }
            } catch (error: CancellationException) {
                _states.update { it - key }
                throw error
            } catch (error: Throwable) {
                setState(key, MissingSongRecoveryState.Failed(error.toUserMessage("Could not bring this song back.")))
            } finally {
                jobs.remove(key)
            }
        }
        jobs[key] = job
        job.start()
    }

    override fun dismiss(songId: Long) {
        if (jobs[songId]?.isActive == true) return
        _states.update { it - songId }
    }

    private suspend fun runRecovery(song: Song): String? {
        val settings = settingsRepository.observeSettings().first()
        if (relink(song, song.toM3u(), downloaded = null, settings = settings)) return null

        val downloadController = downloadControllerSlot.getOrNull()
            ?: return "This song isn't on the phone any more. Copy it back, then rescan the library."
        if (settings.networking.isOffline) return OFFLINE_FAILURE
        val preferSoulseek = settings.effectiveDownloadSource == StreamLikeDownloadSource.SOULSEEK &&
            settings.soulseekEnabled
        downloadFolder.check()?.takeUnless { preferSoulseek && it == DownloadFolderProblem.NOT_CHOSEN }?.let { return it.message }
        val online = findOnlineTrack(song)
        val track = online ?: if (preferSoulseek) song.toSearchTrack() else return "No online match found for this song."

        setState(song.id, MissingSongRecoveryState.Downloading(progress = null))
        val start = downloadController.startDownload(
            track = track,
            format = settings.defaultDownloadFormat,
            fallbackToYtDlpIfNoMatch = online != null,
        )
        when (start) {
            is TrackDownloadStart.Failed -> return start.reason
            TrackDownloadStart.WaitingForWifi -> return "The download waits for Wi-Fi. Try again once it's done."
            TrackDownloadStart.Asked -> return "Answer the question about the download, then try again once it's done."
            is TrackDownloadStart.Saved, is TrackDownloadStart.Queued -> Unit
        }
        if (start is TrackDownloadStart.Queued) {
            val terminal = downloadRepository.observeDownload(start.downloadId)
                .onEach { state ->
                    if (state is DownloadState.Running) {
                        setState(song.id, MissingSongRecoveryState.Downloading(state.progress.coerceIn(0f, 1f)))
                    }
                }
                .first { state ->
                    state is DownloadState.Completed ||
                        state is DownloadState.Failed ||
                        state is DownloadState.WaitingForPermission ||
                        state is DownloadState.Cancelled
                }
            when (terminal) {
                is DownloadState.Failed -> return terminal.reason
                is DownloadState.WaitingForPermission -> return terminal.reason
                DownloadState.Cancelled -> return "Download cancelled."
                else -> Unit
            }
        }

        setState(song.id, MissingSongRecoveryState.Adding)
        val copies = listOf(singleTrackM3u(track.title, track.artist, track.durationMs, track.sourceUrl), song.toM3u())
        suspend fun relinked() = copies.any { relink(song, it, downloaded = track, settings = settings) }
        if (relinked()) return null
        libraryRepository.rescanAndAwaitSettled()
        if (relinked()) return null
        return "The downloaded song was not found after the library scan."
    }

    private suspend fun relink(
        song: Song,
        m3u: String,
        downloaded: RemoteTrack?,
        settings: AppSettings,
    ): Boolean {
        val replacementId = playlistRepository.matchLinkedPlaylistEntry(m3u)
            .added.singleOrNull()?.matchedSongId
            ?.takeIf { it != song.id }
            ?: return false
        if (playlistRepository.replaceMissingSong(song.id, replacementId) == 0) return false
        downloaded?.let { metadataRepository.enrichDownloadedTrack(settings, replacementId, it) }
        return true
    }

    private suspend fun findOnlineTrack(song: Song): RemoteTrack? = findOnlineTrack(song.title, song.artist, song.durationMs)

    private suspend fun findOnlineTrack(title: String, artist: String, durationMs: Long): RemoteTrack? {
        val query = listOf(artist, title).filter(String::isNotBlank).joinToString(" ")
        if (query.isBlank()) return null
        youtubeMusicRepository.searchTrack(query).getOrNull()
            ?.takeIf { candidate ->
                TrackMatching.score(
                    title, artist, durationMs,
                    candidate.title, candidate.artist, candidate.durationMs,
                ) != null
            }
            ?.let { return it }
        val results = withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
            streamingRepository.search(query, SEARCH_LIMIT).firstOrNull { it !is InamiResult.Loading }
        } as? InamiResult.Success ?: return null
        return TrackMatching.best(
            targetTitle = title,
            targetArtist = artist,
            targetDurationMs = durationMs,
            candidates = results.data.filter { it.sourceUrl.isNotBlank() },
            title = RemoteTrack::title,
            artist = RemoteTrack::artist,
            durationMs = RemoteTrack::durationMs,
        )
    }

    private fun setState(songId: Long, state: MissingSongRecoveryState) {
        _states.update { it + (songId to state) }
    }

    private fun Song.toM3u(): String = singleTrackM3u(title, artist, durationMs, sourceUri)

    private fun Song.toSearchTrack(): RemoteTrack = RemoteTrack(
        sourceId = "missing-$id",
        sourceUrl = "",
        title = title,
        artist = artist.takeIf { it.isNotBlank() },
        album = album.takeIf { it.isNotBlank() },
        durationMs = durationMs,
        thumbnailUrl = artworkUri,
        backend = StreamSource.NEWPIPE,
    )

    private companion object {
        const val SEARCH_TIMEOUT_MS = 20_000L
        const val SEARCH_LIMIT = 10
        const val OFFLINE_FAILURE = "You're offline. Reconnect to find an online copy."
    }
}
