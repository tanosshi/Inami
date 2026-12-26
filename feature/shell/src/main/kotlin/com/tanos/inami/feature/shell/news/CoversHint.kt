package com.tanos.inami.feature.shell.news

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.countOf
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.PhoneMemory
import com.tanos.inami.data.PhoneQuestion
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.feature.shell.settings.songinfo.grouped
import com.tanos.inami.feature.shell.settings.songinfo.songInfoKinds
import com.tanos.inami.model.CustomProviderCategory
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Mentions once that many songs have no cover, when the library has settled and nobody chose where to look. */
@HiltViewModel
internal class CoversHintViewModel @Inject constructor(
    private val memory: PhoneMemory,
    private val metadata: MetadataService,
    library: LibraryRepository,
    settings: SettingsRepository,
) : ViewModel() {
    private val _songs = MutableStateFlow<Int?>(null)
    val songs: StateFlow<Int?> = _songs.asStateFlow()

    private val quiet = MutableStateFlow(false)
    private val fitting = combine(quiet, library.observeScanState(), settings.observeSettings()) { quiet, scan, settings ->
        quiet && scan !is ScanState.Scanning && !settings.networking.offlineMode &&
            CustomProviderCategory.COVERS !in settings.songInfoKinds()
    }

    init {
        viewModelScope.launch {
            if (PhoneQuestion.COVERS in memory.asked.first()) return@launch
            delay(memory.firstUsedAtMs() + SETTLE_IN_MS - System.currentTimeMillis())
            fitting.first { it }
            val missing = metadata.songsWithoutCover()
            if (missing < WORTH_ASKING) return@launch
            // The count takes a moment on a large library, and the person may have moved on meanwhile.
            fitting.first { it }
            memory.markAsked(PhoneQuestion.COVERS)
            _songs.value = missing
        }
    }

    fun setQuiet(value: Boolean) {
        quiet.value = value
    }

    fun close() {
        _songs.value = null
    }

    private companion object {
        const val SETTLE_IN_MS = 5 * 60_000L
        const val WORTH_ASKING = 25
    }
}

@Composable
internal fun CoversHint(
    quiet: Boolean,
    onChooseSources: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CoversHintViewModel = hiltViewModel(),
) {
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val chooseSources by rememberUpdatedState(onChooseSources)
    val currentQuiet by rememberUpdatedState(quiet)
    val haptic = LocalHapticController.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(quiet) { viewModel.setQuiet(quiet) }
    LifecycleStartEffect(viewModel) {
        viewModel.setQuiet(currentQuiet)
        onStopOrDispose { viewModel.setQuiet(false) }
    }
    LaunchedEffect(songs) {
        val count = songs ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = if (count == 1) "1 song has no cover. Find it?" else "${countOf(count, "song")} have no cover. Find them?",
            actionLabel = "Choose sources",
            withDismissAction = true,
            duration = SnackbarDuration.Indefinite,
        )
        if (result == SnackbarResult.ActionPerformed) {
            haptic.quickClick()
            chooseSources()
        }
        viewModel.close()
    }
    if (quiet) SnackbarHost(snackbar, modifier.fillMaxWidth())
}
