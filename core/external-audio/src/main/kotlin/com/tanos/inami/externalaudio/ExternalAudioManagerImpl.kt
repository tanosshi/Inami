package com.tanos.inami.externalaudio

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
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
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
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
                    lastEvent = if (device == null) "USB DAC selection cleared" else "Selected ${device.displayName}",
                ),
            )
        }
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
            .setData(Uri.parse("$PERMISSION_SCHEME://request/$token"))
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

    private suspend fun probeNow(deviceId: String) {
        val device = devicesById[deviceId] ?: return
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
                connectionState = when (result.supportLevel) {
                    UsbAudioSupportLevel.PROBE_WORKS,
                    UsbAudioSupportLevel.CLAIM_WORKS -> ExternalAudioConnectionState.READY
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
                    lastEvent = if (result.isochronousSubmissionVerified) {
                        "Non-audible isochronous probe succeeded"
                    } else {
                        "Claim probe complete; streaming remains unverified"
                    },
                ),
            )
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
        closeActiveStream()
        kernelReattachJob?.cancel()
        val current = state.value
        val selectedInfo = current.devices.firstOrNull { it.id == current.selectedDeviceId }
            ?: throw ExternalAudioStreamException(ExternalAudioError.NoDevice)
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
        val handle = try {
            UsbAudioNativeBridge.open(connection.fileDescriptor, request, profile)
        } finally {
            connection.close()
        }
        if (handle <= 0) {
            val error = handle.toInt().toExternalAudioError("open")
            mutableState.update {
                it.copy(
                    connectionState = ExternalAudioConnectionState.ERROR,
                    activeRequest = null,
                    activeFormat = null,
                    diagnostics = it.diagnostics.copy(lastError = error, lastEvent = "Direct USB open failed"),
                )
            }
            throw ExternalAudioStreamException(error)
        }

        val stream = NativeUsbAudioStream(
            handle = handle,
            request = request,
            ringBufferFrames = profile.ringBufferFrames,
            onState = { connectionState, stats ->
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
            },
            onRelease = { released ->
                synchronized(this@ExternalAudioManagerImpl) {
                    if (activeStream === released) activeStream = null
                    scheduleKernelReattach(
                        selectedInfo.id,
                        listOfNotNull(format.interfaceNumber, format.audioControlInterfaceNumber).distinct().toIntArray(),
                    )
                }
            },
        )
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

    @Synchronized
    override fun closeActiveStream() {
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
            appendLine("Written frames: ${snapshot.diagnostics.streamStats.writtenFrames}")
            appendLine("Played frames: ${snapshot.diagnostics.streamStats.playedFrames}")
            appendLine("Buffered frames: ${snapshot.diagnostics.streamStats.bufferedFrames}")
            appendLine("Underruns: ${snapshot.diagnostics.streamStats.underrunCount}")
            appendLine("Packet errors: ${snapshot.diagnostics.streamStats.packetErrorCount}")
            appendLine("Feedback errors: ${snapshot.diagnostics.streamStats.feedbackErrorCount}")
            appendLine("Measured rate mHz: ${snapshot.diagnostics.streamStats.measuredRateMilliHz}")
            appendLine("Clock drift ppm: ${snapshot.diagnostics.streamStats.driftPpm}")
            appendLine("Short transfers: ${snapshot.diagnostics.streamStats.shortTransferCount}")
            appendLine("Last native error: ${snapshot.diagnostics.streamStats.lastNativeError}")
            appendLine("Last event: ${snapshot.diagnostics.lastEvent}")
            appendLine("Last error: ${snapshot.diagnostics.lastError ?: "None"}")
            snapshot.devices.forEachIndexed { index, device ->
                appendLine()
                appendLine("Device ${index + 1}: ${device.displayName}")
                appendLine("VID:PID: %04x:%04x".format(device.vendorId, device.productId))
                appendLine("Identity strength: ${device.identityStrength}")
                appendLine("Permission: ${device.hasPermission}")
                appendLine("Support level: ${device.supportLevel}")
                appendLine("UAC version: ${device.capabilities?.usbAudioClassVersion?.toBcdVersion() ?: "Unknown"}")
                appendLine("Formats: ${device.capabilities?.formats?.size ?: 0}")
                device.capabilities?.clockSourceRates?.forEach { (clock, rates) ->
                    appendLine("Clock source $clock: ${rates.sorted().joinToString()}")
                }
            }
        }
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
        // Verify a newly permitted DAC once so direct output is ready without a manual probe.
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
            UsbAudioDescriptorParser.parse(device, connection.rawDescriptors).fold(
                onSuccess = { parsed ->
                    val probe = probeResults[identity.first]
                    val capabilities = parsed.copy(
                        supportsDirectPcmExperimental = probe?.supportLevel == UsbAudioSupportLevel.PROBE_WORKS,
                        clockSourceRates = probe?.clockSourceRates.orEmpty(),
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
                    )
                },
                onFailure = {
                    unsupportedInfo(device, identity, ExternalAudioError.DescriptorMalformed)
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
            val capabilities = UsbAudioDescriptorParser.parse(device, connection.rawDescriptors).getOrElse {
                return UsbAudioProbeResult(
                    UsbAudioSupportLevel.UNSUPPORTED,
                    false,
                    false,
                    false,
                    ExternalAudioError.DescriptorMalformed,
                )
            }
            val format = capabilities.formats.firstOrNull { it.channelCount == 2 }
                ?: capabilities.formats.firstOrNull()
                ?: return UsbAudioProbeResult(
                    UsbAudioSupportLevel.UNSUPPORTED,
                    false,
                    false,
                    false,
                    ExternalAudioError.IsochronousEndpointMissing,
                )
            val clockIds = capabilities.formats
                .flatMap { candidate -> candidate.clockPaths.map(UsbClockPath::clockSourceId) }
                .distinct()
                .toIntArray()
            val probeRate = UsbOutputPlanner.supportedRates(capabilities, format)
                ?.let { rates -> PROBE_RATES_HZ.firstOrNull(rates::contains) ?: rates.minOrNull() }
                ?: PROBE_RATES_HZ.first()
            // A dual-crystal DAC may refuse the rate on one oscillator; try each clock path in turn.
            val paths = format.clockPaths.ifEmpty { listOf(null) }
            var native = UsbAudioNativeBridge.probe(connection.fileDescriptor, format, probeRate, paths.first(), clockIds)
            for (path in paths.drop(1)) {
                if (native.isochronousSubmissionVerified || !native.interfaceClaimed) break
                val retry = UsbAudioNativeBridge.probe(connection.fileDescriptor, format, probeRate, path, clockIds)
                native = retry.copy(clockSourceRates = native.clockSourceRates + retry.clockSourceRates)
            }
            val error = when {
                native.code == 0 -> null
                native.code == -16 -> ExternalAudioError.DeviceBusy
                native.interfaceClaimed && !native.alternateSettingSelected -> ExternalAudioError.AlternateSettingFailed
                !native.interfaceClaimed -> ExternalAudioError.InterfaceClaimFailed
                else -> ExternalAudioError.NativeFailure("probe", native.code)
            }
            UsbAudioProbeResult(
                supportLevel = when {
                    native.isochronousSubmissionVerified -> UsbAudioSupportLevel.PROBE_WORKS
                    native.interfaceClaimed && native.alternateSettingSelected -> UsbAudioSupportLevel.CLAIM_WORKS
                    else -> UsbAudioSupportLevel.UNSUPPORTED
                },
                interfaceClaimed = native.interfaceClaimed,
                alternateSettingSelected = native.alternateSettingSelected,
                isochronousSubmissionVerified = native.isochronousSubmissionVerified,
                error = error,
                clockSourceRates = native.clockSourceRates,
                kernelDriverDetached = native.kernelDriverDetached,
            )
        } finally {
            connection.close()
        }
    }

    // Waits for the DAC to idle so consecutive streams keep exclusive access without routing churn.
    private fun scheduleKernelReattach(deviceId: String, interfaces: IntArray) {
        kernelReattachJob?.cancel()
        kernelReattachJob = applicationScope.launch(ioDispatcher) {
            delay(KERNEL_REATTACH_DELAY_MS)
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
            (0 until interfaceCount).any { getInterface(it).interfaceClass == UsbConstants.USB_CLASS_AUDIO }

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

    private data class PendingPermission(
        val token: String,
        val deviceName: String,
        val vendorId: Int,
        val productId: Int,
    )

    private companion object {
        const val ACTION_USB_PERMISSION = "com.tanos.inami.externalaudio.USB_PERMISSION"
        const val EXTRA_PERMISSION_TOKEN = "external_audio_permission_token"
        const val PERMISSION_SCHEME = "inami-usb-permission"
        val PROBE_RATES_HZ = listOf(48_000, 44_100, 96_000)
        const val KERNEL_REATTACH_DELAY_MS = 2_500L
        val DIRECT_CAPABLE_SUPPORT_LEVELS = setOf(
            UsbAudioSupportLevel.PROBE_WORKS,
            UsbAudioSupportLevel.DIRECT_PCM_EXPERIMENTAL,
            UsbAudioSupportLevel.DIRECT_PCM_VALIDATED,
            UsbAudioSupportLevel.HARDWARE_VOLUME_VALIDATED,
        )
    }
}
