package com.tanos.inami.feature.shell.news

import androidx.compose.runtime.Immutable
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.PhoneMemory
import com.tanos.inami.data.PhoneQuestion
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.externalaudio.UsbAudioDeviceInfo
import com.tanos.inami.externalaudio.UsbAudioSupportLevel
import com.tanos.inami.feature.shell.headgestures.tracksHead
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.playback.audio.AndroidOutputKind
import com.tanos.inami.playback.audio.AndroidOutputRoute
import com.tanos.inami.playback.audio.AndroidOutputRouteMonitor
import dagger.Lazy
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Something was connected that Inami can do more with than the person may know. */
@Immutable
internal sealed interface HardwareQuestion {
    val asked: PhoneQuestion

    data class UsbDac(val name: String) : HardwareQuestion {
        override val asked get() = PhoneQuestion.USB_DAC
    }

    data class GalaxyBuds(val name: String) : HardwareQuestion {
        override val asked get() = PhoneQuestion.GALAXY_BUDS
    }
}

internal class HardwareMoments @Inject constructor(
    private val outputs: AndroidOutputRouteMonitor,
    private val externalAudio: Lazy<ExternalAudioManager>,
    private val settings: SettingsRepository,
    private val memory: PhoneMemory,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    /** What to ask about whatever is connected right now; null once it was asked or is set up. */
    val question: Flow<HardwareQuestion?> = flow {
        emitAll(
            combine(
                outputs.path.map { it.route }.distinctUntilChanged(),
                externalAudio.get().state.map { it.devices }.distinctUntilChanged(),
                settings.observeSettings(),
                memory.asked,
                ::hardwareQuestion,
            ).distinctUntilChanged(),
        )
    }.flowOn(ioDispatcher)
}

internal fun hardwareQuestion(
    route: AndroidOutputRoute,
    usbDevices: List<UsbAudioDeviceInfo>,
    settings: AppSettings,
    asked: Set<PhoneQuestion>,
): HardwareQuestion? {
    val dac = usbDevices.firstOrNull { it.supportLevel != UsbAudioSupportLevel.UNSUPPORTED }
    val gestures = settings.headGestures
    return when {
        dac != null && PhoneQuestion.USB_DAC !in asked && settings.externalAudio.mode == ExternalAudioMode.ANDROID_AUDIO ->
            HardwareQuestion.UsbDac(dac.displayName)
        PhoneQuestion.GALAXY_BUDS !in asked && !gestures.enabled && gestures.budsAddress == null &&
            route.kind == AndroidOutputKind.BLUETOOTH && tracksHead(route.name) -> HardwareQuestion.GalaxyBuds(route.name)
        else -> null
    }
}
