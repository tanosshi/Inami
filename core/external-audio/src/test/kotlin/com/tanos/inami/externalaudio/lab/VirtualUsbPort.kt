package com.tanos.inami.externalaudio.lab

import java.io.Closeable
import java.io.File

internal object VhciNative {
    init {
        System.loadLibrary("dac_lab")
    }

    /** Connects to the fake DAC and hands that socket to the kernel's virtual USB port. Returns 0 or -errno. */
    external fun attach(tcpPort: Int, hubPort: Int, deviceId: Int, speed: Int, attachPath: String): Int
    external fun openUsb(path: String): Int
    external fun closeUsb(descriptor: Int)
    /** Uses up the memory the kernel allows for USB transfers, so it refuses every further one. */
    external fun exhaustUsbMemory(descriptor: Int): Long
}

/** One occupied port of the kernel's vhci-hcd, with the DAC enumerated on it. Needs Linux and root. */
internal class VirtualUsbPort private constructor(private val hubPort: Int, private val device: File) : Closeable {
    val rawDescriptors: ByteArray get() = File(device, "descriptors").readBytes()

    private val node: String
        get() = "/dev/bus/usb/%03d/%03d".format(number("busnum"), number("devnum"))

    fun open(): Int = VhciNative.openUsb(node).also { check(it >= 0) { "Cannot open $node: error $it" } }

    private fun number(name: String): Int = File(device, name).readText().trim().toInt()

    override fun close() {
        // Already gone after an unplug, which the kernel answers with an error.
        runCatching { File(ROOT, "detach").writeText(hubPort.toString()) }
        // The port is free before the hub has noticed the unplug. A DAC attached in between deadlocks the kernel's hub thread.
        waitFor(DETACH_TIMEOUT_MS) { if (status(hubPort)?.state == STATE_FREE && !device.exists()) Unit else null }
        Thread.sleep(HUB_SETTLE_MS)
        synchronized(reserved) { reserved -= hubPort }
    }

    private class Status(val port: Int, val state: Int, val busId: String)

    companion object {
        private val ROOT = File("/sys/devices/platform/vhci_hcd.0")
        private const val STATE_FREE = 4
        private const val STATE_USED = 6
        private const val ATTACH_TIMEOUT_MS = 25_000L
        private const val DETACH_TIMEOUT_MS = 3_000L
        private const val HUB_SETTLE_MS = 100L
        private val reserved = mutableSetOf<Int>()

        fun attach(tcpPort: Int, spec: DacSpec): VirtualUsbPort {
            val hubPort = waitFor(ATTACH_TIMEOUT_MS) {
                synchronized(reserved) {
                    statuses().firstOrNull { it.state == STATE_FREE && it.port !in reserved }?.port?.also { reserved += it }
                }
            } ?: error("No free virtual USB port")
            try {
                val result = VhciNative.attach(tcpPort, hubPort, hubPort + 1, spec.speed, File(ROOT, "attach").path)
                check(result == 0) { "Attaching to virtual port $hubPort failed: error $result" }
                val device = waitFor(ATTACH_TIMEOUT_MS) {
                    val status = status(hubPort)?.takeIf { it.state == STATE_USED } ?: return@waitFor null
                    File("/sys/bus/usb/devices", status.busId).takeIf { directory ->
                        runCatching { File(directory, "bConfigurationValue").readText().trim() == "1" }.getOrDefault(false)
                    }
                } ?: error("The kernel did not enumerate the DAC")
                val port = VirtualUsbPort(hubPort, device)
                waitFor(ATTACH_TIMEOUT_MS) { File(port.node).takeIf(File::exists) } ?: error("${port.node} never appeared")
                return port
            } catch (error: Throwable) {
                // The port stays reserved: its hub may be stuck on the failed device.
                runCatching { File(ROOT, "detach").writeText(hubPort.toString()) }
                throw error
            }
        }

        private fun status(port: Int): Status? = statuses().firstOrNull { it.port == port }

        /** Rows are `hs 0000 006 003 00000001 000012 1-1`; the first eight are the high-speed hub, which also takes full speed. */
        private fun statuses(): List<Status> = File(ROOT, "status").readLines().mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 7 || parts[0] != "hs") null else Status(parts[1].toInt(), parts[2].toInt(), parts[6])
        }

        private fun <T : Any> waitFor(timeoutMs: Long, read: () -> T?): T? {
            val deadline = System.nanoTime() + timeoutMs * 1_000_000
            while (true) {
                read()?.let { return it }
                if (System.nanoTime() >= deadline) return null
                Thread.sleep(10)
            }
        }
    }
}
