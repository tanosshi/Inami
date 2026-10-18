package com.tanos.inami.data.metadata.diagnostics

import coil3.EventListener
import coil3.decode.DataSource
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import com.tanos.inami.common.diagnostics.PerfDiagnostics

class PerfImageEvents(private val loader: String) : EventListener.Factory {
    override fun create(request: ImageRequest): EventListener =
        if (PerfDiagnostics.enabled) RequestListener(loader) else EventListener.NONE

    private class RequestListener(private val loader: String) : EventListener() {
        private var startNs = 0L
        private var fetchStartNs = 0L
        private var fetchNs = 0L
        private var decodeStartNs = 0L
        private var decodeNs = 0L
        private var decodeCookie = 0

        override fun onStart(request: ImageRequest) {
            startNs = System.nanoTime()
        }

        override fun fetchStart(request: ImageRequest, fetcher: Fetcher, options: Options) {
            fetchStartNs = System.nanoTime()
        }

        override fun fetchEnd(request: ImageRequest, fetcher: Fetcher, options: Options, result: FetchResult?) {
            fetchNs = System.nanoTime() - fetchStartNs
        }

        override fun decodeStart(request: ImageRequest, decoder: Decoder, options: Options) {
            decodeStartNs = System.nanoTime()
            decodeCookie = PerfDiagnostics.beginAsync(DECODE_SECTION)
        }

        override fun decodeEnd(request: ImageRequest, decoder: Decoder, options: Options, result: DecodeResult?) {
            decodeNs = System.nanoTime() - decodeStartNs
            PerfDiagnostics.endAsync(DECODE_SECTION, decodeCookie)
            decodeCookie = 0
        }

        override fun onSuccess(request: ImageRequest, result: SuccessResult) {
            if (result.dataSource == DataSource.MEMORY_CACHE) return
            val image = result.image
            PerfDiagnostics.event("image") {
                "ms=${PerfDiagnostics.ms(System.nanoTime() - startNs)} fetchMs=${PerfDiagnostics.ms(fetchNs)} " +
                    "decodeMs=${PerfDiagnostics.ms(decodeNs)} source=${result.dataSource} " +
                    "size=${image.width}x${image.height} bytes=${image.size} loader=$loader " +
                    "screen=${PerfDiagnostics.quote(PerfDiagnostics.currentScreen)} data=${dataLabel(request)}"
            }
        }

        override fun onError(request: ImageRequest, result: ErrorResult) {
            PerfDiagnostics.endAsync(DECODE_SECTION, decodeCookie)
            decodeCookie = 0
            PerfDiagnostics.event("image_error") {
                "ms=${PerfDiagnostics.ms(System.nanoTime() - startNs)} loader=$loader data=${dataLabel(request)} " +
                    "error=${PerfDiagnostics.quote(result.throwable.javaClass.simpleName + ": " + result.throwable.message)}"
            }
        }

        override fun onCancel(request: ImageRequest) {
            PerfDiagnostics.endAsync(DECODE_SECTION, decodeCookie)
            decodeCookie = 0
        }

        private fun dataLabel(request: ImageRequest) = PerfDiagnostics.quote(request.data.toString().take(160))
    }

    private companion object {
        const val DECODE_SECTION = "image decode"
    }
}
