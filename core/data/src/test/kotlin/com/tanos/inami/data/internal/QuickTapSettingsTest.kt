package com.tanos.inami.data.internal

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.AutomaticSleepTimerInactivityCheck
import com.tanos.inami.model.InstalledSources
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.effectiveTranslationProviders
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Several switches can share one stored value, so a tap has to build on the tap before it and not on what the screen shows. */
class QuickTapSettingsTest {
    private fun TestScope.store() = SettingsDataStore(
        PreferenceDataStoreFactory.create(scope = backgroundScope) {
            File(createTempDirectory("inami-taps").toFile(), "settings.preferences_pb")
        },
    )

    private suspend fun SettingsDataStore.now(): AppSettings = settings.first()

    @Test
    fun `two network switches tapped at once both stay`() = runTest {
        val store = store()
        val before = store.now().networking
        listOf(
            launch { store.edit { it.updateNetworking { now -> now.copy(translationsEnabled = !before.translationsEnabled) } } },
            launch { store.edit { it.updateNetworking { now -> now.copy(singleTranslationEngine = !before.singleTranslationEngine) } } },
        ).forEach { it.join() }

        assertEquals(!before.translationsEnabled, store.now().networking.translationsEnabled)
        assertEquals(!before.singleTranslationEngine, store.now().networking.singleTranslationEngine)
    }

    @Test
    fun `like actions and sleep signs add up`() = runTest {
        val store = store()
        LikeAction.entries.forEach { action -> store.edit { it.setLikeAction(action, true) } }
        assertEquals(LikeAction.entries.toSet(), store.now().likeActions)

        val sign = AutomaticSleepTimerInactivityCheck.entries.first()
        val had = sign in store.now().automaticSleepTimerInactivityChecks
        store.edit { it.toggleSleepSign(sign) }
        assertEquals(!had, sign in store.now().automaticSleepTimerInactivityChecks)
        store.edit { it.toggleSleepSign(sign) }
        assertEquals(had, sign in store.now().automaticSleepTimerInactivityChecks)
    }

    @Test
    fun `a translator that is switched off keeps a place in the order`() = runTest {
        val store = store()
        val used = listOf(TranslationProvider.MYMEMORY, TranslationProvider.GOOGLE_GTX)
        store.edit { it.setInstalledSources(InstalledSources(translations = TranslationProvider.entries.toSet())) }
        store.edit { it.setTranslationEngines(used) }
        val settings = store.now()
        assertEquals(used, effectiveTranslationProviders(settings.translationProviderOrder, settings.translationProvidersEnabled))
        assertTrue(settings.translationProviderOrder.containsAll(TranslationProvider.DEFAULT_ORDER))
    }
}
