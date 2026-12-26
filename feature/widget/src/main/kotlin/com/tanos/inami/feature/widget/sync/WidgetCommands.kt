package com.tanos.inami.feature.widget.sync

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.media3.common.Player
import androidx.media3.session.MediaButtonReceiver
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamSongDownloader
import com.tanos.inami.feature.widget.data.WidgetStudioRepository
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.RepeatMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import com.tanos.inami.data.TelemetryRepository
import javax.inject.Inject
import javax.inject.Singleton

enum class WidgetCommand { TOGGLE, PLAY, PAUSE, NEXT, PREVIOUS, SHUFFLE, REPEAT, JUMP, LIKE }

@Singleton
class WidgetCommands @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:LocalBackend private val playerController: PlayerController,
    private val bridge: PlaybackSessionBridge,
    private val telemetry: TelemetryRepository,
    private val repository: WidgetStudioRepository,
    @param:LocalBackend private val favorites: FavoritesRepository,
    private val settingsRepository: SettingsRepository,
    private val downloader: StreamSongDownloader,
) {
    suspend fun run(command: WidgetCommand, queueIndex: Int = -1) {
        telemetry.record("widgetAction", command.name)
        if (command == WidgetCommand.LIKE) return toggleLike()
        if (bridge.player.value == null) {
            if (command in COLD_START_COMMANDS) sendMediaButton(KeyEvent.KEYCODE_MEDIA_PLAY)
            return
        }
        withContext(Dispatchers.Main.immediate) {
            when (command) {
                WidgetCommand.TOGGLE -> if (bridge.isPlaying()) playerController.pause() else playerController.play()
                WidgetCommand.PLAY -> playerController.play()
                WidgetCommand.PAUSE -> playerController.pause()
                WidgetCommand.NEXT -> playerController.skipToNext()
                WidgetCommand.PREVIOUS -> playerController.skipToPrevious()
                WidgetCommand.SHUFFLE -> playerController.setShuffleEnabled(!bridge.shuffleEnabled())
                WidgetCommand.REPEAT -> playerController.setRepeatMode(nextRepeat(bridge.repeatMode()))
                WidgetCommand.JUMP -> if (queueIndex >= 0) playerController.seekToIndex(queueIndex)
                WidgetCommand.LIKE -> Unit
            }
        }
    }

    /** Works without a running player too: the widget keeps showing the last song. */
    private suspend fun toggleLike() {
        val songId = bridge.songId() ?: repository.snapshot().lastSnapshot?.songId ?: return
        val like = songId !in favorites.observeFavorites().first()
        withContext(Dispatchers.Main.immediate) { playerController.setFavorite(songId, like) }
        val song = playerController.state.value.currentSong?.takeIf { it.id == songId } ?: return
        if (!like) {
            downloader.cancelLikeDownload(song)
        } else if (downloader.canDownload(song) && LikeAction.DOWNLOAD in settingsRepository.observeSettings().first().likeActions) {
            downloader.downloadForLike(song)
        }
    }

    private fun nextRepeat(current: Int): RepeatMode = when (current) {
        Player.REPEAT_MODE_OFF -> RepeatMode.ALL
        Player.REPEAT_MODE_ALL -> RepeatMode.ONE
        else -> RepeatMode.OFF
    }

    private fun sendMediaButton(keyCode: Int) {
        val intent = Intent(Intent.ACTION_MEDIA_BUTTON)
            .setComponent(ComponentName(context, MediaButtonReceiver::class.java))
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        context.sendBroadcast(intent)
    }

    private companion object {
        val COLD_START_COMMANDS = setOf(WidgetCommand.TOGGLE, WidgetCommand.PLAY, WidgetCommand.NEXT, WidgetCommand.PREVIOUS)
    }
}
