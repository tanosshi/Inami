package com.tanos.inami.feature.shell.nav

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntryDecorator
import com.tanos.inami.feature.shell.remote.ActivityBackedViewModelStoreOwner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * The back stack entry's own ViewModel store, or null outside one. Opt-in through [entryViewModel]: ViewModels the
 * shell shares with its screens stay where they are.
 */
internal val LocalEntryViewModelStoreOwner = staticCompositionLocalOf<ViewModelStoreOwner?> { null }

/** Kept by the activity, so an entry's ViewModels live while it is on the back stack and through rotation. */
internal class EntryViewModelStores : ViewModel() {
    private val stores = HashMap<Any, ViewModelStore>()

    fun storeFor(contentKey: Any): ViewModelStore = stores.getOrPut(contentKey, ::ViewModelStore)

    fun clear(contentKey: Any) {
        stores.remove(contentKey)?.clear()
    }

    override fun onCleared() {
        stores.values.forEach(ViewModelStore::clear)
        stores.clear()
    }
}

/** Gives each entry a ViewModel store, cleared once the entry is popped. */
@Composable
internal fun <T : Any> rememberEntryViewModelStoreDecorator(): NavEntryDecorator<T> {
    val activity = LocalContext.current as? ComponentActivity
    val stores: EntryViewModelStores = viewModel()
    return remember(stores, activity) {
        NavEntryDecorator(
            onPop = { contentKey -> if (activity?.isChangingConfigurations != true) stores.clear(contentKey) },
        ) { entry ->
            if (activity == null) {
                entry.Content()
            } else {
                val owner = remember(entry.contentKey) {
                    ActivityBackedViewModelStoreOwner(stores.storeFor(entry.contentKey), activity)
                }
                CompositionLocalProvider(LocalEntryViewModelStoreOwner provides owner) { entry.Content() }
            }
        }
    }
}

/** A ViewModel that belongs to the screen's back stack entry: leaving and coming back keeps its state. */
@Composable
internal inline fun <reified VM : ViewModel> entryViewModel(): VM =
    hiltViewModel(viewModelStoreOwner = LocalEntryViewModelStoreOwner.current ?: checkNotNull(LocalViewModelStoreOwner.current))

/**
 * Flows an entry renders, kept with the entry: coming back shows the last value at once instead of a loading frame
 * while the flow starts over.
 */
class EntryFlowCache : ViewModel() {
    private val flows = HashMap<Any, StateFlow<*>>()

    @Suppress("UNCHECKED_CAST")
    fun <T> stateOf(key: Any, initial: T, create: () -> Flow<T>): StateFlow<T> =
        flows.getOrPut(key) {
            create().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), initial)
        } as StateFlow<T>
}

private const val STOP_TIMEOUT_MS = 5_000L
