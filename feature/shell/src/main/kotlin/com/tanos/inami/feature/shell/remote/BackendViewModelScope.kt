package com.tanos.inami.feature.shell.remote

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tanos.inami.remote.session.BackendKey

/**
 * The screens' ViewModels belong to the library they were created for (D12): switching to another device, or
 * back, clears them, so no screen keeps the previous library's state. Rotation keeps them, as before.
 */
@Composable
fun BackendViewModelScope(key: BackendKey, content: @Composable () -> Unit) {
    val activity = LocalContext.current as? ComponentActivity
    if (activity == null) {
        content()
        return
    }
    val stores: BackendViewModelStores = viewModel()
    val store = stores.storeFor(key)
    val owner = remember(store) { ActivityBackedViewModelStoreOwner(store, activity) }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { content() }
}

/** Kept by the activity, so a store survives rotation and is cleared only when the library changes. */
internal class BackendViewModelStores : ViewModel() {
    private var key: BackendKey? = null
    private var store = ViewModelStore()

    fun storeFor(next: BackendKey): ViewModelStore {
        if (key != null && key != next) {
            store.clear()
            store = ViewModelStore()
        }
        key = next
        return store
    }

    override fun onCleared() = store.clear()
}

/** A ViewModel store of its own that creates its ViewModels as the activity does. */
internal class ActivityBackedViewModelStoreOwner(
    override val viewModelStore: ViewModelStore,
    private val activity: ComponentActivity,
) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
    // Hilt and SavedStateHandle work as they do for the activity's own ViewModels.
    override val defaultViewModelProviderFactory: ViewModelProvider.Factory get() = activity.defaultViewModelProviderFactory
    override val defaultViewModelCreationExtras: CreationExtras
        get() = MutableCreationExtras(activity.defaultViewModelCreationExtras).apply { set(VIEW_MODEL_STORE_OWNER_KEY, this@ActivityBackedViewModelStoreOwner) }
}
