package com.tanos.inami.remote.host

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemoteSharingSettings
import com.tanos.inami.remote.protocol.*
import java.net.URI
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class RemoteFolderTreeTest {
    private val secret = ByteArray(32) { it.toByte() }
    @Test fun nestedFoldersKeepDirectCountsAndStablePrivateIdentities() {
        val tree = RemoteFolderTree(secret)
        val a = RemoteFolderLocations.mediaStore("external_primary", "Music/Albums/Shared/")
        val b = RemoteFolderLocations.mediaStore("external_primary", "Podcasts/Shared/")
        val otherVolume = RemoteFolderLocations.mediaStore("card", "Music/Albums/Shared/")
        fun build(locations: List<RemoteFolderLocation>) = tree.builder().apply {
            locations.forEach(::add)
        }.build(4)
        val rows = build(listOf(a, a, b, otherVolume))
        assertEquals(rows, build(listOf(otherVolume, b, a, a)))
        assertEquals(2, rows.single { it.id == tree.folderId(a) }.songCount)
        assertNotEquals(tree.folderId(a), tree.folderId(b))
        assertNotEquals(tree.folderId(a), tree.folderId(otherVolume))
        assertEquals(tree.folderId(a), RemoteFolderTree(secret).folderId(a))
        assertNotEquals(tree.folderId(a), RemoteFolderTree(ByteArray(32) { 99 }).folderId(a))
        val leaf = rows.single { it.id == tree.folderId(a) }
        val parent = rows.single { it.id == leaf.parentId }
        assertEquals("Albums", parent.name); assertEquals(0, parent.songCount)
        assertEquals("Music", rows.single { it.id == parent.parentId }.name)
        assertTrue(rows.all { it.id.matches(Regex("[0-9a-f]{64}")) })
    }

    @Test fun decodedSafNamesAreNotDecodedTwiceAndStorageRootIsDistinct() {
        val uri = URI("content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2F100%2525%20live%2Fa.mp3")
        val decodedId = uri.path.substringAfter("/document/")
        val tree = RemoteFolderTree(secret)
        val location = RemoteFolderLocations.saf(uri.authority, decodedId)
        val rows = tree.builder().apply { add(location) }.build(1)
        assertEquals("100%25 live", rows.single { it.id == tree.folderId(location) }.name)
        assertNotEquals(tree.folderId(RemoteFolderLocations.mediaStore("primary", "")),
            tree.folderId(RemoteFolderLocations.mediaStore("primary", "Music/")))
    }

    @Test fun opaqueProvidersAndMalformedPathsHaveSafeFallbacks() {
        val tree = RemoteFolderTree(secret)
        val locations = listOf(RemoteFolderLocations.saf("provider", "opaque-123"),
            RemoteFolderLocations.mediaStore("card", "../private/"),
            RemoteFolderLocations.mediaStore("card", "/storage/private/"),
            RemoteFolderLocations.saf("com.android.providers.downloads.documents", "raw:/storage/emulated/0/Private/a.mp3"),
            RemoteFolderLocations.legacyMediaStore("/private/unrecognized/secret.mp3"))
        val rows = tree.builder().apply { locations.forEach(::add) }.build(1)
        assertTrue(rows.all { it.name == "Other music" && it.parentId == null })
        val legacy = RemoteFolderLocations.legacyMediaStore("/storage/emulated/0/Music/Album/a.mp3")
        assertEquals(tree.folderId(RemoteFolderLocations.mediaStore("external_primary", "Music/Album/")), tree.folderId(legacy))
    }

    @Test fun serializedFoldersAndSongReferencesNeverExposeLocations() {
        val tree = RemoteFolderTree(secret)
        val location = RemoteFolderLocations.saf("com.android.externalstorage.documents", "primary:Music/Private/a.mp3")
        val rows = tree.builder().apply { add(location) }.build(1)
        val access = RemoteHostTestFixtures.access(RemoteAccessLevel.LIBRARY_AND_PLAYLISTS,
            RemoteSharingSettings(sendMetadata = false, allowLookupIdentity = false))
        val json = RemoteProtocol.json.encodeToString(rows.map { RemoteRedactor.folder(it, access) }) +
            RemoteProtocol.json.encodeToString(RemoteRedactor.song(RemoteSongDto("1", folderId = tree.folderId(location)), access))
        listOf("/storage/", "content://", "primary:", "externalstorage", "Private", "a.mp3").forEach {
            assertFalse(it, json.contains(it))
        }
        assertTrue(rows.map { RemoteRedactor.folder(it, access) }.all { it.name == null })
        assertTrue(json.contains(tree.folderId(location)))
    }

    @Test fun foldersOnSeveralVolumesAreGroupedUnderNamedVolumeRoots() {
        val tree = RemoteFolderTree(ByteArray(32) { 7 })
        val internal = RemoteFolderLocations.mediaStore("external_primary", "Music/")
        val card = RemoteFolderLocations.mediaStore("1a2b-3c4d", "Music/")
        val single = tree.builder().apply { add(internal) }.build(1)
        assertEquals(listOf("Music"), single.map { it.name })
        assertNull(single.single().parentId)

        val both = tree.builder().apply { add(internal); add(card); add(RemoteFolderLocations.unknown()) }.build(1)
        val roots = both.filter { it.parentId == null }.associateBy { it.name }
        assertEquals(setOf("Internal storage", "SD card", "Other music"), roots.keys)
        val music = both.filter { it.name == "Music" }
        assertEquals(setOf(roots.getValue("Internal storage").id, roots.getValue("SD card").id), music.map { it.parentId }.toSet())
        // Folder IDs are the same with or without the volume level.
        assertEquals(tree.folderId(internal), music.single { it.parentId == roots.getValue("Internal storage").id }.id)
    }
}
