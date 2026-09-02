package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class HiltEnrichmentProgressViewModel @Inject constructor(
    metadataService: MetadataService,
    settingsRepository: SettingsRepository,
    libraryRepository: LibraryRepository,
) : EnrichmentProgressViewModel(
    metadataService = metadataService,
    settings = settingsRepository.observeSettings(),
    libraryRepository = libraryRepository,
)
