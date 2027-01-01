package com.tanos.inami.externalaudio.lab

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Serves one [FakeDac] over the USB/IP data phase (Documentation/usb/usbip_protocol.rst). Isochronous transfers
 * complete on the bus clock, one service interval per packet, which is what paces the engine under test.
 */
internal class UsbIpDacServer(private val dac: FakeDac) : Closeable {
    private class Submit(
        val sequence: Int,
        val input: Boolean,
        val endpoint: Int,
        val setup: ByteArray,
        val length: Int,
        val startFrame: Int,
        val data: ByteArray,
        /** Offset and length per isochronous packet. */
        val packets: IntArray,
    ) {
        val packetCount: Int get() = packets.size / 2
    }

    private val listener = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
    private val timer = ScheduledThreadPoolExecutor(1) { task -> Thread(task, "fake-dac-bus").apply { isDaemon = true } }
        .apply { removeOnCancelPolicy = true }
    private val pendingLock = Any()
    private val pending = HashMap<Int, ScheduledFuture<*>?>()
    private val busTail = HashMap<Int, Long>()

    /** Transfers finish in submission order per endpoint, even when a loaded PC fires the timer out of order. */
    private val queues = HashMap<Int, ArrayDeque<Submit>>()

    /**
     * Held from claiming a transfer until its reply is sent. If a cancel were answered in between, the kernel would
     * free the transfer, not recognise the late reply and drop the whole connection.
     */
    private val writeLock = Any()

    @Volatile private var socket: Socket? = null
    @Volatile private var closed = false

    /** A protocol error in the fake itself, so it is never mistaken for an engine bug. */
    @Volatile var failure: Throwable? = null
        private set

    val port: Int get() = listener.localPort

    fun start() {
        dac.onUnplug = { disconnect() }
        thread(isDaemon = true, name = "fake-dac-reader") {
            try {
                val client = listener.accept().apply { tcpNoDelay = true }
                socket = client
                serve(DataInputStream(BufferedInputStream(client.getInputStream(), 1 shl 17)))
            } catch (error: IOException) {
                // The kernel or close() ended the connection.
            } catch (error: Exception) {
                failure = error
                disconnect()
            }
        }
    }

    private fun disconnect() {
        closed = true
        runCatching { socket?.close() }
    }

    override fun close() {
        disconnect()
        runCatching { listener.close() }
        timer.shutdownNow()
    }

    private fun serve(input: DataInputStream) {
        while (!closed) {
            val command = input.readInt()
            val sequence = input.readInt()
            input.readInt()
            val direction = input.readInt()
            val endpoint = input.readInt()
            when (command) {
                CMD_SUBMIT -> submit(readSubmit(input, sequence, direction == 1, endpoint))
                CMD_UNLINK -> {
                    val target = input.readInt()
                    input.skipFully(24)
                    unlink(sequence, target)
                }
                else -> error("Unknown USB/IP command $command")
            }
        }
    }

    private fun readSubmit(input: DataInputStream, sequence: Int, isInput: Boolean, endpoint: Int): Submit {
        input.readInt()
        val length = input.readInt()
        val startFrame = input.readInt()
        val packetCount = input.readInt()
        input.readInt()
        val setup = ByteArray(8).also(input::readFully)
        val data = if (isInput) ByteArray(0) else ByteArray(length).also(input::readFully)
        val isochronous = endpoint != 0 && packetCount > 0
        val packets = IntArray(if (isochronous) packetCount * 2 else 0)
        for (index in 0 until packets.size / 2) {
            packets[index * 2] = input.readInt()
            packets[index * 2 + 1] = input.readInt()
            input.readInt()
            input.readInt()
        }
        return Submit(sequence, isInput, endpoint, setup, length, startFrame, data, packets)
    }

    private fun submit(request: Submit) {
        if (request.endpoint == 0) {
            if (request.setup[1].toInt() == SET_INTERFACE) synchronized(pendingLock) { busTail.clear() }
            val reply = dac.control(request.setup, request.data)
            schedule(request, System.nanoTime() + reply.delayMs * 1_000_000L) { answerControl(request, reply) }
            return
        }
        val now = System.nanoTime()
        val address = request.endpoint or if (request.input) 0x80 else 0
        val due = synchronized(pendingLock) {
            val tail = busTail[address]
            val start = if (tail == null) {
                now
            } else {
                if (tail < now && address == dac.spec.playbackEndpoint) dac.noteHostGap()
                maxOf(tail, now)
            }
            (start + request.packetCount * serviceIntervalNs(address)).also { busTail[address] = it }
        }
        synchronized(pendingLock) { queues.getOrPut(address) { ArrayDeque() }.addLast(request) }
        schedule(request, due) { completeNext(address) }
    }

    private fun serviceIntervalNs(address: Int): Long {
        if (!dac.spec.highSpeed) return 1_000_000L
        val interval = if (address == dac.spec.feedbackEndpoint) DacDescriptors.FEEDBACK_INTERVAL else dac.spec.interval
        return 125_000L shl (interval - 1)
    }

    private fun schedule(request: Submit, dueNs: Long, complete: () -> Unit) {
        synchronized(pendingLock) {
            if (timer.isShutdown) return
            pending[request.sequence] = null
            pending[request.sequence] = timer.schedule({
                try {
                    complete()
                } catch (error: IOException) {
                    disconnect()
                } catch (error: Exception) {
                    failure = error
                    disconnect()
                }
            }, maxOf(0L, dueNs - System.nanoTime()), TimeUnit.NANOSECONDS)
        }
    }

    /** True when the transfer was still pending, so exactly one of a completion or an unlink answers it. */
    private fun claim(sequence: Int): Boolean = synchronized(pendingLock) {
        if (!pending.containsKey(sequence)) return false
        pending.remove(sequence)
        true
    }

    private fun unlink(sequence: Int, target: Int) = synchronized(writeLock) {
        val found = synchronized(pendingLock) {
            if (!pending.containsKey(target)) {
                false
            } else {
                pending.remove(target)?.cancel(false)
                queues.values.forEach { queue -> queue.removeAll { it.sequence == target } }
                true
            }
        }
        val reply = header(RET_UNLINK, sequence)
        reply.putInt(if (found) -ECONNRESET else 0)
        send(reply)
    }

    private fun answerControl(request: Submit, reply: FakeDac.Reply) = synchronized(writeLock) {
        if (!claim(request.sequence)) return
        val data = if (request.input) reply.data ?: ByteArray(0) else ByteArray(0)
        val actual = if (reply.stalled) 0 else if (request.input) data.size else request.length
        val message = submitReply(request, if (reply.stalled) -EPIPE else 0, actual, data.size)
        message.put(data)
        send(message)
    }

    private fun completeNext(address: Int) = synchronized(writeLock) {
        if (address == dac.spec.playbackEndpoint && dac.frozen) return
        val request = synchronized(pendingLock) { queues[address]?.removeFirstOrNull() } ?: return
        if (claim(request.sequence)) completeIsochronous(request, address)
    }

    private fun completeIsochronous(request: Submit, address: Int) {
        val count = request.packetCount
        val payloads = arrayOfNulls<ByteArray>(count)
        val actual = IntArray(count)
        val status = IntArray(count)
        for (index in 0 until count) {
            val length = request.packets[index * 2 + 1]
            when (address) {
                dac.spec.playbackEndpoint -> {
                    dac.playbackPacket(request.data, request.packets[index * 2], length)
                    actual[index] = length
                    if (dac.losesPacket()) status[index] = -EXDEV
                }
                dac.spec.feedbackEndpoint -> {
                    val value = dac.feedbackPacket()
                    payloads[index] = value
                    actual[index] = minOf(length, value.size)
                }
                dac.spec.captureEndpoint -> {
                    actual[index] = minOf(length, dac.capturePacketBytes())
                    payloads[index] = ByteArray(actual[index])
                }
                else -> error("Transfer on unknown endpoint $address")
            }
        }
        val inputBytes = if (request.input) actual.sum() else 0
        val message = submitReply(request, 0, actual.sum(), inputBytes + count * 16)
        if (request.input) {
            for (index in 0 until count) payloads[index]?.let { message.put(it, 0, actual[index]) }
        }
        for (index in 0 until count) {
            message.putInt(request.packets[index * 2]).putInt(request.packets[index * 2 + 1]).putInt(actual[index]).putInt(status[index])
        }
        send(message)
    }

    private fun submitReply(request: Submit, status: Int, actualLength: Int, extraBytes: Int): ByteBuffer =
        header(RET_SUBMIT, request.sequence, extraBytes).apply {
            putInt(status)
            putInt(actualLength)
            putInt(request.startFrame)
            putInt(request.packetCount)
            putInt(0)
            position(HEADER_BYTES)
        }

    private fun header(command: Int, sequence: Int, extraBytes: Int = 0): ByteBuffer =
        ByteBuffer.allocate(HEADER_BYTES + extraBytes).apply {
            putInt(command)
            putInt(sequence)
            position(20)
        }

    private fun send(message: ByteBuffer) {
        synchronized(writeLock) {
            socket?.getOutputStream()?.write(message.array())
        }
    }

    private fun DataInputStream.skipFully(count: Int) = readFully(ByteArray(count))

    companion object {
        const val HEADER_BYTES = 48
        const val CMD_SUBMIT = 1
        const val CMD_UNLINK = 2
        const val RET_SUBMIT = 3
        const val RET_UNLINK = 4
        private const val SET_INTERFACE = 0x0B
        private const val EPIPE = 32
        private const val EXDEV = 18
        private const val ECONNRESET = 104
    }
}
