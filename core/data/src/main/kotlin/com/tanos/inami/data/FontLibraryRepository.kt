package com.tanos.inami.data

import android.net.Uri
import com.tanos.inami.model.CustomFont
import kotlinx.coroutines.flow.StateFlow

sealed interface FontImportResult {
    data class Added(val font: CustomFont) : FontImportResult

    /** The import held several families; nothing is kept until one is picked with [FontLibraryRepository.keep]. */
    data class Choose(val candidates: List<CustomFont>) : FontImportResult

    data class Failed(val message: String) : FontImportResult
}

/** Fonts the user brings in: imported files, links, Google Fonts, and the phone's own system fonts. */
interface FontLibraryRepository {
    val importedFonts: StateFlow<List<CustomFont>>

    suspend fun refresh()

    /** Accepts TTF/OTF files and ZIP archives holding them. */
    suspend fun importFiles(uris: List<Uri>): FontImportResult

    /** Accepts a fonts.google.com link, or a direct link to a TTF, OTF or ZIP. */
    suspend fun importFromLink(link: String): FontImportResult

    suspend fun keep(candidate: CustomFont): CustomFont

    suspend fun discardPending()

    /** Families installed on the phone (Android 10+); empty on older versions. */
    suspend fun systemFonts(): List<CustomFont>

    suspend fun delete(font: CustomFont)
}
