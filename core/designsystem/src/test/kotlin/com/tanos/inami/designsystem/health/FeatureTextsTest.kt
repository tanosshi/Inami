package com.tanos.inami.designsystem.health

import com.tanos.inami.model.AccountService
import com.tanos.inami.model.AppPermission
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureStatus
import com.tanos.inami.model.FolderState
import com.tanos.inami.model.Need
import com.tanos.inami.model.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureTextsTest {
    @Test
    fun `every need has a sentence and a button`() {
        val needs = FolderState.entries.map(Need::DownloadFolder) + SourceKind.entries.map(Need::Source) +
            AccountService.entries.map(Need::SignIn) + AppPermission.entries.map(Need::Permission) +
            FeatureId.entries.map(Need::Feature)
        needs.forEach { need ->
            val line = need.line(FeatureId.COMMENTS)
            assertTrue("$need", line.sentence.isNotBlank() && line.action.isNotBlank())
        }
    }

    @Test
    fun `a conflict leads to the page that causes it`() {
        listOf(FeatureId.BIT_PERFECT, FeatureId.OFFLINE_MODE, FeatureId.DATA_SAVER).forEach { cause ->
            assertNotNull(FeatureStatus.Paused(cause).line(FeatureId.EQUALIZER)?.destination)
        }
    }

    @Test
    fun `features are told apart by name`() {
        assertEquals(FeatureId.entries.size, FeatureId.entries.map { it.displayName }.toSet().size)
    }
}
