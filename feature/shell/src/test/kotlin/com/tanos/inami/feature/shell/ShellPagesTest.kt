package com.tanos.inami.feature.shell

import androidx.compose.runtime.saveable.SaverScope
import com.tanos.inami.feature.shell.settings.SettingsCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellPagesTest {
    private fun restarted(pages: ShellPages): ShellPages {
        val saved = with(ShellPages.Saver) { SaverScope { true }.save(pages) }
        return checkNotNull(ShellPages.Saver.restore(checkNotNull(saved)))
    }

    @Test
    fun `open pages come back after a restart`() {
        val pages = ShellPages().apply {
            showSettings = true
            showEqualizer = true
            headGesturesTarget = "nod"
            settingsReturnTab = "home"
            settingsReturnDepth = 2
            openSettingsCategory(SettingsCategory.LYRICS, "font")
            openSettingsCategory(SettingsCategory.METADATA, null)
        }

        val restored = restarted(pages)

        assertTrue(restored.showSettings)
        assertTrue(restored.showEqualizer)
        assertFalse(restored.showStorage)
        assertEquals("nod", restored.headGesturesTarget)
        assertEquals("home", restored.settingsReturnTab)
        assertEquals(2, restored.settingsReturnDepth)
        assertEquals(SettingsCategory.METADATA, restored.selectedSettingsCategory)

        restored.closeSettingsCategory()
        assertEquals(SettingsCategory.LYRICS, restored.selectedSettingsCategory)
        assertEquals("font", restored.selectedSettingsTargetId)

        restored.closeSettingsCategory()
        assertNull(restored.selectedSettingsCategory)
    }

    @Test
    fun `closing subpages uncovers the tabs but keeps settings and the player`() {
        val pages = ShellPages().apply {
            showDownloads = true
            showFullPlayer = true
        }
        assertTrue(pages.coverTabs)

        pages.closeSubpages()

        assertFalse(pages.coverTabs)
        assertTrue(pages.showFullPlayer)
    }
}
