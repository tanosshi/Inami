package com.tanos.inami.feature.library.home

import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/** The local date, re-emitted just after midnight so a screen left open moves on to the next day. */
internal fun currentDay(): Flow<LocalDate> = flow {
    while (true) {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        emit(now.toLocalDate())
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay(zone)
        delay(Duration.between(now, midnight).toMillis().coerceAtLeast(MIN_TICK_MS) + MIDNIGHT_SLACK_MS)
    }
}.distinctUntilChanged()

private const val MIN_TICK_MS = 1_000L
private const val MIDNIGHT_SLACK_MS = 500L
