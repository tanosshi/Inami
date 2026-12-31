package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureRulesTest {
    private val ready = FeatureFacts(
        settings = AppSettings(
            streamingEnabled = true,
            queueEnd = QueueEnd.SIMILAR,
            metadataEnricherOptions = MetadataEnricherOption.entries.toSet(),
            translationProvidersEnabled = TranslationProvider.entries.toSet(),
        ),
        folder = FolderState.READY,
        accounts = AccountService.entries.toSet(),
        permissions = AppPermission.entries.toSet(),
    )

    @Test
    fun `nothing is missing when everything is set up`() {
        FeatureId.entries.forEach { assertEquals("$it", emptyList<Need>(), FeatureRules.missing(it, ready)) }
    }

    @Test
    fun `a fresh install with everything switched on asks for each missing thing`() {
        val bare = FeatureFacts(AppSettings())
        val folder = Need.DownloadFolder(FolderState.NOT_CHOSEN)
        val expected = mapOf(
            FeatureId.COMMENTS to listOf(Need.Source(SourceKind.COMMENTS)),
            FeatureId.ONLINE_LYRICS to listOf(Need.Source(SourceKind.LYRICS)),
            FeatureId.AUTO_SONG_INFO to listOf(Need.Source(SourceKind.SONG_INFO)),
            FeatureId.DOWNLOADS to listOf(folder),
            FeatureId.LIKE_DOWNLOADS to listOf(folder),
            FeatureId.RESOLVED_DOWNLOADS to listOf(folder),
            FeatureId.YOUTUBE_PLAYLIST_DOWNLOADS to listOf(Need.SignIn(AccountService.YOUTUBE_MUSIC), folder),
            FeatureId.LAST_FM_LOVE to listOf(Need.SignIn(AccountService.LAST_FM)),
            FeatureId.AUTOPLAY to listOf(Need.Feature(FeatureId.YOUTUBE)),
            FeatureId.FLOATING_LYRICS to listOf(Need.Permission(AppPermission.OVERLAY)),
            FeatureId.YOUTUBE to emptyList(),
            FeatureId.SOULSEEK to listOf(Need.SignIn(AccountService.SOULSEEK)),
        )
        expected.forEach { (id, needs) -> assertEquals("$id", needs, FeatureRules.missing(id, bare)) }
    }

    @Test
    fun `loves and radio picks need Last fm Pro on the key, the profile button doesn't`() {
        val facts = FeatureFacts(AppSettings(), accounts = setOf(AccountService.LAST_FM), lastFmScrobblesOnly = true, lastFmLovesRefused = true)
        assertEquals(listOf(Need.LastFmPro), FeatureRules.missing(FeatureId.LAST_FM_LOVE, facts))
        assertEquals(listOf(Need.LastFmPro), FeatureRules.missing(FeatureId.LAST_FM_RADIO, facts))
        assertEquals(emptyList<Need>(), FeatureRules.missing(FeatureId.PROFILE_BUTTON, facts))
        assertEquals(emptyList<Need>(), FeatureRules.missing(FeatureId.LAST_FM_LOVE, facts.copy(lastFmLovesRefused = false)))
        val reading = facts.copy(lastFmScrobblesOnly = false)
        assertEquals("another key reads", emptyList<Need>(), FeatureRules.missing(FeatureId.LAST_FM_RADIO, reading))
        assertEquals("loves need the key that signs in", listOf(Need.LastFmPro), FeatureRules.missing(FeatureId.LAST_FM_LOVE, reading))
    }

    @Test
    fun `comments without a source are blocked and lyrics without one still show own files`() {
        val settings = AppSettings(playerCommentButtonEnabled = true, lyricsSource = LyricsSource.PREFER_ONLINE)
        val facts = FeatureFacts(settings)
        assertEquals(
            FeatureStatus.Blocked(listOf(Need.Source(SourceKind.COMMENTS))),
            FeatureRules.status(FeatureId.COMMENTS, facts),
        )
        assertEquals(
            FeatureStatus.Partly(listOf(Need.Source(SourceKind.LYRICS))),
            FeatureRules.status(FeatureId.ONLINE_LYRICS, facts),
        )
    }

    @Test
    fun `a custom provider counts as a source only while it is on`() {
        fun facts(enabled: Boolean) = FeatureFacts(
            AppSettings(
                customMetadataProviders = listOf(
                    CustomMetadataProvider(
                        id = "own",
                        name = "Own",
                        category = CustomProviderCategory.COMMENTS,
                        urlTemplate = "https://example.org",
                        enabled = enabled,
                    ),
                ),
            ),
        )
        assertTrue(facts(true).hasSource(SourceKind.COMMENTS))
        assertTrue(!facts(false).hasSource(SourceKind.COMMENTS))
        assertTrue(!facts(true).hasSource(SourceKind.LYRICS))
    }

    @Test
    fun `offline mode and bit-perfect pause what they stop`() {
        val offline = ready.copy(
            settings = ready.settings.copy(networking = ready.settings.networking.copy(offlineMode = true)),
        )
        assertEquals(FeatureStatus.Paused(FeatureId.OFFLINE_MODE), FeatureRules.status(FeatureId.YOUTUBE, offline))
        val direct = ready.copy(
            settings = ready.settings.copy(volumeNormalizationEnabled = true, skipSilence = true),
            bitPerfectActive = true,
        )
        assertEquals(FeatureStatus.Paused(FeatureId.BIT_PERFECT), FeatureRules.status(FeatureId.VOLUME_LEVELLING, direct))
        assertEquals(FeatureStatus.Paused(FeatureId.BIT_PERFECT), FeatureRules.status(FeatureId.SKIP_SILENCE, direct))
        assertEquals(FeatureStatus.Working, FeatureRules.status(FeatureId.YOUTUBE, direct))
    }

    @Test
    fun `switching YouTube on leads to a folder only while there is none`() {
        assertEquals(FeatureId.DOWNLOADS, FeatureRules.followUp(FeatureId.YOUTUBE, FeatureFacts(AppSettings())))
        assertEquals(null, FeatureRules.followUp(FeatureId.YOUTUBE, ready))
        assertEquals(null, FeatureRules.followUp(FeatureId.COMMENTS, FeatureFacts(AppSettings())))
    }

    @Test
    fun `downloads from Soulseek need an account and sharing, and a folder only if the chosen one broke`() {
        val settings = AppSettings(soulseekSearchEnabled = true, streamLikeDownloadSource = StreamLikeDownloadSource.SOULSEEK)
        val signedOut = FeatureFacts(settings)
        val signedIn = signedOut.copy(accounts = setOf(AccountService.SOULSEEK))
        val sharing = Need.Feature(FeatureId.SOULSEEK_SHARING)
        listOf(FeatureId.DOWNLOADS, FeatureId.LIKE_DOWNLOADS).forEach { id ->
            assertEquals(listOf(Need.SignIn(AccountService.SOULSEEK)), FeatureRules.missing(id, signedOut))
            assertEquals(emptyList<Need>(), FeatureRules.missing(id, signedIn))
            assertEquals(listOf(sharing), FeatureRules.missing(id, signedIn.copy(soulseekSharing = false)))
            assertEquals(
                listOf(Need.DownloadFolder(FolderState.NO_ACCESS)),
                FeatureRules.missing(id, signedIn.copy(folder = FolderState.NO_ACCESS)),
            )
        }
        assertEquals(null, FeatureRules.followUp(FeatureId.YOUTUBE, signedIn))
    }

    @Test
    fun `removing the last comment source is noticed and removing one of two is not`() {
        val two = AppSettings(
            playerCommentButtonEnabled = true,
            metadataEnricherOptions = setOf(MetadataEnricherOption.COMMENTS_LAST_FM, MetadataEnricherOption.COMMENTS_SOUNDCLOUD),
        )
        val one = two.copy(metadataEnricherOptions = setOf(MetadataEnricherOption.COMMENTS_LAST_FM))
        val none = two.copy(metadataEnricherOptions = emptySet())
        assertEquals(emptyList<FeatureId>(), FeatureRules.losesItsSource(two, one))
        assertEquals(listOf(FeatureId.COMMENTS), FeatureRules.losesItsSource(one, none))
    }
}
