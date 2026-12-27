package com.tanos.inami.data.internal

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tanos.inami.model.LibraryTab
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class NewInstallTabsTest {
    private fun TestScope.store() = SettingsDataStore(
        PreferenceDataStoreFactory.create(scope = backgroundScope) {
            File(createTempDirectory("inami-tabs").toFile(), "settings.preferences_pb")
        },
    )

    private suspend fun SettingsDataStore.tabs() = settings.first().enabledTabs

    @Test
    fun `the first setup starts with Home and Library`() = runTest {
        val store = store()
        assertEquals(LibraryTab.DEFAULT_ENABLED, store.tabs())
        store.edit { it.setSetupCompleted(true) }
        assertEquals(LibraryTab.NEW_INSTALL, store.tabs())
    }

    @Test
    fun `tabs picked or restored during the first setup stay, in their order`() = runTest {
        val store = store()
        val picked = listOf(LibraryTab.FOLDERS, LibraryTab.HOME)
        store.edit { it.setEnabledTabs(picked) }
        store.edit { it.setSetupCompleted(true) }
        assertEquals(picked, store.tabs())
    }

    @Test
    fun `running setup again leaves the tabs of an earlier version alone`() = runTest {
        val store = store()
        // Setup of a version without the Library tab stored no tabs at all.
        store.edit { it.setSetupCompleted(false) }
        store.edit { it.setSetupCompleted(true) }
        assertEquals(LibraryTab.DEFAULT_ENABLED, store.tabs())
    }
}
