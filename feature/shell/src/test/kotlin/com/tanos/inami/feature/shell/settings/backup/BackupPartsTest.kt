package com.tanos.inami.feature.shell.settings.backup

import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupCatalogItem
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupMetadataField
import com.tanos.inami.data.BackupSettingsGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupPartsTest {
    private val texts = BackupTexts({ it }, "History", "Usage", "", "Stats")
    private val catalog = BackupCatalog(
        playlists = listOf(BackupCatalogItem(1, "Mix")),
        smartPlaylists = listOf(BackupCatalogItem(1, "Smart")),
        hasCustomProviders = false,
    )

    @Test
    fun `everything means everything except usage statistics`() {
        val selection = catalog.toParts(texts).everything.toSet().toExportSelection()
        assertEquals(setOf(1L), selection.playlistIds)
        assertEquals(setOf(1L), selection.smartPlaylistIds)
        assertEquals(BackupMetadataField.entries.toSet(), selection.metadataFields)
        assertTrue(selection.includeStats)
        assertFalse(selection.includeTelemetry)
        assertFalse(BackupSettingsGroup.CUSTOM_PROVIDERS in selection.settingsGroups)
    }

    @Test
    fun `an online copy leaves song info to the user, whose switch still turns it on`() {
        val parts = catalog.toParts(texts, heavySongInfo = true)
        assertTrue(parts.everything.toSet().toExportSelection().metadataFields.isEmpty())
        val info = parts.single { it.kind == BackupPartKind.SONG_INFO }
        assertEquals(BackupMetadataField.entries.toSet(), info.whole.toSet().toExportSelection().metadataFields)
    }

    @Test
    fun `a selection comes back from saved state as it was`() {
        val chosen = BackupExportSelection(
            settingsGroups = setOf(BackupSettingsGroup.entries.first()),
            playlistIds = setOf(1L, 42L),
            smartPlaylistIds = setOf(7L),
            metadataFields = setOf(BackupMetadataField.entries.last()),
            includeStats = false,
            includeTelemetry = true,
        )
        assertEquals(chosen, chosen.toKeys().toExportSelection())
        assertEquals(BackupExportSelection(), BackupExportSelection().toKeys().toExportSelection())
    }
}
