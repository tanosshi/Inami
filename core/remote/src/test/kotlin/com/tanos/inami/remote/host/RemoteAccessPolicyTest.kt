package com.tanos.inami.remote.host

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.model.RemoteSharingSettings
import com.tanos.inami.remote.host.RemoteHostTestFixtures.FULL_PLATFORM
import com.tanos.inami.remote.host.RemoteHostTestFixtures.access
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteEventTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteAccessPolicyTest {
    private val dangerousRights = setOf(
        RemoteRight.EDIT_METADATA,
        RemoteRight.FILE_ACTIONS,
        RemoteRight.DOWNLOADS,
        RemoteRight.DIAGNOSTICS,
        RemoteRight.CHANGE_SETTINGS,
    )

    @Test
    fun levelsMapToFocusSection61PermissionSets() {
        val playback = setOf(RemotePermission.PLAYBACK_CONTROL, RemotePermission.QUEUE_EDIT)
        val library = playback + setOf(RemotePermission.LIBRARY_BROWSE, RemotePermission.LISTENING_HISTORY)
        val libraryAndPlaylists = library + setOf(RemotePermission.PLAYLIST_EDIT, RemotePermission.FAVOURITES_EDIT)

        assertEquals(playback, RemoteAccessPolicy.permissionsFor(RemoteAccessLevel.PLAYBACK_ONLY))
        assertEquals(library, RemoteAccessPolicy.permissionsFor(RemoteAccessLevel.LIBRARY))
        assertEquals(libraryAndPlaylists, RemoteAccessPolicy.permissionsFor(RemoteAccessLevel.LIBRARY_AND_PLAYLISTS))
        // Full access also streams host songs (Q2); saving them stays a Custom grant.
        assertEquals(libraryAndPlaylists + RemotePermission.AUDIO_STREAM, RemoteAccessPolicy.permissionsFor(RemoteAccessLevel.FULL_CONTROL))
    }

    @Test
    fun predefinedLevelsNeverGrantDangerousPermissionsEvenWhenCustomGrantsArePassed() {
        val predefined = RemoteAccessLevel.entries - RemoteAccessLevel.CUSTOM
        for (level in predefined) {
            val permissions = RemoteAccessPolicy.permissionsFor(level, RemoteAccessPolicy.DANGEROUS_PERMISSIONS)
            assertTrue("$level leaked dangerous permissions", permissions.none { it in RemoteAccessPolicy.DANGEROUS_PERMISSIONS })

            val rights = access(level, customGrants = RemoteAccessPolicy.DANGEROUS_PERMISSIONS).rights
            assertTrue("$level leaked dangerous rights", rights.none { it in dangerousRights })
        }
    }

    @Test
    fun customGrantsCanEnableDangerousPermissionsIncludingSavingAudio() {
        val grants = setOf(RemotePermission.PLAYBACK_CONTROL, RemotePermission.METADATA_EDIT, RemotePermission.AUDIO_DOWNLOAD)
        assertEquals(grants, RemoteAccessPolicy.permissionsFor(RemoteAccessLevel.CUSTOM, grants))
        val resolved = access(RemoteAccessLevel.CUSTOM, customGrants = grants)
        assertTrue(resolved.allows(RemoteRight.EDIT_METADATA))
        assertTrue(RemotePermission.AUDIO_DOWNLOAD in resolved.permissions)
        assertTrue(RemotePermission.AUDIO_DOWNLOAD in RemoteAccessPolicy.DANGEROUS_PERMISSIONS)
        assertFalse(RemotePermission.AUDIO_STREAM in RemoteAccessPolicy.DANGEROUS_PERMISSIONS)
    }

    @Test
    fun playbackOnlyControlsPlaybackAndQueueButCannotBrowse() {
        val rights = access(RemoteAccessLevel.PLAYBACK_ONLY).rights
        assertTrue(rights.containsAll(setOf(RemoteRight.READ_PLAYBACK, RemoteRight.CONTROL_PLAYBACK, RemoteRight.EDIT_QUEUE)))
        assertFalse(RemoteRight.BROWSE_LIBRARY in rights)
        assertFalse(RemoteRight.BROWSE_PLAYLISTS in rights)
        assertFalse(RemoteRight.READ_HISTORY in rights)
        assertFalse(RemoteRight.READ_PLAY_STATS in rights)
    }

    @Test
    fun libraryLevelBrowsesLibraryAndHistoryButNotPlaylists() {
        val rights = access(RemoteAccessLevel.LIBRARY).rights
        assertTrue(rights.containsAll(setOf(RemoteRight.BROWSE_LIBRARY, RemoteRight.READ_HISTORY, RemoteRight.READ_PLAY_STATS)))
        assertFalse(RemoteRight.BROWSE_PLAYLISTS in rights)
        assertFalse(RemoteRight.EDIT_PLAYLISTS in rights)
        assertFalse(RemoteRight.EDIT_FAVOURITES in rights)
    }

    @Test
    fun libraryAndPlaylistsAddsPlaylistAndFavouriteEditing() {
        val resolved = access(RemoteAccessLevel.LIBRARY_AND_PLAYLISTS)
        assertTrue(
            resolved.rights.containsAll(
                setOf(RemoteRight.BROWSE_PLAYLISTS, RemoteRight.EDIT_PLAYLISTS, RemoteRight.EDIT_FAVOURITES),
            ),
        )
        assertTrue(resolved.capabilities.playlistEditing)
        assertTrue(resolved.capabilities.favoritesEditing)
        assertFalse(resolved.capabilities.metadataEditing)
        assertFalse(resolved.capabilities.downloads)
        assertFalse(resolved.capabilities.fileActions)
        assertFalse(resolved.capabilities.diagnostics)
    }

    @Test
    fun hostSharingSettingsRestrictEveryLevel() {
        val noLibrary = access(RemoteAccessLevel.FULL_CONTROL, RemoteSharingSettings(fullLibraryAccess = false))
        assertFalse(noLibrary.allows(RemoteRight.BROWSE_LIBRARY))
        assertFalse(RemotePermission.LIBRARY_BROWSE in noLibrary.permissions)

        val noPlaylists = access(RemoteAccessLevel.FULL_CONTROL, RemoteSharingSettings(playlistAccess = false))
        assertFalse(noPlaylists.allows(RemoteRight.BROWSE_PLAYLISTS))
        assertFalse(noPlaylists.allows(RemoteRight.EDIT_PLAYLISTS))

        val statsOnly = access(
            RemoteAccessLevel.LIBRARY,
            RemoteSharingSettings(sendListeningHistory = false, sendPlayStatistics = true),
        )
        assertFalse(statsOnly.allows(RemoteRight.READ_HISTORY))
        assertTrue(statsOnly.allows(RemoteRight.READ_PLAY_STATS))

        val noContent = access(
            RemoteAccessLevel.FULL_CONTROL,
            RemoteSharingSettings(sendMetadata = false, allowLookupIdentity = false, sendArtwork = false, sendLyrics = false),
        )
        assertFalse(noContent.allows(RemoteRight.READ_METADATA))
        assertFalse(noContent.allows(RemoteRight.READ_LOOKUP_IDENTITY))
        assertFalse(noContent.allows(RemoteRight.READ_ARTWORK))
        assertFalse(noContent.allows(RemoteRight.READ_LYRICS))
        assertFalse(noContent.capabilities.metadata)

        // G09: browsing stays, but nothing can play, pause, seek or change the queue.
        val noControl = access(RemoteAccessLevel.FULL_CONTROL, RemoteSharingSettings(allowPlaybackControl = false))
        assertFalse(noControl.allows(RemoteRight.CONTROL_PLAYBACK))
        assertFalse(noControl.allows(RemoteRight.READ_PLAYBACK))
        assertFalse(noControl.allows(RemoteRight.EDIT_QUEUE))
        assertTrue(noControl.allows(RemoteRight.BROWSE_LIBRARY))
        assertFalse(noControl.capabilities.playback)
    }

    @Test
    fun platformCapabilitiesLimitRights() {
        val grants = setOf(RemotePermission.PLAYBACK_CONTROL, RemotePermission.METADATA_EDIT, RemotePermission.DOWNLOADS)
        val limited = access(
            RemoteAccessLevel.CUSTOM,
            customGrants = grants,
            platform = FULL_PLATFORM.copy(metadataEditing = false, downloads = false, volume = false),
        )
        assertFalse(limited.allows(RemoteRight.EDIT_METADATA))
        assertFalse(limited.allows(RemoteRight.DOWNLOADS))
        assertFalse(limited.capabilities.volume)
        assertTrue(access(RemoteAccessLevel.PLAYBACK_ONLY).capabilities.volume)
    }

    @Test
    fun remoteSafeSettingsChangesAreNeverGrantedYet() {
        val resolved = access(RemoteAccessLevel.CUSTOM, customGrants = setOf(RemotePermission.SETTINGS_CHANGE))
        assertFalse(resolved.allows(RemoteRight.CHANGE_SETTINGS))
    }

    @Test
    fun customLibraryBrowsingIncludesPlaylistBrowsing() {
        val resolved = access(RemoteAccessLevel.CUSTOM, customGrants = setOf(RemotePermission.LIBRARY_BROWSE))
        assertTrue(resolved.allows(RemoteRight.BROWSE_PLAYLISTS))
        assertFalse(resolved.allows(RemoteRight.EDIT_PLAYLISTS))
        assertFalse(resolved.allows(RemoteRight.CONTROL_PLAYBACK))
    }

    @Test
    fun entitiesMapToTheRightThatGuardsThem() {
        assertEquals(RemoteRight.BROWSE_LIBRARY, RemoteAccessPolicy.rightFor(RemoteEntityType.SONG))
        assertEquals(RemoteRight.BROWSE_LIBRARY, RemoteAccessPolicy.rightFor(RemoteEntityType.FOLDER))
        assertEquals(RemoteRight.BROWSE_PLAYLISTS, RemoteAccessPolicy.rightFor(RemoteEntityType.PLAYLIST_ITEM))
        assertEquals(RemoteRight.READ_HISTORY, RemoteAccessPolicy.rightFor(RemoteEntityType.HISTORY))
        assertEquals(RemoteRight.READ_PLAY_STATS, RemoteAccessPolicy.rightFor(RemoteEntityType.STATS))
    }

    @Test
    fun currentSongAndTargetedEventsAreScoped() {
        val playbackOnly = access(RemoteAccessLevel.PLAYBACK_ONLY)
        assertTrue(RemoteAccessPolicy.canReceiveEvent(playbackOnly, RemoteEventTypes.LYRICS_CURRENT_LINE))
        assertTrue(RemoteAccessPolicy.canReceiveEvent(playbackOnly, RemoteEventTypes.THEME_CHANGED))
        assertFalse(RemoteAccessPolicy.canReceiveEvent(playbackOnly, RemoteEventTypes.LYRICS_CHANGED))
        assertFalse(RemoteAccessPolicy.canReceiveEvent(playbackOnly, RemoteEventTypes.ARTWORK_CHANGED, targetIsVisible = false))
        assertTrue(RemoteAccessPolicy.canReceiveEvent(playbackOnly, RemoteEventTypes.ARTWORK_CHANGED, targetIsVisible = true))

        assertTrue(RemoteAccessPolicy.canReceiveEvent(access(RemoteAccessLevel.LIBRARY), RemoteEventTypes.LYRICS_CHANGED))

        val libraryWithoutPlayback = access(RemoteAccessLevel.CUSTOM, customGrants = setOf(RemotePermission.LIBRARY_BROWSE))
        assertFalse(RemoteAccessPolicy.canReceiveEvent(libraryWithoutPlayback, RemoteEventTypes.LYRICS_CURRENT_LINE))
        assertFalse(RemoteAccessPolicy.canReceiveEvent(libraryWithoutPlayback, RemoteEventTypes.THEME_CHANGED))
        assertTrue(RemoteAccessPolicy.canReceiveEvent(libraryWithoutPlayback, RemoteEventTypes.LYRICS_CHANGED))

        val lyricsOff = access(RemoteAccessLevel.FULL_CONTROL, RemoteSharingSettings(sendLyrics = false))
        assertFalse(RemoteAccessPolicy.canReceiveEvent(lyricsOff, RemoteEventTypes.LYRICS_CURRENT_LINE, targetIsVisible = true))
        assertFalse(RemoteAccessPolicy.canReceiveEvent(lyricsOff, RemoteEventTypes.LYRICS_CHANGED, targetIsVisible = true))
    }

    @Test
    fun eventsAreFilteredByRightsAndUnknownTypesAreDropped() {
        val playbackOnly = access(RemoteAccessLevel.PLAYBACK_ONLY)
        assertTrue(RemoteAccessPolicy.canReceiveEvent(playbackOnly, RemoteEventTypes.PLAYBACK_POSITION))
        assertTrue(RemoteAccessPolicy.canReceiveEvent(playbackOnly, RemoteEventTypes.QUEUE_CHANGED))
        assertTrue(RemoteAccessPolicy.canReceiveEvent(playbackOnly, RemoteEventTypes.AUTH_REVOKED))
        assertTrue(RemoteAccessPolicy.canReceiveEvent(playbackOnly, RemoteEventTypes.PERMISSIONS_CHANGED))
        assertFalse(RemoteAccessPolicy.canReceiveEvent(playbackOnly, RemoteEventTypes.LIBRARY_REVISION))
        assertFalse(RemoteAccessPolicy.canReceiveEvent(playbackOnly, RemoteEventTypes.PLAYLIST_CHANGED))
        assertFalse(RemoteAccessPolicy.canReceiveEvent(playbackOnly, RemoteEventTypes.HISTORY_CHANGED))
        assertFalse(RemoteAccessPolicy.canReceiveEvent(playbackOnly, "future.event"))

        val library = access(RemoteAccessLevel.LIBRARY)
        assertTrue(RemoteAccessPolicy.canReceiveEvent(library, RemoteEventTypes.LIBRARY_REVISION))
        assertFalse(RemoteAccessPolicy.canReceiveEvent(library, RemoteEventTypes.PLAYLIST_CHANGED))
    }
}
