package com.tanos.inami.playback.queue

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import java.util.TreeSet

/**
 * Least-recently-used eviction that holds back the opening bytes of each stream. A song's head is read once when it
 * starts and never again while its tail keeps being touched, so plain LRU always drops the head first and a replay
 * has to wait on the network even with most of the file on disk. Heads stay until [headBudgetBytes] of them are
 * held; past that the oldest head goes back to ordinary LRU, so the cache never sits above [maxBytes].
 */
@UnstableApi
class HeadProtectingCacheEvictor(
    maxBytes: Long,
    private val headBytes: Long = DEFAULT_HEAD_BYTES,
    private val headBudgetBytes: Long = DEFAULT_HEAD_BUDGET_BYTES,
) : CacheEvictor {

    private var maxBytes = maxBytes
    private val lru = TreeSet(SPAN_ORDER)
    private val heads = TreeSet(SPAN_ORDER)
    private var headsSize = 0L
    private var currentSize = 0L

    private fun isHead(span: CacheSpan): Boolean = span.position == 0L && span.length <= headBytes

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() = Unit

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) evict(cache, length)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        if (isHead(span) && headsSize + span.length <= headBudgetBytes) {
            heads.add(span)
            headsSize += span.length
        } else {
            lru.add(span)
        }
        currentSize += span.length
        evict(cache, 0L)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        if (heads.remove(span)) headsSize -= span.length else lru.remove(span)
        currentSize -= span.length
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    /** [cache] calls its evictor under its own lock, so a new limit takes the same one. */
    fun limit(cache: Cache, bytes: Long) = synchronized(cache) {
        maxBytes = bytes
        evict(cache, 0L)
    }

    private fun evict(cache: Cache, requiredSpace: Long) {
        while (currentSize + requiredSpace > maxBytes) {
            val oldest = lru.firstOrNull()
            if (oldest != null) {
                cache.removeSpan(oldest)
                continue
            }
            val oldestHead = heads.pollFirst() ?: return
            headsSize -= oldestHead.length
            lru.add(oldestHead)
        }
    }

    companion object {
        const val DEFAULT_HEAD_BYTES = 1024L * 1024L
        const val DEFAULT_HEAD_BUDGET_BYTES = 64L * 1024L * 1024L

        private val SPAN_ORDER = Comparator<CacheSpan> { a, b ->
            val byTouch = a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp)
            if (byTouch != 0) byTouch else a.compareTo(b)
        }
    }
}
