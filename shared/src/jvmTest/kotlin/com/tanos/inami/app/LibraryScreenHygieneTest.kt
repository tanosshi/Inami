package com.tanos.inami.app

import com.tanos.inami.feature.library.browse.folderLabel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Library screens serve every backend through MusicRepository (D11, G01): no screen may reach for the
 * Remote repository type or keep a separate, reduced Remote screen.
 */
class LibraryScreenHygieneTest {
    @Test fun screensNeverDependOnTheRemoteRepositoryType() {
        val roots = listOf("app", "feature").map { package_ ->
            SOURCE_ROOTS.map { File(it, package_) }.firstOrNull(File::isDirectory)
                ?: throw AssertionError("$package_ sources not found from ${File(".").absolutePath}")
        }
        val sources = roots.flatMap { root -> root.walkTopDown().filter { it.extension == "kt" }.toList() }
        assertTrue("no screen sources", sources.size > 10)
        sources.forEach { file ->
            val text = file.readText()
            FORBIDDEN.forEach { term -> assertTrue("${file.name} contains \"$term\"", term !in text) }
        }
        assertTrue(sources.none { it.name == "InamiPagedTracksContent.kt" || it.name == "RemoteFolderBrowserContent.kt" })
    }

    @Test fun foldersWithoutANameStillShowALabel() {
        assertEquals("Folder", folderLabel(null))
        assertEquals("Folder", folderLabel("  "))
        assertEquals("Rock", folderLabel("Rock"))
    }

    private companion object {
        val SOURCE_ROOTS = listOf("src/commonMain/kotlin/com/tanos/inami", "shared/src/commonMain/kotlin/com/tanos/inami")
        val FORBIDDEN = listOf("RemoteMusicRepository", "remoteMusic")
    }
}
