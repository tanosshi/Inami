package com.tanos.inami.data.metadata

import com.tanos.inami.data.metadata.sources.MetadataExtensions
import com.tanos.inami.model.MetadataEnricherOption
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether a source plugin switched [MetadataEnricherOption]s on and this build allows them. Features outside the
 * per-song enricher (artist logos, avatars) ask here before contacting anyone.
 */
@Singleton
class SourceGate @Inject constructor(
    private val holder: EnricherBehaviorHolder,
    private val extensions: MetadataExtensions,
) {
    fun allows(option: MetadataEnricherOption): Boolean =
        option in holder.installedSources.options && option in extensions.availableOptions
}
