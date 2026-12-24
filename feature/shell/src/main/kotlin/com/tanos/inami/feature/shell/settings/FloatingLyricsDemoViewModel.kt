package com.tanos.inami.feature.shell.settings

import android.util.Log
import androidx.lifecycle.ViewModel
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.feature.lyrics.overlay.FloatingLyricsOverlay
import com.tanos.inami.feature.lyrics.overlay.LoremLyrics
import com.tanos.inami.model.FloatingLyricsLayout
import com.tanos.inami.model.FloatingLyricsSettings
import com.tanos.inami.model.LyricsSample
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

@HiltViewModel
class FloatingLyricsDemoViewModel @Inject constructor(
    private val lyricsRepository: LyricsRepository,
    private val overlay: FloatingLyricsOverlay,
) : ViewModel() {
    suspend fun pickSample(): LyricsSample = try {
        lyricsRepository.randomSyncedSample(MIN_LINES)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Log.w("FloatingLyrics", "no demo song", failure)
        null
    } ?: LoremLyrics

    /** Runs until cancelled. */
    suspend fun play(
        sample: LyricsSample,
        look: Flow<FloatingLyricsSettings>,
        onMoved: (FloatingLyricsLayout) -> Unit,
    ) = overlay.demo(sample, look, onMoved)

    private companion object {
        const val MIN_LINES = 12
    }
}
