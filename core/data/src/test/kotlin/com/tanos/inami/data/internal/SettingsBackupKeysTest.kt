package com.tanos.inami.data.internal

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.tanos.inami.data.BackupSettingsGroup
import com.tanos.inami.model.FloatingLyricsSide
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.PlayerBackdrop
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.ThemeMode
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupKeysTest {

    @Test
    fun `every settings key is classified for backups`() {
        val keys = Class.forName("com.tanos.inami.data.internal.SettingsDataStore\$Keys")
        val instance = keys.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
        val stored = keys.declaredFields
            .filter { Preferences.Key::class.java.isAssignableFrom(it.type) }
            .map { field -> (field.apply { isAccessible = true }.get(instance) as Preferences.Key<*>).name }
            .toSet()
        assertEquals(emptySet<String>(), stored - SettingsBackupKeys.names)
        assertEquals(emptySet<String>(), SettingsBackupKeys.names - stored)
    }

    @Test
    fun `a full export restores every backed up setting on a fresh install`() = runTest {
        val source = store(backgroundScope)
        source.edit { prefs ->
            prefs.setThemeMode(ThemeMode.DARK)
            prefs.setLyricsLook(LyricsLook.KARAOKE)
            prefs.setGaplessPlaybackEnabled(false)
            prefs.setCrossfadeDurationMs(4_200)
            prefs.updateFloatingLyrics { it.copy(cardColor = 0xFF112233, layout = it.layout.copy(side = FloatingLyricsSide.RIGHT)) }
            prefs.updateLibraryDisplay { it.copy(recycleBinEnabled = false) }
        }
        source.updatePlayerLook { settings ->
            settings.copy(
                playerPlayButtonWide = true,
                playerPlayButtonAnimateRadius = true,
                playerShowOneLineLyric = false,
                playerStyle = settings.playerStyle.copy(backdrop = PlayerBackdrop.FLUID, controlStyle = PlayerControlStyle.GLASS, blurPercent = 90),
            )
        }
        val exported = SettingsBackupKeys.export(source.rawSnapshot(), BackupSettingsGroup.entries.toSet())

        val target = store(backgroundScope)
        var restored = emptySet<BackupSettingsGroup>()
        target.editRaw { restored = SettingsBackupKeys.restore(it, exported, BackupSettingsGroup.entries.toSet()) }

        assertEquals(source.settings.first(), target.settings.first())
        assertTrue(BackupSettingsGroup.PLAYER in restored)
        assertTrue(BackupSettingsGroup.PLAYBACK in restored)
    }

    @Test
    fun `only the chosen groups are restored`() = runTest {
        val source = store(backgroundScope)
        source.edit { prefs ->
            prefs.setThemeMode(ThemeMode.DARK)
            prefs.setGaplessPlaybackEnabled(false)
        }
        val exported = SettingsBackupKeys.export(source.rawSnapshot(), BackupSettingsGroup.entries.toSet())

        val target = store(backgroundScope)
        target.editRaw { SettingsBackupKeys.restore(it, exported, setOf(BackupSettingsGroup.PLAYBACK)) }

        val settings = target.settings.first()
        assertFalse(settings.gaplessPlaybackEnabled)
        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
    }

    @Test
    fun `device bound keys never leave the device`() {
        val prefs = mutablePreferencesOf()
        prefs[androidx.datastore.preferences.core.stringPreferencesKey("download_tree_uri")] = "content://tree"
        prefs[androidx.datastore.preferences.core.stringSetPreferencesKey("saf_trees")] = setOf("content://music")
        assertTrue(SettingsBackupKeys.export(prefs, BackupSettingsGroup.entries.toSet()).isEmpty())
        assertNull(SettingsBackupKeys.groupOf("download_tree_uri"))
    }

    @Test
    fun `values of the wrong type and unknown keys are skipped`() {
        val prefs = mutablePreferencesOf()
        val restored = SettingsBackupKeys.restore(
            prefs,
            mapOf("player_play_wide" to JsonPrimitive("yes"), "from_a_newer_version" to JsonPrimitive(true)),
            BackupSettingsGroup.entries.toSet(),
        )
        assertTrue(restored.isEmpty())
        assertTrue(prefs.asMap().isEmpty())
    }

    @Test
    fun `goals fill an empty answer but never replace one`() {
        val goals = stringSetPreferencesKey("goals")
        val backup = mapOf("goals" to JsonArray(listOf(JsonPrimitive("STATS"))))
        val unanswered = mutablePreferencesOf()
        val answered = mutablePreferencesOf(goals to setOf("RELAX"))

        SettingsBackupKeys.restore(unanswered, backup, setOf(BackupSettingsGroup.APPEARANCE))
        SettingsBackupKeys.restore(answered, backup, setOf(BackupSettingsGroup.APPEARANCE))

        assertEquals(setOf("STATS"), unanswered[goals])
        assertEquals(setOf("RELAX"), answered[goals])
    }

    private fun store(scope: CoroutineScope): SettingsDataStore {
        val file = File(createTempDirectory("inami-backup-settings").toFile(), "settings.preferences_pb")
        return SettingsDataStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }))
    }
}
