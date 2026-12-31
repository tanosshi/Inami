package com.tanos.inami.data.scan

import com.tanos.inami.data.internal.SettingsDataStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** Decides again which copies of a song show, after songs came, went or changed. */
@Singleton
internal class DuplicateHiding @Inject constructor(
    private val settingsStore: SettingsDataStore,
    private val indexer: LibraryIndexer,
) {
    suspend fun recheck() {
        if (settingsStore.hideDuplicatesEnabled.first()) indexer.hideDuplicates(settingsStore.duplicateRules.first())
    }
}
