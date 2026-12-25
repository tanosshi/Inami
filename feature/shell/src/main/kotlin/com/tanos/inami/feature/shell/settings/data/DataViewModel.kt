package com.tanos.inami.feature.shell.settings.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.network.http.ConnectivityMonitor
import com.tanos.inami.network.http.NetworkState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
internal class DataViewModel @Inject constructor(connectivity: ConnectivityMonitor) : ViewModel() {
    val network: StateFlow<NetworkState> = connectivity.state

    /** Android's own Data Saver cuts Inami off in the background. */
    val androidDataSaver: StateFlow<Boolean> =
        connectivity.androidDataSaver.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
}
