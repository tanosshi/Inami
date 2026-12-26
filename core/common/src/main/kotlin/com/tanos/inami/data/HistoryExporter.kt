package com.tanos.inami.data

/** Writes the listening history as a table other programs can open. */
interface HistoryExporter {
    /** Every listen as CSV into [uri]; gives the number of listens written. */
    suspend fun export(uri: String): Result<Int>
}
