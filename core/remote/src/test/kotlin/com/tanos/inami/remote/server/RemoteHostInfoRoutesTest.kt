package com.tanos.inami.remote.server

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.remote.host.RemoteHostFileActions
import com.tanos.inami.remote.host.RemoteHostProviderSource
import com.tanos.inami.remote.host.remoteProviders
import com.tanos.inami.remote.protocol.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.serialization.decodeFromString
import org.junit.Assert.*
import org.junit.Test

class RemoteHostInfoRoutesTest {
    private fun RemoteServerFixture.grant(vararg permissions: RemotePermission) =
        registry.changeAccess("pc", RemoteAccessLevel.CUSTOM, RemoteClientPermissions(permissions.toSet()))

    @Test fun diagnosticsAreCustomOnlyAndReportOnlyTheHostsOwnFailures() = testApplication {
        val fixture = RemoteServerFixture()
        application { installRemoteHost(fixture.server) }
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/diagnostics") { bearerAuth(fixture.token) }.status)

        fixture.grant(RemotePermission.LIBRARY_BROWSE, RemotePermission.DIAGNOSTICS)
        // A client's own mistake is not the host's problem.
        assertEquals(HttpStatusCode.BadRequest,
            client.post("/api/v1/pairing") { contentType(ContentType.Application.Json); setBody("{") }.status)
        val clean = RemoteProtocol.json.decodeFromString<RemoteDiagnosticsDto>(
            client.get("/api/v1/diagnostics") { bearerAuth(fixture.token) }.bodyAsText())
        assertEquals(INAMI_REMOTE_PROTOCOL_VERSION, clean.protocolVersion)
        assertEquals("test", clean.serverVersion)
        assertNull(clean.lastErrorCode)

        fixture.throwSongs = true
        assertEquals(HttpStatusCode.InternalServerError, client.get("/api/v1/songs") { bearerAuth(fixture.token) }.status)
        val wire = client.get("/api/v1/diagnostics") { bearerAuth(fixture.token) }.bodyAsText()
        val report = RemoteProtocol.json.decodeFromString<RemoteDiagnosticsDto>(wire)
        assertEquals(RemoteErrorCode.INTERNAL_ERROR, report.lastErrorCode)
        assertNotNull(report.lastErrorAtMs)
        listOf("/storage", "java.lang", fixture.token, "Phone", "PC").forEach { assertFalse(it, wire.contains(it)) }
    }

    @Test fun providersSayOnlyNamesKindsAndWhetherTheyAreOn() = testApplication {
        val fixture = RemoteServerFixture()
        val settings = AppSettings(
            streamingEnabled = true,
            soulseekUsername = "private-user",
            customMetadataProviders = listOf(CustomMetadataProvider(
                id = "custom-1", name = "My lyrics", category = CustomProviderCategory.LYRICS,
                urlTemplate = "https://private.example/api?key=SECRET-KEY&q={title}",
                headers = mapOf("Authorization" to "Bearer SECRET-HEADER"),
            )),
        )
        fixture.providerSource = RemoteHostProviderSource { settings.remoteProviders() }
        application { installRemoteHost(fixture.server) }

        val response = client.get("/api/v1/providers") { bearerAuth(fixture.token) }
        assertEquals(HttpStatusCode.OK, response.status)
        val wire = response.bodyAsText()
        val providers = RemoteProtocol.json.decodeFromString<List<RemoteProviderDto>>(wire)
        assertTrue(RemoteProviderDto("YouTube", RemoteProviderKind.STREAMING, true) in providers)
        assertTrue(RemoteProviderDto("My lyrics", RemoteProviderKind.METADATA, true) in providers)
        listOf("private.example", "SECRET", "Bearer", "private-user", "custom-1").forEach { assertFalse(it, wire.contains(it)) }

        fixture.sharing.value = fixture.sharing.value.copy(sendMetadata = false)
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/providers") { bearerAuth(fixture.token) }.status)
    }

    @Test fun fileActionsNeedTheirGrantAndLibraryAccess() = testApplication {
        val fixture = RemoteServerFixture()
        val recycled = mutableListOf<List<String>>()
        fixture.fileActionsSource = object : RemoteHostFileActions {
            override suspend fun recycle(songIds: List<String>) = songIds.filter { it == "1" }.also { recycled += songIds }
            override suspend fun restore(songIds: List<String>) = songIds
        }
        application { installRemoteHost(fixture.server) }
        suspend fun recycle(body: String) = client.post("/api/v1/songs/recycle") {
            bearerAuth(fixture.token)
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        // Full control never includes file actions; they are granted one device at a time.
        fixture.registry.changeAccess("pc", RemoteAccessLevel.FULL_CONTROL,
            RemoteClientPermissions(com.tanos.inami.remote.host.RemoteAccessPolicy.permissionsFor(RemoteAccessLevel.FULL_CONTROL)))
        assertEquals(HttpStatusCode.Forbidden, recycle("""{"songIds":["1"]}""").status)
        fixture.grant(RemotePermission.FILE_ACTIONS)
        assertEquals(HttpStatusCode.Forbidden, recycle("""{"songIds":["1"]}""").status)
        assertTrue(recycled.isEmpty())

        fixture.grant(RemotePermission.FILE_ACTIONS, RemotePermission.LIBRARY_BROWSE)
        assertEquals(HttpStatusCode.BadRequest, recycle("""{"songIds":[]}""").status)
        val done = recycle("""{"songIds":["1","2","1"]}""")
        assertEquals(HttpStatusCode.OK, done.status)
        assertEquals(RemoteFileActionResult(listOf("1")), RemoteProtocol.json.decodeFromString<RemoteFileActionResult>(done.bodyAsText()))
        assertEquals(listOf(listOf("1", "2")), recycled)

        val restored = client.post("/api/v1/songs/restore") {
            bearerAuth(fixture.token)
            contentType(ContentType.Application.Json)
            setBody("""{"songIds":["1"]}""")
        }
        assertEquals(HttpStatusCode.OK, restored.status)

        // A host without file actions refuses them even for a granted device.
        fixture.fileActionsSource = null
        assertEquals(HttpStatusCode.Forbidden, recycle("""{"songIds":["1"]}""").status)
    }
    @Test fun songInfoEditsGoToTheHostsTagWriterAndReturnTheRedactedSong() = testApplication {
        val fixture = RemoteServerFixture()
        val edits = mutableListOf<Pair<String, RemoteMetadataEditRequest>>()
        var outcome = RemoteMetadataEditOutcome.SAVED
        fixture.metadataEditorSource = com.tanos.inami.remote.host.RemoteHostMetadataEditor { id, request ->
            edits += id to request
            outcome
        }
        application { installRemoteHost(fixture.server) }
        suspend fun edit(body: String) = client.patch("/api/v1/songs/1/metadata") {
            bearerAuth(fixture.token)
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        assertEquals(HttpStatusCode.Forbidden, edit("""{"title":"New"}""").status)
        fixture.grant(RemotePermission.LIBRARY_BROWSE, RemotePermission.METADATA_EDIT)
        assertEquals(HttpStatusCode.BadRequest, edit("{}").status)
        assertEquals(HttpStatusCode.BadRequest, edit("""{"year":0}""").status)
        assertTrue(edits.isEmpty())

        val saved = RemoteProtocol.json.decodeFromString<RemoteMetadataEditResult>(edit("""{"title":"New","year":1999}""").bodyAsText())
        assertEquals(RemoteMetadataEditOutcome.SAVED, saved.outcome)
        assertEquals("1", saved.song?.id)
        assertEquals(listOf("1" to RemoteMetadataEditRequest(title = "New", year = 1999)), edits)

        outcome = RemoteMetadataEditOutcome.NEEDS_HOST_ACCESS
        val refused = RemoteProtocol.json.decodeFromString<RemoteMetadataEditResult>(edit("""{"title":"New"}""").bodyAsText())
        assertEquals(RemoteMetadataEditResult(RemoteMetadataEditOutcome.NEEDS_HOST_ACCESS), refused)

        // A host without a tag writer refuses edits even for a granted device.
        fixture.metadataEditorSource = null
        assertEquals(HttpStatusCode.Forbidden, edit("""{"title":"New"}""").status)
    }

    @Test fun downloadsRunOnTheHostAndShowOnlyTitlesAndProgress() = testApplication {
        val fixture = RemoteServerFixture()
        val started = mutableListOf<List<String>>()
        fixture.downloadsSource = object : com.tanos.inami.remote.host.RemoteHostDownloads {
            override suspend fun downloads() = listOf(RemoteDownloadDto("d1", "Second", RemoteDownloadStatus.RUNNING, 0.5f))
            override suspend fun download(songIds: List<String>) = RemoteDownloadStartResult(songIds.take(1)).also { started += songIds }
        }
        application { installRemoteHost(fixture.server) }
        suspend fun start(body: String) = client.post("/api/v1/downloads") {
            bearerAuth(fixture.token)
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/downloads") { bearerAuth(fixture.token) }.status)
        assertEquals(HttpStatusCode.Forbidden, start("""{"songIds":["2"]}""").status)
        fixture.grant(RemotePermission.LIBRARY_BROWSE, RemotePermission.DOWNLOADS)

        val list = RemoteProtocol.json.decodeFromString<RemoteDownloadsDto>(
            client.get("/api/v1/downloads") { bearerAuth(fixture.token) }.bodyAsText())
        assertEquals(listOf(RemoteDownloadDto("d1", "Second", RemoteDownloadStatus.RUNNING, 0.5f)), list.items)
        val result = RemoteProtocol.json.decodeFromString<RemoteDownloadStartResult>(start("""{"songIds":["2","2","1"]}""").bodyAsText())
        assertEquals(listOf("2"), result.songIds)
        assertEquals(listOf(listOf("2", "1")), started)

        // Titles are song info: a host that stops sharing it stops listing them.
        fixture.sharing.value = fixture.sharing.value.copy(sendMetadata = false)
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/v1/downloads") { bearerAuth(fixture.token) }.status)
    }
}
