package com.tanos.inami.feature.shell.remote

import androidx.lifecycle.ViewModel
import com.tanos.inami.feature.shell.settings.remote.RemoteClientSettingsController
import com.tanos.inami.remote.android.client.ActiveBackend
import com.tanos.inami.remote.session.InamiBackendServices
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** Which library the phone shows, and the device selector's controls once Remote has started (D12). */
@HiltViewModel
class RemoteClientViewModel @Inject constructor(active: ActiveBackend) : ViewModel() {
    val services: StateFlow<InamiBackendServices> = active.services
    val clientSettings: StateFlow<RemoteClientSettingsController?> = active.clientSettings
}
