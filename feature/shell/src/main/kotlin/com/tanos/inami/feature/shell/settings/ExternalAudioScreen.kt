package com.tanos.inami.feature.shell.settings

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.externalaudio.ExternalAudioState
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DsdPcmRate
import com.tanos.inami.model.ExternalAudioFailurePolicy
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.model.ExternalAudioSettings
import com.tanos.inami.model.UnsupportedUsbFormatPolicy
import com.tanos.inami.model.UsbBufferProfile
import com.tanos.inami.model.UsbResamplerQuality
import com.tanos.inami.model.UsbSampleRateMode
import com.tanos.inami.model.UsbVolumeMode
import com.tanos.inami.playback.audio.AndroidAudioPath
import com.tanos.inami.playback.audio.AndroidOutputRouteMonitor
import com.tanos.inami.playback.audio.AudioLevels
import com.tanos.inami.playback.audio.AudioPipelineMonitor
import com.tanos.inami.playback.audio.AudioPipelineSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ExternalAudioUiState(
    val settings: ExternalAudioSettings = ExternalAudioSettings(),
    val live: ExternalAudioState = ExternalAudioState(),
    val androidPath: AndroidAudioPath = AndroidAudioPath(),
    val pipeline: AudioPipelineSnapshot = AudioPipelineSnapshot(),
    val message: String? = null,
)

@HiltViewModel
class ExternalAudioSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val externalAudioManager: ExternalAudioManager,
    private val outputRouteMonitor: AndroidOutputRouteMonitor,
    pipelineMonitor: AudioPipelineMonitor,
    @ApplicationContext private val context: Context,
) : ViewModel(), ExternalAudioActions {
    private val message = MutableStateFlow<String?>(null)
    val state: StateFlow<ExternalAudioUiState> = combine(
        settingsRepository.observeSettings(),
        externalAudioManager.state,
        outputRouteMonitor.path,
        pipelineMonitor.snapshot,
        message,
    ) { appSettings, live, androidPath, pipeline, currentMessage ->
        ExternalAudioUiState(appSettings.externalAudio, live, androidPath, pipeline, currentMessage)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ExternalAudioUiState(settings = AppSettings().externalAudio),
    )

    /** Playhead-aligned meters; only computed by the audio thread while this is collected. */
    val levels: StateFlow<AudioLevels> = pipelineMonitor.levels

    init {
        outputRouteMonitor.refresh()
    }

    override fun pollStreamStats() = externalAudioManager.pollStreamStats()

    override fun refresh() = externalAudioManager.refresh()

    override fun selectDevice(deviceId: String) {
        externalAudioManager.selectDevice(deviceId)
        updateSettings { it.copy(preferredDeviceId = deviceId) }
    }

    override fun requestPermission(deviceId: String) = externalAudioManager.requestPermission(deviceId)

    override fun probe(deviceId: String) = externalAudioManager.probe(deviceId)

    override fun setDirectOutput(enabled: Boolean) = updateSettings {
        it.copy(mode = if (enabled) ExternalAudioMode.DIRECT_WHEN_AVAILABLE else ExternalAudioMode.ANDROID_AUDIO)
    }

    override fun setFailurePolicy(value: ExternalAudioFailurePolicy) = updateSettings { it.copy(failurePolicy = value) }

    override fun setUnsupportedPolicy(value: UnsupportedUsbFormatPolicy) =
        updateSettings { it.copy(unsupportedFormatPolicy = value) }

    override fun setBitPerfect(value: Boolean) = updateSettings { it.copy(bitPerfectEnabled = value) }

    override fun setSampleRateMode(value: UsbSampleRateMode) = updateSettings {
        it.copy(
            sampleRateMode = value,
            preferredSampleRate = it.preferredSampleRate
                ?: DEFAULT_FIXED_RATE.takeIf { value == UsbSampleRateMode.PREFERRED_RATE },
        )
    }

    override fun setPreferredSampleRate(value: Int?) = updateSettings { it.copy(preferredSampleRate = value) }

    override fun setBufferProfile(value: UsbBufferProfile) = updateSettings { it.copy(bufferProfile = value) }

    override fun setVolumeMode(value: UsbVolumeMode) = updateSettings { it.copy(volumeMode = value) }

    override fun acceptFixedOutput() = updateSettings {
        it.copy(
            fixedOutputWarningAccepted = true,
            volumeMode = if (it.volumeMode == UsbVolumeMode.SOFTWARE) it.volumeMode else UsbVolumeMode.FIXED,
        )
    }

    override fun setPauseOnDisconnect(value: Boolean) = updateSettings { it.copy(pauseOnDisconnect = value) }

    override fun setResumeAfterReconnect(value: Boolean) = updateSettings { it.copy(resumeAfterReconnect = value) }

    override fun setKeepConnectionWhilePaused(value: Boolean) =
        updateSettings { it.copy(keepConnectionWhilePaused = value) }

    override fun setSoftwareDecoder(value: Boolean) = updateSettings { it.copy(softwareDecoder = value) }

    override fun setResampleUnsupportedRates(value: Boolean) =
        updateSettings { it.copy(resampleUnsupportedRates = value) }

    override fun setResamplerQuality(value: UsbResamplerQuality) = updateSettings { it.copy(resamplerQuality = value) }

    override fun setMatchOutputRate(value: Boolean) = updateSettings { it.copy(matchOutputRate = value) }

    override fun setSystemAudioEffects(value: Boolean) = updateSettings { it.copy(systemAudioEffects = value) }

    override fun setDsdNativeDop(value: Boolean) = updateSettings { it.copy(dsdNativeDop = value) }

    override fun setDsdPcmRate(value: DsdPcmRate) = updateSettings { it.copy(dsdPcmRate = value) }

    override fun setDsdBoost(value: Boolean) = updateSettings { it.copy(dsdBoost = value) }

    override fun setPhoneDsdPcmRate(value: DsdPcmRate) = updateSettings { it.copy(phoneDsdPcmRate = value) }

    override fun setPhoneDsdBoost(value: Boolean) = updateSettings { it.copy(phoneDsdBoost = value) }

    override fun setPhoneSoftwareDecoder(value: Boolean) = updateSettings { it.copy(phoneSoftwareDecoder = value) }

    override fun setPhoneResamplerQuality(value: UsbResamplerQuality) =
        updateSettings { it.copy(phoneResamplerQuality = value) }

    override fun resetDeviceSelection() {
        externalAudioManager.resetDeviceSelection()
        updateSettings { it.copy(preferredDeviceId = null, mode = ExternalAudioMode.ANDROID_AUDIO) }
    }

    override fun exportDiagnostics(destination: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(destination, "w")?.bufferedWriter()?.use { writer ->
                        writer.write(externalAudioManager.diagnosticsReport())
                    } ?: throw IOException("Destination unavailable")
                }
            }
            message.value = if (result.isSuccess) "Diagnostics exported" else "Couldn't export diagnostics"
        }
    }

    override fun clearMessage() {
        message.value = null
    }

    /** Each change is applied to the stored settings inside one DataStore transaction. */
    private fun updateSettings(transform: (ExternalAudioSettings) -> ExternalAudioSettings) {
        viewModelScope.launch { settingsRepository.updateExternalAudio(transform) }
    }

    private companion object {
        const val DEFAULT_FIXED_RATE = 96_000
    }
}

@Composable
internal fun ExternalAudioCategoryContent(viewModel: ExternalAudioSettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ExternalAudioSettingsSection(state, viewModel, viewModel.levels)
}

/** Stand-alone External Audio screen, opened from Diagnostics. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExternalAudioRoute(
    onNavigateUp: () -> Unit,
    viewModel: ExternalAudioSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("External Audio") },
                subtitle = { Text("Signal path, DACs and sound quality") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Navigate up")
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                end = 16.dp,
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
        ) {
            item(key = "external-audio") {
                SettingsGroupedColumn { ExternalAudioSettingsSection(state, viewModel, viewModel.levels) }
            }
        }
    }
}
