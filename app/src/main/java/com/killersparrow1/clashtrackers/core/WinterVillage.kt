package com.killersparrow1.clashtrackers.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The Winter Village widget theme. The window is fixed in code: 20 December 00:00:00.000 to 26 December
 * 23:59:59.999, device-local. Remote config can switch the theme off but never widen the window.
 */
object WinterVillage {
    const val DEFAULT_ID = "winter_village"

    private const val MONTH = 12
    private const val FIRST_DAY = 20
    private const val LAST_DAY = 26

    /** True from 20 Dec 00:00:00 up to and including 26 Dec 23:59:59.999 of any year. */
    fun inWindow(now: LocalDateTime): Boolean = now.monthValue == MONTH && now.dayOfMonth in FIRST_DAY..LAST_DAY

    fun inWindow(now: ZonedDateTime): Boolean = inWindow(now.toLocalDateTime())

    fun inWindowNow(zone: ZoneId = ZoneId.systemDefault()): Boolean = inWindow(ZonedDateTime.now(zone))

    /**
     * Whether the theme is offered. [remoteEnabled] is `christmas_widget_enabled`: null (never fetched / absent) falls
     * back to the local window; false switches it off; true changes nothing, so the window cannot be widened.
     */
    fun isActive(now: LocalDateTime, remoteEnabled: Boolean?): Boolean = inWindow(now) && remoteEnabled != false

    fun isActive(now: ZonedDateTime, remoteEnabled: Boolean?): Boolean = isActive(now.toLocalDateTime(), remoteEnabled)

    /** The id the picker stores: `christmas_widget_theme_id` from remote config, else [DEFAULT_ID]. */
    fun themeId(remoteId: String?): String = remoteId?.trim()?.takeIf { it.length <= 40 && isWinter(it) } ?: DEFAULT_ID

    /** True for [DEFAULT_ID] and remote variants of it (`winter_village_2027`): they all use the Winter Village look. */
    fun isWinter(themeId: String): Boolean = themeId.startsWith(DEFAULT_ID)

    /** The moment the window closes (27 Dec 00:00 local) when [now] is inside it, else null; used to redraw widgets right then. */
    fun closesAt(now: ZonedDateTime): ZonedDateTime? =
        if (inWindow(now)) LocalDate.of(now.year, MONTH, LAST_DAY + 1).atStartOfDay(now.zone) else null

    /** First day of the window in [year], handy for tests and the debug screen. */
    fun start(year: Int): LocalDate = LocalDate.of(year, MONTH, FIRST_DAY)
}
