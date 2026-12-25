package com.tanos.inami.data

import android.content.Context
import androidx.work.WorkManager
import com.tanos.inami.data.work.TranslationBatchWorker
import com.tanos.inami.database.TranslationCandidateRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

sealed interface TranslationBatchStatus {
    data object Idle : TranslationBatchStatus
    data class Running(val currentTitle: String, val done: Int, val total: Int) : TranslationBatchStatus
    data class Completed(val translated: Int, val skipped: Int, val failed: Int) : TranslationBatchStatus
    data object Stopped : TranslationBatchStatus
}

enum class TranslationItemState { PENDING, TRANSLATING, TRANSLATED, SKIPPED, FAILED, STOPPED }

data class TranslationBatchItem(
    val songId: Long,
    val title: String,
    val artist: String,
    val state: TranslationItemState = TranslationItemState.PENDING,
    val detail: String? = null,
)

data class TranslationLogEntry(val timestampMillis: Long, val message: String, val isError: Boolean = false)

/** Shared live state for the "save all translations" batch run (worker writes, UI reads). */
@Singleton
class TranslationBatchController @Inject constructor() {
    private val _status = MutableStateFlow<TranslationBatchStatus>(TranslationBatchStatus.Idle)
    val status: StateFlow<TranslationBatchStatus> = _status.asStateFlow()

    private val _items = MutableStateFlow<List<TranslationBatchItem>>(emptyList())
    val items: StateFlow<List<TranslationBatchItem>> = _items.asStateFlow()

    private val _logs = MutableStateFlow<List<TranslationLogEntry>>(emptyList())
    val logs: StateFlow<List<TranslationLogEntry>> = _logs.asStateFlow()

    private val currentRunId = AtomicReference<String?>(null)

    @Volatile
    var stopRequested: Boolean = false
        private set

    fun start(context: Context) {
        // A second tap would wipe the running batch's progress and start it over.
        if (_status.value is TranslationBatchStatus.Running) return
        val runId = UUID.randomUUID().toString()
        currentRunId.set(runId)
        stopRequested = false
        _status.value = TranslationBatchStatus.Running(currentTitle = "", done = 0, total = 0)
        _items.value = emptyList()
        _logs.value = emptyList()
        TranslationBatchWorker.enqueue(context, runId)
    }

    /** Also stops a run that WorkManager kept from before the app was restarted, which has no status here yet. */
    fun stop(context: Context) {
        stopRequested = true
        WorkManager.getInstance(context).cancelUniqueWork(TranslationBatchWorker.WORK_NAME)
        if (_status.value is TranslationBatchStatus.Running) markStopped()
    }

    fun resume(context: Context) {
        if (_status.value !is TranslationBatchStatus.Stopped) return
        val runId = UUID.randomUUID().toString()
        currentRunId.set(runId)
        stopRequested = false
        _items.update { items ->
            items.map { item ->
                if (item.state == TranslationItemState.STOPPED) item.copy(state = TranslationItemState.PENDING) else item
            }
        }
        val pending = _items.value.count { it.state == TranslationItemState.PENDING }
        _status.value = TranslationBatchStatus.Running(currentTitle = "", done = 0, total = pending)
        log("Resuming translation batch.")
        TranslationBatchWorker.enqueue(context, runId)
    }

    /** Lets persisted WorkManager work reclaim its run after the app process is recreated. */
    internal fun claimRun(runId: String): Boolean {
        val current = currentRunId.get()
        if (current == runId) return true
        return current == null &&
            (currentRunId.compareAndSet(null, runId) || currentRunId.get() == runId)
    }

    internal fun isCurrentRun(runId: String): Boolean = currentRunId.get() == runId

    fun begin(items: List<TranslationBatchItem>) {
        _items.value = items
        _status.value = TranslationBatchStatus.Running(currentTitle = "", done = 0, total = items.size)
    }

    fun updateStatus(currentTitle: String, done: Int, total: Int) {
        _status.value = TranslationBatchStatus.Running(currentTitle, done, total)
    }

    fun updateItem(songId: Long, state: TranslationItemState, detail: String? = null) {
        _items.update { list ->
            list.map { if (it.songId == songId) it.copy(state = state, detail = detail) else it }
        }
    }

    fun complete(translated: Int, skipped: Int, failed: Int) {
        _status.value = TranslationBatchStatus.Completed(translated, skipped, failed)
    }

    fun markStopped() {
        _items.update { items ->
            items.map { item ->
                if (item.state == TranslationItemState.PENDING || item.state == TranslationItemState.TRANSLATING) {
                    item.copy(state = TranslationItemState.STOPPED)
                } else {
                    item
                }
            }
        }
        _status.value = TranslationBatchStatus.Stopped
    }

    fun log(message: String, isError: Boolean = false) {
        _logs.update { (it + TranslationLogEntry(System.currentTimeMillis(), message, isError)).takeLast(MAX_LOGS) }
    }

    private companion object {
        const val MAX_LOGS = 200
    }
}

/** Songs still needing a translation into [target]; cached hits never reach the providers. */
internal fun pendingTranslationCandidates(
    candidates: List<TranslationCandidateRow>,
    target: String,
): List<TranslationCandidateRow> =
    candidates.filterNot { it.hasTranslation && it.translatedLang == target }
