package com.tanos.inami.data.metadata

internal class MissCache(
    private val ttlMs: Long,
    private val capacity: Int,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val missedAt = object : LinkedHashMap<String, Long>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>): Boolean = size > capacity
    }

    @Synchronized
    fun isFresh(key: String): Boolean {
        val at = missedAt[key] ?: return false
        if (clock() - at < ttlMs) return true
        missedAt.remove(key)
        return false
    }

    @Synchronized
    fun remember(key: String) {
        missedAt[key] = clock()
    }
}
