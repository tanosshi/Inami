package com.tanos.inami.feature.shell.settings.explore

import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.searchSettings
import com.tanos.inami.feature.shell.settings.settingsSearchEntries
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureStatus
import com.tanos.inami.model.Need
import com.tanos.inami.model.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExploreFeaturesTest {
    private fun state(title: String, facts: ExploreFacts) = exploreFeatures.single { it.title == title }.state(facts)

    @Test
    fun `settings search finds every feature by its name`() {
        exploreFeatures.forEach { feature ->
            val first = searchSettings(feature.title).firstOrNull()
            assertEquals(feature.title, first?.title)
        }
    }

    @Test
    fun `every feature opens a row that exists`() {
        exploreFeatures.forEach { feature ->
            val place = feature.place as? FeaturePlace.Setting ?: return@forEach
            val key = place.key ?: return@forEach
            val entry = settingsSearchEntries.firstOrNull { it.key == key }
            assertNotNull("${feature.title}: $key", entry)
            assertEquals(feature.title, place.page, entry!!.category)
        }
    }

    @Test
    fun `names are unique and every group has something`() {
        assertEquals(exploreFeatures.size, exploreFeatures.distinctBy { it.title }.size)
        assertEquals(ExploreGroup.entries.toSet(), exploreFeatures.mapTo(mutableSetOf()) { it.group })
    }

    @Test
    fun `hidden features have a door`() {
        listOf(
            "head gestures", "floating lyrics", "search by lyrics", "remote", "taildrive", "lossless", "duplicates",
            "sound playlists", "widget", "autoeq", "sponsorblock", "discord", "sleep",
            "jellyfin", "subsonic",
        ).forEach { query ->
            assertTrue(query, exploreFeatures.any { feature -> "${feature.title} ${feature.sentence} ${feature.keywords}".contains(query, ignoreCase = true) })
        }
    }

    @Test
    fun `a feature that lacks something still wants setting up`() {
        val blocked = ExploreFacts(
            AppSettings(),
            features = mapOf(
                FeatureId.YOUTUBE to FeatureStatus.Working,
                FeatureId.AUTO_TRANSLATE to FeatureStatus.Blocked(listOf(Need.Source(SourceKind.TRANSLATION))),
            ),
        )
        assertEquals(FeatureState.On, state("YouTube", blocked))
        assertEquals(FeatureState.SetUp, state("Automatically translate lyrics", blocked))
        assertEquals(FeatureState.SetUp, state("Equalizer", blocked))
    }

    @Test
    fun `a phone that can't do it says why`() {
        val old = ExploreFacts(AppSettings(), usbHost = false, sdk = 30)
        listOf("USB DAC", "Head gestures", "Colours from your wallpaper").forEach { assertTrue(it, state(it, old) is FeatureState.NotHere) }
        assertEquals(FeatureState.SetUp, state("Head gestures", old.copy(galaxyBudsSeen = true)))
        val new = old.copy(sdk = 36)
        assertEquals("cover colours win", FeatureState.SetUp, state("Colours from your wallpaper", new))
        assertEquals(
            FeatureState.On,
            state("Colours from your wallpaper", new.copy(settings = AppSettings(syncThemeToAlbum = false))),
        )
    }

    @Test
    fun `explore itself is a page of its own`() {
        assertEquals(SettingsCategory.EXPLORE, searchSettings("what can inami do").first().category)
    }
}
