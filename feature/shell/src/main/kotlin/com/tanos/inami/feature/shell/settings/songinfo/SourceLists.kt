package com.tanos.inami.feature.shell.settings.songinfo

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ArtistImageSource
import com.tanos.inami.model.CoverSource
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.EnricherBehavior
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.providerCategory

/** One line on a source page. Sources a person made themselves share one place in the cover order, so they can share a line. */
internal data class SourceRow(
    val key: String,
    val name: String,
    val detail: String? = null,
    val option: MetadataEnricherOption? = null,
    val customIds: Set<String> = emptySet(),
)

internal data class SourceLists(
    /** In the order they are asked. */
    val used: List<SourceRow>,
    val off: List<SourceRow>,
    /** How many of [used], counted from the top, have a place a person can change. */
    val movable: Int = 0,
) {
    val isEmpty: Boolean get() = used.isEmpty() && off.isEmpty()
}

/** Plugins carry a "plugin:" id; everything else was typed in on this phone. */
internal val CustomMetadataProvider.isOwn: Boolean get() = !id.startsWith("plugin:")

internal fun AppSettings.sourceLists(kind: CustomProviderCategory, labels: Map<MetadataEnricherOption, String>): SourceLists {
    val (usedOptions, offOptions) = labels.keys.filter { it.providerCategory == kind }.partition { it in metadataEnricherOptions }
    val (usedCustom, offCustom) = customMetadataProviders.filter { it.category == kind }.partition { it.enabled }
    fun row(option: MetadataEnricherOption) = SourceRow(key = option.name, name = labels.getValue(option), option = option)
    fun row(custom: CustomMetadataProvider) = SourceRow(
        key = custom.id,
        name = custom.name,
        detail = "Your own source".takeIf { custom.isOwn },
        customIds = setOf(custom.id),
    )

    val off = offOptions.map(::row) + offCustom.map(::row)
    val ordered: List<SourceRow> = when (kind) {
        CustomProviderCategory.COVERS -> enricherBehavior.orderedCoverSources.flatMap { source ->
            val option = source.option ?: return@flatMap usedCustom.map(::row)
            listOfNotNull(option.takeIf { it in usedOptions }?.let(::row))
        }
        CustomProviderCategory.ARTIST_COVERS ->
            enricherBehavior.orderedArtistImageSources.mapNotNull { source -> source.option.takeIf { it in usedOptions }?.let(::row) }
        else -> emptyList()
    }
    val placed = ordered.mapNotNullTo(HashSet()) { it.option }
    val placedCustom = ordered.flatMapTo(HashSet()) { it.customIds }
    // Added sources share one place in the order, so on their own there is nothing to move.
    val places = ordered.distinctBy { it.option }.size
    return SourceLists(
        used = ordered + usedOptions.filter { it !in placed }.map(::row) + usedCustom.filter { it.id !in placedCustom }.map(::row),
        off = off,
        movable = if (places > 1) ordered.size else 0,
    )
}

/**
 * Moves one of the [movable] rows. Added sources share one place, so all of them follow the one that is moved. Sources
 * that are off keep their place behind the others.
 */
internal fun EnricherBehavior.withMoved(kind: CustomProviderCategory, movable: List<SourceRow>, from: Int, to: Int): EnricherBehavior {
    val moved = movable[from]
    val rows = movable.moved(from, to).filter { it == moved || moved.option != null || it.option != null }
    // A source moved up past one of the added ones belongs in front of all of them.
    val options = rows.map { it.option }.let { if (to < from) it.asReversed().distinct().asReversed() else it.distinct() }
    return when (kind) {
        CustomProviderCategory.COVERS -> {
            val order = options.mapNotNull { option -> CoverSource.entries.firstOrNull { it.option == option } }
            copy(coverOrder = order + (orderedCoverSources - order.toSet()))
        }
        CustomProviderCategory.ARTIST_COVERS -> {
            val order = options.mapNotNull { option -> ArtistImageSource.entries.firstOrNull { it.option == option } }
            copy(artistImageOrder = order + (orderedArtistImageSources - order.toSet()))
        }
        else -> this
    }
}

internal fun <T> List<T>.moved(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }
