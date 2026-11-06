package com.tanos.inami.remote.audio

import com.tanos.inami.remote.protocol.RemoteAudioMode
import kotlinx.coroutines.Job

/**
 * The host's simultaneous audio transfers (D2). A new read of a session replaces that session's earlier read: a
 * player that seeks or re-opens a range has stopped reading the old one. When all slots are busy, a stream takes
 * the slot of the oldest save, then of the same client's oldest stream (one listener plays one song at a time,
 * the rest is preloading); a save waits for a free slot instead of interrupting playback.
 */
class RemoteAudioTransfers(private val capacity: () -> Int) {
    private class Transfer(val mode: RemoteAudioMode, val job: Job, val order: Long, val sessionId: String?, val clientId: String?)

    private val active = mutableListOf<Transfer>()
    private var counter = 0L

    /** Returns false when [job] must be refused because every slot is taken by transfers it may not replace. */
    @Synchronized fun acquire(mode: RemoteAudioMode, job: Job, sessionId: String? = null, clientId: String? = null): Boolean {
        active.removeAll { !it.job.isActive }
        if (sessionId != null) active.filter { it.sessionId == sessionId }.forEach(::evict)
        val next = Transfer(mode, job, counter++, sessionId, clientId)
        if (active.size < capacity().coerceAtLeast(1)) {
            active += next
            return true
        }
        if (mode != RemoteAudioMode.STREAM) return false
        val victim = active.filter { it.mode == RemoteAudioMode.SAVE }.minByOrNull { it.order }
            ?: active.filter { clientId != null && it.clientId == clientId && it.mode == RemoteAudioMode.STREAM }.minByOrNull { it.order }
            ?: return false
        evict(victim)
        active += next
        return true
    }

    private fun evict(transfer: Transfer) {
        active -= transfer
        transfer.job.cancel()
    }

    @Synchronized fun release(job: Job) {
        active.removeAll { it.job === job }
    }

    @Synchronized fun activeCount(): Int = active.count { it.job.isActive }
}
