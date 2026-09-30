package com.tanos.inami.remote.server

/**
 * Remembers recent play-report IDs per client, so a report retried after a lost reply is stored once (D8).
 * Bounded: the oldest IDs are forgotten first, long after any client would retry them.
 */
class RemotePlayReportLedger(private val capacity: Int = 5_000) {
    private val seen = object : LinkedHashMap<String, Unit>(256, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?) = size > capacity
    }

    /** True the first time this client reports [eventId]. */
    @Synchronized fun firstTime(clientId: String, eventId: String): Boolean = seen.put(key(clientId, eventId), Unit) == null

    /** Lets a report that could not be stored be sent again. */
    @Synchronized fun forget(clientId: String, eventId: String) {
        seen.remove(key(clientId, eventId))
    }

    private fun key(clientId: String, eventId: String) = "$clientId\u0000$eventId"
}
