package com.tanos.inami.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.metadata.BatchMetadataWorker
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class MetadataFileApplyState(
    val availableSongs: List<Song> = emptyList(),
    val phase: MetadataFileApplyPhase = MetadataFileApplyPhase.Idle,
)

sealed interface MetadataFileApplyPhase {
    data object Idle : MetadataFileApplyPhase

    data class Applying(
        val currentSong: Song,
        val completed: Int,
        val total: Int,
        val applied: Int,
        val failed: Int,
    ) : MetadataFileApplyPhase

    data class PermissionDenied(
        val currentSong: Song,
        val completed: Int,
        val total: Int,
        val applied: Int,
        val failed: Int,
        val suggestedTreeHint: String?,
    ) : MetadataFileApplyPhase

    data class Completed(
        val applied: Int,
        val failed: Int,
        val total: Int,
    ) : MetadataFileApplyPhase
}

@Singleton
class MetadataFileApplyController @Inject constructor(
    private val metadataRepository: MetadataRepository,
    private val tagEditRepository: TagEditRepository,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @ApplicationContext private val context: Context,
) {
    private val mutableState = MutableStateFlow(MetadataFileApplyState())
    private var applyJob: Job? = null
    private var permissionSignal: CompletableDeferred<Unit>? = null

    val state: StateFlow<MetadataFileApplyState> = mutableState.asStateFlow()

    private var currentPhase: MetadataFileApplyPhase
        get() = mutableState.value.phase
        set(value) {
            mutableState.value = mutableState.value.copy(phase = value)
        }

    init {
        applicationScope.launch {
            metadataRepository.observeEnrichedSongs().collect { songs ->
                mutableState.value = mutableState.value.copy(
                    availableSongs = songs.filter { it.source == SongSource.LOCAL },
                )
            }
        }
    }

    fun start() {
        if (applyJob?.isActive == true) return
        applyJob = applicationScope.launch {
            val songs = metadataRepository.observeEnrichedSongs().first()
                .filter { it.source == SongSource.LOCAL }
            if (songs.isEmpty()) {
                currentPhase = MetadataFileApplyPhase.Idle
                return@launch
            }

            var applied = 0
            var failed = 0
            songs.forEachIndexed { index, song ->
                var written = false
                while (!written) {
                    currentPhase = MetadataFileApplyPhase.Applying(
                        currentSong = song,
                        completed = index,
                        total = songs.size,
                        applied = applied,
                        failed = failed,
                    )
                    val result = runCatching {
                        tagEditRepository.write(buildRequest(song))
                    }.getOrElse { error ->
                        if (error is CancellationException) throw error
                        TagWriteResult.Failed(error.toUserMessage("Metadata write failed"))
                    }
                    when (result) {
                        TagWriteResult.Success -> {
                            applied += 1
                            written = true
                        }

                        is TagWriteResult.Failed -> {
                            failed += 1
                            written = true
                        }

                        is TagWriteResult.NeedsSafGrant -> {
                            val signal = CompletableDeferred<Unit>()
                            permissionSignal = signal
                            currentPhase = MetadataFileApplyPhase.PermissionDenied(
                                currentSong = song,
                                completed = index,
                                total = songs.size,
                                applied = applied,
                                failed = failed,
                                suggestedTreeHint = result.suggestedTreeHint,
                            )
                            showPermissionDeniedNotification()
                            signal.await()
                            permissionSignal = null
                        }
                    }
                }
            }
            currentPhase = MetadataFileApplyPhase.Completed(
                applied = applied,
                failed = failed,
                total = songs.size,
            )
        }
    }

    fun resumeAfterPermissionGrant() {
        cancelPermissionDeniedNotification()
        permissionSignal?.complete(Unit)
    }

    fun dismissCompleted() {
        if (currentPhase is MetadataFileApplyPhase.Completed) {
            currentPhase = MetadataFileApplyPhase.Idle
        }
    }

    private suspend fun buildRequest(song: Song): TagEditRequest {
        val metadata = metadataRepository.observe(song.id).first()
        val artworkPath = metadata?.artworkUrl
            ?.takeIf(String::isNotBlank)
            ?.let { metadataRepository.cachedArtworkUri(it) }
        return enrichedTagEditRequest(song, metadata, artworkPath)
    }

    private fun cancelPermissionDeniedNotification() {
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
    }

    private fun showPermissionDeniedNotification() {
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                manager.getNotificationChannel(NOTIFICATION_CHANNEL_ID) == null
            ) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        NOTIFICATION_CHANNEL_ID,
                        "Metadata file access",
                        NotificationManager.IMPORTANCE_HIGH,
                    ),
                )
            }
            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?.apply { action = BatchMetadataWorker.ACTION_OPEN_ENRICHMENT }
                ?: Intent()
            val contentIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, NOTIFICATION_CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }
            manager.notify(
                NOTIFICATION_ID,
                builder
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("Permission denied")
                    .setContentText("Grant access to the music folder to continue applying metadata.")
                    .setContentIntent(contentIntent)
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }

    private companion object {
        const val NOTIFICATION_CHANNEL_ID = "metadata_file_access"
        const val NOTIFICATION_ID = 7317
    }
}

internal fun enrichedTagEditRequest(
    song: Song,
    metadata: MetadataResult?,
    artworkPath: String?,
): TagEditRequest = TagEditRequest(
    songId = song.id,
    newTitle = metadata?.title?.takeIf(String::isNotBlank) ?: song.title,
    newArtist = metadata?.artist?.takeIf(String::isNotBlank) ?: song.artist,
    newAlbum = metadata?.album?.takeIf(String::isNotBlank) ?: song.album,
    newGenre = metadata?.genres?.takeIf(List<String>::isNotEmpty)?.joinToString(", ")
        ?: song.genres.takeIf(List<String>::isNotEmpty)?.joinToString(", "),
    newYear = song.year.takeIf { it > 0 },
    newTrackNumber = song.trackNumber.takeIf { it > 0 },
    newLyrics = metadata?.lyrics?.takeIf(String::isNotBlank),
    newArtworkPath = artworkPath,
)
