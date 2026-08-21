package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertFalse
import org.junit.Test

class WindowsSettingsVisibilityTest {
    @Test
    fun `windows search excludes platform-only settings`() {
        (windowsExcludedSettingTitles + windowsExcludedSettingSections).forEach { query ->
            val results = searchWindowsSettings(query, Int.MAX_VALUE)
            assertFalse(query, results.any { it.title in windowsExcludedSettingTitles })
            assertFalse(query, results.any { it.section in windowsExcludedSettingSections })
        }
    }
}
