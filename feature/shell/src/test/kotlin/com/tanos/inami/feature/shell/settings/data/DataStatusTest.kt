package com.tanos.inami.feature.shell.settings.data

import com.tanos.inami.model.DataSaverChoices
import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.model.SaverTopic
import com.tanos.inami.network.http.NetworkKind
import com.tanos.inami.network.http.NetworkState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataStatusTest {
    private val wifi = NetworkState(connected = true, metered = false, kind = NetworkKind.WIFI)
    private val mobile = NetworkState(connected = true, metered = true, kind = NetworkKind.MOBILE)
    private val everything = DataOptions(streams = true, youTube = true, soulseek = true, comments = true, updates = true)
    private val saver = NetworkingSettings(dataSaver = true)

    @Test
    fun `the saver works on mobile data and rests on Wi-Fi`() {
        val saving = dataStatus(saver, mobile, everything)
        assertEquals(DataMood.SAVES, saving.mood)
        assertEquals(listOf(SaverTopic.COVERS, SaverTopic.STREAMS, SaverTopic.PRELOADING, SaverTopic.COMMENTS), saving.held)
        assertEquals(DataMood.LOADS, dataStatus(saver, wifi, everything).mood)
    }

    @Test
    fun `always means Wi-Fi too`() {
        val always = saver.copy(saver = DataSaverChoices(always = true))
        assertEquals(DataMood.SAVES, dataStatus(always, wifi, everything).mood)
    }

    @Test
    fun `a saver that holds nothing back doesn't claim to save`() {
        val nothing = SaverTopic.entries.fold(DataSaverChoices()) { choices, topic -> choices.with(topic, false) }
        assertEquals(DataMood.LOADS, dataStatus(saver.copy(saver = nothing), mobile, everything).mood)
    }

    @Test
    fun `offline mode counts more than a lost connection`() {
        val lost = NetworkState(connected = false, metered = true)
        assertEquals(DataMood.NO_CONNECTION, dataStatus(saver, lost, everything).mood)
        val offline = dataStatus(saver.copy(offlineMode = true), lost, everything)
        assertEquals(DataMood.OFFLINE_MODE, offline.mood)
        assertTrue(offline.held.isEmpty())
    }

    @Test
    fun `only what this build can do is offered`() {
        val local = DataOptions(streams = false, youTube = false, soulseek = false, comments = false, updates = false)
        assertEquals(listOf(SaverTopic.COVERS, SaverTopic.LOOKUPS, SaverTopic.SYNC), local.topics)
        assertFalse(SaverTopic.STREAMS in dataStatus(saver, mobile, local).held)
    }

    @Test
    fun `every kind of traffic has its own switch`() {
        SaverTopic.entries.forEach { topic ->
            val only = DataSaverChoices().with(topic, !DataSaverChoices().holds(topic))
            assertEquals(!DataSaverChoices().holds(topic), only.holds(topic))
            SaverTopic.entries.minus(topic).forEach { assertEquals(DataSaverChoices().holds(it), only.holds(it)) }
        }
    }
}
