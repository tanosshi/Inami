package com.tanos.inami.designsystem.util

data class Keyed<out T>(val key: String, val value: T)

/**
 * Lazy list keys for items without an id of their own. A lazy list crashes when two items share a key, so the second
 * and later items with the same [key] get a number. Call this on the list in arrival order, before sorting it, and an
 * item keeps its key when others are added after it.
 */
fun <T> List<T>.keyedUniquely(key: (T) -> String): List<Keyed<T>> {
    val seen = HashMap<String, Int>(size)
    return map { item ->
        val base = key(item)
        val earlier = seen[base] ?: 0
        seen[base] = earlier + 1
        Keyed(if (earlier == 0) base else "$base#$earlier", item)
    }
}
