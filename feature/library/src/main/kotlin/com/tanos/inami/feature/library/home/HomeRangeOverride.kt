package com.tanos.inami.feature.library.home

import androidx.lifecycle.ViewModel
import com.tanos.inami.model.HomeRange
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A range picked from the Home top bar that every Home section uses instead of its own until cleared.
 * Kept in memory only, so a fresh start shows each section's saved range again.
 */
@Singleton
class HomeRangeOverride @Inject constructor() {
    private val current = MutableStateFlow<HomeRange?>(null)
    val range: StateFlow<HomeRange?> = current.asStateFlow()

    fun set(range: HomeRange?) {
        current.value = range
    }
}

@HiltViewModel
class HomeRangeViewModel @Inject constructor(private val override: HomeRangeOverride) : ViewModel() {
    val range: StateFlow<HomeRange?> = override.range

    fun set(range: HomeRange?) = override.set(range)
}
