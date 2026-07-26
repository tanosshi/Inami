package com.tanos.inami.designsystem.util

import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val integerFormatters = ConcurrentHashMap<Locale, ThreadLocal<NumberFormat>>()

fun formatLocalizedInteger(value: Number): String {
    val locale = Locale.getDefault()
    val formatter = integerFormatters.computeIfAbsent(locale) { selectedLocale ->
        ThreadLocal.withInitial { NumberFormat.getIntegerInstance(selectedLocale) }
    }
    return formatter.get().format(value)
}
