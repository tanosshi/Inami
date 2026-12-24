package com.tanos.inami.data.impl

import com.tanos.inami.data.impl.AppUpdateRepositoryImpl.Companion.fileFor
import com.tanos.inami.data.impl.AppUpdateRepositoryImpl.GitHubFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUpdateFileTest {
    private val files = listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64", "universal").map(::apk)

    private fun apk(abi: String) = GitHubFile("app-full-$abi-release.apk", "https://example.org/$abi", size = 1)

    private fun pick(vararg abis: String, from: List<GitHubFile> = files) = fileFor(abis.toList(), from)?.url?.substringAfterLast('/')

    @Test
    fun `each processor gets its own file`() {
        assertEquals("arm64-v8a", pick("arm64-v8a", "armeabi-v7a", "armeabi"))
        assertEquals("armeabi-v7a", pick("armeabi-v7a", "armeabi"))
        assertEquals("x86_64", pick("x86_64", "arm64-v8a", "x86"))
        assertEquals("x86", pick("x86"))
    }

    @Test
    fun `an unknown processor gets the file for all, and a release without files gets none`() {
        assertEquals("universal", pick("riscv64"))
        assertNull(pick("arm64-v8a", from = listOf(GitHubFile("notes-arm64-v8a-list.txt", "https://example.org/notes"))))
    }
}
