package com.tanos.inami.data.impl

import com.tanos.inami.data.internal.LauncherAliasSwitcher
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LauncherAliases
import com.tanos.inami.model.LauncherIcon
import com.tanos.inami.model.LauncherName
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherEntryTest {
    private val switcher = mockk<LauncherAliasSwitcher>(relaxed = true)

    private fun TestScope.repository(icon: String, name: String) = SettingsRepositoryImpl(
        store = mockk<SettingsDataStore>(relaxed = true) {
            every { settings } returns flowOf(AppSettings(launcherIconId = icon, launcherNameId = name))
        },
        customProviderSecretStore = mockk(relaxed = true),
        networkAccessPolicy = mockk(relaxed = true),
        connectivityMonitor = mockk {
            every { isConnected } returns MutableStateFlow(true)
            every { isUnmetered } returns MutableStateFlow(true)
        },
        launcherAliasSwitcher = switcher,
        applicationScope = backgroundScope,
    )

    @Test
    fun `a name that is gone falls back and keeps the icon`() = runTest {
        repository("vinyl", "inami_music").repairLauncherEntry()
        coVerify(exactly = 1) { switcher.apply(LauncherIcon.VINYL, LauncherName.INAMI) }
    }

    @Test
    fun `an icon that is gone falls back and keeps the name`() = runTest {
        repository("neon", "music").repairLauncherEntry()
        coVerify(exactly = 1) { switcher.apply(LauncherIcon.DEFAULT, LauncherName.MUSIC) }
    }

    @Test
    fun `a known entry is left alone`() = runTest {
        repository("vinyl", "music").repairLauncherEntry()
        coVerify(exactly = 0) { switcher.apply(any(), any()) }
    }

    @Test
    fun `every choice has its entry in the manifest and no entry is left over`() {
        val manifest = File("../../app/src/main/AndroidManifest.xml").readText()
        val declared = Regex("""<activity-alias\s+android:name="\.(\w+)"""").findAll(manifest).map { "com.tanos.inami.${it.groupValues[1]}" }
        assertEquals(LauncherAliases.all.toSet(), declared.toSet())
    }
}
