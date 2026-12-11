package com.tanos.inami.feature.shell.settings

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LastFmImportStage
import com.tanos.inami.data.LastFmImportStatus
import com.tanos.inami.data.LastFmLibraryImporter
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.model.LastFmImportMode
import com.tanos.inami.model.LastFmImportPeriod
import com.tanos.inami.model.LastFmLibraryImport
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LastFmLibraryImportViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val importer: LastFmLibraryImporter,
    musicRepository: MusicRepository,
) : ViewModel(), ExclusionSource {
    val config: StateFlow<LastFmLibraryImport> = settingsRepository.observeSettings()
        .map { it.lastFm.libraryImport }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LastFmLibraryImport())

    val status: StateFlow<LastFmImportStatus> = importer.status

    override val artistSuggestions: StateFlow<List<String>> = musicRepository.observeArtists()
        .map { artists -> artists.sortedByDescending { it.trackCount }.map { it.name }.filter(String::isNotBlank).distinct() }
        .flowOn(Dispatchers.Default)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    override val genreSuggestions: StateFlow<List<String>> = musicRepository.observeGenres()
        .map { genres -> genres.sortedByDescending { it.trackCount }.map { it.name }.filter(String::isNotBlank).distinct() }
        .flowOn(Dispatchers.Default)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun update(transform: (LastFmLibraryImport) -> LastFmLibraryImport) {
        viewModelScope.launch {
            settingsRepository.updateLastFmPreferences { it.copy(libraryImport = transform(it.libraryImport).normalized()) }
        }
    }

    fun syncNow() = importer.syncNow()

    override fun addExclusion(artist: Boolean, value: String) = update {
        if (artist) it.copy(excludedArtists = it.excludedArtists + value.trim()) else it.copy(excludedGenres = it.excludedGenres + value.trim())
    }

    override fun removeExclusion(artist: Boolean, value: String) = update {
        if (artist) it.copy(excludedArtists = it.excludedArtists - value) else it.copy(excludedGenres = it.excludedGenres - value)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LastFmLibraryImportSettings(
    connected: Boolean,
    viewModel: LastFmLibraryImportViewModel = hiltViewModel(),
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    SwitchRow(
        title = "Bring Last.fm favourites into your library",
        subtitle = if (connected) {
            "Recent top songs you don't have join your songs, artists and albums"
        } else {
            "Connect Last.fm to use your scrobbles"
        },
        checked = config.enabled,
        enabled = connected,
        onCheckedChange = { enabled -> viewModel.update { it.copy(enabled = enabled) } },
    )
    val shown = config.enabled && connected
    ImportReveal(shown) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Played most in", style = MaterialTheme.typography.titleSmall)
            InamiConnectedChoiceGroup(
                options = LastFmImportPeriod.entries,
                selected = config.period,
                onSelect = { period -> viewModel.update { it.copy(period = period) } },
                label = { it.label },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    ImportReveal(shown) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Bring them in as", style = MaterialTheme.typography.titleSmall)
            InamiConnectedChoiceGroup(
                options = LastFmImportMode.entries,
                selected = config.mode,
                onSelect = { mode -> viewModel.update { it.copy(mode = mode) } },
                label = { if (it == LastFmImportMode.STREAM) "Stream" else "Download" },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                if (config.mode == LastFmImportMode.STREAM) {
                    "They play online and take no space on this device. Songs that leave your chart leave the library, unless they're in a playlist."
                } else {
                    "They're also saved to your music folder in your download format; each saved file takes its online copy's place."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    ImportReveal(shown) {
        SongCountRange(config) { min, max -> viewModel.update { it.copy(minSongs = min, maxSongs = max) } }
    }
    // Its rows are their own connected list, so it sits outside the settings card instead of nesting in one.
    ImportReveal(shown, Modifier.settingsRole(SettingsItemRole.PLAIN)) {
        ExclusionChips(
            title = "Leave out",
            description = "Never brought in",
            artists = config.excludedArtists,
            genres = config.excludedGenres,
            source = viewModel,
        )
    }
    ImportReveal(shown) {
        ImportStatusRow(status, onSync = {
            haptic.quickClick()
            viewModel.syncNow()
        })
    }
    AnimatedVisibility(
        visible = shown && status.needsDownloadFolder,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) {
        SettingsNote("Choose a download folder in Downloads to save these songs; until then they stream.", MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun ImportReveal(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) {
        content()
    }
}

@Composable
private fun SongCountRange(config: LastFmLibraryImport, onCommit: (Int, Int) -> Unit) {
    val haptic = LocalHapticController.current
    val range = LastFmLibraryImport.SONG_COUNT_RANGE
    var draft by remember { mutableStateOf<ClosedFloatingPointRange<Float>?>(null) }
    LaunchedEffect(config.minSongs, config.maxSongs) { draft = null }
    val shown = draft ?: config.minSongs.toFloat()..config.maxSongs.toFloat()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("How many songs", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                "${shown.start.roundToInt()} to ${shown.endInclusive.roundToInt()}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        RangeSlider(
            value = shown,
            onValueChange = { value ->
                if (value.start.roundToInt() != shown.start.roundToInt() || value.endInclusive.roundToInt() != shown.endInclusive.roundToInt()) {
                    haptic.infiniteScrollTick()
                }
                draft = value
            },
            onValueChangeFinished = {
                draft?.let { onCommit(it.start.roundToInt(), it.endInclusive.roundToInt()) }
            },
            valueRange = range.first.toFloat()..range.last.toFloat(),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportStatusRow(status: LastFmImportStatus, onSync: () -> Unit) {
    val lastRun = status.lastRunAtMs
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = when {
                    status.running && status.total > 0 && status.stage == LastFmImportStage.DETAILS ->
                        "Getting covers and lyrics · ${status.checked} of ${status.total}"
                    status.running && status.total > 0 -> "Adding your Last.fm favourites · ${status.checked} of ${status.total}"
                    status.running -> "Reading your Last.fm chart…"
                    status.waiting -> "Starting in the background…"
                    status.failure != null -> "Couldn't update: ${status.failure}"
                    lastRun == null -> "Not brought in yet"
                    else -> buildString {
                        append(if (status.songCount == 1) "1 song in your library" else "${status.songCount} songs in your library")
                        if (status.queuedDownloads > 0) append(" · ${status.queuedDownloads} downloading")
                        append(" · ")
                        append(DateUtils.getRelativeTimeSpanString(lastRun, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS))
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (status.failure != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Box {
                TextButton(onClick = onSync, enabled = !status.running && !status.waiting, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text("Update now", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        when {
            status.running && status.total > 0 -> {
                val progress by animateFloatAsState(
                    targetValue = status.checked.toFloat() / status.total,
                    animationSpec = InamiMotion.current.effects(),
                    label = "lastFmImportProgress",
                )
                LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            status.running || status.waiting -> LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (status.running || status.waiting) {
            Text(
                "You can leave this screen; it keeps going in the background.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
