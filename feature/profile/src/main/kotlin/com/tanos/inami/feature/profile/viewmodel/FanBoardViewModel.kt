package com.tanos.inami.feature.profile.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.DispatcherProvider
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.model.Artist
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class FanBoardViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val fanDir: File by lazy { File(context.filesDir, FAN_DIR).apply { mkdirs() } }

    private val uploads = MutableStateFlow<Map<String, String>>(emptyMap())

    init {
        refreshUploads()
    }

    val uiState: StateFlow<FanBoardUiState> =
        combine(musicRepository.observeArtists(), uploads) { artists, userUploads ->
            val images = artists.map { artist ->
                val uploadUri = userUploads[normalizeKey(artist.name)]
                ArtistImageUi(
                    artistMbid = artist.mbid,
                    artistName = artist.name,
                    sourceUri = uploadUri ?: artist.imageUri,
                    isUserUpload = uploadUri != null,
                )
            }
            FanBoardUiState(images = images, isLoading = false)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = FanBoardUiState(isLoading = true),
        )

    fun saveUpload(artistName: String, pickedUri: Uri) {
        viewModelScope.launch {
            val saved = withContext(dispatchers.io) { copyToFanDir(artistName, pickedUri) }
            if (saved != null) refreshUploads()
        }
    }

    private fun copyToFanDir(artistName: String, pickedUri: Uri): File? {
        val target = File(fanDir, fileNameFor(artistName))
        return runCatching {
            context.contentResolver.openInputStream(pickedUri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            target
        }.getOrNull()
    }

    private fun refreshUploads() {
        viewModelScope.launch(dispatchers.io) {
            val map = fanDir.listFiles().orEmpty()
                .filter { it.isFile }
                .associate { file ->
                    file.nameWithoutExtension to Uri.fromFile(file).toString()
                }
            uploads.value = map
        }
    }

    private fun normalizeKey(artistName: String): String =
        artistName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

    private fun fileNameFor(artistName: String): String = normalizeKey(artistName) + ".img"

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val FAN_DIR = "fan"
    }
}

data class ArtistImageUi(
    val artistMbid: String?,
    val artistName: String,
    val sourceUri: String?,
    val isUserUpload: Boolean,
)

data class FanBoardUiState(
    val images: List<ArtistImageUi> = emptyList(),
    val isLoading: Boolean = false,
)
