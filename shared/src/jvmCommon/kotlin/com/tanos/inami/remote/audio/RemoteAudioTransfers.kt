package com.tanos.inami.remote.audio

import com.tanos.inami.remote.protocol.RemoteAudioMode
import kotlinx.coroutines.Job

/**
 * The host's simultaneous audio transfers (D2). When all slots are busy, a stream that someone is listening
 * to takes the slot of the oldest save; a save waits for a free slot instead of interrupting playback.
 */
class RemoteAudioTransfers(private val capacity: () -> Int) {
    private class Transfer(val mode: RemoteAudioMode, val job: Job, val order: Long)

    private val active = mutableListOf<Transfer>()
    private var counter = 0L

    /** Returns false when [job] must be refused because every slot is taken by transfers it may not replace. */
    @Synchronized fun acquire(mode: RemoteAudioMode, job: Job): Boolean {
        active.removeAll { !it.job.isActive }
        if (active.size < capacity().coerceAtLeast(1)) {
            active += Transfer(mode, job, counter++)
            return true
        }
        if (mode != RemoteAudioMode.STREAM) return false
        val victim = active.filter { it.mode == RemoteAudioMode.SAVE }.minByOrNull { it.order } ?: return false
        active -= victim
        victim.job.cancel()
        active += Transfer(mode, job, counter++)
        return true
    }

    @Synchronized fun release(job: Job) {
        active.removeAll { it.job === job }
    }

    @Synchronized fun activeCount(): Int = active.count { it.job.isActive }
}
