package com.tanos.inami.feature.shell.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PhoneMemory
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
internal class ExploreHintViewModel @Inject constructor(memory: PhoneMemory) : ViewModel() {
    /** True until Explore was opened once on this phone. */
    val exploreIsNew: StateFlow<Boolean> = memory.exploreOpened.map { opened -> !opened }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
}
