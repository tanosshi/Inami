package com.tanos.inami.feature.shell.settings

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.externalaudio.DacSupportProfile
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.externalaudio.ExternalAudioState
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DsdPcmRate
import com.tanos.inami.model.ExternalAudioFailurePolicy
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.model.ExternalAudioSettings
import com.tanos.inami.model.UnsupportedUsbFormatPolicy
import com.tanos.inami.model.UsbBufferProfile
import com.tanos.inami.model.UsbOutputMethod
import com.tanos.inami.model.UsbResamplerQuality
import com.tanos.inami.model.UsbSampleRateMode
import com.tanos.inami.model.UsbVolumeMode
import com.tanos.inami.model.isHiFi
import com.tanos.inami.model.withHiFi
import com.tanos.inami.model.withoutHiFi
import com.tanos.inami.playback.audio.AndroidAudioPath
import com.tanos.inami.playback.audio.AndroidOutputRouteMonitor
import com.tanos.inami.playback.audio.AudioLevels
import com.tanos.inami.playback.audio.AudioPipelineMonitor
import com.tanos.inami.playback.audio.AudioPipelineSnapshot
import com.tanos.inami.playback.external.AndroidUsbDriver
import com.tanos.inami.playback.external.AndroidUsbDriverState
import com.tanos.inami.playback.external.ExternalAudioRouting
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
    val profile: DacSupportProfile = DacSupportProfile.notChecked(),
    val androidDriver: AndroidUsbDriverState = AndroidUsbDriverState(),
)

@HiltViewModel
class ExternalAudioSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val externalAudioManager: ExternalAudioManager,
    private val outputRouteMonitor: AndroidOutputRouteMonitor,
    pipelineMonitor: AudioPipelineMonitor,
    androidUsbDriver: AndroidUsbDriver,
    @ApplicationContext private val context: Context,
) : ViewModel(), ExternalAudioActions {
    private val message = MutableStateFlow<String?>(null)
    val state: StateFlow<ExternalAudioUiState> = combine(
        settingsRepository.observeSettings(),
        combine(externalAudioManager.state, androidUsbDriver.state, ::Pair),
        outputRouteMonitor.path,
        pipelineMonitor.snapshot,
        message,
    ) { appSettings, (live, androidDriver), androidPath, pipeline, currentMessage ->
        ExternalAudioUiState(
            androidDriver = androidDriver,
            settings = appSettings.externalAudio,
            live = live,
            androidPath = androidPath,
            pipeline = pipeline,
            message = currentMessage,
            profile = ExternalAudioRouting.profile(appSettings.externalAudio, live),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ExternalAudioUiState(settings = AppSettings().externalAudio),
    )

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

    override fun checkOwnership() = externalAudioManager.checkOwnership()

    override fun setMode(value: ExternalAudioMode) = updateSettings { it.copy(mode = value) }

    override fun setMaxSampleRate(value: Int?) = updateSettings { it.copy(maxSampleRateHz = value) }

    override fun setUsbOutputMethod(value: UsbOutputMethod) = updateSettings { it.copy(usbOutputMethod = value) }

    override fun setFloatLossyDecoding(value: Boolean) = updateSettings { it.copy(floatLossyDecoding = value) }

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

    override fun acceptFixedOutput() = updateSettings { it.copy(fixedOutputWarningAccepted = true) }

    /** The settings before Hi-Fi, so that switching it off again takes nobody's own choices away. */
    private var beforeHiFi: ExternalAudioSettings? = null

    /** Only called after the person confirmed that the amplifier is turned down. */
    override fun turnOnHiFi() = updateSettings {
        if (!it.isHiFi) beforeHiFi = it
        it.withHiFi().copy(fixedOutputWarningAccepted = true)
    }

    override fun turnOffHiFi() = updateSettings { it.withoutHiFi(beforeHiFi) }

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

    private fun updateSettings(transform: (ExternalAudioSettings) -> ExternalAudioSettings) {
        viewModelScope.launch { settingsRepository.updateExternalAudio(transform) }
    }

    private companion object {
        const val DEFAULT_FIXED_RATE = 96_000
    }
}

@Composable
internal fun ExternalAudioCategoryContent(
    onOpen: (SettingsCategory) -> Unit,
    viewModel: ExternalAudioSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ExternalAudioSettingsSection(state, viewModel, viewModel.levels, onOpen)
}
