package com.killersparrow1.clashtrackers.core

import com.killersparrow1.clashtrackers.core.festival.MoonCalendar
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeasonDecorTest {
    @Test fun newYearWindow() {
        assertEquals(Decor.PARTY_HAT, SeasonDecor.forDate(LocalDate.of(2026, 12, 31)))
        assertEquals(Decor.PARTY_HAT, SeasonDecor.forDate(LocalDate.of(2027, 1, 2)))
        assertNull(SeasonDecor.forDate(LocalDate.of(2027, 1, 3)))
    }

    @Test fun winterWindow() {
        assertEquals(Decor.SANTA_HAT, SeasonDecor.forDate(LocalDate.of(2026, 12, 20)))
        assertEquals(Decor.SANTA_HAT, SeasonDecor.forDate(LocalDate.of(2026, 12, 26)))
        assertNull(SeasonDecor.forDate(LocalDate.of(2026, 12, 27)))
    }

    @Test fun autumnWindow() {
        assertEquals(Decor.WITCH_HAT, SeasonDecor.forDate(LocalDate.of(2026, 10, 31)))
        assertNull(SeasonDecor.forDate(LocalDate.of(2026, 12, 6)))
    }

    @Test fun movingWindowsFollowTheCalendar() {
        val lny = MoonCalendar.lunarNewYear(2027)!!
        assertEquals(Decor.LANTERN, SeasonDecor.forDate(lny))
        val diwali = MoonCalendar.diwali(2026)!!
        assertEquals(Decor.DIYA, SeasonDecor.forDate(diwali))
    }
}
