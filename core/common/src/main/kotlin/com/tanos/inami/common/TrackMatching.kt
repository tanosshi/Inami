package com.tanos.inami.common

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

object TrackMatching {

    fun score(
        targetTitle: String,
        targetArtist: String?,
        targetDurationMs: Long,
        candidateTitle: String,
        candidateArtist: String?,
        candidateDurationMs: Long,
    ): Float? {
        val target = normalize(targetTitle)
        val candidate = normalize(candidateTitle)
        if (target.isBlank() || candidate.isBlank()) return null

        val targetVariants = variantsIn(target)
        val candidateVariants = variantsIn(candidate)
        if ((candidateVariants - targetVariants).isNotEmpty()) return null
        if ((targetVariants - candidateVariants).isNotEmpty()) return null

        val artistTokens = artistTokens(targetArtist)
        val targetCore = coreTitle(target, artistTokens)
        val candidateCore = coreTitle(candidate, artistTokens + artistTokens(candidateArtist))
        if (targetCore.isBlank() || candidateCore.isBlank()) return null

        val titleScore = when {
            // Spaced or dotted spellings of one word: "D>E>A>T>H" and "DEATH".
            targetCore == candidateCore || targetCore.replace(" ", "") == candidateCore.replace(" ", "") -> 1f
            candidateCore.startsWith(targetCore) || targetCore.startsWith(candidateCore) -> 0.82f
            else -> tokenOverlap(targetCore, candidateCore).takeIf { it >= MinTitleOverlap }?.times(0.75f) ?: return null
        }

        // In "Perfume" by Perfume the song's own name says nothing about who made it, so it doesn't count as a credit.
        val selfTitled = artistTokens.isNotEmpty() && targetCore.split(' ').containsAll(artistTokens)
        val creditingTitle = if (selfTitled) candidate.replaceFirst(targetCore, " ") else candidate
        val candidateArtistText = "${normalize(candidateArtist.orEmpty())} $creditingTitle"
        // An upload that names neither the artist as uploader nor in its title is a fan re-upload
        // (pitched, instrumental with the tag stripped), never the recording itself.
        val artistScore = when {
            artistTokens.isEmpty() -> 0.5f
            artistTokens.any { it in candidateArtistText } -> 1f
            else -> return null
        }
        if (candidateDurationMs in 1..PreviewMaxMs && targetDurationMs !in 1..PreviewMaxMs) return null

        val durationScore = if (targetDurationMs > 0L && candidateDurationMs > 0L) {
            val difference = abs(targetDurationMs - candidateDurationMs)
            when {
                difference <= 4_000L -> 1f
                difference <= 12_000L -> 0.6f
                // A sped-up or slowed upload with its tag stripped still gives itself away by length.
                difference.toFloat() / targetDurationMs > MaxDurationDrift -> return null
                else -> 0.2f
            }
        } else {
            0.5f
        }

        return titleScore * 0.55f + artistScore * 0.25f + durationScore * 0.20f
    }

    /** Stage sets, reactions, chiptune covers, club mixes and other variants the wanted title doesn't name itself. */
    fun isOtherVersion(targetTitle: String, candidateText: String): Boolean {
        val wanted = normalize(targetTitle)
        val upload = normalize(candidateText)
        if ((variantsIn(upload) - variantsIn(wanted)).isNotEmpty()) return true
        return OtherVersionPatterns.any { it.containsMatchIn(upload) && !it.containsMatchIn(wanted) }
    }

    fun <T> best(
        targetTitle: String,
        targetArtist: String?,
        targetDurationMs: Long,
        candidates: List<T>,
        title: (T) -> String,
        artist: (T) -> String?,
        durationMs: (T) -> Long,
        minimum: Float = DefaultMinimum,
    ): T? = candidates
        .mapNotNull { candidate ->
            score(targetTitle, targetArtist, targetDurationMs, title(candidate), artist(candidate), durationMs(candidate))
                ?.takeIf { it >= minimum }
                ?.let { candidate to it }
        }
        .maxByOrNull { it.second }
        ?.first

    fun scrobbleArtist(artist: String): String {
        val trimmed = artist.trim()
            .replace(TopicSuffixAnyCase, "")
            .replace(VevoSuffix, "")
            .trim()
        // Duo names joined by "&" stay whole; everything ArtistCredit treats as a list separator splits.
        val shielded = trimmed.replace(" & ", "\u0001")
        val lead = com.tanos.inami.model.ArtistCredit.primary(shielded).replace("\u0001", " & ").trim()
        return lead.ifBlank { trimmed }
    }

    /** Drops an "Artist - " prefix unless the dash opens a version ("My Destiny - 2026 Edit" stays whole). */
    fun scrobbleTitle(title: String, artist: String? = null): String {
        var result = title.trim()
        UploadDecorations.forEach { result = result.replace(it, " ") }
        val dash = ArtistDashPrefix.find(result)
        if (dash != null && !result.contains("(")) {
            val (prefix, rest) = dash.destructured
            val prefixIsArtist = !artist.isNullOrBlank() && sameName(prefix, artist)
            if (prefixIsArtist || !isVersionSuffix(rest)) result = rest
        }
        return result.replace(RepeatedSpaces, " ").trim().ifBlank { title.trim() }
    }

    fun isVersionSuffix(text: String): Boolean = VersionSuffix.matches(text.trim())

    private fun sameName(a: String, b: String): Boolean {
        fun key(value: String) = normalize(value).replace(TopicSuffix, "").filter(Char::isLetterOrDigit)
        return key(a).isNotEmpty() && key(a) == key(b)
    }

    private val TopicSuffix = Regex("\\s*-\\s*topic$")
    private val TopicSuffixAnyCase = Regex("\\s*-\\s*Topic$", RegexOption.IGNORE_CASE)
    private val VevoSuffix = Regex("VEVO$")
    private val ArtistDashPrefix = Regex("^([^-–—]{1,60})\\s[-–—]\\s(.+)$")
    private val RepeatedSpaces = Regex("\\s{2,}")
    // YouTube allows no < or > in titles, so official uploads spell them with lookalikes, some of which count as letters.
    private val FakeRightAngle = Regex("[\u1433\u02C3\uFF1E\u203A\u3009\u276F]")
    private val FakeLeftAngle = Regex("[\u1438\u02C2\uFF1C\u2039\u3008\u276E]")
    private val TradeMarks = Regex("[™℠®©]")
    private const val SMALL_CAPITALS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘʀꜱᴛᴜᴠᴡʏᴢ"
    private const val SMALL_CAPITALS_PLAIN = "abcdefghijklmnoprstuvwyz"
    private val EmptyBrackets = Regex("[\\(\\[\\{]\\s*[\\)\\]\\}]")
    private val NonWordRun = Regex("[^\\p{L}\\p{N}']+")

    private val UploadDecorations = listOf(
        Regex("[\\(\\[]\\s*(official\\s*)?(music\\s*)?(video|audio|lyric(s)?(\\s*video)?|visuali[sz]er|mv|hd|hq|4k)\\s*[\\)\\]]", RegexOption.IGNORE_CASE),
        Regex("[\\(\\[]\\s*official[^\\)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE),
        Regex("\\|.*$"),
    )

    /** Whether two lengths can belong to one recording. A slightly slowed or sped-up copy differs by more than this. */
    fun sameLength(a: Long, b: Long): Boolean =
        a <= 0L || b <= 0L || abs(a - b) <= maxOf(LENGTH_TOLERANCE_MS, (a * LENGTH_TOLERANCE).toLong())

    fun normalize(value: String): String =
        if (value.all { it.code < 128 }) value.lowercase(Locale.ROOT).trim() else normalizeUnicode(value)

    /** Also reads letters drawn from symbol fonts ("𝘀𝗹𝗼𝘄𝗲𝗱", "ｓｐｅｄ ｕｐ", "ꜱʟᴏᴡᴇᴅ"), which uploaders like for version tags. */
    private fun normalizeUnicode(value: String): String = plainLetters(value)
        .lowercase(Locale.ROOT)
        .replace('’', '\'')
        .replace('‘', '\'')
        .replace('–', '-')
        .replace('—', '-')
        .replace(FakeRightAngle, ">")
        .replace(FakeLeftAngle, "<")
        .trim()

    private fun plainLetters(value: String): String {
        val split = Normalizer.normalize(value.replace(TradeMarks, ""), Normalizer.Form.NFKD)
        val plain = StringBuilder(split.length)
        for (char in split) {
            // The two kana voicing marks make another letter, unlike an accent.
            if (Character.getType(char) == Character.NON_SPACING_MARK.toInt() && char != '\u3099' && char != '\u309A') continue
            val small = SMALL_CAPITALS.indexOf(char)
            plain.append(if (small >= 0) SMALL_CAPITALS_PLAIN[small] else char)
        }
        return Normalizer.normalize(plain, Normalizer.Form.NFC)
    }

    fun variantsOf(title: String): Set<String> = variantsIn(normalize(title))

    fun coreWords(title: String): Set<String> =
        coreTitle(normalize(title), emptySet()).split(' ').filter(String::isNotBlank).toSet()

    internal fun variantsIn(normalized: String): Set<String> =
        VariantPatterns.filter { (_, pattern) -> pattern.containsMatchIn(normalized) }.keys

    internal fun coreTitle(normalized: String, artistTokens: Set<String>): String {
        var core = normalized
        NeutralPatterns.forEach { core = core.replace(it, " ") }
        core = core.replace(FeaturePattern, " ")
        core = core.replace(EmptyBrackets, " ")
        val words = core.replace(NonWordRun, " ").split(' ').filter(String::isNotBlank)
        val withoutArtist = words.filterNot { it in artistTokens }.ifEmpty { words }
        return withoutArtist.joinToString(" ")
    }

    private fun artistTokens(artist: String?): Set<String> = artist
        ?.let(::normalize)
        ?.replace(TopicSuffix, "")
        ?.split(NonWordRun)
        ?.filter { it.length > 1 && it !in ArtistStopWords }
        ?.toSet()
        .orEmpty()

    private fun tokenOverlap(a: String, b: String): Float {
        val left = a.split(' ').toSet()
        val right = b.split(' ').toSet()
        if (left.isEmpty() || right.isEmpty()) return 0f
        return left.intersect(right).size.toFloat() / maxOf(left.size, right.size)
    }

    private val VariantPatterns: Map<String, Regex> = mapOf(
        "sped" to Regex(
            """\bsped\b|\bspe+d(ed)?[\s_-]*up\b|\bs[\s._*]p[\s._*]e[\s._*]d\b|\bfaster\b|(?<![\d.,])1[.,]\d{1,2}\s*x\b|\bx\s*1[.,]\d{1,2}\b""" +
                """|(?<!des)acelerad[oa]|\baccelere|\bbeschleunigt|h[iı]zland[iı]r[iı]lm[iı]s|ускорен|スピードアップ|倍速|加速版|스피드\s*업|배속""",
        ),
        "slowed" to Regex(
            """\bslowed|\bslow(ed)?\s*\+|\bslow(er)?[\s_-]*(down|version|ver|edit|reverb)\b|\bs[\s._*]l[\s._*]o[\s._*]w[\s._*]e[\s._*]d\b""" +
                """|\bdaycore\b|\bchopped\s*(and|&|n|'n'?)\s*screwed\b|(?<![\d.,])0[.,]\d{1,2}\s*x\b|\bx\s*0[.,]\d{1,2}\b""" +
                """|\bralentizad[oa]|\bdesacelerad[oa]|\bralentie?\b|\bverlangsamt|yavaslat[iı]lm[iı]s|замедлен|減速|减速|슬로우""",
        ),
        "reverb" to Regex("\\breverb\\b"),
        "nightcore" to Regex("\\bnightcore\\b"),
        "remix" to Regex("リミックス|\\bremix(ed)?\\b|\\bbootleg\\b|\\brework\\b|\\bflip\\b|\\bvip\\s*mix\\b"),
        "mashup" to Regex("\\bmash[\\s-]*up\\b"),
        "live" to Regex("ライ[ブヴ](?!ラ)|\\blive\\b(?!\\s*(?:wire|forever|it up))|\\bconcert\\b|\\bon\\s*stage\\b|\\bunplugged\\b"),
        "acoustic" to Regex("\\bacoustic\\b"),
        "cover" to Regex("\\bcover\\b|\\btribute\\b|歌ってみた|カバー(?!ガール)"),
        "karaoke" to Regex("カラオケ|\\bkaraoke\\b|\\bbacking\\s*track\\b"),
        "instrumental" to Regex("\\binstrumentale?\\b|\\boff\\s*vocal\\b|\\binst\\b\\.?(?=\\s*[)\\]])|インスト(?!ール)"),
        "acapella" to Regex("\\ba\\s*cappella\\b|\\bacapella\\b"),
        "8d" to Regex("\\b8d\\b|\\b16d\\b|\\b3d\\s*audio\\b"),
        "bass" to Regex("\\bbass\\s*boost(ed)?\\b"),
        "extended" to Regex("\\bextended\\b"),
        "piano" to Regex("\\bpiano\\s*(version|cover)\\b"),
        "loop" to Regex("\\b(1|one|10)\\s*hours?\\b|\\bloop(ed)?\\b"),
        "demo" to Regex("\\bdemo\\b"),
        "clean" to Regex("\\bclean\\s*(version)?\\b"),
        "tiktok" to Regex("\\btik\\s*tok\\b"),
        "pitch" to Regex("\\bpitch(ed)?\\b|\\b(432|528)\\s*hz\\b|\\b(male|female)\\s*version\\b"),
        "edit" to Regex("\\bedit\\s*audio\\b|\\baudio\\s*edit\\b"),
        "preview" to Regex("\\bpreview\\b|\\bsnippet\\b"),
    )

    private val VersionSuffix = Regex(
        """(?i)(?:[\p{L}\p{N}'.&]+\s+){0,4}(?:edit|remix|mix|version|ver\.?|remaster(?:ed)?|vip|bootleg|flip|rework|cover|live|acoustic|instrumental|extended|demo|size|cut|take|session|dub|re-?recorded|redux)|\S{1,20}[バヴ]ァ?ージョン""",
    )

    private val OtherVersionPatterns = listOf(
        Regex("""\bperformance\b|\bperformed\b|\blive\s+(at|in|from|on|session)\b|\bfestival\b|\brock\s*in\s*rio\b"""),
        Regex("""\bmusic\s*core\b|\binkigayo\b|\bm\s*countdown\b|\bmusic\s*bank\b|\bshow\s*champion\b|\bcomeback\s*stage\b|\bstage\s*mix\b|\btiny\s*desk\b|\bfan\s*cam\b|\bfocus\s*cam\b|\baired\s+on\b"""),
        Regex("""\breact(s|ion|ing)?\b|\breview\b|\bbreakdown\b|\bfirst\s*time\s*hearing\b"""),
        Regex("""\b(8|16)\s*-?\s*bit\b|\bchiptune\b|\bvrc6\b|\bfamitracker\b|\bmusic\s*box\b|\bkalimba\b|\bmidi\b"""),
        Regex("""\bdance\s*(practice|cover|tutorial)\b|\bchoreography\b|\bmirrored\b"""),
        Regex("""\b(club|dub|radio)\s*mix\b|\bmegamix\b|\bmedley\b"""),
        Regex("""\b(low|bad|poor|worst)\s*(quality|bit\s*rate)\b|\bear\s*rape\b|\bbit\s*rot\b"""),
        Regex("""\btutorial\b|\blesson\b|\bhow\s*to\s*play\b|\borchestra(l)?\b|\bsymphonic\b"""),
    )

    private val NeutralPatterns = listOf(
        Regex("[\\(\\[\\{][^\\)\\]\\}]*\\b(official|lyric|lyrics|audio|video|visuali[sz]er|music\\s*video|mv|hd|hq|4k|explicit|remaster(ed)?)\\b[^\\)\\]\\}]*[\\)\\]\\}]"),
        Regex("\\b(official\\s*(music\\s*)?(video|audio|lyric(s)?\\s*video|visuali[sz]er)|lyric(s)?\\s*video|with\\s*lyrics|\\blyrics\\b|audio\\s*only|hd|hq|4k|mv)\\b"),
        Regex("\\s[-|•]\\s.*(official|lyrics|audio|video).*$"),
    )

    private val FeaturePattern = Regex("[\\(\\[]?\\b(feat|ft|featuring|with)\\.?\\s[^\\)\\]]*[\\)\\]]?")

    private val ArtistStopWords = setOf("the", "and", "vevo", "official", "topic", "band", "music")

    private const val MinTitleOverlap = 0.6f
    private const val MaxDurationDrift = 0.08f
    private const val LENGTH_TOLERANCE_MS = 3_000L
    private const val LENGTH_TOLERANCE = 0.015f
    const val DefaultMinimum = 0.5f

    /** An exact title and artist pass on their own; anything looser also needs the length to agree. */
    const val SameRecording = 0.8f
    private const val PreviewMaxMs = 45_000L
}
