package com.tanos.inami.data

import kotlinx.serialization.json.JsonElement

/**
 * Configuration a module keeps outside the settings store (its own database rows or DataStore), carried in
 * backups under [id] as part of [group]. Bind implementations into the set with `@IntoSet`.
 */
interface BackupContributor {
    val id: String
    val group: BackupSettingsGroup

    /** Null when there is nothing worth carrying. */
    suspend fun export(): JsonElement?

    /** Merges [data] into what is stored; restoring the same backup twice must change nothing. */
    suspend fun restore(data: JsonElement)
}
