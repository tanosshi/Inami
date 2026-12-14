package com.tanos.inami.common

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchVariantGroupsTest {

    @Test
    fun `copies of one recording sit behind their lead`() {
        val groups = groupTrackVersions(
            listOf(
                track("DEMON'S SHOT", "Aiobahn +81, DEMONDICE"),
                track("DEMON'S SHOT (METAL REMIX)", "Aiobahn +81 feat. DEMONDICE", StreamSource.SOUNDCLOUD),
                track("【Instrumental】DEMON'S SHOT", "Aiobahn +81", StreamSource.NEWPIPE),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals("DEMON'S SHOT", groups[0].lead.title)
        assertEquals(2, groups[0].versions.size)
    }

    @Test
    fun `another act keeps its own row`() {
        val groups = groupTrackVersions(
            listOf(
                track("DEMON'S SHOT", "Aiobahn +81"),
                track("DEMON'S SHOT", "Hexacube", StreamSource.SOUNDCLOUD),
            ),
        )
        assertEquals(2, groups.size)
        assertEquals(emptyList<RemoteTrack>(), groups[1].versions)
    }

    @Test
    fun `a differently named performance stays apart`() {
        val groups = groupTrackVersions(
            listOf(
                track("DEMON'S SHOT", "Aiobahn +81"),
                track("DEMON'S SHOT On Drums!", "Aiobahn +81"),
                track("DEMON'S SHOT Aiobahn +81 DJ LIVE 2026 in Taipei", "林小魚"),
            ),
        )
        assertEquals(3, groups.size)
    }

    @Test
    fun `another act between two copies does not split them`() {
        val groups = groupTrackVersions(
            listOf(
                track("Rockefeller Street", "Nightcore Classics"),
                track("Rockefeller Street", "Demon Slayer", StreamSource.SOUNDCLOUD),
                track("Rockefeller Street", "Getter Jaani"),
                track("Rockefeller Street", "Getter Jaani"),
            ),
        )
        assertEquals(3, groups.size)
        assertEquals(1, groups[2].versions.size)
    }

    @Test
    fun `soulseek files never group`() {
        val groups = groupTrackVersions(
            listOf(
                track("Cupid", "FIFTY FIFTY", StreamSource.SOULSEEK),
                track("Cupid", "FIFTY FIFTY", StreamSource.SOULSEEK),
            ),
        )
        assertEquals(2, groups.size)
    }

    private fun track(title: String, artist: String, backend: StreamSource = StreamSource.NEWPIPE) =
        RemoteTrack(
            sourceId = "$backend:$title",
            sourceUrl = "https://example.test/$backend/$title",
            title = title,
            artist = artist,
            durationMs = 200_000,
            backend = backend,
        )
}
