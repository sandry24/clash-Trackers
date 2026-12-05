package com.killersparrow1.clashtrackers.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The clock time a timer finishes at, shown next to its countdown on the widget: `23:40`, or `Tue 14:00`
 * when it is a day or more away (the countdown then shows days, so the weekday says which day).
 * [inBedtime] tells whether that moment falls inside the player's sleep window (the one set on the Bedtime tab).
 */
object FinishLabel {
    private const val DAY = 86_400L

    fun text(finishAt: Long, now: Long, zone: ZoneId, locale: Locale = Locale.getDefault(), use24h: Boolean = true): String {
        val time = if (use24h) "HH:mm" else "h:mm a"
        val pattern = if (finishAt - now >= DAY) "EEE $time" else time
        return DateTimeFormatter.ofPattern(pattern, locale).format(Instant.ofEpochSecond(finishAt).atZone(zone))
    }

    fun inBedtime(finishAt: Long, window: SleepWindow, zone: ZoneId): Boolean = window.asleep(finishAt, zone)
}
