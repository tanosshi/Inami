package com.tanos.inami.remote.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Remote UI only talks to InamiSessionManager (FOCUS §128): no transport, credential, network
 * or address construction may appear in its sources.
 */
class RemoteUiSourceHygieneTest {
    @Test
    fun uiSourcesContainNoTransportOrAddressConstruction() {
        val directory = SOURCE_DIRECTORIES.map { File(it) }.firstOrNull { it.isDirectory }
            ?: throw AssertionError("Remote UI sources not found from ${File(".").absolutePath}")
        val sources = directory.listFiles { file -> file.extension == "kt" }.orEmpty()
        assertTrue("no UI sources", sources.isNotEmpty())
        sources.forEach { file ->
            val text = file.readText()
            FORBIDDEN.forEach { term ->
                assertTrue("${file.name} contains \"$term\"", term !in text)
            }
        }
    }

    private companion object {
        val SOURCE_DIRECTORIES = listOf(
            "src/commonMain/kotlin/com/tanos/inami/remote/ui",
            "shared/src/commonMain/kotlin/com/tanos/inami/remote/ui",
        )
        val FORBIDDEN = listOf(
            "http://", "https://", "ws://", "wss://", "okhttp", "OkHttp", "java.net", "Authorization",
            "Bearer", "RemoteTransport", "RemoteCredential", "RemoteSyncCoordinator(", "RemoteBackendContext(",
        )
    }
}
