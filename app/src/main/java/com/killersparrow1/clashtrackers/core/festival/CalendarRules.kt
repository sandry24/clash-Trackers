package com.killersparrow1.clashtrackers.core.festival

import java.time.LocalDate
import java.time.chrono.HijrahDate

/**
 * Dates of festivals that follow a moon calendar, worked out on the phone for any year (no table, no internet):
 * Easter by the Gregorian computus, Eid by the Islamic calendar built into Java (Umm al-Qura, valid 1882-2174),
 * Lunar New Year, Holi and Diwali by [MoonCalendar] (the astronomy of the Chinese and Hindu calendars).
 */
object CalendarRules {
    /** The dates of rule [name] that fall in [year] (one, or two for a Hijri date that happens twice in a year). */
    fun datesIn(name: String, year: Int, month: Int, day: Int): List<LocalDate> = when (name) {
    "easter" -> listOf(easter(year))
    "lunar_new_year" -> listOfNotNull(MoonCalendar.lunarNewYear(year))
    "holi" -> listOfNotNull(MoonCalendar.holi(year))
    "diwali" -> listOfNotNull(MoonCalendar.diwali(year))
    "hijri" -> hijri(year, month, day)
    else -> emptyList()
    }

    val KNOWN = setOf("easter", "lunar_new_year", "holi", "diwali", "hijri")

    /** Western Easter Sunday (anonymous Gregorian algorithm). */
    fun easter(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }

    /** Every Gregorian date in [year] on which the Islamic date is [month]/[day]. */
    fun hijri(year: Int, month: Int, day: Int): List<LocalDate> {
        val approx = Math.floor((year - 622) * 33.0 / 32.0).toInt()
        return (approx - 2..approx + 2).mapNotNull { h ->
            runCatching { LocalDate.from(HijrahDate.of(h, month, day)) }.getOrNull()
        }.filter { it.year == year }.distinct().sorted()
    }
}
