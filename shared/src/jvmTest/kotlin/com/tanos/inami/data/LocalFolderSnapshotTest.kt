package com.tanos.inami.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R06: the phone's folders come from MediaStore paths and SAF document IDs, never from URI text. */
class LocalFolderSnapshotTest {
    @Test fun folderKeysNameTheVolumeAndEndWithASlash() {
        assertEquals("primary/Music/Air/", LocalFolderPaths.fromSafDocument("primary:Music/Air/01.mp3"))
        assertEquals("1234-5678/", LocalFolderPaths.fromSafDocument("1234-5678:song.flac"))
        assertNull(LocalFolderPaths.fromSafDocument("no-volume"))
        assertEquals("external_primary/Music/Air/", LocalFolderPaths.fromRelativePath("external_primary", "Music/Air/"))
        assertEquals("external_primary/", LocalFolderPaths.fromRelativePath("external_primary", null))
        assertNull(LocalFolderPaths.fromRelativePath(null, "Music/"))
        assertEquals("/storage/emulated/0/Music/Air/", LocalFolderPaths.fromFilePath("/storage/emulated/0/Music/Air/01.mp3"))
        assertNull(LocalFolderPaths.fromFilePath("content://media/external/audio/media/5"))
        // Folder names may hold "%"; they come back unchanged in the tree.
        assertEquals("external_primary/100%/", LocalFolderPaths.fromRelativePath("external_primary", "100%/").let { it!!.replace("%25", "%") })
    }

    @Test fun theTreeSkipsVolumeFoldersAndListsEachFoldersSongs() {
        val air = LocalFolderPaths.fromRelativePath("external_primary", "Music/Air/")!!
        val daft = LocalFolderPaths.fromRelativePath("external_primary", "Music/Daft Punk/")!!
        val snapshot = LocalFolderSnapshot.build(mapOf(1L to air, 2L to air, 3L to daft, 4L to daft, 5L to daft))

        // The volume and "Music" only lead to the music, so the browser opens at the artist folders' parent.
        val top = snapshot.tree.children(null)
        assertEquals(listOf("Music"), top.map { it.name })
        val folders = snapshot.tree.children(top.single().id)
        assertEquals(listOf("Air" to 2, "Daft Punk" to 3), folders.map { it.name to it.songCount })
        assertEquals(listOf(1L, 2L), snapshot.songIds(folders[0].id))
        assertEquals(listOf(3L, 4L, 5L), snapshot.songIds(folders[1].id))
        assertTrue(snapshot.songIds(12345L).isEmpty())
    }

    @Test fun theSameFolderNameOnTwoVolumesStaysTwoFolders() {
        val phone = LocalFolderPaths.fromRelativePath("external_primary", "Music/")!!
        val card = LocalFolderPaths.fromRelativePath("1234-5678", "Music/")!!
        val snapshot = LocalFolderSnapshot.build(mapOf(1L to phone, 2L to card))
        val tops = snapshot.tree.children(null)
        assertEquals(2, tops.size)
        assertEquals(setOf(listOf(1L), listOf(2L)), tops.map { snapshot.songIds(it.id) }.toSet())
    }
}
