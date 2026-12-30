package com.tanos.inami.feature.library.home.styles

import android.content.Context
import android.content.res.Resources
import androidx.compose.runtime.Immutable
import com.tanos.inami.feature.library.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.DayOfWeek
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What a sentence can mention. A sentence is only said when everything in it is known and true. */
internal enum class SentenceFact(val token: String) {
    /** The song played last. */
    LAST("{last}"),

    /** A song picked for now, never the one played last. */
    PICK("{pick}"),

    /** The most played artist. */
    ARTIST("{artist}"),
    SECOND("{second}"),
    GENRE("{genre}"),

    /** Listening time of the last seven days. */
    WEEK("{week}"),
    UNHEARD("{unheard}"),
}

/** When a sentence fits. [ANY] always does. */
internal enum class SentenceMoment(val array: Int) {
    MORNING(R.array.home_sentences_morning),
    AFTERNOON(R.array.home_sentences_afternoon),
    EVENING(R.array.home_sentences_evening),
    NIGHT(R.array.home_sentences_night),
    MONDAY(R.array.home_sentences_monday),
    FRIDAY(R.array.home_sentences_friday),
    WEEKEND(R.array.home_sentences_weekend),
    ANY(R.array.home_sentences_any),
}

@Immutable
internal data class HomeSentence(val id: String, val moment: SentenceMoment, val text: String) {
    val needs: Set<SentenceFact> = SentenceFact.entries.filterTo(LinkedHashSet()) { it.token in text }
}

/** The part of the day comes first; the rest are what else is true right now. */
internal fun sentenceMoments(time: LocalDateTime): List<SentenceMoment> = buildList {
    add(
        when (time.hour) {
            in 5..11 -> SentenceMoment.MORNING
            in 12..17 -> SentenceMoment.AFTERNOON
            in 18..22 -> SentenceMoment.EVENING
            else -> SentenceMoment.NIGHT
        },
    )
    when (time.dayOfWeek) {
        DayOfWeek.MONDAY -> add(SentenceMoment.MONDAY)
        DayOfWeek.FRIDAY -> if (time.hour >= 12) add(SentenceMoment.FRIDAY)
        DayOfWeek.SATURDAY, DayOfWeek.SUNDAY -> add(SentenceMoment.WEEKEND)
        else -> Unit
    }
    add(SentenceMoment.ANY)
}

/**
 * Draws a sentence that wasn't said lately. [recent] is newest last; once everything that fits was said, the one from
 * longest ago comes back. Sentences about the moment and about the listener's own music come up more often.
 */
internal fun drawSentence(
    deck: List<HomeSentence>,
    moments: List<SentenceMoment>,
    known: Set<SentenceFact>,
    recent: List<String>,
    random: Random,
): HomeSentence? {
    val fitting = deck.filter { it.moment in moments && known.containsAll(it.needs) }
    val unsaid = fitting.filter { it.id !in recent }
    if (unsaid.isEmpty()) return fitting.minByOrNull { recent.lastIndexOf(it.id) }
    fun weight(sentence: HomeSentence) = (if (sentence.moment == SentenceMoment.ANY) 1 else 2) * (if (sentence.needs.isEmpty()) 1 else 3)
    var at = random.nextInt(unsaid.sumOf(::weight))
    return unsaid.first { sentence ->
        at -= weight(sentence)
        at < 0
    }
}

/** Says something else on every start of the app and in every part of the day, and stays with it in between. */
@Singleton
class HomeSentenceDeck @Inject constructor(@ApplicationContext private val context: Context) {
    private val lock = Mutex()
    private var said: Pair<Long, String>? = null

    internal suspend fun draw(resources: Resources, time: LocalDateTime, known: Set<SentenceFact>): HomeSentence? = withContext(Dispatchers.IO) {
        lock.withLock {
            val deck = sentences(resources)
            val moments = sentenceMoments(time)
            val slot = time.toLocalDate().toEpochDay() * SentenceMoment.entries.size + moments.first().ordinal
            val current = said?.takeIf { it.first == slot }?.second?.let { id -> deck.firstOrNull { it.id == id } }
            if (current != null && known.containsAll(current.needs)) return@withLock current
            val prefs = context.getSharedPreferences("home_sentences", Context.MODE_PRIVATE)
            val recent = prefs.getString(RECENT, null)?.split(',').orEmpty()
            drawSentence(deck, moments, known, recent, Random.Default)?.also { drawn ->
                said = slot to drawn.id
                prefs.edit().putString(RECENT, (recent - drawn.id + drawn.id).takeLast(deck.size).joinToString(",")).apply()
            }
        }
    }

    internal companion object {
        private const val RECENT = "recent"

        internal fun sentences(resources: Resources): List<HomeSentence> = SentenceMoment.entries.flatMap { moment ->
            resources.getStringArray(moment.array).mapIndexed { index, text -> HomeSentence("${moment.name}$index", moment, text) }
        }
    }
}

/** A piece of a sentence: plain words, or something of the listener's. */
internal sealed interface SentencePiece {
    data class Words(val text: String) : SentencePiece
    data class Fact(val fact: SentenceFact) : SentencePiece
}

internal fun HomeSentence.pieces(): List<SentencePiece> = buildList {
    var rest = text
    while (rest.isNotEmpty()) {
        val next = SentenceFact.entries.map { it to rest.indexOf(it.token) }.filter { it.second >= 0 }.minByOrNull { it.second }
        if (next == null) {
            add(SentencePiece.Words(rest))
            return@buildList
        }
        val (fact, at) = next
        if (at > 0) add(SentencePiece.Words(rest.take(at)))
        add(SentencePiece.Fact(fact))
        rest = rest.drop(at + fact.token.length)
    }
}

/** A title as it is said out loud: without "(feat. ...)" or "[Remastered 2011]", and cut at a word when it is still long. */
internal fun spokenTitle(title: String, limit: Int = 34): String {
    val bare = title.replace(BracketedNote, "").substringBefore(" - ").trim().ifEmpty { title.trim() }
    if (bare.length <= limit) return bare
    val cut = bare.take(limit)
    return cut.substringBeforeLast(' ', cut).trimEnd(',', '.', '-', ' ') + "…"
}

private val BracketedNote = Regex("""\s*[(\[][^)\]]*[)\]]""")
