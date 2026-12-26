package com.tanos.inami.feature.shell.settings.accounts

import androidx.lifecycle.ViewModel
import com.tanos.inami.data.MusicServerRepository
import com.tanos.inami.model.MusicServer
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
internal class MusicServersSettingsViewModel @Inject constructor(repository: MusicServerRepository) : ViewModel() {
    val servers: StateFlow<List<MusicServer>?> = repository.servers
}
