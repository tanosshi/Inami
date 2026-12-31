package com.tanos.inami.data.impl

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.DeviceDeleteConsent
import com.tanos.inami.data.DeviceDeleteRequests
import com.tanos.inami.data.DeviceDeleteResult
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.RecyclingBinRepository.SystemDeleteOutcome
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
internal class DeviceDeleteRequestsImpl @Inject constructor(
    private val recyclingBin: RecyclingBinRepository,
    @ApplicationScope private val scope: CoroutineScope,
) : DeviceDeleteRequests {
    private val _pending = MutableStateFlow<DeviceDeleteConsent?>(null)
    override val pending: StateFlow<DeviceDeleteConsent?> = _pending.asStateFlow()
    private val _results = MutableSharedFlow<DeviceDeleteResult>(extraBufferCapacity = 4)
    override val results: SharedFlow<DeviceDeleteResult> = _results.asSharedFlow()
    private val mutex = Mutex()

    // Counts carried across API 29's one-consent-per-file chain so the final result covers the whole request.
    private var deletedSoFar = 0
    private var failedSoFar = 0

    override fun delete(songIds: List<Long>) {
        if (songIds.isEmpty()) return
        scope.launch {
            mutex.withLock {
                // The system prompt is modal; a second request while one is open would orphan the first.
                if (_pending.value != null) return@withLock
                deletedSoFar = 0
                failedSoFar = 0
                request(songIds)
            }
        }
    }

    override fun onConsentLaunched() = _pending.update { it?.copy(launched = true) }

    override fun onConsentResult(granted: Boolean) {
        val consent = _pending.value ?: return
        scope.launch {
            mutex.withLock {
                if (_pending.value !== consent) return@withLock
                _pending.value = null
                val failed = recyclingBin.onDeleteConsent(consent.songIds, granted)
                if (!granted) {
                    _results.emit(DeviceDeleteResult.Declined)
                    return@withLock
                }
                deletedSoFar += consent.songIds.size - failed.size
                failedSoFar += failed.size
                if (consent.remainingIds.isEmpty()) finish() else request(consent.remainingIds)
            }
        }
    }

    private suspend fun request(songIds: List<Long>) {
        val outcome = runCatching { recyclingBin.deleteFromDevice(songIds) }.getOrElse {
            failedSoFar += songIds.size
            finish()
            return
        }
        when (outcome) {
            is SystemDeleteOutcome.RequiresConsent -> {
                deletedSoFar += outcome.deletedIds.size
                failedSoFar += outcome.failedIds.size
                _pending.value = DeviceDeleteConsent(
                    intentSender = outcome.intentSender,
                    songIds = outcome.pendingIds,
                    remainingIds = outcome.remainingIds,
                )
            }
            is SystemDeleteOutcome.Completed -> {
                deletedSoFar += outcome.deletedIds.size
                failedSoFar += outcome.failedIds.size
                finish()
            }
        }
    }

    private suspend fun finish() {
        _results.emit(DeviceDeleteResult.Finished(deletedSoFar, failedSoFar))
    }
}
