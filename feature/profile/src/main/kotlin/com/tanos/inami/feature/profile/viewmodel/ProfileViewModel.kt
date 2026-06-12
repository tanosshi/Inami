package com.tanos.inami.feature.profile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.RecommendationRepository
import com.tanos.inami.model.EnergyScore
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.TagWeight
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val lastFmRepository: LastFmRepository,
    private val recommendationRepository: RecommendationRepository,
) : ViewModel() {

    val uiState: StateFlow<ProfileScreenUiState> =
        combine(
            lastFmRepository.observeProfile(),
            recommendationRepository.observeTagCloud(),
            recommendationRepository.observeEnergyScore(),
        ) { profile, tags, energy ->
            ProfileScreenUiState(
                profile = profile,
                tagCloud = tags,
                energyScore = energy,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ProfileScreenUiState(),
        )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

data class ProfileScreenUiState(
    val profile: ProfileUiState = ProfileUiState(),
    val tagCloud: List<TagWeight> = emptyList(),
    val energyScore: EnergyScore = EnergyScore(localDate = "", energy = 0, mainstream = 0),
)
