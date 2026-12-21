package com.killersparrow1.clashtrackers.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The clock time a timer finishes at, shown next to its countdown on the widget: `23:40` today, or `Tue 14:00` on any
 * other day, even when that is less than 24 hours away (13:00 tomorrow is not 13:00 today).
 * [inBedtime] tells whether that moment falls inside the player's sleep window (the one set on the Bedtime tab).
 */
object FinishLabel {
    fun text(finishAt: Long, now: Long, zone: ZoneId, locale: Locale = Locale.getDefault(), use24h: Boolean = true): String {
        val time = if (use24h) "HH:mm" else "h:mm a"
        val at = Instant.ofEpochSecond(finishAt).atZone(zone)
        val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
        val pattern = if (at.toLocalDate() == today) time else "EEE $time"
        return DateTimeFormatter.ofPattern(pattern, locale).format(at)
    }

    fun inBedtime(finishAt: Long, window: SleepWindow, zone: ZoneId): Boolean = window.asleep(finishAt, zone)
}
