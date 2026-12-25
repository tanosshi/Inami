package com.tanos.inami.data.internal

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.CornerSettings
import com.tanos.inami.model.corners
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CornerSettingsStoreTest {
    @Test
    fun `corners are kept, changed one by one and taken back`() = runTest {
        val store = SettingsDataStore(
            PreferenceDataStoreFactory.create(scope = backgroundScope) {
                File(createTempDirectory("inami-corners").toFile(), "settings.preferences_pb")
            },
        )
        suspend fun now() = store.settings.first().corners
        assertTrue(now().isStandard)

        store.updateCorners { it.copy(general = 0) }
        // Two sliders let go at the same moment must not undo each other.
        listOf(CornerPart.MINI_PLAYER to 40, CornerPart.CARD to 12)
            .map { (part, radius) -> launch { store.updateCorners { it.with(part, radius) } } }
            .joinAll()
        assertEquals(CornerSettings(0, mapOf(CornerPart.MINI_PLAYER to 40, CornerPart.CARD to 12)), now())

        // A theme plugin still sets the overall corner and leaves the parts alone.
        store.edit { it.setCornerRadiusDp(28) }
        assertEquals(CornerSettings(28, mapOf(CornerPart.MINI_PLAYER to 40, CornerPart.CARD to 12)), now())

        store.updateCorners { CornerSettings() }
        assertTrue(now().isStandard)
        assertEquals(emptySet<String>(), store.rawSnapshot().asMap().keys.map { it.name }.filter { "corner" in it }.toSet())
    }
}
