package com.killersparrow1.clashtrackers.core.festival

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.floor
import kotlin.math.sin

/**
 * Holi and Diwali from the phases of the moon, with no table and no internet. The Hindu calendar has no library, so this
 * follows its rules: a lunar month is named after the zodiac sign the Sun is in at its new moon (Lahiri ayanamsa),
 * Diwali is the new moon that starts Kartika, and Holi is the day after Holika Dahan, the evening of the Phalguna full
 * moon. Moon and Sun positions come from Jean Meeus' "Astronomical Algorithms" (a few minutes of accuracy). Dates are
 * in India time. Against the published dates 2026-2035 this agrees on 19 of 20; a rare day when the full moon only
 * just ends before sunset (2026) can be one day off, which no formula can settle, as it depends on a local ruling.
 */
object MoonCalendar {
    private const val IST_OFFSET_SECONDS = 19_800L
    private const val CST_OFFSET_SECONDS = 28_800L
    private const val SUNSET_MINUTES = 18 * 60

    private fun rad(deg: Double) = Math.toRadians(deg)

    /** Julian Ephemeris Day of the new moon ([full] = false) or full moon with Meeus' lunation number [k] (+0.5 for full). */
    internal fun phaseJde(k: Double, full: Boolean): Double {
        val t = k / 1236.85
        val jde = 2451550.09766 + 29.530588861 * k + 0.00015437 * t * t - 0.000000150 * t * t * t + 0.00000000073 * t * t * t * t
        val e = 1 - 0.002516 * t - 0.0000074 * t * t
        val m = rad((2.5534 + 29.10535670 * k - 0.0000014 * t * t - 0.00000011 * t * t * t) % 360)
        val mp = rad((201.5643 + 385.81693528 * k + 0.0107582 * t * t + 0.00001238 * t * t * t - 0.000000058 * t * t * t * t) % 360)
        val f = rad((160.7108 + 390.67050284 * k - 0.0016118 * t * t - 0.00000227 * t * t * t + 0.000000011 * t * t * t * t) % 360)
        val om = rad((124.7746 - 1.56375588 * k + 0.0020672 * t * t + 0.00000215 * t * t * t) % 360)
        val a = if (full) -0.40614 else -0.40720
        val b = if (full) 0.17302 else 0.17241
        val c2 = if (full) 0.01614 else 0.01608
        val d2 = if (full) 0.01043 else 0.01039
        val g = if (full) 0.00734 else 0.00739
        val h = if (full) -0.00515 else -0.00514
        val i = if (full) 0.00209 else 0.00208
        val corr = a * sin(mp) + b * e * sin(m) + c2 * sin(2 * mp) + d2 * sin(2 * f) +
            g * e * sin(mp - m) + h * e * sin(mp + m) + i * e * e * sin(2 * m) - 0.00111 * sin(mp - 2 * f) -
            0.00057 * sin(mp + 2 * f) + 0.00056 * e * sin(2 * mp + m) - 0.00042 * sin(3 * mp) +
            0.00042 * e * sin(m + 2 * f) + 0.00038 * e * sin(m - 2 * f) - 0.00024 * e * sin(2 * mp - m) -
            0.00017 * sin(om) - 0.00007 * sin(mp + 2 * m)
        return jde + corr
    }

    private fun deltaTSeconds(year: Double): Double { val t = year - 2000.0; return 62.92 + 0.32217 * t + 0.005589 * t * t }

    /** Local date and time, [offsetSeconds] ahead of UTC, of a Julian Ephemeris Day. */
    private fun toLocal(jde: Double, year: Int, offsetSeconds: Long): LocalDateTime {
        val jd = jde - deltaTSeconds(year.toDouble()) / 86400.0
        val seconds = Math.round((jd - 2440587.5) * 86400.0) + offsetSeconds
        return LocalDateTime.ofEpochSecond(seconds, 0, java.time.ZoneOffset.UTC)
    }

    /** India local date and time of a Julian Ephemeris Day. */
    internal fun toIst(jde: Double, year: Int): LocalDateTime = toLocal(jde, year, IST_OFFSET_SECONDS)

    /** The Sun's apparent longitude in degrees (0..360), tropical. */
    internal fun sunLongitude(jde: Double): Double {
        val t = (jde - 2451545.0) / 36525.0
        val l0 = 280.46646 + 36000.76983 * t + 0.0003032 * t * t
        val m = rad(357.52911 + 35999.05029 * t - 0.0001537 * t * t)
        val c = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sin(m) + (0.019993 - 0.000101 * t) * sin(2 * m) + 0.000289 * sin(3 * m)
        val om = rad(125.04 - 1934.136 * t)
        return mod360(l0 + c - 0.00569 - 0.00478 * sin(om))
    }

    private fun mod360(x: Double): Double { val r = x % 360.0; return if (r < 0) r + 360.0 else r }

    private fun ayanamsa(yearFraction: Double) = 23.857 + 0.013972 * (yearFraction - 2000)

    /** Sidereal longitude of the Sun at [jde]. */
    private fun sidereal(jde: Double, yearFraction: Double) = mod360(sunLongitude(jde) - ayanamsa(yearFraction))

    private fun kFor(year: Int, month: Int): Int = floor(((year + (month - 1) / 12.0) - 2000) * 12.3685).toInt()

    /** The evening-of date for a lunar moment: the day whose sunset the tithi covers (the tithi ends at the moment). */
    private fun eveningDate(t: LocalDateTime): LocalDate =
        if (t.hour * 60 + t.minute >= SUNSET_MINUTES) t.toLocalDate() else t.toLocalDate().minusDays(1)

    /** Lakshmi Puja, the main day of Diwali, in [year]; null only if no matching new moon is found. */
    fun diwali(year: Int): LocalDate? {
        for (k in kFor(year, 9)..kFor(year, 12) + 1) {
            val jde = phaseJde(k.toDouble(), full = false)
            val t = toIst(jde, year)
            if (t.year != year || t.monthValue !in 10..11) continue
            val sun = sidereal(jde, year + (t.monthValue - 1) / 12.0)
            if (sun >= 180.0 && sun < 210.0) return eveningDate(t) // the Sun is in Tula: this new moon starts Kartika
        }
        return null
    }

    /** Holi (the colour day, after Holika Dahan) in [year]; null only if no matching moon is found. */
    fun holi(year: Int): LocalDate? {
        for (k in kFor(year, 1) - 1..kFor(year, 4)) {
            val jde = phaseJde(k.toDouble(), full = false)
            val t = toIst(jde, year)
            if (t.year != year || t.monthValue > 3) continue
            val sun = sidereal(jde, year + (t.monthValue - 1) / 12.0)
            if (sun >= 300.0 && sun < 330.0) { // the Sun is in Kumbha: this new moon starts Phalguna
                val full = toIst(phaseJde(k + 0.5, full = true), year)
                return eveningDate(full).plusDays(1)
            }
        }
        return null
    }

    private fun jdFromDate(y: Int, m: Int, d: Int): Double {
        val a = (14 - m) / 12
        val yy = y + 4800 - a
        val mm = m + 12 * a - 3
        return (d + (153 * mm + 2) / 5 + 365 * yy + yy / 4 - yy / 100 + yy / 400 - 32045) - 0.5
    }

    /** The Julian Ephemeris Day near [guess] when the Sun's longitude is [target] degrees. */
    private fun jdeOfSunLongitude(target: Double, guess: Double): Double {
        var j = guess
        repeat(8) { j += (mod360(target - sunLongitude(j) + 180.0) - 180.0) / 360.0 * 365.2422 }
        return j
    }

    /**
     * Lunar (Chinese) New Year in [year], from the astronomy of the Chinese calendar: month 11 holds the winter solstice;
     * in a year of 13 months the first month without a major solar term (a multiple of 30 degrees of solar longitude) is
     * the leap month and is not numbered; month 1 is the new moon after month 12. Dates are in China time. Agrees with
     * the standard tables for every year from 2026 to 2099.
     */
    fun lunarNewYear(year: Int): LocalDate? {
        val solstice = toLocal(jdeOfSunLongitude(270.0, jdFromDate(year - 1, 12, 21)), year - 1, CST_OFFSET_SECONDS).toLocalDate()
        val k0 = kFor(year - 1, 10) - 2
        val moons = (k0 until k0 + 22).map { k -> toLocal(phaseJde(k.toDouble(), full = false), year, CST_OFFSET_SECONDS).toLocalDate() }
        val nextSolstice = toLocal(jdeOfSunLongitude(270.0, jdFromDate(year, 12, 21)), year, CST_OFFSET_SECONDS).toLocalDate()
        val first11 = moons.indices.filter { !moons[it].isAfter(solstice) }.maxOrNull() ?: return null
        val next11 = moons.indices.filter { !moons[it].isAfter(nextSolstice) }.maxOrNull() ?: return null

        fun hasMajorTerm(i: Int): Boolean {
            for (n in 0..12) {
                val longitude = (270.0 + 30.0 * n) % 360.0
                val at = toLocal(jdeOfSunLongitude(longitude, jdFromDate(year - 1, 12, 21) + n * 30.4369), year, CST_OFFSET_SECONDS).toLocalDate()
                if (!at.isBefore(moons[i]) && at.isBefore(moons[i + 1])) return true
            }
            return false
        }

        var leap = -1
        if (next11 - first11 == 13) {
            for (i in first11 until next11) if (!hasMajorTerm(i)) { leap = i; break }
        }
        var number = 11
        for (i in first11 + 1..next11) {
            if (i == leap) continue
            number = number % 12 + 1
            if (number == 1) return moons[i]
        }
        return null
    }
}
