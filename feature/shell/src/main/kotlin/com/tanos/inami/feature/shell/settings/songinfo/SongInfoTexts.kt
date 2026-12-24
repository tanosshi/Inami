package com.tanos.inami.feature.shell.settings.songinfo

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.data.SongInfoMiss
import com.tanos.inami.data.SongInfoState
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.providerCategory
import java.text.NumberFormat

/** Display order. */
internal val SongInfoKinds = listOf(
    CustomProviderCategory.COVERS,
    CustomProviderCategory.LYRICS,
    CustomProviderCategory.TAGS,
    CustomProviderCategory.ARTIST_COVERS,
    CustomProviderCategory.COMMENTS,
)

internal val CustomProviderCategory.title: String
    get() = when (this) {
        CustomProviderCategory.COVERS -> "Covers"
        CustomProviderCategory.LYRICS -> "Lyrics"
        CustomProviderCategory.TAGS -> "Genres & tags"
        CustomProviderCategory.ARTIST_COVERS -> "Artist photos"
        CustomProviderCategory.COMMENTS -> "Comments"
    }

internal val CustomProviderCategory.shortTitle: String
    get() = if (this == CustomProviderCategory.TAGS) "Genres" else title

internal val CustomProviderCategory.icon: ImageVector
    get() = when (this) {
        CustomProviderCategory.COVERS -> Icons.Rounded.Image
        CustomProviderCategory.LYRICS -> Icons.Rounded.Lyrics
        CustomProviderCategory.TAGS -> Icons.Rounded.Sell
        CustomProviderCategory.ARTIST_COVERS -> Icons.Rounded.Person
        CustomProviderCategory.COMMENTS -> Icons.Rounded.Forum
    }

private val CustomProviderCategory.plural: String
    get() = shortTitle.lowercase()

private val CustomProviderCategory.singular: String
    get() = when (this) {
        CustomProviderCategory.COVERS -> "cover"
        CustomProviderCategory.TAGS -> "genre"
        CustomProviderCategory.ARTIST_COVERS -> "artist photo"
        CustomProviderCategory.LYRICS, CustomProviderCategory.COMMENTS -> plural
    }

/** "covers, lyrics and genres" */
internal fun Collection<CustomProviderCategory>.inWords(): String = sortedBy(SongInfoKinds::indexOf).map { it.plural }.joinWords()

internal fun List<String>.joinWords(): String =
    if (size < 2) firstOrNull().orEmpty() else "${dropLast(1).joinToString()} and ${last()}"

internal fun Int.grouped(): String = NumberFormat.getIntegerInstance().format(this)

internal fun songs(count: Int): String = if (count == 1) "1 song" else "${count.grouped()} songs"

internal fun SongInfoMiss.describe(): String {
    val (unanswered, notFound) = kinds.keys.partition { kinds[it] == SongInfoState.FAILED }
    return listOfNotNull(
        notFound.takeIf { it.isNotEmpty() }?.let { "Not found: ${it.sortedBy(SongInfoKinds::indexOf).map { kind -> kind.singular }.joinWords()}" },
        unanswered.takeIf { it.isNotEmpty() }?.let { "No answer: ${it.sortedBy(SongInfoKinds::indexOf).map { kind -> kind.singular }.joinWords()}" },
    ).joinToString(" · ")
}

/** Every kind with at least one source switched on. */
internal fun AppSettings.songInfoKinds(): Set<CustomProviderCategory> = buildSet {
    metadataEnricherOptions.mapTo(this) { it.providerCategory }
    customMetadataProviders.filter { it.enabled }.mapTo(this) { it.category }
}

/** "Deezer, iTunes, +2", or "Off". */
internal fun AppSettings.sourceSummary(kind: CustomProviderCategory, labels: Map<MetadataEnricherOption, String>): String {
    val names = sourceLists(kind, labels).used.map { it.name }
    return when {
        names.isEmpty() -> "Off"
        names.size <= SHOWN_NAMES -> names.joinToString()
        else -> "${names.take(SHOWN_NAMES - 1).joinToString()}, +${names.size - SHOWN_NAMES + 1}"
    }
}

private const val SHOWN_NAMES = 3
