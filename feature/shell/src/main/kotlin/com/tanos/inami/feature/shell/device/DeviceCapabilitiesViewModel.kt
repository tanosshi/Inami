package com.tanos.inami.feature.shell.device

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.StorageSenseRepository
import com.tanos.inami.feature.shell.storage.mimeLabel
import com.tanos.inami.model.LibraryFormatUsage
import com.tanos.inami.playback.audio.AndroidOutputKind
import com.tanos.inami.playback.audio.AndroidOutputRoute
import com.tanos.inami.playback.audio.AndroidOutputRouteMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Verdict { HI_RES, LOSSLESS, BASIC, ATTENTION }

enum class FindingTone { GOOD, INFO, WARNING, PROBLEM }

data class Finding(val tone: FindingTone, val title: String, val body: String)

data class DeviceCapabilitiesUiState(
    val loading: Boolean = true,
    val failed: Boolean = false,
    val route: AndroidOutputRoute? = null,
    val formats: List<FormatSupport> = emptyList(),
    val outputs: List<OutputDevice> = emptyList(),
    val audio: AudioFacts? = null,
    val device: DeviceFacts? = null,
    val library: List<LibraryFormatUsage> = emptyList(),
    val findings: List<Finding> = emptyList(),
    val verdict: Verdict = Verdict.BASIC,
) {
    val librarySongs: Int get() = library.sumOf { it.songs }
    val playableSongs: Int get() = library.filter { playable(it, formats) }.sumOf { it.songs }
}

@HiltViewModel
class DeviceCapabilitiesViewModel @Inject constructor(
    private val probe: DeviceCapabilitiesProbe,
    private val storage: StorageSenseRepository,
    private val routeMonitor: AndroidOutputRouteMonitor,
    @param:Dispatcher(InamiDispatcher.IO) private val io: CoroutineDispatcher,
) : ViewModel() {
    private val mutableState = MutableStateFlow(DeviceCapabilitiesUiState())
    val state: StateFlow<DeviceCapabilitiesUiState> = mutableState.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            routeMonitor.path.map { it.route }.distinctUntilChanged().drop(1).collect { route -> reprobeOutputs(route) }
        }
    }

    fun load() {
        viewModelScope.launch {
            mutableState.update { it.copy(loading = true, failed = false) }
            try {
                val route = routeMonitor.path.value.route
                val loaded = withContext(io) {
                    DeviceCapabilitiesUiState(
                        loading = false,
                        route = route,
                        formats = probe.formats(),
                        outputs = probe.outputs(),
                        audio = probe.audioFacts(route.mixerRateHz),
                        device = probe.deviceFacts(),
                        library = storage.libraryFormats(),
                    )
                }
                mutableState.value = loaded.withAssessment()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(loading = false, failed = true) }
            }
        }
    }

    private suspend fun reprobeOutputs(route: AndroidOutputRoute) {
        val (outputs, audio) = withContext(io) { probe.outputs() to probe.audioFacts(route.mixerRateHz) }
        mutableState.update { it.copy(route = route, outputs = outputs, audio = audio).withAssessment() }
    }
}

private fun DeviceCapabilitiesUiState.withAssessment(): DeviceCapabilitiesUiState {
    if (formats.isEmpty()) return this
    val findings = assess(this)
    val flac = formats.firstOrNull { it.label == "FLAC" }?.decoder == true
    val directUsb = route?.kind == AndroidOutputKind.USB && audio?.usbDriverVersion != null
    val verdict = when {
        findings.any { it.tone == FindingTone.PROBLEM } -> Verdict.ATTENTION
        flac && (directUsb || (audio?.mixerRateHz ?: 0) >= HI_RES_RATE || outputs.any { it.bitPerfect }) -> Verdict.HI_RES
        flac -> Verdict.LOSSLESS
        else -> Verdict.BASIC
    }
    return copy(findings = findings, verdict = verdict)
}

private fun assess(state: DeviceCapabilitiesUiState): List<Finding> = buildList {
    val unsupported = state.library.filterNot { playable(it, state.formats) || mimeLabel(it.mimeType) == UNKNOWN }
    if (unsupported.isNotEmpty()) {
        val songs = unsupported.sumOf { it.songs }
        add(
            Finding(
                FindingTone.PROBLEM,
                "$songs ${plural(songs)} can't play on this phone",
                "No decoder for ${unsupported.joinToString { mimeLabel(it.mimeType) }}. Convert them, or play them on " +
                    "another device.",
            ),
        )
    }
    val unknown = state.library.filter { mimeLabel(it.mimeType) == UNKNOWN }.sumOf { it.songs }
    if (unknown > 0) {
        add(
            Finding(
                FindingTone.INFO,
                "$unknown ${plural(unknown)} with an unknown format",
                "Android didn't report their type. They'll probably play; a library rescan can fill it in.",
            ),
        )
    }
    val hiRes = state.library.sumOf { it.hiResSongs }
    val maxRate = state.library.mapNotNull { it.maxSampleRate }.maxOrNull()
    val mixer = state.audio?.mixerRateHz
    val directUsb = state.route?.kind == AndroidOutputKind.USB && state.audio?.usbDriverVersion != null
    if (hiRes > 0 && maxRate != null && mixer != null && maxRate > mixer && !directUsb) {
        add(
            Finding(
                FindingTone.WARNING,
                "$hiRes hi-res ${plural(hiRes)} play at ${khz(mixer)}",
                "Your music goes up to ${khz(maxRate)}. Inami resamples it cleanly, but for the original rate connect a " +
                    "USB DAC and turn on direct output in External Audio.",
            ),
        )
    }
    val lossless = state.library.filter { mimeLabel(it.mimeType) in LOSSLESS_LABELS }.sumOf { it.songs }
    if (state.route?.kind == AndroidOutputKind.BLUETOOTH && lossless > 0) {
        add(
            Finding(
                FindingTone.INFO,
                "Bluetooth re-encodes your lossless music",
                "$lossless lossless ${plural(lossless)} reach your headphones through a Bluetooth codec. A wired or USB " +
                    "connection keeps every bit.",
            ),
        )
    }
    if (state.device?.lowRamDevice == true) {
        add(
            Finding(
                FindingTone.INFO,
                "Low-memory phone",
                "Inami keeps the equalizer analyzer and artwork caches lighter to stay smooth.",
            ),
        )
    }
    if (directUsb) {
        add(
            Finding(
                FindingTone.GOOD,
                "Direct USB output is ready",
                "Inami's own USB engine talks to your DAC, skipping Android's mixer for bit-perfect playback.",
            ),
        )
    }
    if (none { it.tone == FindingTone.PROBLEM || it.tone == FindingTone.WARNING }) {
        add(
            Finding(
                FindingTone.GOOD,
                "Everything in your library plays",
                "Every format in your library has a decoder on this phone.",
            ),
        )
    }
}

internal fun playable(usage: LibraryFormatUsage, formats: List<FormatSupport>): Boolean {
    val label = when (val raw = mimeLabel(usage.mimeType)) {
        "WebM" -> "Opus"
        "AIFF" -> "WAV"
        else -> raw
    }
    return formats.firstOrNull { it.label == label }?.decoder ?: (label == UNKNOWN)
}

internal fun khz(rateHz: Int): String =
    if (rateHz % 1_000 == 0) "${rateHz / 1_000} kHz" else "%.1f kHz".format(rateHz / 1_000.0)

private fun plural(count: Int) = if (count == 1) "song" else "songs"

private const val UNKNOWN = "Unknown"
private const val HI_RES_RATE = 88_200
private val LOSSLESS_LABELS = setOf("FLAC", "ALAC", "WAV", "AIFF", "DSD")
