package com.tanos.inami.remote.host

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.model.RemoteSharingSettings
import com.tanos.inami.remote.host.RemoteHostTestFixtures.access
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteRoutePermissionsTest {
    @Test
    fun everyFocusSection96RouteHasAPermissionEntry() {
        val designed = listOf(
            RemoteHttpMethod.GET to "/api/v1/bootstrap",
            RemoteHttpMethod.GET to "/api/v1/songs",
            RemoteHttpMethod.GET to "/api/v1/albums",
            RemoteHttpMethod.GET to "/api/v1/artists",
            RemoteHttpMethod.GET to "/api/v1/genres",
            RemoteHttpMethod.GET to "/api/v1/folders",
            RemoteHttpMethod.GET to "/api/v1/playlists",
            RemoteHttpMethod.GET to "/api/v1/history",
            RemoteHttpMethod.GET to "/api/v1/stats",
            RemoteHttpMethod.GET to "/api/v1/sync/changes",
            RemoteHttpMethod.GET to "/api/v1/lyrics/{songId}",
            RemoteHttpMethod.GET to "/api/v1/artwork/song/{id}",
            RemoteHttpMethod.GET to "/api/v1/artwork/album/{id}",
            RemoteHttpMethod.GET to "/api/v1/artwork/artist/{id}",
            RemoteHttpMethod.GET to "/api/v1/artwork/playlist/{id}",
            RemoteHttpMethod.POST to "/api/v1/player/play",
            RemoteHttpMethod.POST to "/api/v1/player/pause",
            RemoteHttpMethod.POST to "/api/v1/player/toggle",
            RemoteHttpMethod.POST to "/api/v1/player/next",
            RemoteHttpMethod.POST to "/api/v1/player/previous",
            RemoteHttpMethod.POST to "/api/v1/player/seek",
            RemoteHttpMethod.POST to "/api/v1/player/shuffle",
            RemoteHttpMethod.POST to "/api/v1/player/repeat",
            RemoteHttpMethod.POST to "/api/v1/player/play-item",
            RemoteHttpMethod.POST to "/api/v1/queue/add",
            RemoteHttpMethod.POST to "/api/v1/queue/play-next",
            RemoteHttpMethod.POST to "/api/v1/queue/remove",
            RemoteHttpMethod.POST to "/api/v1/queue/move",
            RemoteHttpMethod.POST to "/api/v1/playlists",
            RemoteHttpMethod.PATCH to "/api/v1/playlists/{playlistId}",
            RemoteHttpMethod.DELETE to "/api/v1/playlists/{playlistId}",
            RemoteHttpMethod.POST to "/api/v1/pairing",
        )
        designed.forEach { (method, path) -> assertNotNull("$method $path missing", RemoteRoute.find(method, path)) }
    }

    @Test
    fun routesAreUniqueVersionedAndCarryNoQuery() {
        val keys = RemoteRoute.entries.map { it.method to it.path }
        assertEquals(keys.size, keys.toSet().size)
        RemoteRoute.entries.forEach {
            assertTrue(it.path, it.path.startsWith("/api/v1/"))
            assertFalse(it.path, '?' in it.path)
        }
    }

    @Test
    fun onlyPairingIsPublicAndEveryMutationNeedsARight() {
        val publicRoutes = RemoteRoute.entries.filter { it.isPublic }.toSet()
        // Audio reads carry their own session capability instead of the bearer token (D2).
        assertEquals(setOf(RemoteRoute.PAIRING_START, RemoteRoute.PAIRING_STATUS, RemoteRoute.IDENTITY,
            RemoteRoute.AUDIO_SESSION_READ), publicRoutes)
        publicRoutes.forEach { assertTrue(it.required.isEmpty()) }

        RemoteRoute.entries
            .filter { !it.isPublic && it.method != RemoteHttpMethod.GET }
            .forEach { assertTrue("${it.name} mutates without a right", it.required.isNotEmpty()) }
    }

    @Test
    fun unauthenticatedClientsReachOnlyPairing() {
        assertTrue(RemoteRoutePermissions.isAllowed(RemoteRoute.PAIRING_START, access = null))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.BOOTSTRAP, access = null))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.PLAYER_PLAY, access = null))
    }

    @Test
    fun rightsGateRoutesPerAccessLevel() {
        val playbackOnly = access(RemoteAccessLevel.PLAYBACK_ONLY)
        assertTrue(RemoteRoutePermissions.isAllowed(RemoteRoute.BOOTSTRAP, playbackOnly))
        assertTrue(RemoteRoutePermissions.isAllowed(RemoteRoute.PLAYER_SEEK, playbackOnly))
        assertTrue(RemoteRoutePermissions.isAllowed(RemoteRoute.QUEUE_MOVE, playbackOnly))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.SONGS, playbackOnly))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.HISTORY, playbackOnly))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.PLAYLIST_CREATE, playbackOnly))

        val library = access(RemoteAccessLevel.LIBRARY)
        assertTrue(RemoteRoutePermissions.isAllowed(RemoteRoute.SONGS, library))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.PLAYLISTS, library))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.FAVORITE_SET, library))

        val full = access(RemoteAccessLevel.FULL_CONTROL)
        assertTrue(RemoteRoutePermissions.isAllowed(RemoteRoute.PLAYLIST_MOVE_ITEM, full))
        assertTrue(RemoteRoutePermissions.isAllowed(RemoteRoute.ARTWORK_PLAYLIST, full))
    }

    @Test
    fun hostInfoAndFileActionsNeedTheirOwnGrants() {
        val full = access(RemoteAccessLevel.FULL_CONTROL)
        assertTrue(RemoteRoutePermissions.isAllowed(RemoteRoute.PROVIDERS, full))
        // Dangerous rights are Custom-only (G08, G12).
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.DIAGNOSTICS, full))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.SONGS_RECYCLE, full))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.SONGS_RESTORE, full))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.PROVIDERS,
            access(RemoteAccessLevel.FULL_CONTROL, RemoteSharingSettings(sendMetadata = false))))

        val grants = setOf(RemotePermission.FILE_ACTIONS, RemotePermission.DIAGNOSTICS)
        val blind = access(RemoteAccessLevel.CUSTOM, customGrants = grants)
        assertTrue(RemoteRoutePermissions.isAllowed(RemoteRoute.DIAGNOSTICS, blind))
        // Recycling songs a device can't browse would act on songs it can't see.
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.SONGS_RECYCLE, blind))
        val custom = access(RemoteAccessLevel.CUSTOM, customGrants = grants + RemotePermission.LIBRARY_BROWSE)
        assertTrue(RemoteRoutePermissions.isAllowed(RemoteRoute.SONGS_RECYCLE, custom))
        assertTrue(RemoteRoutePermissions.isAllowed(RemoteRoute.SONGS_RESTORE, custom))
        // A host that can't do them never grants them.
        val limited = access(RemoteAccessLevel.CUSTOM, customGrants = grants + RemotePermission.LIBRARY_BROWSE,
            platform = RemoteHostTestFixtures.FULL_PLATFORM.copy(fileActions = false, diagnostics = false))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.DIAGNOSTICS, limited))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.SONGS_RECYCLE, limited))
    }

    @Test
    fun songInfoEditsAndHostDownloadsAreCustomOnly() {
        val full = access(RemoteAccessLevel.FULL_CONTROL)
        listOf(RemoteRoute.SONG_METADATA, RemoteRoute.DOWNLOADS, RemoteRoute.DOWNLOADS_START).forEach {
            assertFalse(it.name, RemoteRoutePermissions.isAllowed(it, full))
        }
        val custom = access(RemoteAccessLevel.CUSTOM, customGrants = setOf(RemotePermission.LIBRARY_BROWSE,
            RemotePermission.METADATA_EDIT, RemotePermission.DOWNLOADS))
        listOf(RemoteRoute.SONG_METADATA, RemoteRoute.DOWNLOADS, RemoteRoute.DOWNLOADS_START).forEach {
            assertTrue(it.name, RemoteRoutePermissions.isAllowed(it, custom))
        }
        // Download titles are song info: a host that doesn't share it doesn't list them.
        val unshared = access(RemoteAccessLevel.CUSTOM, RemoteSharingSettings(sendMetadata = false),
            customGrants = setOf(RemotePermission.LIBRARY_BROWSE, RemotePermission.DOWNLOADS))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.DOWNLOADS, unshared))
        assertTrue(RemoteRoutePermissions.isAllowed(RemoteRoute.DOWNLOADS_START, unshared))
        // Without browsing, a device can't name songs to change or download.
        val blind = access(RemoteAccessLevel.CUSTOM, customGrants = setOf(RemotePermission.METADATA_EDIT, RemotePermission.DOWNLOADS))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.SONG_METADATA, blind))
        assertFalse(RemoteRoutePermissions.isAllowed(RemoteRoute.DOWNLOADS_START, blind))
    }

    @Test
    fun libraryScopedRoutesRejectArbitraryIdsWithoutLibraryAccess() {
        val playbackOnly = access(RemoteAccessLevel.PLAYBACK_ONLY)
        assertFalse(RemoteRoutePermissions.canTarget(RemoteRoute.QUEUE_ADD, playbackOnly, targetIsVisible = false))
        assertTrue(RemoteRoutePermissions.canTarget(RemoteRoute.QUEUE_ADD, playbackOnly, targetIsVisible = true))
        assertTrue(RemoteRoutePermissions.canTarget(RemoteRoute.QUEUE_MOVE, playbackOnly, targetIsVisible = false))

        val library = access(RemoteAccessLevel.LIBRARY)
        assertTrue(RemoteRoutePermissions.canTarget(RemoteRoute.QUEUE_ADD, library, targetIsVisible = false))
    }
}
