package com.tanos.inami.data

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.data.scan.LibraryIndexer
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.launch

@Singleton
class DuplicateMaintainer @Inject internal constructor(
    private val settingsStore: SettingsDataStore,
    private val indexer: LibraryIndexer,
    private val metadataService: Provider<MetadataService>,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    @OptIn(FlowPreview::class)
    fun attach(scope: CoroutineScope) {
        scope.launch(ioDispatcher) {
            val enrichmentRuns = metadataService.get().state
                .map { it is EnrichmentStatus.Completed }
                .distinctUntilChanged()
                .filter { it }
                .scan(0) { count, _ -> count + 1 }
                .onStart { emit(0) }
            combine(
                settingsStore.hideDuplicatesEnabled.distinctUntilChanged(),
                settingsStore.duplicateRules.distinctUntilChanged(),
                enrichmentRuns,
            ) { enabled, rules, _ -> enabled to rules }
                .debounce(SETTLE_MS)
                .collect { (enabled, rules) ->
                    runCatching {
                        if (enabled) indexer.hideDuplicates(rules) else indexer.unhideDuplicates()
                    }
                }
        }
    }

    private companion object {
        const val SETTLE_MS = 600L
    }
}
