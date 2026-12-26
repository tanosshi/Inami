package com.tanos.inami.data.impl

import android.content.Context
import android.icu.text.Transliterator
import android.os.Build
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.deviceLanguageCode
import com.tanos.inami.data.LyricsRomanizer
import com.tanos.inami.data.RomanizedLyrics
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.internal.resolveTargetLanguage
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.translation.ForeignRun
import com.tanos.inami.data.metadata.translation.foreignRuns
import com.tanos.inami.data.metadata.translation.foreignScriptLanguage
import com.tanos.inami.data.metadata.translation.romanizeLine
import com.tanos.inami.data.metadata.translation.romanizeOnDevice
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsRomanization
import com.tanos.inami.model.ReadingsAccess
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.readingsAccess
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
internal class LyricsRomanizerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val fetcher: MetadataFetcher,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : LyricsRomanizer {
    private val folder by lazy { File(context.cacheDir, "romanized") }

    private data class Rules(val reads: Set<String>, val access: ReadingsAccess)

    override fun observe(lyrics: Lyrics): Flow<RomanizedLyrics?> = settingsRepository.observeSettings()
        .map { settings ->
            if (settings.lyricsRomanization == LyricsRomanization.OFF) return@map null
            val own = deviceLanguageCode(context)
            Rules(setOf(own, resolveTargetLanguage(settings.translationTargetLanguage, own)), settings.readingsAccess())
        }
        .distinctUntilChanged()
        .mapLatest { rules -> rules?.let { romanize(lyrics, it) } }
        .distinctUntilChanged()
        .flowOn(ioDispatcher)

    private suspend fun romanize(lyrics: Lyrics, rules: Rules): RomanizedLyrics? {
        val lines = when (lyrics) {
            is Lyrics.Synced -> lyrics.lines.map { it.text }
            is Lyrics.Plain -> lyrics.text.split('\n')
            else -> return null
        }
        val language = foreignScriptLanguage(lines.joinToString("\n")) ?: return null
        if (language in rules.reads) return null

        val runs = lines.flatMap { foreignRuns(it, language) }.distinct()
        val asked = runs.filter { it.language !in ALWAYS_ON_DEVICE }.groupBy { it.language }
        val online = HashMap<ForeignRun, String>()
        for ((code, group) in asked) readOnline(code, group, rules.access)?.let { online += group.zip(it) }

        val readings = HashMap<ForeignRun, String>()
        for (run in runs) (online[run] ?: romanizeOnDevice(run) ?: romanizeWithSystem(run))?.let { readings[run] = it }
        if (readings.isEmpty() && runs.isEmpty()) return null
        return RomanizedLyrics(
            lines = lines.map { line -> romanizeLine(line, language, readings::get) },
            provider = TranslationProvider.GOOGLE_GTX.label.takeIf { online.isNotEmpty() },
            missingBecause = rules.access.takeIf { runs.any { it !in readings } },
        )
    }

    /** Readings never change, so saved ones are used even while going online isn't allowed. */
    private suspend fun readOnline(language: String, runs: List<ForeignRun>, access: ReadingsAccess): List<String>? {
        val texts = runs.map { it.text }
        val file = File(folder, sha256(language + "\n" + texts.joinToString("\n")))
        saved(file)?.takeIf { it.size == texts.size }?.let { return it }
        if (access != ReadingsAccess.OPEN) return null
        return fetcher.romanizeLyrics(texts, language)?.also { save(file, it) }
    }

    private fun saved(file: File): List<String>? = try {
        if (file.exists()) file.readLines().also { file.setLastModified(System.currentTimeMillis()) } else null
    } catch (_: IOException) {
        null
    }

    private fun save(file: File, lines: List<String>) {
        try {
            folder.mkdirs()
            val partial = File.createTempFile("new", null, folder)
            partial.writeText(lines.joinToString("\n"))
            if (!partial.renameTo(file)) partial.delete()
            val files = folder.listFiles().orEmpty()
            if (files.size > MAX_SAVED) files.sortedBy { it.lastModified() }.take(files.size - MAX_SAVED).forEach(File::delete)
        } catch (_: IOException) {
            // A full disk costs another request next time, nothing more.
        }
    }

    /** Arabic and Hebrew leave their vowels out and kanji have several readings, so Android's letter swap is wrong for them. */
    private fun romanizeWithSystem(run: ForeignRun): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || run.language in NEEDS_A_READER) return null
        return runCatching { Transliterator.getInstance("Any-Latin; NFC").transliterate(run.text) }.getOrNull()
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val MAX_SAVED = 300
        val ALWAYS_ON_DEVICE = setOf("ko", "ru", "el")
        val NEEDS_A_READER = setOf("ja", "ar", "he")
    }
}
