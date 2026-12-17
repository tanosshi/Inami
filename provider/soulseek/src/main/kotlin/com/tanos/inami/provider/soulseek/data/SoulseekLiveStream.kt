package com.tanos.inami.provider.soulseek.data

import android.util.Log
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekSearchItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import com.tanos.inami.data.SoulseekRepository

enum class SoulseekStreamNotice { SWITCHING_PEER, RESUMING }

internal class SoulseekLiveStream(
    override val id: String,
    private val candidates: List<SoulseekSearchItem>,
    private val pool: List<SoulseekSearchItem>,
    private val destTreeUri: String?,
    private val repository: SoulseekRepository,
    private val saveToLibrary: Boolean = true,
    private val timeSource: TimeSource = TimeSource.Monotonic,
    private val onNotice: (SoulseekStreamNotice) -> Unit,
) : SoulseekStreamHandle {
    private val plannedFile = repository.streamCacheFile("$id-0", candidates.first())
    private val watermarkFlow = MutableStateFlow(0L)
    private val completionFlow = MutableStateFlow<SoulseekStreamCompletion?>(null)
    private val failedUsers = HashSet<String>()
    private var lastFailure: String? = null

    @Volatile
    private var winnerFile: File? = null

    @Volatile
    private var winnerTotal: Long = 0L

    @Volatile
    private var runJob: Job? = null

    override val cacheFile: File get() = winnerFile ?: plannedFile

    override val total: Long get() = winnerTotal

    override val watermark: StateFlow<Long> = watermarkFlow.asStateFlow()

    override val completion: StateFlow<SoulseekStreamCompletion?> = completionFlow.asStateFlow()

    suspend fun run() {
        runJob = currentCoroutineContext().job
        try {
            repository.warmUp()
            completionFlow.compareAndSet(null, coroutineScope { stream(this) })
        } catch (cancelled: CancellationException) {
            fail("Cancelled")
            throw cancelled
        } catch (error: Exception) {
            fail(error.userMessage ?: error.message ?: "Soulseek stream failed")
        }
    }

    override fun cancel() {
        runJob?.cancel()
        fail("Cancelled")
    }

    private fun fail(message: String) {
        completionFlow.compareAndSet(null, SoulseekStreamCompletion(SoulseekStreamStatus.FAILED, null, message))
    }

    private suspend fun stream(scope: CoroutineScope): SoulseekStreamCompletion {
        val initial = if (candidates.first().freeUploadSlot || candidates.size == 1) 1 else 2
        var current = race(scope, candidates, offset = 0L, initial = initial, maxParallel = MAX_PARALLEL) { index, item ->
            if (index == 0) plannedFile else repository.streamCacheFile("$id-$index", item)
        } ?: return failure(lastFailure ?: "no uploader started sending")
        val named = current.item
        adopt(current)
        while (true) {
            val interruption = follow(current) ?: break
            failedUsers += current.item.username.lowercase()
            val file = current.file
            val offset = file.length()
            val resumers = resumeCandidates(named, current.total)
            if (resumers.isEmpty()) return failure(interruption)
            Log.i(TAG, "stream $id: $interruption at $offset of ${current.total}; resuming from another peer")
            onNotice(SoulseekStreamNotice.RESUMING)
            current = race(scope, resumers, offset, initial = 1, maxParallel = 1) { _, _ -> file }
                ?: return failure(interruption)
            adopt(current)
        }
        watermarkFlow.update { maxOf(it, current.file.length()) }
        val libraryUri = if (saveToLibrary) repository.saveStreamedFile(named, current.file, destTreeUri) else null
        return SoulseekStreamCompletion(SoulseekStreamStatus.COMPLETED, libraryUri, null)
    }

    private fun failure(message: String) = SoulseekStreamCompletion(SoulseekStreamStatus.FAILED, null, message)

    private fun adopt(attempt: Attempt) {
        winnerFile = attempt.file
        if (winnerTotal <= 0L) winnerTotal = attempt.total
        attempt.adopted = true
        watermarkFlow.update { maxOf(it, attempt.bytes.value) }
    }

    private suspend fun race(
        scope: CoroutineScope,
        items: List<SoulseekSearchItem>,
        offset: Long,
        initial: Int,
        maxParallel: Int,
        fileFor: (Int, SoulseekSearchItem) -> File,
    ): Attempt? {
        val shared = offset > 0L
        val events = Channel<Unit>(Channel.CONFLATED)
        val running = ArrayList<Attempt>(maxParallel)
        val deadline = timeSource.markNow() + RACE_TIMEOUT
        var next = 0
        var lastLaunch = timeSource.markNow()

        fun launchNext() {
            val item = items[next]
            val attempt = Attempt(item, fileFor(next, item), offset, timeSource.markNow())
            attempt.start(scope, events)
            running += attempt
            next++
            lastLaunch = timeSource.markNow()
            Log.i(TAG, "stream $id: requesting ${item.fileName} from ${item.username} at offset $offset")
        }

        try {
            repeat(initial.coerceIn(1, minOf(maxParallel, items.size))) { launchNext() }
            while (true) {
                running.firstOrNull { it.sending }?.let { winner ->
                    running.filter { it !== winner }.forEach { it.dismiss(scope, deleteFile = !shared, join = false) }
                    Log.i(TAG, "stream $id: ${winner.item.username} is sending")
                    return winner
                }
                val dead = running.filter { it.outcome != null || it.startedAt.elapsedNow() >= FIRST_BYTE_TIMEOUT }
                dead.forEach { attempt ->
                    lastFailure = attempt.outcome?.message ?: "${attempt.item.username} sent nothing"
                    Log.i(TAG, "stream $id: ${attempt.item.username} failed: $lastFailure")
                    failedUsers += attempt.item.username.lowercase()
                    attempt.dismiss(scope, deleteFile = !shared, join = shared)
                    running -= attempt
                }
                val canLaunch = next < items.size && running.size < maxParallel
                if (canLaunch && (running.isEmpty() || dead.isNotEmpty() || lastLaunch.elapsedNow() >= HEDGE_DELAY)) {
                    if (dead.isNotEmpty() && !shared) onNotice(SoulseekStreamNotice.SWITCHING_PEER)
                    launchNext()
                    continue
                }
                if (running.isEmpty() || deadline.hasPassedNow()) {
                    running.forEach { it.dismiss(scope, deleteFile = !shared, join = shared) }
                    return null
                }
                var wait = -deadline.elapsedNow()
                if (canLaunch) wait = minOf(wait, HEDGE_DELAY - lastLaunch.elapsedNow())
                running.forEach { wait = minOf(wait, FIRST_BYTE_TIMEOUT - it.startedAt.elapsedNow()) }
                withTimeoutOrNull(wait.coerceAtLeast(MIN_WAIT)) { events.receive() }
            }
        } catch (cancelled: CancellationException) {
            running.forEach { it.job.cancel() }
            throw cancelled
        }
    }

    private suspend fun follow(attempt: Attempt): String? {
        val resumable = resumeCandidates(attempt.item, attempt.total).isNotEmpty()
        var lastBytes = attempt.bytes.value
        var lastProgress = timeSource.markNow()
        while (true) {
            val outcome = withTimeoutOrNull(STALL_POLL) { attempt.finished.await() }
            if (outcome != null) return if (outcome.ok) null else outcome.message ?: "transfer interrupted"
            val now = attempt.bytes.value
            if (now != lastBytes) {
                lastBytes = now
                lastProgress = timeSource.markNow()
            } else if (resumable && lastProgress.elapsedNow() >= STALL_TIMEOUT) {
                attempt.job.cancelAndJoin()
                return "${attempt.item.username} stalled"
            }
        }
    }

    private fun resumeCandidates(original: SoulseekSearchItem, size: Long): List<SoulseekSearchItem> {
        if (size <= 0L) return emptyList()
        val extension = original.fileName.substringAfterLast('.', "").lowercase()
        return SoulseekMatching.streamAlternates(original, pool, pool.size)
            .filter { item ->
                item.sizeBytes == size &&
                    item.username.lowercase() !in failedUsers &&
                    item.fileName.substringAfterLast('.', "").lowercase() == extension
            }
            .take(MAX_RESUME_PEERS)
    }

    private inner class Attempt(
        val item: SoulseekSearchItem,
        val file: File,
        val offset: Long,
        val startedAt: TimeMark,
    ) {
        val bytes = MutableStateFlow(offset)
        val finished = CompletableDeferred<SoulseekDownloadResult>()
        lateinit var job: Job

        @Volatile
        var total: Long = item.sizeBytes

        @Volatile
        var adopted = false

        @Volatile
        var outcome: SoulseekDownloadResult? = null

        val sending: Boolean get() = bytes.value > offset

        fun start(scope: CoroutineScope, events: Channel<Unit>) {
            job = scope.launch {
                val result = try {
                    repository.streamTransfer(item, file, offset) { received, size ->
                        if (size > 0L) total = size
                        bytes.value = received
                        if (adopted) watermarkFlow.update { maxOf(it, received) } else events.trySend(Unit)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    SoulseekDownloadResult(
                        ok = false,
                        receivedBytes = bytes.value,
                        message = error.userMessage ?: error.message ?: "Soulseek transfer failed",
                    )
                }
                outcome = result
                finished.complete(result)
                events.trySend(Unit)
            }
        }

        suspend fun dismiss(scope: CoroutineScope, deleteFile: Boolean, join: Boolean) {
            if (join) {
                job.cancelAndJoin()
                if (deleteFile) file.delete()
            } else {
                job.cancel()
                if (deleteFile) scope.launch { job.join(); file.delete() }
            }
        }
    }

    private companion object {
        const val TAG = "Soulseek"
        /** Two peers per song: a third tripled abandoned requests at uploaders for little gain. */
        const val MAX_PARALLEL = 2
        const val MAX_RESUME_PEERS = 4
        val HEDGE_DELAY = 3_500.milliseconds
        val FIRST_BYTE_TIMEOUT = 15.seconds
        val RACE_TIMEOUT = 45.seconds
        val STALL_POLL = 1.seconds
        val STALL_TIMEOUT = 10.seconds
        val MIN_WAIT: Duration = 20.milliseconds
    }
}
