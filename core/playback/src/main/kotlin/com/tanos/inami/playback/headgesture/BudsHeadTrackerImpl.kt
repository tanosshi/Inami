package com.tanos.inami.playback.headgesture

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.playback.audio.AndroidOutputRouteMonitor
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.OutputStream
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import com.tanos.inami.model.BudSide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Singleton
class BudsHeadTrackerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    outputRouteMonitor: AndroidOutputRouteMonitor,
) : BudsHeadTracker {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val audioManager = context.getSystemService(AudioManager::class.java)

    private val mutableState = MutableStateFlow<HeadTrackerState>(HeadTrackerState.Idle)
    override val state: StateFlow<HeadTrackerState> = mutableState.asStateFlow()

    private val mutableSamples = MutableSharedFlow<HeadSample>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val samples: SharedFlow<HeadSample> = mutableSamples.asSharedFlow()

    private val mutableDiagnostics = MutableStateFlow(HeadTrackerDiagnostics())
    override val diagnostics: StateFlow<HeadTrackerDiagnostics> = mutableDiagnostics.asStateFlow()

    private val mutableBluetooth = MutableStateFlow(readBluetoothAvailability())
    override val bluetooth: StateFlow<BluetoothAvailability> = mutableBluetooth.asStateFlow()

    private val mutableCandidates = MutableStateFlow<List<BudsDevice>>(emptyList())
    override val candidates: StateFlow<List<BudsDevice>> = mutableCandidates.asStateFlow()

    override val device: StateFlow<BudsDevice?> = combine(
        mutableCandidates,
        settingsRepository.observeSettings().map { it.headGestures.budsAddress }.distinctUntilChanged(),
    ) { list, saved ->
        list.firstOrNull { it.address == saved }
            ?: list.firstOrNull { it.audioConnected && it.advertisesService }
            ?: list.firstOrNull { it.audioConnected }
            ?: list.firstOrNull()
    }.stateIn(scope, SharingStarted.Eagerly, null)


    private val ownerStreams = LinkedHashMap<String, Boolean>()
    private val mutableOwners = MutableStateFlow<Set<String>>(emptySet())
    override val owners: StateFlow<Set<String>> = mutableOwners.asStateFlow()

    private data class Demand(val connect: Boolean = false, val stream: Boolean = false)

    private val demand = MutableStateFlow(Demand())
    private val restartToken = MutableStateFlow(0)
    private val reattachToken = MutableStateFlow(0)
    private val permissionToken = MutableStateFlow(0)

    private val stats = LinkStats()
    private val frameLog = RawFrameLog(RAW_LOG_CAPACITY)
    private val writeLock = Any()

    @Volatile private var attached = false
    @Volatile private var detachAck: CompletableDeferred<Unit>? = null
    private val linkLock = Mutex()
    @Volatile private var attachedAtMs = 0L
    @Volatile private var lastSampleAtMs = 0L
    @Volatile private var session = 0
    private var lastRaw: Quaternion? = null

    private val mutablePrimaryBud = MutableStateFlow<BudSide?>(null)
    override val primaryBud: StateFlow<BudSide?> = mutablePrimaryBud.asStateFlow()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                mutableBluetooth.value = readBluetoothAvailability()
            }
            scope.launch { refreshCandidates() }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_UUID)
        }
        // Protected system broadcasts only; exported so the Bluetooth process can deliver them.
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        scope.launch {
            outputRouteMonitor.path.map { it.route }.distinctUntilChanged().collect { refreshCandidates() }
        }
        scope.launch {
            combine(
                demand.map { it.connect }.distinctUntilChanged(),
                // Buds coming back into the ears restart the link with a fresh retry budget.
                device.map { it?.address to it?.audioConnected }.distinctUntilChanged(),
                mutableBluetooth,
                restartToken,
                permissionToken,
            ) { connect, _, _, _, _ -> connect }
                .collectLatest { connect -> if (connect) runLink() else mutableState.value = HeadTrackerState.Idle }
        }
    }

    override fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    override fun refresh() {
        mutableBluetooth.value = readBluetoothAvailability()
        scope.launch { refreshCandidates() }
        permissionToken.update { it + 1 }
    }

    override fun selectDevice(device: BudsDevice) {
        scope.launch {
            settingsRepository.updateHeadGestures { it.copy(budsAddress = device.address, budsName = device.name) }
        }
    }

    override fun acquire(owner: String, stream: Boolean) = updateOwners { it[owner] = stream }

    override fun release(owner: String) = updateOwners { it.remove(owner) }

    private fun updateOwners(change: (MutableMap<String, Boolean>) -> Unit) {
        synchronized(ownerStreams) {
            change(ownerStreams)
            mutableOwners.value = ownerStreams.keys.toSet()
            demand.value = Demand(connect = ownerStreams.isNotEmpty(), stream = ownerStreams.values.any { it })
        }
    }

    override fun restart() {
        restartToken.update { it + 1 }
    }

    override fun reattach() {
        reattachToken.update { it + 1 }
    }

    @SuppressLint("MissingPermission")
    override fun refreshDeviceInfo() {
        val address = device.value?.address ?: return
        if (!hasPermission()) return
        try {
            adapter?.getRemoteDevice(address)?.fetchUuidsWithSdp()
        } catch (e: SecurityException) {
            noteError("Device info refresh blocked: ${e.message}")
        } catch (e: IllegalArgumentException) {
            noteError("Bad address $address")
        }
        restart()
    }

    override fun rawFrameLog(): String = frameLog.dump()

    private suspend fun runLink() {
        var attempt = 0
        while (true) {
            val failure = precondition()
            val target = device.value
            if (failure != null || target == null) {
                mutableState.value = HeadTrackerState.Error(failure ?: HeadTrackerFailure.NO_BUDS, target, null, null)
                return
            }
            mutableState.value = HeadTrackerState.Connecting(target, attempt + 1)
            val socket = try {
                openSocket(target.address)
            } catch (e: IOException) {
                attempt++
                val kind = if (target.advertisesService) HeadTrackerFailure.REFUSED else HeadTrackerFailure.UNSUPPORTED
                if (!backoff(kind, target, e.message, attempt)) return
                continue
            } catch (e: SecurityException) {
                mutableState.value = HeadTrackerState.Error(HeadTrackerFailure.NO_PERMISSION, target, e.message, null)
                return
            }
            attempt = 0
            val lost = try {
                session(socket, target)
                null
            } catch (e: IOException) {
                e.message ?: "Connection closed"
            }
            attempt++
            if (!backoff(HeadTrackerFailure.CONNECTION_LOST, target, lost, attempt)) return
        }
    }

    /** Publishes the failure and waits; false once the retry budget is spent. */
    private suspend fun backoff(kind: HeadTrackerFailure, target: BudsDevice, detail: String?, attempt: Int): Boolean {
        noteError(detail ?: kind.name)
        val waitMs = BACKOFF_MS.getOrNull(attempt - 1)
        mutableState.value = HeadTrackerState.Error(kind, target, detail, waitMs?.let { SystemClock.elapsedRealtime() + it })
        if (waitMs == null) return false
        delay(waitMs)
        return true
    }

    private fun precondition(): HeadTrackerFailure? = when {
        adapter == null -> HeadTrackerFailure.NO_ADAPTER
        mutableBluetooth.value != BluetoothAvailability.ON -> HeadTrackerFailure.BLUETOOTH_OFF
        !hasPermission() -> HeadTrackerFailure.NO_PERMISSION
        else -> null
    }

    @SuppressLint("MissingPermission")
    private suspend fun openSocket(address: String): BluetoothSocket {
        val remote = adapter?.getRemoteDevice(address) ?: throw IOException("Bluetooth unavailable")
        val factories: List<(BluetoothDevice) -> BluetoothSocket> = listOf(
            { it.createRfcommSocketToServiceRecord(BudsProtocol.SERVICE_UUID) },
            { it.createInsecureRfcommSocketToServiceRecord(BudsProtocol.SERVICE_UUID) },
            { it.createRfcommSocketToServiceRecord(BudsProtocol.LEGACY_SERIAL_UUID) },
        )
        var last: IOException? = null
        for (factory in factories) {
            val socket = try {
                factory(remote)
            } catch (e: IOException) {
                last = e
                continue
            }
            try {
                connectCancellable(socket)
                return socket
            } catch (e: IOException) {
                last = e
                socket.closeQuietly()
            }
        }
        throw last ?: IOException("No socket")
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectCancellable(socket: BluetoothSocket) = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { socket.closeQuietly() }
        scope.launch {
            val result = runCatching { socket.connect() }
            if (continuation.isActive) continuation.resumeWith(result)
        }
    }

    private suspend fun session(socket: BluetoothSocket, target: BudsDevice) {
        stats.reset()
        frameLog.markSession()
        attached = false
        lastSampleAtMs = 0L
        mutableState.value = HeadTrackerState.Connected(target, null)
        val output = socket.outputStream
        val input = socket.inputStream
        coroutineScope {
            // Closing the socket is the only way to unblock a pending read, so a watcher owns it.
            launch {
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) {
                        detach(output)
                        socket.closeQuietly()
                    }
                }
            }
            launch {
                while (isActive) {
                    publishDiagnostics(target)
                    delay(DIAGNOSTICS_INTERVAL_MS)
                }
            }
            launch {
                combine(demand.map { it.stream }.distinctUntilChanged(), reattachToken) { stream, _ -> stream }
                    .collectLatest { stream -> controlStream(output, stream) }
            }
            val reader = FrameReader()
            val buffer = ByteArray(READ_BUFFER_BYTES)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) throw IOException("Buds closed the connection")
                reader.feed(buffer, count) { onFrame(it) }
                stats.crcErrors = reader.crcErrors
            }
        }
    }

    private suspend fun controlStream(output: OutputStream, stream: Boolean) {
        withContext(NonCancellable) { detach(output) }
        if (!stream) return
        attach(output)
        while (true) {
            delay(BudsProtocol.KEEP_ALIVE_INTERVAL_MS)
            write(output, BudsProtocol.spatialControl(BudsProtocol.CONTROL_KEEP_ALIVE))
        }
    }

    private suspend fun attach(output: OutputStream) = linkLock.withLock {
        write(output, BudsProtocol.spatialControl(BudsProtocol.CONTROL_ATTACH))
        attachedAtMs = SystemClock.elapsedRealtime()
        attached = true
        // The buds pick a new heading reference on every attach.
        session++
    }

    /**
     * The only place DETACH is sent. [linkLock] orders it against ATTACH and against a stop already in
     * flight, so shutdown always sees the real [attached] and never closes the socket under an unsent
     * DETACH. A Buds4 Pro never sends DETACH_ACK, so the stream going quiet is the confirmation; the
     * read loop keeps running until the socket closes, which is what lets us see that.
     */
    private suspend fun detach(output: OutputStream) = linkLock.withLock {
        if (!attached) return@withLock
        val ack = CompletableDeferred<Unit>()
        detachAck = ack
        try {
            write(output, BudsProtocol.spatialControl(BudsProtocol.CONTROL_DETACH))
        } catch (e: IOException) {
            attached = false
            detachAck = null
            return@withLock
        }
        attached = false
        val sentAt = SystemClock.elapsedRealtime()
        val confirmed = withTimeoutOrNull(DETACH_CONFIRM_TIMEOUT_MS) {
            while (!ack.isCompleted && SystemClock.elapsedRealtime() - maxOf(sentAt, lastSampleAtMs) < DETACH_QUIET_MS) {
                delay(DETACH_POLL_MS)
            }
        } != null
        if (!confirmed) noteError("Buds kept streaming ${DETACH_CONFIRM_TIMEOUT_MS} ms after DETACH")
        detachAck = null
    }

    private fun write(output: OutputStream, frame: ByteArray) {
        synchronized(writeLock) {
            output.write(frame)
            output.flush()
        }
        frameLog.add(SystemClock.elapsedRealtime(), frame, incoming = false)
    }

    private fun onFrame(frame: BudsFrame) {
        val now = SystemClock.elapsedRealtime()
        frameLog.add(now, frame.raw, incoming = true)
        stats.onFrame(now, frame.id, frame.sequence)
        when (frame.id) {
            BudsProtocol.MSG_SPATIAL_DATA -> onSpatialData(now, frame.payload)
            BudsProtocol.MSG_STATUS_UPDATED, BudsProtocol.MSG_EXTENDED_STATUS ->
                BudsProtocol.parsePrimaryBud(frame.id, frame.payload)?.let { side ->
                    if (mutablePrimaryBud.value != side) {
                        if (mutablePrimaryBud.value != null) session++
                        mutablePrimaryBud.value = side
                    }
                }
            BudsProtocol.MSG_SPATIAL_CONTROL -> {
                val ack = frame.payload.firstOrNull()?.toInt()?.and(0xFF)
                stats.lastAck = ack
                if (ack == BudsProtocol.CONTROL_DETACH_ACK) detachAck?.complete(Unit)
            }
        }
    }

    private fun onSpatialData(now: Long, payload: ByteArray) {
        val event = payload.firstOrNull()?.toInt()?.and(0xFF) ?: return
        when (event) {
            BudsProtocol.EVENT_GRV -> BudsProtocol.parseGrv(payload)?.let { raw ->
                // A jump no head can make between two samples means the other bud took over the stream.
                val previous = lastRaw
                if (previous != null && now - lastSampleAtMs < JUMP_WINDOW_MS &&
                    angleBetween(previous, raw).toDegrees() > JUMP_DEGREES
                ) {
                    session++
                }
                lastRaw = raw
                lastSampleAtMs = now
                stats.onSample(now)
                mutableSamples.tryEmit(HeadSample(now, BudsWorldFrame.fromBuds(raw), raw, mutablePrimaryBud.value, session))
            }
            BudsProtocol.EVENT_WEAR_ON -> stats.wearing = true
            BudsProtocol.EVENT_WEAR_OFF -> stats.wearing = false
            BudsProtocol.EVENT_SENSOR_STUCK -> stats.sensorStuckAtMs = now
            BudsProtocol.EVENT_GYRO_CALIBRATION,
            in BudsProtocol.EVENT_MANUAL_CALIBRATION_FIRST..BudsProtocol.EVENT_MANUAL_CALIBRATION_LAST,
            -> stats.lastCalibrationEvent = event
        }
    }

    private fun publishDiagnostics(target: BudsDevice) {
        val now = SystemClock.elapsedRealtime()
        val rate = stats.rateHz(now)
        mutableDiagnostics.update { stats.snapshot(now, rate, it.lastError) }
        val streaming = attached && lastSampleAtMs >= attachedAtMs && now - lastSampleAtMs < STREAM_TIMEOUT_MS
        mutableState.value = when {
            streaming -> HeadTrackerState.Streaming(target, rate)
            attached -> HeadTrackerState.Connected(target, attachedAtMs)
            else -> HeadTrackerState.Connected(target, null)
        }
    }

    private fun noteError(message: String) {
        mutableDiagnostics.update { it.copy(lastError = message) }
    }

    @SuppressLint("MissingPermission")
    private fun refreshCandidates() {
        val bluetoothAdapter = adapter
        if (bluetoothAdapter == null || !hasPermission()) {
            mutableCandidates.value = emptyList()
            return
        }
        val audio = bluetoothAudioOutputs()
        mutableCandidates.value = try {
            bluetoothAdapter.bondedDevices.orEmpty().mapNotNull { bonded ->
                val name = bonded.name?.takeIf(String::isNotBlank) ?: bonded.address
                val service = bonded.uuids?.any { it.uuid == BudsProtocol.SERVICE_UUID } == true
                val audioConnected = bonded.address in audio.addresses ||
                    (audio.addresses.isEmpty() && name in audio.names)
                if (!service && !name.contains("Buds", ignoreCase = true)) return@mapNotNull null
                BudsDevice(bonded.address, name, service, audioConnected)
            }.sortedWith(
                compareByDescending<BudsDevice> { it.audioConnected && it.advertisesService }
                    .thenByDescending { it.audioConnected }
                    .thenByDescending { it.advertisesService }
                    .thenBy { it.name },
            )
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    private class AudioOutputs(val addresses: Set<String>, val names: Set<String>)

    private fun bluetoothAudioOutputs(): AudioOutputs {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == TYPE_BLE_HEADSET
        }
        val addresses = if (Build.VERSION.SDK_INT >= 28) {
            outputs.mapNotNull { it.address?.takeIf(String::isNotBlank)?.uppercase(Locale.US) }.toSet()
        } else {
            emptySet()
        }
        return AudioOutputs(addresses, outputs.mapNotNull { it.productName?.toString() }.toSet())
    }

    private fun readBluetoothAvailability(): BluetoothAvailability {
        val bluetoothAdapter = adapter ?: return BluetoothAvailability.NO_ADAPTER
        return try {
            if (bluetoothAdapter.isEnabled) BluetoothAvailability.ON else BluetoothAvailability.OFF
        } catch (e: SecurityException) {
            BluetoothAvailability.OFF
        }
    }

    private fun BluetoothSocket.closeQuietly() {
        try {
            close()
        } catch (_: IOException) {
        }
    }

    private companion object {
        val BACKOFF_MS = longArrayOf(2_000L, 5_000L, 15_000L, 60_000L)
        const val JUMP_WINDOW_MS = 150L
        const val JUMP_DEGREES = 70.0
        const val STREAM_TIMEOUT_MS = 3_000L
        const val DIAGNOSTICS_INTERVAL_MS = 250L
        const val READ_BUFFER_BYTES = 1_024
        const val DETACH_CONFIRM_TIMEOUT_MS = 1_500L
        const val DETACH_QUIET_MS = 400L
        const val DETACH_POLL_MS = 50L
        const val RAW_LOG_CAPACITY = 2_000
        const val TYPE_BLE_HEADSET = 26
    }
}

/** Frame counters, read on the diagnostics tick and written on the reader thread. */
private class LinkStats {
    private val byId = IntArray(256)
    private val sampleTimes = LongArray(64)
    private var sampleCursor = 0
    private val bucketSecond = LongArray(10) { -1 }
    private val bucketFrames = IntArray(10)
    private val bucketBreaks = IntArray(10)
    private var total = 0
    private var breaks = 0
    private var lastSequence = -1

    @Volatile var crcErrors = 0
    @Volatile var wearing: Boolean? = null
    @Volatile var sensorStuckAtMs: Long? = null
    @Volatile var lastCalibrationEvent: Int? = null
    @Volatile var lastAck: Int? = null

    @Synchronized
    fun reset() {
        byId.fill(0)
        sampleTimes.fill(0)
        bucketSecond.fill(-1)
        total = 0
        breaks = 0
        lastSequence = -1
        crcErrors = 0
        wearing = null
        sensorStuckAtMs = null
        lastCalibrationEvent = null
        lastAck = null
    }

    @Synchronized
    fun onFrame(now: Long, id: Int, sequence: Int) {
        byId[id and 0xFF]++
        total++
        val broken = lastSequence >= 0 && sequence != ((lastSequence + 1) and 3)
        lastSequence = sequence
        if (broken) breaks++
        val second = now / 1000
        val slot = (second % bucketSecond.size).toInt()
        if (bucketSecond[slot] != second) {
            bucketSecond[slot] = second
            bucketFrames[slot] = 0
            bucketBreaks[slot] = 0
        }
        bucketFrames[slot]++
        if (broken) bucketBreaks[slot]++
    }

    @Synchronized
    fun onSample(now: Long) {
        sampleTimes[sampleCursor] = now
        sampleCursor = (sampleCursor + 1) % sampleTimes.size
    }

    @Synchronized
    fun rateHz(now: Long): Float = sampleTimes.count { it > 0 && now - it < 1_000 }.toFloat()

    @Synchronized
    fun snapshot(now: Long, rate: Float, lastError: String?): HeadTrackerDiagnostics {
        val oldest = now / 1000 - bucketSecond.size
        var frames = 0
        var dropped = 0
        for (i in bucketSecond.indices) {
            if (bucketSecond[i] > oldest) {
                frames += bucketFrames[i]
                dropped += bucketBreaks[i]
            }
        }
        return HeadTrackerDiagnostics(
            framesById = buildMap { byId.forEachIndexed { id, count -> if (count > 0) put(id, count) } },
            totalFrames = total,
            sequenceBreaks = breaks,
            crcErrors = crcErrors,
            recentDropRatio = if (frames == 0) 0f else dropped.toFloat() / frames,
            rateHz = rate,
            wearing = wearing,
            sensorStuckAtMs = sensorStuckAtMs,
            lastCalibrationEvent = lastCalibrationEvent,
            lastAck = lastAck,
            lastError = lastError,
        )
    }
}

/** Ring of the most recent raw frames in both directions, for bug reports. */
private class RawFrameLog(private val capacity: Int) {
    private val times = LongArray(capacity)
    private val frames = arrayOfNulls<ByteArray>(capacity)
    private val incoming = BooleanArray(capacity)
    private var cursor = 0
    private var size = 0
    private var originMs = 0L

    @Synchronized
    fun markSession() {
        if (size == 0) originMs = SystemClock.elapsedRealtime()
    }

    @Synchronized
    fun add(timeMs: Long, frame: ByteArray, incoming: Boolean) {
        if (size == 0 && originMs == 0L) originMs = timeMs
        times[cursor] = timeMs
        frames[cursor] = frame
        this.incoming[cursor] = incoming
        cursor = (cursor + 1) % capacity
        if (size < capacity) size++
    }

    @Synchronized
    fun dump(): String = buildString {
        val start = (cursor - size + capacity) % capacity
        for (i in 0 until size) {
            val at = (start + i) % capacity
            val frame = frames[at] ?: continue
            append(String.format(Locale.US, "%10.4f", (times[at] - originMs) / 1000.0))
            append(if (incoming[at]) " >> " else " << ")
            frame.forEachIndexed { index, byte ->
                if (index > 0) append(' ')
                append(HEX[(byte.toInt() ushr 4) and 0xF])
                append(HEX[byte.toInt() and 0xF])
            }
            append('\n')
        }
    }

    private companion object {
        const val HEX = "0123456789abcdef"
    }
}
