package com.tanos.inami.externalaudio

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.audiofx.AudioEffect
import android.media.AudioManager
import android.os.Build
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.UsbBufferProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Singleton
internal class ExternalAudioManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : ExternalAudioManager {
    private val usbManager = context.getSystemService(UsbManager::class.java)
    private val mutableState = MutableStateFlow(ExternalAudioState())
    override val state: StateFlow<ExternalAudioState> = mutableState.asStateFlow()
    private var pendingPermission: PendingPermission? = null
    private var devicesById: Map<String, UsbDevice> = emptyMap()
    @Volatile private var activeStream: NativeUsbAudioStream? = null
    // Probe results outlive descriptor refreshes; a refresh must never downgrade a verified DAC.
    private val probeResults = ConcurrentHashMap<String, UsbAudioProbeResult>()
    private val autoProbeAttempted = ConcurrentHashMap.newKeySet<String>()
    private var kernelReattachJob: Job? = null
    private var clockJob: Job? = null
    private var probeRetryJob: Job? = null
    // Media3 releases its output on every seek and rebuilds it at once; the engine is kept running for that
    private var parked: ParkedEngine? = null
    private var parkJob: Job? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> refresh("USB device attached")
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val detached = intent.usbDevice()
                    val selected = selectedDevice()
                    if (detached != null && selected?.deviceName == detached.deviceName) {
                        activeStream?.pause()
                        closeActiveStream()
                        mutableState.update {
                            it.copy(
                                connectionState = ExternalAudioConnectionState.NO_DEVICE,
                                diagnostics = it.diagnostics.copy(
                                    lastError = ExternalAudioError.DeviceDetached,
                                    lastEvent = "Selected USB DAC detached",
                                ),
                            )
                        }
                    }
                    refresh("USB device detached")
                }
                ACTION_USB_PERMISSION -> handlePermissionResult(intent)
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(ACTION_USB_PERMISSION)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @SuppressLint("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
        refresh()
    }

    override fun refresh() = refresh("USB devices refreshed")

    override fun selectDevice(deviceId: String?) {
        val selected = deviceId?.takeIf(devicesById::containsKey)
        if (selected != state.value.selectedDeviceId) closeActiveStream()
        mutableState.update { current ->
            val device = current.devices.firstOrNull { it.id == selected }
            current.copy(
                selectedDeviceId = selected,
                connectionState = device.connectionState(),
                diagnostics = current.diagnostics.copy(
                    selectedLogicalDeviceIdStrength = device?.identityStrength,
                    lastError = if (device != null && current.diagnostics.lastError == ExternalAudioError.DeviceDetached) {
                        null
                    } else {
                        current.diagnostics.lastError
                    },
                    lastEvent = if (device == null) "USB DAC selection cleared" else "Selected ${device.displayName}",
                ),
            )
        }
    }

    override fun restorePreferredDevice(deviceId: String): Boolean {
        val devices = state.value.devices
        val match = devices.firstOrNull { it.id == deviceId }
            ?: devices.filter { it.matchesIdentity(deviceId) }.singleOrNull()
            ?: return false
        selectDevice(match.id)
        return true
    }

    // A DAC seen without permission carries a session identity, so a saved id is matched on vendor and product.
    private fun UsbAudioDeviceInfo.matchesIdentity(deviceId: String): Boolean {
        val vendorId = deviceId.substringBefore(':').toIntOrNull() ?: return false
        val productId = deviceId.substringAfter(':').substringBefore(':').toIntOrNull() ?: return false
        return this.vendorId == vendorId && this.productId == productId
    }

    override fun requestPermission(deviceId: String) {
        val device = devicesById[deviceId] ?: return
        if (usbManager.hasPermission(device)) {
            refresh("USB access already granted")
            return
        }
        val token = UUID.randomUUID().toString()
        pendingPermission = PendingPermission(token, device.deviceName, device.vendorId, device.productId)
        val permissionIntent = Intent(ACTION_USB_PERMISSION)
            .setPackage(context.packageName)
            .putExtra(EXTRA_PERMISSION_TOKEN, token)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        usbManager.requestPermission(
            device,
            PendingIntent.getBroadcast(context, token.hashCode(), permissionIntent, flags),
        )
        mutableState.update {
            it.copy(
                permissionPendingDeviceId = deviceId,
                connectionState = ExternalAudioConnectionState.PERMISSION_PENDING,
                diagnostics = it.diagnostics.copy(lastEvent = "USB access requested"),
            )
        }
    }

    override fun probe(deviceId: String) {
        applicationScope.launch { probeNow(deviceId) }
    }

    override fun checkOwnership() {
        applicationScope.launch { runOwnershipCheck() }
    }

    private suspend fun probeNow(deviceId: String, attempt: Int = 0) {
        val device = devicesById[deviceId] ?: return
        // The probe claims the same interfaces as a live stream; never pull them from under playback.
        val busy = synchronized(this) {
            dropParked(reattach = false)
            activeStream != null
        }
        if (busy) {
            mutableState.update {
                it.copy(diagnostics = it.diagnostics.copy(lastEvent = "Stop playback to check the DAC again"))
            }
            return
        }
        mutableState.update {
            it.copy(
                selectedDeviceId = deviceId,
                connectionState = ExternalAudioConnectionState.PROBING,
                diagnostics = it.diagnostics.copy(lastEvent = "Compatibility probe started"),
            )
        }
        val result = withContext(ioDispatcher) { probeDevice(device) }
        probeResults[deviceId] = result
        refreshNow("Compatibility probe completed")
        mutableState.update { current ->
            current.copy(
                selectedDeviceId = deviceId.takeIf { id -> current.devices.any { it.id == id } },
                connectionState = when {
                    result.supportLevel == UsbAudioSupportLevel.PROBE_WORKS ||
                        result.supportLevel == UsbAudioSupportLevel.CLAIM_WORKS -> ExternalAudioConnectionState.READY
                    result.error == ExternalAudioError.DeviceBusy -> ExternalAudioConnectionState.DEVICE_AVAILABLE
                    else -> ExternalAudioConnectionState.ERROR
                },
                diagnostics = current.diagnostics.copy(
                    ordinaryClaimResult = when {
                        result.interfaceClaimed && result.alternateSettingSelected -> "Claim and alternate setting succeeded"
                        result.interfaceClaimed -> "Claim succeeded; alternate setting failed"
                        else -> "Claim failed"
                    },
                    disconnectAndClaimAttempted = current.diagnostics.disconnectAndClaimAttempted ||
                        result.kernelDriverDetached,
                    lastError = result.error,
                    halBusy = result.error == ExternalAudioError.DeviceBusy,
                    lastEvent = if (result.isochronousSubmissionVerified) {
                        "Non-audible isochronous probe succeeded"
                    } else {
                        "Claim probe complete; streaming remains unverified"
                    },
                ),
            )
        }
        // Android's USB audio HAL (often behind Dolby Atmos) can hold the DAC for a moment after a route change.
        if (result.error == ExternalAudioError.DeviceBusy && attempt < PROBE_BUSY_RETRIES) {
            probeRetryJob?.cancel()
            probeRetryJob = applicationScope.launch(ioDispatcher) {
                delay(PROBE_BUSY_RETRY_MS)
                probeNow(deviceId, attempt + 1)
            }
        }
    }

    override fun planOutput(request: UsbPcmRequest, targetRateHz: Int, allowResampling: Boolean): UsbOutputPlan? {
        val selected = state.value.devices.firstOrNull { it.id == state.value.selectedDeviceId } ?: return null
        if (!selected.hasPermission || selected.supportLevel !in DIRECT_CAPABLE_SUPPORT_LEVELS) return null
        val capabilities = selected.capabilities ?: return null
        return UsbOutputPlanner.plan(capabilities, request, targetRateHz, allowResampling)
    }

    @Synchronized
    override fun openDirectStream(request: UsbDirectStreamRequest): ExternalAudioStream {
        activeStream?.let { stream ->
            activeStream = null
            stream.release()
        }
        kernelReattachJob?.cancel()
        val current = state.value
        val selectedInfo = current.devices.firstOrNull { it.id == current.selectedDeviceId }
            ?: throw ExternalAudioStreamException(ExternalAudioError.NoDevice)
        parked?.let { engine ->
            if (engine.request == request && engine.deviceId == selectedInfo.id && devicesById.containsKey(engine.deviceId)) {
                parked = null
                parkJob?.cancel()
                val stream = wrapStream(engine.handle, request, engine.ringBufferFrames, engine.deviceId)
                activeStream = stream
                mutableState.update {
                    it.copy(
                        connectionState = ExternalAudioConnectionState.READY,
                        activeRequest = request.pcm,
                        activeFormat = request.plan.format,
                        diagnostics = it.diagnostics.copy(
                            sourceFormat = request.pcm,
                            outputFormat = request.plan.format,
                            outputPlan = request.plan,
                            lastEvent = "Direct USB PCM resumed after a seek",
                        ),
                    )
                }
                return stream
            }
            dropParked(reattach = false)
        }
        if (!selectedInfo.hasPermission) {
            throw ExternalAudioStreamException(ExternalAudioError.PermissionLost)
        }
        if (selectedInfo.supportLevel !in DIRECT_CAPABLE_SUPPORT_LEVELS) {
            throw ExternalAudioStreamException(ExternalAudioError.DirectOutputNotVerified)
        }
        val format = request.plan.format
        val device = devicesById[selectedInfo.id]
            ?: throw ExternalAudioStreamException(ExternalAudioError.DeviceDetached)
        val connection = usbManager.openDevice(device)
            ?: throw ExternalAudioStreamException(ExternalAudioError.PermissionLost)

        mutableState.update {
            it.copy(
                connectionState = ExternalAudioConnectionState.CONFIGURING,
                activeRequest = request.pcm,
                activeFormat = format,
                diagnostics = it.diagnostics.copy(
                    sourceFormat = request.pcm,
                    outputFormat = format,
                    outputPlan = request.plan,
                    lastError = null,
                    lastEvent = "Configuring direct USB PCM",
                ),
            )
        }

        val profile = request.bufferProfile.nativeProfile(request.plan.outputRateHz)
        val capabilities = selectedInfo.capabilities
            ?: throw ExternalAudioStreamException(ExternalAudioError.DirectOutputNotVerified)
        val ownership = describeOwnership(connection.fileDescriptor, device)
        val opened = try {
            var claimed = claimForEngine(connection.fileDescriptor, device, capabilities, format)
            var attempt = UsbAudioNativeBridge.open(connection.fileDescriptor, capabilities, request, profile, claimed)
            if (attempt.handle == 0L && (attempt.code == -16 || attempt.code == -5)) {
                UsbAudioNativeBridge.releaseInterfaces(connection.fileDescriptor, claimed, false)
                claimed = claimForEngine(connection.fileDescriptor, device, capabilities, format)
                attempt = UsbAudioNativeBridge.open(connection.fileDescriptor, capabilities, request, profile, claimed)
            }
            attempt
        } finally {
            connection.close()
        }
        mutableState.update { it.copy(diagnostics = it.diagnostics.copy(ownershipReport = ownership)) }
        val handle = opened.handle
        if (handle == 0L) {
            val error = opened.code.toExternalAudioError("open")
            mutableState.update {
                it.copy(
                    connectionState = ExternalAudioConnectionState.ERROR,
                    activeRequest = null,
                    activeFormat = null,
                    diagnostics = it.diagnostics.copy(lastError = error, lastEvent = "Direct USB open failed"),
                )
            }
            // A failed open may have detached the kernel driver; give the DAC back to Android at once.
            scheduleKernelReattach(selectedInfo.id, UsbAudioNativeBridge.claimedInterfaces(format), delayMs = 0L)
            throw ExternalAudioStreamException(error)
        }

        val stream = wrapStream(handle, request, profile.ringBufferFrames, selectedInfo.id)
        activeStream = stream
        mutableState.update { currentState ->
            currentState.copy(
                connectionState = ExternalAudioConnectionState.READY,
                devices = currentState.devices.map { deviceInfo ->
                    if (deviceInfo.id == selectedInfo.id) {
                        deviceInfo.copy(supportLevel = UsbAudioSupportLevel.DIRECT_PCM_EXPERIMENTAL)
                    } else {
                        deviceInfo
                    }
                },
                diagnostics = currentState.diagnostics.copy(
                    lastError = null,
                    lastEvent = "Direct USB PCM configured",
                ),
            )
        }
        return stream
    }

    private fun wrapStream(
        handle: Long,
        request: UsbDirectStreamRequest,
        ringBufferFrames: Int,
        deviceId: String,
    ): NativeUsbAudioStream {
        lateinit var stream: NativeUsbAudioStream
        stream = NativeUsbAudioStream(
            initialHandle = handle,
            request = request,
            ringBufferFrames = ringBufferFrames,
            onState = { connectionState, stats ->
                if (connectionState == ExternalAudioConnectionState.STREAMING) {
                    startClockWatchdog(stream)
                } else {
                    stopClockWatchdog()
                }
                publishStreamState(connectionState, stats)
            },
            onRelease = { released ->
                synchronized(this@ExternalAudioManagerImpl) {
                    if (activeStream === released) activeStream = null
                    scheduleKernelReattach(deviceId, UsbAudioNativeBridge.claimedInterfaces(request.plan.format))
                }
            },
            onPark = ::park,
            onIdleReleased = { idle -> onStreamIdleReleased(idle, deviceId, request) },
            onReopen = { idle -> reopenStream(idle, deviceId) },
        )
        return stream
    }

    private fun publishStreamState(
        connectionState: ExternalAudioConnectionState,
        stats: UsbDirectStreamStats?,
    ) {
        mutableState.update {
            it.copy(
                connectionState = connectionState,
                diagnostics = it.diagnostics.copy(
                    disconnectAndClaimAttempted = it.diagnostics.disconnectAndClaimAttempted ||
                        stats?.kernelDriverDetached == true,
                    streamStats = stats ?: it.diagnostics.streamStats,
                    directPcmActive = connectionState == ExternalAudioConnectionState.STREAMING,
                    lastEvent = when (connectionState) {
                        ExternalAudioConnectionState.STREAMING -> "Direct USB PCM active"
                        ExternalAudioConnectionState.PAUSED -> "Direct USB PCM paused"
                        ExternalAudioConnectionState.READY -> "Direct USB PCM stopped"
                        ExternalAudioConnectionState.ERROR -> "Direct USB PCM error"
                        else -> it.diagnostics.lastEvent
                    },
                ),
            )
        }
    }

    private fun startClockWatchdog(stream: NativeUsbAudioStream) {
        if (clockJob?.isActive == true) return
        clockJob = applicationScope.launch(ioDispatcher) {
            while (isActive) {
                delay(CLOCK_POLL_MS)
                val report = runCatching { stream.verifyClock() }.getOrNull() ?: break
                if (!report.repaired) continue
                mutableState.update { current ->
                    current.copy(
                        diagnostics = current.diagnostics.copy(
                            streamStats = stream.stats(),
                            lastEvent = clockEvent(report),
                        ),
                    )
                }
            }
        }
    }

    private fun stopClockWatchdog() {
        clockJob?.cancel()
        clockJob = null
    }

    private fun clockEvent(report: DacClockReport): String {
        val expected = rateLabel(report.expectedHz)
        return if (report.error == 0 && report.readbackHz == report.expectedHz) {
            "DAC re-locked at $expected; clock reprogrammed"
        } else {
            "DAC clock readback mismatch: ${rateLabel(report.readbackHz)} expected $expected"
        }
    }

    private fun rateLabel(rateHz: Int): String =
        if (rateHz <= 0) "no readback" else "${rateHz / 1_000.0} kHz"

    private fun onStreamIdleReleased(
        stream: NativeUsbAudioStream,
        deviceId: String,
        request: UsbDirectStreamRequest,
    ) {
        synchronized(this) {
            if (activeStream === stream) activeStream = null
            scheduleKernelReattach(deviceId, UsbAudioNativeBridge.claimedInterfaces(request.plan.format))
        }
        stopClockWatchdog()
        mutableState.update { current ->
            current.copy(
                connectionState = ExternalAudioConnectionState.PAUSED,
                diagnostics = current.diagnostics.copy(
                    directPcmActive = false,
                    streamStats = stream.stats(),
                    lastEvent = "DAC released while paused",
                ),
            )
        }
    }

    /**
     * Takes the DAC back after an idle release. It must still be the selected, permitted device; otherwise the
     * stream stays without a handle and playback reports the route as gone instead of writing into a stale fd.
     */
    private fun reopenStream(stream: NativeUsbAudioStream, deviceId: String): Long {
        val current = state.value
        if (current.selectedDeviceId != deviceId) return 0L
        val info = current.devices.firstOrNull { it.id == deviceId } ?: return 0L
        if (!info.hasPermission) return 0L
        val capabilities = info.capabilities ?: return 0L
        val device = devicesById[deviceId] ?: return 0L
        val connection = usbManager.openDevice(device) ?: return 0L
        val opened = try {
            UsbAudioNativeBridge.open(
                connection.fileDescriptor,
                capabilities,
                stream.request,
                stream.request.bufferProfile.nativeProfile(stream.request.plan.outputRateHz),
            )
        } finally {
            connection.close()
        }
        val handle = opened.handle
        if (handle == 0L) {
            mutableState.update {
                it.copy(
                    connectionState = ExternalAudioConnectionState.ERROR,
                    diagnostics = it.diagnostics.copy(
                        lastError = opened.code.toExternalAudioError("reopen"),
                        lastEvent = "Direct USB reopen after pause failed",
                    ),
                )
            }
            return 0L
        }
        synchronized(this) {
            if (state.value.selectedDeviceId == deviceId) activeStream = stream
        }
        mutableState.update {
            it.copy(
                connectionState = ExternalAudioConnectionState.READY,
                diagnostics = it.diagnostics.copy(lastError = null, lastEvent = "Direct USB PCM reopened after pause"),
            )
        }
        return handle
    }

    @Synchronized
    private fun park(stream: NativeUsbAudioStream, handle: Long): Boolean {
        if (activeStream !== stream) return false
        val deviceId = state.value.selectedDeviceId ?: return false
        val stats = UsbAudioNativeBridge.nativeStats(handle)
        val healthy = !UsbAudioNativeBridge.nativeIsStalled(handle) &&
            stats.getOrElse(UsbAudioNativeBridge.STAT_LAST_ERROR) { 0 } != ENODEV.toLong()
        if (!healthy) return false
        UsbAudioNativeBridge.nativePause(handle)
        UsbAudioNativeBridge.nativeFlush(handle)
        activeStream = null
        dropParked(reattach = false)
        parked = ParkedEngine(handle, stream.request, stream.ringBufferFrames, deviceId)
        parkJob = applicationScope.launch(ioDispatcher) {
            delay(PARK_MS)
            synchronized(this@ExternalAudioManagerImpl) {
                if (parked?.handle == handle) dropParked(reattach = true)
            }
        }
        return true
    }

    @Synchronized
    private fun dropParked(reattach: Boolean) {
        val engine = parked ?: return
        parked = null
        parkJob?.cancel()
        parkJob = null
        UsbAudioNativeBridge.nativeRelease(engine.handle)
        if (reattach) scheduleKernelReattach(engine.deviceId, UsbAudioNativeBridge.claimedInterfaces(engine.request.plan.format))
    }

    @Synchronized
    override fun releaseToAndroid() {
        val format = activeStream?.let { state.value.activeFormat }
        closeActiveStream()
        val selected = state.value.selectedDeviceId ?: return
        val capabilities = state.value.devices.firstOrNull { it.id == selected }?.capabilities ?: return
        val interfaces = (format?.let(UsbAudioNativeBridge::claimedInterfaces)?.toList().orEmpty() +
            capabilities.formats.flatMap { UsbAudioNativeBridge.claimedInterfaces(it).toList() }).distinct()
        val restored = restoreAndroidCard(selected, interfaces.toIntArray())
        scheduleKernelReattach(selected, interfaces.toIntArray(), delayMs = 0L)
        mutableState.update {
            it.copy(
                diagnostics = it.diagnostics.copy(
                    ownershipReport = restored,
                    lastEvent = if (restored.startsWith("Android USB output")) {
                        "Android's USB driver has the DAC again"
                    } else {
                        "Replug the DAC to give Android its USB card back"
                    },
                ),
            )
        }
    }

    /**
     * Releasing AudioControl tears down Android's card, and capture/MIDI interfaces stay bound to the dead card,
     * so the kernel skips them on the next probe until a replug. Hand every snd-usb-audio interface back first,
     * control last, then verify Android sees a USB output again.
     */
    private fun restoreAndroidCard(deviceId: String, reattach: IntArray): String {
        val device = devicesById[deviceId] ?: return "Device detached"
        val connection = usbManager.openDevice(device) ?: return "USB permission lost"
        return try {
            val numbers = interfaceNumbers(device)
            val owners = UsbAudioNativeBridge.interfaceOwners(connection.fileDescriptor, numbers)
            val bound = numbers.filter { owners[it] == "snd-usb-audio" }
            val controls = state.value.devices.firstOrNull { it.id == deviceId }?.capabilities
                ?.formats?.mapNotNull { it.audioControlInterfaceNumber }?.distinct().orEmpty()
            val ordered = bound.filterNot(controls::contains) + bound.filter(controls::contains)
            if (ordered.isNotEmpty()) {
                UsbAudioNativeBridge.claimInterfaces(connection.fileDescriptor, ordered.toIntArray())
                UsbAudioNativeBridge.releaseInterfaces(connection.fileDescriptor, ordered.toIntArray(), true)
            }
            if (reattach.isNotEmpty()) {
                UsbAudioNativeBridge.reattachKernelDrivers(connection.fileDescriptor, reattach)
            }
            if (androidUsbOutputs().isNotEmpty()) {
                "Android USB output is back; handed over ${ordered.size} interfaces"
            } else {
                "Android has no USB output yet; replug the DAC"
            }
        } finally {
            connection.close()
        }
    }

    @Synchronized
    override fun closeActiveStream() {
        stopClockWatchdog()
        dropParked(reattach = true)
        val stream = activeStream ?: return
        activeStream = null
        stream.release()
        mutableState.update {
            it.copy(
                activeRequest = null,
                activeFormat = null,
                diagnostics = it.diagnostics.copy(directPcmActive = false, outputPlan = null),
            )
        }
    }


    override fun pollStreamStats() {
        val stream = activeStream ?: return
        val stats = stream.stats()
        mutableState.update { it.copy(diagnostics = it.diagnostics.copy(streamStats = stats)) }
    }

    override fun updateRoutingDiagnostics(
        bitPerfectRequested: Boolean,
        bitPerfectActive: Boolean,
        bitPerfectInactiveReason: String?,
        fallbackReason: String?,
        androidUsbDriver: Boolean,
        androidUsbDriverReason: String?,
        exclusiveActive: Boolean,
        exclusiveReason: String?,
    ) {
        mutableState.update {
            it.copy(
                connectionState = when {
                    fallbackReason != null && it.connectionState != ExternalAudioConnectionState.STREAMING ->
                        ExternalAudioConnectionState.FALLBACK_ACTIVE
                    fallbackReason == null && it.connectionState == ExternalAudioConnectionState.FALLBACK_ACTIVE ->
                        if (it.selectedDeviceId == null) ExternalAudioConnectionState.NO_DEVICE else ExternalAudioConnectionState.READY
                    else -> it.connectionState
                },
                diagnostics = it.diagnostics.copy(
                    bitPerfectRequested = bitPerfectRequested,
                    bitPerfectActive = bitPerfectActive,
                    bitPerfectInactiveReason = bitPerfectInactiveReason,
                    fallbackReason = fallbackReason,
                    androidUsbDriver = androidUsbDriver,
                    androidUsbDriverReason = androidUsbDriverReason,
                    exclusiveActive = exclusiveActive,
                    exclusiveReason = exclusiveReason,
                ),
            )
        }
    }

    override fun resetDeviceSelection() {
        closeActiveStream()
        pendingPermission = null
        mutableState.update {
            it.copy(
                selectedDeviceId = null,
                permissionPendingDeviceId = null,
                connectionState = if (it.devices.isEmpty()) {
                    ExternalAudioConnectionState.NO_DEVICE
                } else {
                    ExternalAudioConnectionState.DEVICE_AVAILABLE
                },
                diagnostics = it.diagnostics.copy(lastEvent = "Device-specific selection reset"),
            )
        }
    }

    override fun diagnosticsReport(): String = state.value.let { snapshot ->
        buildString {
            appendLine("Inami External Audio diagnostics")
            appendLine("Media3 integration mode: ${snapshot.diagnostics.media3IntegrationMode}")
            appendLine("Media3 pinned version: ${snapshot.diagnostics.media3Version}")
            appendLine("Provider API available: ${snapshot.diagnostics.providerApiAvailable}")
            appendLine("Connection state: ${snapshot.connectionState}")
            appendLine("Attached supported DACs: ${snapshot.devices.size}")
            appendLine("Selected identity strength: ${snapshot.diagnostics.selectedLogicalDeviceIdStrength ?: "None"}")
            appendLine("Ordinary claim result: ${snapshot.diagnostics.ordinaryClaimResult}")
            appendLine("Disconnect-and-claim attempted: ${snapshot.diagnostics.disconnectAndClaimAttempted}")
            appendLine("Source format: ${snapshot.diagnostics.sourceFormat ?: "None"}")
            appendLine("Output format: ${snapshot.diagnostics.outputFormat ?: "None"}")
            snapshot.diagnostics.outputPlan?.let { plan ->
                appendLine("Output rate: ${plan.outputRateHz} Hz (source ${plan.sourceRateHz} Hz)")
                appendLine("Clock path: ${plan.clockPath ?: "Endpoint / fixed"}")
            }
            appendLine("Resampling: ${snapshot.diagnostics.streamStats.resampling}")
            appendLine("Altered samples: ${snapshot.diagnostics.streamStats.inexactSampleCount}")
            appendLine("Kernel driver detached: ${snapshot.diagnostics.streamStats.kernelDriverDetached}")
            appendLine("Direct PCM active: ${snapshot.diagnostics.directPcmActive}")
            appendLine("Bit-perfect requested: ${snapshot.diagnostics.bitPerfectRequested}")
            appendLine("Bit-perfect active: ${snapshot.diagnostics.bitPerfectActive}")
            appendLine("Bit-perfect inactive reason: ${snapshot.diagnostics.bitPerfectInactiveReason ?: "None"}")
            appendLine("Fallback reason: ${snapshot.diagnostics.fallbackReason ?: "None"}")
            appendLine(
                "Android USB driver: " + if (snapshot.diagnostics.androidUsbDriver) {
                    snapshot.diagnostics.androidUsbDriverReason ?: "chosen in settings"
                } else {
                    "not in use"
                },
            )
            appendLine("Written frames: ${snapshot.diagnostics.streamStats.writtenFrames}")
            appendLine("Played frames: ${snapshot.diagnostics.streamStats.playedFrames}")
            appendLine("Buffered frames: ${snapshot.diagnostics.streamStats.bufferedFrames}")
            appendLine("Underruns: ${snapshot.diagnostics.streamStats.underrunCount}")
            appendLine("Packet errors: ${snapshot.diagnostics.streamStats.packetErrorCount}")
            appendLine("Feedback errors: ${snapshot.diagnostics.streamStats.feedbackErrorCount}")
            appendLine("Measured rate mHz: ${snapshot.diagnostics.streamStats.measuredRateMilliHz}")
            appendLine("Clock drift ppm: ${snapshot.diagnostics.streamStats.driftPpm}")
            appendLine("Short transfers: ${snapshot.diagnostics.streamStats.shortTransferCount}")
            appendLine("Clock sync: ${snapshot.diagnostics.streamStats.feedbackMode.label}")
            appendLine("Clock readback Hz: ${snapshot.diagnostics.streamStats.clockReadbackRateHz}")
            appendLine("Last native error: ${snapshot.diagnostics.streamStats.lastNativeError}")
            appendLine("Last event: ${snapshot.diagnostics.lastEvent}")
            appendLine("Last error: ${snapshot.diagnostics.lastError ?: "None"}")
            appendLine("Android USB HAL holding the DAC: ${snapshot.diagnostics.halBusy}")
            appendLine("System effects: ${snapshot.diagnostics.effectSessions ?: "not checked"}")
            appendLine("Android USB outputs: ${snapshot.diagnostics.halReport ?: "not checked"}")
            snapshot.diagnostics.ownershipReport?.let { report ->
                appendLine("Ownership:")
                report.lineSequence().forEach { line -> appendLine("  $line") }
            }
            snapshot.devices.forEachIndexed { index, device ->
                appendLine()
                appendLine("Device ${index + 1}: ${device.displayName}")
                appendLine("VID:PID: %04x:%04x".format(device.vendorId, device.productId))
                appendLine("Identity strength: ${device.identityStrength}")
                appendLine("Permission: ${device.hasPermission}")
                appendLine("Support level: ${device.supportLevel}")
                device.error?.let { appendLine("Error: $it") }
                val capabilities = device.capabilities
                appendLine("UAC version: ${capabilities?.usbAudioClassVersion?.toBcdVersion() ?: "Unknown"}")
                appendLine("Bus speed: ${capabilities?.highSpeed?.let { if (it) "High speed" else "Full speed" } ?: "Not probed"}")
                appendLine("Configuration: ${capabilities?.configurationValue ?: "Unknown"}")
                appendLine("Quirk flags: 0x%x".format(capabilities?.quirkFlags ?: 0))
                appendLine("Formats: ${capabilities?.formats?.size ?: 0}")
                capabilities?.formats?.forEach { format ->
                    appendLine("  ${format.diagnosticsLine(capabilities)}")
                }
                capabilities?.nonPcmAlternates?.forEach { alternate ->
                    appendLine(
                        "  Interface ${alternate.interfaceNumber} alt ${alternate.alternateSetting}: " +
                            "${alternate.kind.label}, ${alternate.bitDepth}-bit (never used for PCM)",
                    )
                }
                capabilities?.clockSourceRates?.forEach { (clock, rates) ->
                    appendLine("Clock source $clock: ${rates.sorted().joinToString()}")
                }
                capabilities?.alternateProbes?.forEach { probe ->
                    appendLine(
                        "Probe interface ${probe.interfaceNumber} alt ${probe.alternateSetting} at ${probe.sampleRateHz} Hz: " +
                            if (probe.passed) "streams" else "failed (${probe.code})",
                    )
                }
                device.descriptorHex?.let { appendLine("Descriptors: $it") }
            }
        }
    }

    private suspend fun runOwnershipCheck() = withContext(ioDispatcher) {
        val current = state.value
        val info = current.devices.firstOrNull { it.id == current.selectedDeviceId }
        if (info == null) {
            mutableState.update {
                it.copy(diagnostics = it.diagnostics.copy(lastEvent = "Connect a DAC before checking ownership"))
            }
            return@withContext
        }
        val device = devicesById[info.id] ?: return@withContext
        val capabilities = info.capabilities
        val hal = halReport()
        val effects = effectSessions()
        val connection = usbManager.openDevice(device)
        if (connection == null) {
            mutableState.update {
                it.copy(
                    diagnostics = it.diagnostics.copy(
                        ownershipReport = "USB access needed",
                        halReport = hal,
                        effectSessions = effects,
                        lastEvent = "Ownership check needs USB access",
                    ),
                )
            }
            return@withContext
        }
        val report = try {
            val numbers = interfaceNumbers(device)
            val owners = UsbAudioNativeBridge.interfaceOwners(connection.fileDescriptor, numbers)
            val format = capabilities?.formats?.firstOrNull()
            val plan = format?.let { claimPlan(device, capabilities, it) } ?: IntArray(0)
            val codes = if (plan.isEmpty()) IntArray(0) else {
                UsbAudioNativeBridge.claimInterfaces(connection.fileDescriptor, plan)
            }
            val refused = plan.indices.count { codes.getOrElse(it) { -1 } != 0 }
            if (plan.isNotEmpty()) UsbAudioNativeBridge.releaseInterfaces(connection.fileDescriptor, plan, true)
            buildString {
                numbers.forEach { number ->
                    appendLine("Interface $number: ${owners[number] ?: "no driver"}")
                }
                append("Claim: ")
                append(
                    when {
                        plan.isEmpty() -> "not attempted"
                        refused == 0 -> "all ${plan.size} interfaces claimed"
                        else -> "$refused of ${plan.size} interfaces refused"
                    },
                )
            }
        } finally {
            connection.close()
        }
        val refused = report.contains("refused")
        mutableState.update {
            it.copy(
                diagnostics = it.diagnostics.copy(
                    ownershipReport = report,
                    halReport = hal,
                    effectSessions = effects,
                    halBusy = refused,
                    lastEvent = if (refused) {
                        "Android's USB audio is holding the DAC"
                    } else {
                        "DAC ownership checked"
                    },
                ),
            )
        }
    }

    private fun claimPlan(
        device: UsbDevice,
        capabilities: UsbAudioCapabilities?,
        format: UsbAudioFormat,
    ): IntArray {
        val streaming = buildList {
            add(format.interfaceNumber)
            capabilities?.formats?.forEach { add(it.interfaceNumber) }
        }
        val implicit = listOfNotNull(format.implicitFeedback?.interfaceNumber)
        val controls = listOfNotNull(format.audioControlInterfaceNumber) +
            capabilities?.formats?.mapNotNull { it.audioControlInterfaceNumber }.orEmpty()
        return UsbClaimPlan.order(interfaceNumbers(device).toSet(), streaming, implicit, controls)
    }

    private fun claimForEngine(
        fileDescriptor: Int,
        device: UsbDevice,
        capabilities: UsbAudioCapabilities?,
        format: UsbAudioFormat,
    ): IntArray {
        val plan = claimPlan(device, capabilities, format)
        if (plan.isEmpty()) return IntArray(0)
        val codes = runCatching { UsbAudioNativeBridge.claimInterfaces(fileDescriptor, plan) }
            .getOrDefault(IntArray(0))
        val claimed = plan.filterIndexed { index, _ -> codes.getOrElse(index) { -1 } == 0 }
        val refused = plan.size - claimed.size
        val busy = codes.any { it == -16 || it == -5 }
        mutableState.update {
            it.copy(
                diagnostics = it.diagnostics.copy(
                    ordinaryClaimResult = if (refused == 0) {
                        "Force claim succeeded (${plan.size} interfaces)"
                    } else {
                        "Android held $refused of ${plan.size} interfaces"
                    },
                    halBusy = busy,
                    lastEvent = if (busy) "Android's USB audio is holding the DAC" else it.diagnostics.lastEvent,
                ),
            )
        }
        return claimed.toIntArray()
    }

    private fun describeOwnership(fileDescriptor: Int, device: UsbDevice): String {
        val numbers = interfaceNumbers(device)
        val owners = UsbAudioNativeBridge.interfaceOwners(fileDescriptor, numbers)
        return numbers.joinToString("; ") { number -> "Interface $number: ${owners[number] ?: "no driver"}" }
    }

    private fun interfaceNumbers(device: UsbDevice): IntArray =
        (0 until device.interfaceCount).map { device.getInterface(it).id }.distinct().sorted().toIntArray()

    private fun androidUsbOutputs(): List<AudioDeviceInfo> {
        val manager = context.getSystemService(AudioManager::class.java) ?: return emptyList()
        return manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
    }

    private fun halReport(): String {
        val outputs = androidUsbOutputs()
        if (outputs.isEmpty()) return "Android sees no USB output"
        return outputs.joinToString("; ") { device ->
            val encodings = device.encodings.joinToString(",") { encodingLabel(it) }
            "USB ${device.productName} · ${device.channelCounts.joinToString("/")} ch · " +
                "${device.sampleRates.joinToString("/")} Hz · $encodings"
        }
    }

    private fun encodingLabel(encoding: Int): String = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> "PCM16"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM24"
        AudioFormat.ENCODING_PCM_32BIT -> "PCM32"
        AudioFormat.ENCODING_PCM_FLOAT -> "float"
        AudioFormat.ENCODING_AC3 -> "AC3"
        AudioFormat.ENCODING_E_AC3 -> "EAC3"
        AudioFormat.ENCODING_E_AC3_JOC -> "Atmos"
        AudioFormat.ENCODING_AC4 -> "AC4"
        AudioFormat.ENCODING_DTS -> "DTS"
        else -> encoding.toString()
    }

    private fun effectSessions(): String {
        val descriptors = runCatching { AudioEffect.queryEffects()?.toList() }.getOrNull().orEmpty()
        if (descriptors.isEmpty()) return "No system audio effects"
        return descriptors.take(8).joinToString("; ") { "${it.name} (${it.type})" }
    }

    private fun refresh(event: String) {
        applicationScope.launch { refreshNow(event) }
    }

    private suspend fun refreshNow(event: String) {
        val previousSelection = state.value.selectedDeviceId
        val pairs = withContext(ioDispatcher) {
            usbManager.deviceList.values
                .filter { it.isAudioDevice() }
                .map { device -> buildDeviceInfo(device) to device }
        }
        devicesById = pairs.associate { it.first.id to it.second }
        probeResults.keys.retainAll(devicesById.keys)
        autoProbeAttempted.retainAll(devicesById.keys)
        val infos = pairs.map { it.first }
        val selected = when {
            previousSelection != null && infos.any { it.id == previousSelection } -> previousSelection
            infos.size == 1 -> infos.single().id
            else -> null
        }
        val selectedInfo = infos.firstOrNull { it.id == selected }
        mutableState.update { current ->
            current.copy(
                devices = infos,
                selectedDeviceId = selected,
                permissionPendingDeviceId = pendingPermission?.let { pending ->
                    infos.firstOrNull { devicesById[it.id]?.deviceName == pending.deviceName }?.id
                },
                connectionState = if (activeStream != null) current.connectionState else selectedInfo.connectionState(),
                diagnostics = current.diagnostics.copy(
                    attachedSupportedDeviceCount = infos.size,
                    selectedLogicalDeviceIdStrength = selectedInfo?.identityStrength,
                    lastEvent = event,
                ),
            )
        }
        if (selectedInfo != null &&
            selectedInfo.hasPermission &&
            selectedInfo.capabilities != null &&
            !probeResults.containsKey(selectedInfo.id) &&
            activeStream == null &&
            autoProbeAttempted.add(selectedInfo.id)
        ) {
            probeNow(selectedInfo.id)
        }
    }

    private fun buildDeviceInfo(device: UsbDevice): UsbAudioDeviceInfo {
        val permission = usbManager.hasPermission(device)
        val identity = logicalId(device, permission)
        if (!permission) {
            return UsbAudioDeviceInfo(
                id = identity.first,
                identityStrength = identity.second,
                displayName = device.safeDisplayName(),
                vendorId = device.vendorId,
                productId = device.productId,
                manufacturerName = null,
                productName = device.productName,
                hasPermission = false,
                supportLevel = UsbAudioSupportLevel.PERMISSION_REQUIRED,
                capabilities = null,
                error = null,
            )
        }
        val connection = usbManager.openDevice(device)
            ?: return unsupportedInfo(device, identity, ExternalAudioError.PermissionLost)
        return try {
            val raw = connection.rawDescriptors ?: ByteArray(0)
            val activeConfiguration = connection.activeConfiguration()
            val descriptorHex = UsbAudioDescriptorParser.activeDescriptorHex(raw, activeConfiguration)
            UsbAudioDescriptorParser.parse(raw, activeConfiguration).fold(
                onSuccess = { parsed ->
                    val probe = probeResults[identity.first]
                    val capabilities = parsed.copy(
                        supportsDirectPcmExperimental = probe?.supportLevel == UsbAudioSupportLevel.PROBE_WORKS,
                        clockSourceRates = probe?.clockSourceRates.orEmpty(),
                        highSpeed = probe?.highSpeed,
                        alternateProbes = probe?.alternateProbes.orEmpty(),
                    )
                    UsbAudioDeviceInfo(
                        id = identity.first,
                        identityStrength = identity.second,
                        displayName = device.safeDisplayName(),
                        vendorId = device.vendorId,
                        productId = device.productId,
                        manufacturerName = device.manufacturerName,
                        productName = device.productName,
                        hasPermission = true,
                        supportLevel = probe?.supportLevel ?: UsbAudioSupportLevel.DESCRIPTORS_PARSED,
                        capabilities = capabilities,
                        error = probe?.error,
                        descriptorHex = descriptorHex,
                    )
                },
                onFailure = { failure ->
                    unsupportedInfo(
                        device,
                        identity,
                        (failure as? UsbDescriptorException)?.error ?: ExternalAudioError.DescriptorMalformed,
                    ).copy(descriptorHex = descriptorHex)
                },
            )
        } finally {
            connection.close()
        }
    }

    private fun probeDevice(device: UsbDevice): UsbAudioProbeResult {
        if (!usbManager.hasPermission(device)) {
            return UsbAudioProbeResult(
                UsbAudioSupportLevel.PERMISSION_REQUIRED,
                false,
                false,
                false,
                ExternalAudioError.PermissionDenied,
            )
        }
        val connection = usbManager.openDevice(device)
            ?: return UsbAudioProbeResult(
                UsbAudioSupportLevel.UNSUPPORTED,
                false,
                false,
                false,
                ExternalAudioError.PermissionLost,
            )
        return try {
            val capabilities = UsbAudioDescriptorParser.parse(
                connection.rawDescriptors ?: ByteArray(0),
                connection.activeConfiguration(),
            ).getOrElse { failure ->
                return UsbAudioProbeResult(
                    UsbAudioSupportLevel.UNSUPPORTED,
                    false,
                    false,
                    false,
                    (failure as? UsbDescriptorException)?.error ?: ExternalAudioError.DescriptorMalformed,
                )
            }
            probeAlternates(connection.fileDescriptor, capabilities)
        } finally {
            connection.close()
        }
    }

    private fun probeAlternates(fileDescriptor: Int, capabilities: UsbAudioCapabilities): UsbAudioProbeResult {
        val clockIds = capabilities.formats
            .flatMap { candidate -> candidate.clockPaths.map(UsbClockPath::clockSourceId) }
            .distinct()
            .toIntArray()
        var discovered = capabilities
        var claimedAny = false
        var alternateAny = false
        var detached = false
        var highSpeed: Boolean? = null
        var firstFailure: UsbAudioNativeBridge.NativeProbeResult? = null
        val results = mutableListOf<UsbAlternateProbe>()
        var rangesRead = clockIds.isEmpty()
        for (format in capabilities.formats) {
            val rates = probeRates(discovered, format)
            for (rate in rates) {
                val paths = format.clockPaths
                    .sortedByDescending { rate in discovered.clockSourceRates[it.clockSourceId].orEmpty() }
                    .ifEmpty { listOf(null) }
                var outcome: UsbAudioNativeBridge.NativeProbeResult? = null
                var triedPath: UsbClockPath? = null
                // A dual-crystal DAC may refuse the rate on one oscillator; try each clock path in turn.
                for (path in paths) {
                    val attempt = UsbAudioNativeBridge.probe(
                        fileDescriptor,
                        discovered,
                        format,
                        rate,
                        path,
                        if (rangesRead) IntArray(0) else clockIds,
                    )
                    if (!rangesRead && attempt.interfaceClaimed) {
                        rangesRead = true
                        discovered = discovered.copy(clockSourceRates = attempt.clockSourceRates)
                    }
                    highSpeed = highSpeed ?: attempt.highSpeed
                    if (attempt.highSpeed != null) discovered = discovered.copy(highSpeed = attempt.highSpeed)
                    outcome = attempt
                    triedPath = path
                    if (attempt.isochronousSubmissionVerified || !attempt.interfaceClaimed) break
                }
                val result = outcome ?: continue
                claimedAny = claimedAny || result.interfaceClaimed
                alternateAny = alternateAny || result.alternateSettingSelected
                detached = detached || result.kernelDriverDetached
                results += UsbAlternateProbe(format.interfaceNumber, format.alternateSetting, rate, result.code, triedPath)
                if (result.code != 0 && firstFailure == null) firstFailure = result
                if (result.code == -16 || result.code == -19) break
            }
        }
        val verified = results.any(UsbAlternateProbe::passed)
        val failure = firstFailure?.takeIf { !verified }
        val error = when {
            failure == null -> null
            failure.code == -16 -> ExternalAudioError.DeviceBusy
            failure.code == -19 -> ExternalAudioError.DeviceDetached
            failure.interfaceClaimed && !failure.alternateSettingSelected -> ExternalAudioError.AlternateSettingFailed
            !failure.interfaceClaimed -> ExternalAudioError.InterfaceClaimFailed
            else -> ExternalAudioError.NativeFailure("probe", failure.code)
        }
        return UsbAudioProbeResult(
            supportLevel = when {
                verified -> UsbAudioSupportLevel.PROBE_WORKS
                claimedAny && alternateAny -> UsbAudioSupportLevel.CLAIM_WORKS
                // A busy or EIO interface is Android's HAL holding the DAC, not an unsupported device.
                failure?.code == -16 || failure?.code == -5 -> UsbAudioSupportLevel.DESCRIPTORS_PARSED
                else -> UsbAudioSupportLevel.UNSUPPORTED
            },
            interfaceClaimed = claimedAny,
            alternateSettingSelected = alternateAny,
            isochronousSubmissionVerified = verified,
            error = error,
            clockSourceRates = discovered.clockSourceRates,
            kernelDriverDetached = detached,
            highSpeed = highSpeed,
            alternateProbes = results,
        )
    }

    private fun probeRates(capabilities: UsbAudioCapabilities, format: UsbAudioFormat): List<Int> {
        val rates = UsbOutputPlanner.supportedRates(capabilities, format)
            ?.filter { UsbOutputPlanner.fitsPacket(capabilities, format, it) }
            ?.sorted()
            // Several clocks usually means one per rate family, and only trying both shows which is which.
            ?: return if (format.clockPaths.size > 1) PROBE_RATES_HZ.take(2) else listOf(PROBE_RATES_HZ.first())
        if (rates.isEmpty()) return emptyList()
        if ((capabilities.quirkFlags and UsbAudioQuirks.VALIDATE_RATES) != 0) return rates
        return listOf(44_100, 48_000).mapNotNull { anchor ->
            val family = rates.filter { it % anchor == 0 }
            family.firstOrNull { it == anchor } ?: family.firstOrNull()
        }.ifEmpty { listOf(rates.first()) }
    }

    private fun scheduleKernelReattach(deviceId: String, interfaces: IntArray, delayMs: Long = KERNEL_REATTACH_DELAY_MS) {
        kernelReattachJob?.cancel()
        kernelReattachJob = applicationScope.launch(ioDispatcher) {
            delay(delayMs)
            if (activeStream != null) return@launch
            val device = devicesById[deviceId] ?: return@launch
            val connection = usbManager.openDevice(device) ?: return@launch
            try {
                UsbAudioNativeBridge.reattachKernelDrivers(connection.fileDescriptor, interfaces)
            } finally {
                connection.close()
            }
        }
    }

    private fun handlePermissionResult(intent: Intent) {
        val pending = pendingPermission ?: return
        val token = intent.getStringExtra(EXTRA_PERMISSION_TOKEN) ?: return
        val device = intent.usbDevice() ?: return
        if (
            token != pending.token ||
            device.deviceName != pending.deviceName ||
            device.vendorId != pending.vendorId ||
            device.productId != pending.productId
        ) return
        val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
        pendingPermission = null
        mutableState.update {
            it.copy(
                permissionPendingDeviceId = null,
                connectionState = if (granted) {
                    ExternalAudioConnectionState.OPENING
                } else {
                    ExternalAudioConnectionState.PERMISSION_REQUIRED
                },
                diagnostics = it.diagnostics.copy(
                    lastError = if (granted) null else ExternalAudioError.PermissionDenied,
                    lastEvent = if (granted) "USB access granted" else "USB access denied",
                ),
            )
        }
        refresh(if (granted) "USB descriptors ready to inspect" else "USB permission denied")
    }

    private fun selectedDevice(): UsbDevice? = state.value.selectedDeviceId?.let(devicesById::get)

    private fun UsbDevice.isAudioDevice(): Boolean =
        deviceClass == UsbConstants.USB_CLASS_AUDIO ||
            (0 until interfaceCount).any { getInterface(it).interfaceClass == UsbConstants.USB_CLASS_AUDIO } ||
            (VendorUsbDacs.isKnown(vendorId, productId) && (0 until interfaceCount).any { getInterface(it).playsVendorAudio() })

    private fun UsbInterface.playsVendorAudio(): Boolean = interfaceClass == VendorUsbDacs.CLASS_VENDOR &&
        (0 until endpointCount).any {
            val endpoint = getEndpoint(it)
            endpoint.type == UsbConstants.USB_ENDPOINT_XFER_ISOC && endpoint.direction == UsbConstants.USB_DIR_OUT
        }

    private fun logicalId(device: UsbDevice, permission: Boolean): Pair<String, UsbDeviceIdentityStrength> {
        val serial = if (permission) runCatching { device.serialNumber }.getOrNull() else null
        if (!serial.isNullOrBlank()) {
            return "${device.vendorId}:${device.productId}:serial:${serial.sha256Prefix()}" to UsbDeviceIdentityStrength.SERIAL
        }
        val descriptorIdentity = listOfNotNull(device.manufacturerName, device.productName)
            .joinToString("|")
            .takeIf(String::isNotBlank)
        if (permission && descriptorIdentity != null) {
            return "${device.vendorId}:${device.productId}:descriptor:${descriptorIdentity.sha256Prefix()}" to
                UsbDeviceIdentityStrength.DESCRIPTOR
        }
        return "${device.vendorId}:${device.productId}:session:${device.deviceName.sha256Prefix()}" to
            UsbDeviceIdentityStrength.SESSION
    }

    private fun UsbDevice.safeDisplayName(): String =
        productName?.takeIf(String::isNotBlank)
            ?: manufacturerName?.takeIf(String::isNotBlank)
            ?: "USB audio device %04x:%04x".format(vendorId, productId)

    private fun unsupportedInfo(
        device: UsbDevice,
        identity: Pair<String, UsbDeviceIdentityStrength>,
        error: ExternalAudioError,
    ) = UsbAudioDeviceInfo(
        id = identity.first,
        identityStrength = identity.second,
        displayName = device.safeDisplayName(),
        vendorId = device.vendorId,
        productId = device.productId,
        manufacturerName = device.manufacturerName,
        productName = device.productName,
        hasPermission = usbManager.hasPermission(device),
        supportLevel = UsbAudioSupportLevel.UNSUPPORTED,
        capabilities = null,
        error = error,
    )

    private fun UsbAudioDeviceInfo?.connectionState(): ExternalAudioConnectionState = when {
        this == null -> if (state.value.devices.isEmpty()) {
            ExternalAudioConnectionState.NO_DEVICE
        } else {
            ExternalAudioConnectionState.DEVICE_AVAILABLE
        }
        !hasPermission -> ExternalAudioConnectionState.PERMISSION_REQUIRED
        supportLevel == UsbAudioSupportLevel.UNSUPPORTED -> ExternalAudioConnectionState.UNSUPPORTED
        supportLevel in DIRECT_CAPABLE_SUPPORT_LEVELS ||
            supportLevel == UsbAudioSupportLevel.CLAIM_WORKS ->
            ExternalAudioConnectionState.READY
        else -> ExternalAudioConnectionState.DEVICE_AVAILABLE
    }

    private fun String.sha256Prefix(): String = MessageDigest.getInstance("SHA-256")
        .digest(toByteArray())
        .take(8)
        .joinToString("") { "%02x".format(it) }

    private fun Int.toBcdVersion(): String = "%x.%02x".format(this ushr 8, this and 0xff)

    private fun android.hardware.usb.UsbDeviceConnection.activeConfiguration(): Int? {
        val buffer = ByteArray(1)
        val read = runCatching { controlTransfer(0x80, 0x08, 0, 0, buffer, 1, CONTROL_TIMEOUT_MS) }.getOrDefault(-1)
        return if (read == 1) buffer[0].toInt() and 0xff else null
    }

    private fun UsbAudioFormat.diagnosticsLine(capabilities: UsbAudioCapabilities): String = buildString {
        append("Interface $interfaceNumber alt $alternateSetting: ")
        append("$channelCount ch, $bitDepth-bit in $subslotSizeBytes bytes, ")
        append("endpoint 0x%02x, max packet %d, interval %d, ".format(endpointAddress, maximumPacketSize, interval))
        append(
            when {
                implicitFeedback != null -> "implicit feedback from interface ${implicitFeedback.interfaceNumber}"
                feedbackEndpointAddress != null -> "feedback 0x%02x".format(feedbackEndpointAddress)
                syncType == 1 -> "asynchronous without feedback"
                syncType == 2 -> "adaptive"
                syncType == 3 -> "synchronous"
                else -> "no sync type"
            },
        )
        UsbOutputPlanner.supportedRates(capabilities, this@diagnosticsLine)?.let { rates ->
            append(", rates ${rates.sorted().joinToString()}")
        }
    }

    private fun Intent.usbDevice(): UsbDevice? = if (Build.VERSION.SDK_INT >= 33) {
        getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableExtra(UsbManager.EXTRA_DEVICE)
    }

    private fun UsbBufferProfile.nativeProfile(sampleRateHz: Int): UsbAudioNativeBridge.NativeBufferProfile =
        when (this) {
            UsbBufferProfile.SAFE -> UsbAudioNativeBridge.NativeBufferProfile(sampleRateHz / 2, 16, 16)
            UsbBufferProfile.BALANCED -> UsbAudioNativeBridge.NativeBufferProfile(sampleRateHz / 4, 12, 12)
            UsbBufferProfile.LOW_LATENCY -> UsbAudioNativeBridge.NativeBufferProfile(sampleRateHz / 10, 8, 8)
        }

    private fun Int.toExternalAudioError(operation: String): ExternalAudioError = when (this) {
        -16 -> ExternalAudioError.DeviceBusy
        -19 -> ExternalAudioError.DeviceDetached
        -10_001 -> ExternalAudioError.NativeBackendUnavailable
        else -> ExternalAudioError.NativeFailure(operation, this)
    }

    private class ParkedEngine(
        val handle: Long,
        val request: UsbDirectStreamRequest,
        val ringBufferFrames: Int,
        val deviceId: String,
    )

    private data class PendingPermission(
        val token: String,
        val deviceName: String,
        val vendorId: Int,
        val productId: Int,
    )

    private companion object {
        const val ACTION_USB_PERMISSION = "com.tanos.inami.externalaudio.USB_PERMISSION"
        const val EXTRA_PERMISSION_TOKEN = "external_audio_permission_token"
        val PROBE_RATES_HZ = listOf(48_000, 44_100, 96_000)
        const val CONTROL_TIMEOUT_MS = 200
        const val KERNEL_REATTACH_DELAY_MS = 2_500L
        const val PARK_MS = 2_000L
        const val CLOCK_POLL_MS = 5_000L
        const val PROBE_BUSY_RETRIES = 2
        const val PROBE_BUSY_RETRY_MS = 1_500L
        const val ENODEV = -19
        val DIRECT_CAPABLE_SUPPORT_LEVELS = setOf(
            UsbAudioSupportLevel.PROBE_WORKS,
            UsbAudioSupportLevel.DIRECT_PCM_EXPERIMENTAL,
            UsbAudioSupportLevel.DIRECT_PCM_VALIDATED,
            UsbAudioSupportLevel.HARDWARE_VOLUME_VALIDATED,
        )
    }
}
