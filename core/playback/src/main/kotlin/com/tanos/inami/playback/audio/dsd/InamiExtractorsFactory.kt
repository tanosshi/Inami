package com.tanos.inami.playback.audio.dsd

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory

@UnstableApi
class InamiExtractorsFactory : ExtractorsFactory {
    private val defaults = DefaultExtractorsFactory()

    override fun createExtractors(): Array<Extractor> = defaults.createExtractors() + DsdExtractor()

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> {
        val standard = defaults.createExtractors(uri, responseHeaders)
        val extension = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase()
        return if (extension in DSD_EXTENSIONS) arrayOf<Extractor>(DsdExtractor()) + standard else standard + DsdExtractor()
    }

    private companion object {
        val DSD_EXTENSIONS = setOf("dsf", "dff")
    }
}
