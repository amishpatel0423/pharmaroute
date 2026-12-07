package com.pharmaroute.ui.common

import java.text.DateFormat
import java.util.Date
import java.util.Locale

object Format {
    fun duration(seconds: Long): String {
        val mins = (seconds + 30) / 60
        return if (mins < 60) "$mins min" else "${mins / 60} h ${mins % 60} min"
    }

    fun distance(meters: Long): String =
        if (meters < 1000) "$meters m" else String.format(Locale.CANADA, "%.1f km", meters / 1000.0)

    fun money(cents: Long): String = String.format(Locale.CANADA, "$%d.%02d", cents / 100, cents % 100)

    /** Parses "12.50", "$12.5", "12" into cents. */
    fun parseMoney(text: String): Long? {
        val t = text.trim().removePrefix("$").trim()
        if (t.isEmpty()) return null
        val value = t.toBigDecimalOrNull() ?: return null
        if (value.signum() < 0) return null
        return value.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
    }

    fun time(millis: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))

    /** "Yesterday", or e.g. "Thu, Dec 3" (with the year when it isn't this year). */
    fun day(date: java.time.LocalDate, today: java.time.LocalDate = java.time.LocalDate.now()): String = when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(
            java.time.format.DateTimeFormatter.ofPattern(if (date.year == today.year) "EEE, MMM d" else "EEE, MMM d, yyyy", Locale.getDefault()),
        )
    }
}
