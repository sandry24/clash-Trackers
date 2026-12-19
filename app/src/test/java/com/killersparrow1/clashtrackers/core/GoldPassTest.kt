package com.killersparrow1.clashtrackers.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoldPassTest {
    private val day = 86_400L

    @Test fun twentyPercentOffTenDaysIsEightDays() {
        assertEquals(8 * day, GoldPassReduction(builderPercent = 20).reduce(10 * day, JobCategory.BUILDER))
    }

    @Test fun boostedTimesRoundDownLikeTheGame() {
        val hour = 3600L
        val gp = GoldPassReduction(builderPercent = 20, researchPercent = 10)
        // Under 30 minutes nothing is rounded off: 20 m at -20% is 16 m.
        assertEquals(16 * 60L, gp.reduce(20 * 60, JobCategory.BUILDER))
        // Up to a day, down to 10 minutes: 12 h at -20% is 9 h 36 m, shown in game as 9 h 30 m.
        assertEquals(9 * hour + 30 * 60, gp.reduce(12 * hour, JobCategory.BUILDER))
        // 1 day at -10% is 21 h 36 m, so 21 h 30 m.
        assertEquals(21 * hour + 30 * 60, gp.reduce(day, JobCategory.LAB))
        // Longer, down to the hour: 3 days at -10% is 64.8 h, so 64 h.
        assertEquals(64 * hour, gp.reduce(3 * day, JobCategory.LAB))
        // Checked in game at 20%: Bomb 3 h shows 2 h 20 m, Spring Trap 4 h shows 3 h 10 m, Hidden Tesla 1 d 18 h shows 1 d 9 h.
        assertEquals(2 * hour + 20 * 60, gp.reduce(3 * hour, JobCategory.BUILDER))
        assertEquals(3 * hour + 10 * 60, gp.reduce(4 * hour, JobCategory.BUILDER))
        assertEquals(day + 9 * hour, gp.reduce(day + 18 * hour, JobCategory.BUILDER))
        // Prices are not rounded down: 1,000,000 at -20% is 800,000.
        assertEquals(800_000L, gp.price(1_000_000, JobCategory.BUILDER))
    }

    @Test fun builderAndResearchPercentsAreSeparate() {
        val gp = GoldPassReduction(builderPercent = 10, researchPercent = 15)
        assertEquals(90L, gp.reduce(100, JobCategory.BUILDER))
        assertEquals(85L, gp.reduce(100, JobCategory.LAB))
    }

    @Test fun builderBaseGetsTheBoostsButPetsDoNot() {
        val gp = GoldPassReduction(builderPercent = 10, researchPercent = 20)
        assertEquals(900L, gp.reduce(1000, JobCategory.BB_BUILDER))
        assertEquals(800L, gp.reduce(1000, JobCategory.STAR_LAB))
        assertEquals(1000L, gp.reduce(1000, JobCategory.PET))
    }

    @Test fun noGoldPassChangesNothing() {
        assertEquals(12345L, GoldPassReduction.NONE.reduce(12345, JobCategory.BUILDER))
    }

    @Test fun monthKeyIsUtcCalendarMonth() {
        assertEquals("2026-11", GoldPassLogic.monthKey(1_794_000_000L)) // 2026-11-xx
        assertEquals("2026-12", GoldPassLogic.monthKey(java.time.LocalDate.of(2026, 12, 1).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond()))
        assertEquals("2026-11", GoldPassLogic.monthKey(java.time.LocalDate.of(2026, 12, 1).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond() - 1))
    }

    @Test fun askedOnceAMonth() {
        assertTrue(GoldPassLogic.needsAsk(null, "2026-11", true))
        assertTrue(GoldPassLogic.needsAsk("2026-10", "2026-11", true))
        assertFalse(GoldPassLogic.needsAsk("2026-11", "2026-11", true))
        assertFalse(GoldPassLogic.needsAsk("2026-10", "2026-11", false))
    }

    @Test fun bannerAsksAtDay4And8OnlyForGoldBelowTarget() {
        assertEquals(null, GoldPassLogic.bannerTarget(3, true, 10))
        assertEquals(15, GoldPassLogic.bannerTarget(4, true, 10))
        assertEquals(15, GoldPassLogic.bannerTarget(7, true, 10))
        assertEquals(null, GoldPassLogic.bannerTarget(5, true, 15))
        assertEquals(20, GoldPassLogic.bannerTarget(8, true, 15))
        assertEquals(20, GoldPassLogic.bannerTarget(31, true, 10))
        assertEquals(null, GoldPassLogic.bannerTarget(9, true, 20))
        assertEquals(null, GoldPassLogic.bannerTarget(9, false, 0))
    }

    @Test fun dayOfSeasonIsUtcCalendarDay() {
        assertEquals(1, GoldPassLogic.dayOfSeason(java.time.LocalDate.of(2026, 11, 1).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond()))
        assertEquals(30, GoldPassLogic.dayOfSeason(java.time.LocalDate.of(2026, 11, 30).atTime(23, 59).toEpochSecond(java.time.ZoneOffset.UTC)))
    }
}
