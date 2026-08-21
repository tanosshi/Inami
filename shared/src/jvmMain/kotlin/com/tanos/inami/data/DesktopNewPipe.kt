package com.tanos.inami.data

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.concurrent.atomic.AtomicBoolean

internal object DesktopNewPipe {
    private val initialized = AtomicBoolean(false)

    fun ensureInitialized(client: OkHttpClient) {
        if (initialized.compareAndSet(false, true)) {
            NewPipe.init(DesktopNewPipeDownloader(client), Localization.DEFAULT, ContentCountry("US"))
        }
    }
}

private class DesktopNewPipeDownloader(
    private val client: OkHttpClient,
) : Downloader() {
    override fun execute(request: Request): Response {
        val data = request.dataToSend()
        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), data?.toRequestBody(null, 0, data.size))
            .header("User-Agent", DESKTOP_USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { value -> builder.addHeader(name, value) }
        }
        val response = client.newCall(builder.build()).execute()
        if (response.code == 429) {
            response.close()
            throw ReCaptchaException("The provider requested a captcha", request.url())
        }
        val body = response.body?.string()
        return Response(
            response.code,
            response.message,
            response.headers.toMultimap(),
            body,
            response.request.url.toString(),
        )
    }
}

internal const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Inami/1.0"
