package com.tanos.inami.remote.server.routes

import com.tanos.inami.remote.audio.RemoteAudioRange
import com.tanos.inami.remote.audio.RemoteAudioRangeParser
import com.tanos.inami.remote.audio.RemoteAudioSessionAccess
import com.tanos.inami.remote.audio.RemoteAudioSessionManager
import com.tanos.inami.remote.host.RemoteHostAudioBackend
import com.tanos.inami.remote.host.RemoteRight
import com.tanos.inami.remote.host.RemoteRoute
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.RemoteHostServer
import com.tanos.inami.remote.server.RemoteRateLimiter
import com.tanos.inami.remote.server.RemoteServerException
import com.tanos.inami.remote.server.respondRemote
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

internal fun remoteAudioRight(mode: RemoteAudioMode): RemoteRight = when (mode) {
    RemoteAudioMode.STREAM -> RemoteRight.STREAM_AUDIO
    RemoteAudioMode.SAVE -> RemoteRight.SAVE_AUDIO
}

internal fun RemoteAudioMode.right(): RemoteRight = remoteAudioRight(this)

private fun denied(mode: RemoteAudioMode) = RemoteServerException(RemoteErrorCode.PERMISSION_DENIED,
    right = if (mode == RemoteAudioMode.STREAM) "stream" else "save")

/**
 * Audio sessions (D2) and play reports (D8). Creating a session needs the bearer token and the right for
 * its mode; reading it needs only the unguessable session ID, which is re-checked against the client's
 * current access on every request and between chunks, so a revoke or a narrowed permission ends it.
 */
internal fun Route.installRemoteAudio(server: RemoteHostServer, handler: RemoteHostCommandHandler) {
    post(RemoteRoute.AUDIO_SESSIONS.path) {
        val access = server.authorize(call, RemoteRoute.AUDIO_SESSIONS)
        val request = server.body<RemoteAudioSessionRequest>(call)
        if (!access.allows(request.mode.right())) throw denied(request.mode)
        handler.checkTarget(RemoteRoute.AUDIO_SESSIONS, access, RemoteEntityType.SONG, request.songId)
        val client = server.client(call).client.id
        server.limits.take(RemoteRateLimiter.Limit.AUDIO_SESSION, client)
        val audio = (server.backend as? RemoteHostAudioBackend)?.audio
            ?: throw RemoteServerException(RemoteErrorCode.AUDIO_SOURCE_UNAVAILABLE)
        val file = audio.open(request.songId) ?: throw RemoteServerException(RemoteErrorCode.AUDIO_SOURCE_UNAVAILABLE)
        // Access may have changed while the file was opened.
        if (!server.authorize(call, RemoteRoute.AUDIO_SESSIONS).allows(request.mode.right())) throw denied(request.mode)
        val session = server.audioSessions.create(client, request.songId, file.audioRevision, request.mode)
        call.respondRemote(RemoteAudioSessionDto(session.id, request.songId, request.mode, file.mimeType, file.sizeBytes,
            file.audioRevision, seekable = true, expiresAtMs = server.audioSessions.expiresAtMs(session)))
    }
    get(RemoteRoute.AUDIO_SESSION_READ.path) { serveAudio(server, call, head = false) }
    head(RemoteRoute.AUDIO_SESSION_READ.path) { serveAudio(server, call, head = true) }

    post(RemoteRoute.PLAY_REPORTS.path) {
        server.authorize(call, RemoteRoute.PLAY_REPORTS)
        val report = server.body<RemotePlayReport>(call)
        val client = server.client(call).client.id
        server.limits.take(RemoteRateLimiter.Limit.PLAY_REPORT, client)
        if (!server.playReports.firstTime(client, report.eventId)) {
            call.respondRemote(RemotePlayReportResult(accepted = true, duplicate = true))
            return@post
        }
        val audio = (server.backend as? RemoteHostAudioBackend)?.audio
            ?: throw RemoteServerException(RemoteErrorCode.ITEM_UNAVAILABLE)
        val stored = audio.recordPlay(report.songId, report.startedAtMs, report.playedMs, report.completed)
        if (!stored) server.playReports.forget(client, report.eventId)
        call.respondRemote(RemotePlayReportResult(accepted = stored))
    }
}

private suspend fun serveAudio(server: RemoteHostServer, call: ApplicationCall, head: Boolean) {
    server.enforceLan(call)
    val sessionId = call.parameters["sessionId"].orEmpty()
    if (!RemoteAudioSessionManager.isSessionId(sessionId)) throw RemoteServerException(RemoteErrorCode.AUTH_REQUIRED)
    val session = when (val access = server.audioSessions.authorize(sessionId)) {
        is RemoteAudioSessionAccess.Granted -> access.session
        RemoteAudioSessionAccess.Expired, RemoteAudioSessionAccess.NotFound -> throw RemoteServerException(RemoteErrorCode.AUTH_REQUIRED)
    }
    if (!server.clientMay(session.clientId, session.mode.right())) {
        server.audioSessions.revoke(sessionId)
        throw denied(session.mode)
    }
    val audio = (server.backend as? RemoteHostAudioBackend)?.audio
        ?: throw RemoteServerException(RemoteErrorCode.AUDIO_SOURCE_UNAVAILABLE)
    val file = audio.open(session.songId) ?: throw RemoteServerException(RemoteErrorCode.AUDIO_SOURCE_UNAVAILABLE)
    val range = RemoteAudioRangeParser.parse(call.request.headers[HttpHeaders.Range], file.sizeBytes)
    val contentType = ContentType.parse(file.mimeType)
    val headers = headersOf(
        HttpHeaders.AcceptRanges to listOf("bytes"),
        HttpHeaders.ETag to listOf("\"${file.audioRevision}\""),
        HttpHeaders.CacheControl to listOf("private, no-store"),
    )
    val status = when (range) {
        is RemoteAudioRange.Full -> HttpStatusCode.OK
        is RemoteAudioRange.Partial -> HttpStatusCode.PartialContent
        is RemoteAudioRange.Unsatisfiable -> HttpStatusCode.RequestedRangeNotSatisfiable
    }
    val contentRange = when (range) {
        is RemoteAudioRange.Partial -> range.contentRangeHeader
        is RemoteAudioRange.Unsatisfiable -> range.contentRangeHeader
        is RemoteAudioRange.Full -> null
    }
    val allHeaders = if (contentRange == null) headers else headersOf(*headers.entries().map { it.key to it.value }.toTypedArray(),
        HttpHeaders.ContentRange to listOf(contentRange))
    if (head || range is RemoteAudioRange.Unsatisfiable) {
        call.respond(object : OutgoingContent.NoContent() {
            override val status = status
            override val contentType = contentType
            override val contentLength = range.contentLength
            override val headers = allHeaders
        })
        return
    }
    val job = currentCoroutineContext()[Job] ?: throw RemoteServerException(RemoteErrorCode.INTERNAL_ERROR)
    if (!server.audioTransfers.acquire(session.mode, job, session.id, session.clientId)) throw RemoteServerException(RemoteErrorCode.SERVER_BUSY)
    val start = (range as? RemoteAudioRange.Partial)?.startInclusive ?: 0L
    call.respond(object : OutgoingContent.WriteChannelContent() {
        override val status = status
        override val contentType = contentType
        override val contentLength = range.contentLength
        override val headers = allHeaders
        override suspend fun writeTo(channel: ByteWriteChannel) {
            try {
                withContext(Dispatchers.IO) {
                    file.open().use { input ->
                        var skipped = 0L
                        while (skipped < start) {
                            val step = input.skip(start - skipped)
                            if (step <= 0) {
                                if (input.read() < 0) throw RemoteServerException(RemoteErrorCode.AUDIO_SOURCE_UNAVAILABLE)
                                skipped++
                            } else skipped += step
                        }
                        val buffer = ByteArray(CHUNK_BYTES)
                        var remaining = range.contentLength
                        while (remaining > 0) {
                            // A revoke, a narrowed permission or a stopped host ends the transfer here.
                            if (!server.audioSessions.isLive(session.id) || !server.clientMay(session.clientId, session.mode.right()))
                                throw RemoteServerException(RemoteErrorCode.PERMISSION_DENIED)
                            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                            if (read < 0) break
                            channel.writeFully(buffer, 0, read)
                            // Send each chunk now, so the player can start and a revoke is noticed promptly.
                            channel.flush()
                            remaining -= read
                        }
                    }
                }
            } finally {
                server.audioTransfers.release(job)
            }
        }
    })
}

private const val CHUNK_BYTES = 64 * 1024
