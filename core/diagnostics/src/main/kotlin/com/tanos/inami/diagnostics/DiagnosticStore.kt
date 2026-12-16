package com.tanos.inami.diagnostics

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

class DiagnosticStore(
    private val directory: File,
    private val maxSegmentBytes: Long = DEFAULT_SEGMENT_BYTES,
    @Volatile private var budgetBytes: Long = ProfiledSnapshot.DEFAULT_BUDGET_BYTES,
    queueCapacity: Int = DiagnosticStoreDefaults.QUEUE_CAPACITY,
    private val compressClosedSegments: Boolean = true,
) {
    private val segmentsDir = File(directory, SEGMENTS)
    private val emergencyDir = File(directory, EMERGENCY)
    private val queue = ArrayBlockingQueue<String>(queueCapacity)
    private val flushRequests = ArrayBlockingQueue<CountDownLatch>(8)
    private val lock = Any()

    private val written = AtomicLong()
    private val dropped = AtomicLong()
    private val emergency = AtomicLong()
    private val repaired = AtomicLong()
    private val trimmed = AtomicLong()

    @Volatile private var running = false
    private var writer: Thread? = null

    private var segmentIndex = 0
    private var segmentFile: File? = null
    private var output: BufferedOutputStream? = null
    private var segmentBytes = 0L
    private var pendingSinceFlush = 0

    val capacity: Int = queueCapacity
    val droppedEvents: Long get() = dropped.get()
    val emergencyEvents: Long get() = emergency.get()
    val repairedSegments: Int get() = repaired.get().toInt()
    val trimmedSegments: Int get() = trimmed.get().toInt()
    val eventCount: Long get() = written.get()

    fun start() {
        synchronized(lock) {
            if (running) return
            segmentsDir.mkdirs()
            emergencyDir.mkdirs()
            segmentIndex = nextIndex()
            repairTail()
            running = true
            writer = Thread(::drainLoop, "InamiDiagnosticsWriter").apply {
                priority = Thread.MIN_PRIORITY
                isDaemon = true
                start()
            }
        }
    }

    fun enqueue(line: String): Boolean {
        if (!running) return false
        if (queue.offer(line)) return true
        dropped.incrementAndGet()
        return false
    }

    fun enqueue(event: DiagnosticEvent): Boolean = enqueue(DiagnosticJson.line(event))

    fun writeEmergency(event: DiagnosticEvent): Boolean {
        emergency.incrementAndGet()
        return runCatching {
            emergencyDir.mkdirs()
            val file = File(emergencyDir, "emg-${event.wallTimeMs}-${event.seq}.jsonl")
            FileOutputStream(file, true).use { stream ->
                stream.write(DiagnosticJson.line(event).toByteArray(StandardCharsets.UTF_8))
                stream.flush()
                stream.fd.sync()
            }
            true
        }.getOrDefault(false)
    }

    fun flushNow(timeoutMs: Long = 1_500L): Boolean {
        if (!running) return false
        val latch = CountDownLatch(1)
        if (!flushRequests.offer(latch)) return false
        return runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }.getOrDefault(false)
    }

    fun close(timeoutMs: Long = 10_000L) {
        val thread = synchronized(lock) {
            if (!running) return
            running = false
            writer
        }
        // The writer drains and closes its own segment before exiting, so a close cannot race its stream.
        thread?.join(timeoutMs)
        synchronized(lock) {
            flushRequests.forEach { it.countDown() }
            closeSegment()
        }
    }

    fun setBudget(bytes: Long) {
        budgetBytes = bytes.coerceIn(ProfiledSnapshot.MIN_BUDGET_BYTES, ProfiledSnapshot.MAX_BUDGET_BYTES)
    }

    fun lastSequenceOnDisk(): Long = newestRecord()?.seq ?: 0

    fun lastWallOnDisk(): Long = newestRecord()?.wall ?: 0

    private data class TailRecord(val seq: Long, val wall: Long)

    private fun newestRecord(): TailRecord? {
        val segments = segmentsDir.listFiles().orEmpty()
            .filter { it.isFile && (it.name.endsWith(".jsonl") || it.name.endsWith(".jsonl.gz")) }
            .sortedByDescending { it.name }
        for (file in segments) {
            val text = runCatching {
                if (file.name.endsWith(".gz")) lastLineOfGzip(file) else tailOfPlain(file)
            }.getOrNull()
            if (text.isNullOrBlank()) continue
            val seq = SEQUENCE.findAll(text).lastOrNull()?.groupValues?.get(1)?.toLongOrNull()
            val wall = WALL.findAll(text).lastOrNull()?.groupValues?.get(1)?.toLongOrNull()
            if (seq != null || wall != null) return TailRecord(seq ?: 0, wall ?: 0)
        }
        return null
    }

    private fun tailOfPlain(file: File): String? {
        val length = file.length()
        if (length <= 0) return null
        RandomAccessFile(file, "r").use { raf ->
            val window = minOf(length, 64 * 1024L).toInt()
            val buffer = ByteArray(window)
            raf.seek(length - window)
            raf.readFully(buffer)
            return String(buffer, StandardCharsets.UTF_8)
        }
    }

    private fun lastLineOfGzip(file: File): String? {
        if (file.length() <= 0) return null
        GZIPInputStream(file.inputStream(), COMPRESS_BUFFER).bufferedReader(StandardCharsets.UTF_8).use { reader ->
            var last: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isNotBlank()) last = line
            }
            return last
        }
    }

    fun storageBytes(): Long {
        val files = segmentsDir.listFiles().orEmpty().filter { it.isFile }
        return files.sumOf { it.length() } + emergencyDir.listFiles().orEmpty().filter { it.isFile }.sumOf { it.length() }
    }

    fun segmentCount(): Int = segmentsDir.listFiles().orEmpty().count { it.isFile }

    private fun drainLoop() {
        var lastFlush = System.nanoTime()
        var lastSync = lastFlush
        while (true) {
            val line = runCatching { queue.poll(POLL_MS, TimeUnit.MILLISECONDS) }.getOrNull()
            if (line != null) {
                writeLine(line)
                pendingSinceFlush++
            }
            val now = System.nanoTime()
            val idle = line == null && queue.isEmpty()
            if (pendingSinceFlush > 0 && (idle || pendingSinceFlush >= FLUSH_EVERY || now - lastFlush >= FLUSH_MS * 1_000_000)) {
                flush()
                pendingSinceFlush = 0
                lastFlush = now
            }
            if (idle && now - lastSync >= SYNC_MS * 1_000_000) {
                sync()
                lastSync = now
            }
            if (idle) completeFlushRequests()
            if (!running) {
                drainRemaining()
                completeFlushRequests()
                synchronized(lock) { closeSegment() }
                return
            }
        }
    }

    private fun drainRemaining() {
        while (true) {
            val line = queue.poll() ?: break
            writeLine(line)
        }
        flush()
        sync()
    }

    private fun writeLine(line: String) {
        val bytes = line.toByteArray(StandardCharsets.UTF_8)
        val current = ensureSegment(bytes.size.toLong())
        if (current == null) {
            dropped.incrementAndGet()
            return
        }
        runCatching {
            output?.write(bytes)
            segmentBytes += bytes.size
            written.incrementAndGet()
        }.onFailure {
            dropped.incrementAndGet()
            closeSegment()
        }
    }

    private fun ensureSegment(incoming: Long): File? {
        val active = segmentFile
        if (active != null && segmentBytes + incoming <= maxSegmentBytes) return active
        closeSegment()
        if (trimToBudget(needed = incoming)) return null
        val file = File(segmentsDir, "seg-%05d-%d.jsonl".format(java.util.Locale.US, segmentIndex, System.currentTimeMillis()))
        segmentIndex++
        return runCatching {
            output = BufferedOutputStream(FileOutputStream(file, true), BUFFER_BYTES)
            segmentFile = file
            segmentBytes = file.length()
            file
        }.getOrNull()
    }

    private fun closeSegment() {
        val stream = output
        output = null
        if (stream != null) {
            runCatching { stream.flush() }
            runCatching { stream.close() }
        }
        val file = segmentFile ?: return
        segmentFile = null
        segmentBytes = 0
        if (compressClosedSegments && file.exists() && file.length() > 0) compress(file)
    }

    private fun compress(file: File) {
        val target = File(file.parentFile, file.name.removeSuffix(".jsonl") + ".jsonl.gz")
        runCatching {
            FileOutputStream(target).use { raw ->
                GZIPOutputStream(raw, COMPRESS_BUFFER).use { gzip ->
                    file.inputStream().use { input -> input.copyTo(gzip, COMPRESS_BUFFER) }
                }
            }
            if (target.length() > 0) file.delete()
        }.onFailure { if (target.exists()) target.delete() }
    }

    private fun trimToBudget(needed: Long): Boolean {
        var total = storageBytes() + needed
        if (total <= budgetBytes * TRIM_FILL) return false
        val closed = segmentsDir.listFiles().orEmpty()
            .filter { it.isFile && it != segmentFile }
            .sortedBy { it.name }
        for (file in closed) {
            if (total <= budgetBytes * TRIM_TARGET) break
            val size = file.length()
            if (file.delete()) {
                total -= size
                trimmed.incrementAndGet()
            }
        }
        return total + needed > budgetBytes
    }

    private fun flush() {
        runCatching { output?.flush() }
    }

    private fun sync() {
        flush()
        val file = segmentFile ?: return
        runCatching { RandomAccessFile(file, "rw").use { it.fd.sync() } }
    }

    private fun completeFlushRequests() {
        while (true) {
            val latch = flushRequests.poll() ?: return
            if (pendingSinceFlush > 0) {
                flush()
                pendingSinceFlush = 0
            }
            latch.countDown()
        }
    }

    private fun repairTail() {
        val live = segmentsDir.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".jsonl") }
            .maxByOrNull { it.name }
            ?: return
        runCatching {
            if (live.length() == 0L) return
            RandomAccessFile(live, "rw").use { file ->
                val length = file.length()
                val window = minOf(length, 64 * 1024L).toInt()
                val buffer = ByteArray(window)
                file.seek(length - window)
                file.readFully(buffer)
                var lastNewline = -1
                for (index in buffer.indices.reversed()) {
                    if (buffer[index] == '\n'.code.toByte()) {
                        lastNewline = index
                        break
                    }
                }
                val validLength = if (lastNewline >= 0) length - window + lastNewline + 1 else 0
                if (validLength < length) {
                    file.setLength(validLength)
                    if (validLength < length) repaired.incrementAndGet()
                }
            }
        }
    }

    private fun nextIndex(): Int {
        val highest = segmentsDir.listFiles().orEmpty()
            .mapNotNull { SEGMENT_NAME.matchEntire(it.name)?.groupValues?.get(1)?.toIntOrNull() }
            .maxOrNull()
            ?: 0
        return highest + 1
    }

    private companion object {
        const val SEGMENTS = "segments"
        const val EMERGENCY = "emergency"
        const val POLL_MS = 200L
        const val FLUSH_MS = 1_500L
        const val SYNC_MS = 5_000L
        const val FLUSH_EVERY = 64
        const val BUFFER_BYTES = 32 * 1024
        const val COMPRESS_BUFFER = 16 * 1024
        const val DEFAULT_SEGMENT_BYTES = 6L * 1024 * 1024
        const val TRIM_FILL = 0.95
        const val TRIM_TARGET = 0.75
        val SEGMENT_NAME = Regex("seg-(\\d+)-\\d+\\.jsonl(\\.gz)?")
        val WALL = Regex("\"wall\":(\\d+)")
        val SEQUENCE = Regex("\"seq\":(\\d+)")
    }
}
