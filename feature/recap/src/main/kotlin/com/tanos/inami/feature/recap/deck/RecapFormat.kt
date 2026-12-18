package com.tanos.inami.feature.recap.deck

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

data class Amount(val value: String, val unit: String)

object RecapFormat {
    private const val HOUR_MS = 3_600_000L
    private const val MINUTE_MS = 60_000L

    /**
     * The recap's copy is English, so day and month names and digit grouping follow it too.
     * Formatting them in the phone's locale put "woensdag" inside an English sentence.
     */
    private val CopyLocale: Locale = Locale.ENGLISH

    fun count(value: Number): String = NumberFormat.getIntegerInstance(CopyLocale).format(value)

    fun listening(ms: Long): Amount {
        val hours = ms / HOUR_MS
        if (hours >= 2) return Amount(count(hours), "hours")
        val minutes = (ms / MINUTE_MS).coerceAtLeast(if (ms > 0) 1 else 0)
        return Amount(count(minutes), if (minutes == 1L) "minute" else "minutes")
    }

    fun listeningText(ms: Long): String = listening(ms).let { "${it.value} ${it.unit}" }

    fun hoursShort(ms: Long): String {
        val hours = ms / HOUR_MS
        return if (hours >= 1) "${count(hours)} h" else "${count((ms / MINUTE_MS).coerceAtLeast(1))} min"
    }

    fun fullDays(ms: Long): Float = ms / (24f * HOUR_MS)

    fun percent(share: Float): String = "${(share * 100f).roundToInt().coerceIn(0, 100)}%"

    fun day(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern("d MMMM", CopyLocale))

    fun dayShort(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern("d MMM", CopyLocale))

    fun daySec(epochSec: Long): String = day(localDate(epochSec).toEpochDay())

    fun localDate(epochSec: Long): LocalDate = Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault()).toLocalDate()

    fun clock(epochSec: Long, is24Hour: Boolean): String =
        Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault()).toLocalTime()
            .format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", CopyLocale))

    fun hour(hour: Int, is24Hour: Boolean): String = when {
        is24Hour -> "%02d:00".format(hour)
        hour == 0 -> "12 AM"
        hour < 12 -> "$hour AM"
        hour == 12 -> "12 PM"
        else -> "${hour - 12} PM"
    }

    fun month(month: Int): String = java.time.Month.of(month).getDisplayName(TextStyle.FULL, CopyLocale)

    fun monthShort(month: Int): String = java.time.Month.of(month).getDisplayName(TextStyle.SHORT, CopyLocale)

    fun monthInitial(month: Int): String = java.time.Month.of(month).getDisplayName(TextStyle.NARROW, CopyLocale)

    fun era(era: Era): String =
        if (era.fromMonth == era.toMonth) month(era.fromMonth) else "${monthShort(era.fromMonth)} – ${monthShort(era.toMonth)}"

    fun weekday(day: java.time.DayOfWeek): String = day.getDisplayName(TextStyle.FULL, CopyLocale)

    fun weekdayInitial(day: java.time.DayOfWeek): String = day.getDisplayName(TextStyle.NARROW, CopyLocale)

    fun apportion(parts: List<Long>, whole: Long): List<Long> {
        val sum = parts.sum()
        if (sum <= 0L || whole <= 0L) return parts.map { 0L }
        val exact = parts.map { it.toDouble() * whole / sum }
        val shares = exact.map { kotlin.math.floor(it).toLong() }.toMutableList()
        var left = whole - shares.sum()
        for (index in exact.indices.sortedByDescending { exact[it] - shares[it] }) {
            if (left <= 0L) break
            shares[index]++
            left--
        }
        return shares
    }

    fun listeningUnits(ms: Long): Pair<Long, String> {
        val hours = ms / HOUR_MS
        return if (hours >= 2) hours to "h" else (ms / MINUTE_MS).coerceAtLeast(if (ms > 0) 1 else 0) to "min"
    }

    fun plural(count: Number, one: String, many: String): String = if (count.toLong() == 1L) "1 $one" else "${count(count)} $many"

    fun serial(year: Int, plays: Int, msPlayed: Long): String {
        val hash = (year * 31L + plays) * 1_000_003L + msPlayed / 1000L
        return (hash and 0xFFFFFL).toString(36).uppercase().padStart(4, '0').takeLast(4)
    }
}
