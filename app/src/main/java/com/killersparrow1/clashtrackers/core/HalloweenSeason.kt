package com.killersparrow1.clashtrackers.core

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Seasonal header decoration window: 24 October 00:00 to 1 November 23:59:59.999, device-local. */
object HalloweenSeason {
    fun inWindow(now: LocalDateTime): Boolean =
        (now.monthValue == 10 && now.dayOfMonth >= 24) || (now.monthValue == 11 && now.dayOfMonth == 1)

    fun inWindow(now: ZonedDateTime): Boolean = inWindow(now.toLocalDateTime())

    fun inWindowNow(zone: ZoneId = ZoneId.systemDefault()): Boolean = inWindow(ZonedDateTime.now(zone))
}
