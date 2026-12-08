package com.killersparrow1.clashtrackers.core.festival

import java.io.File
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FestivalPlannerTest {
    private val ny = ZoneId.of("America/New_York")
    private val kolkata = ZoneId.of("Asia/Kolkata")

    private fun fest(id: String, rec: Recurrence, prio: Int = 10, time: String = "09:00", cat: FestivalCategory = FestivalCategory.FUN, enabled: Boolean = true) =
        Festival(id, id.uppercase(), cat, rec, LocalTime.parse(time), "Hi {username}", "Body {name}", prio, enabled)

    private val on = FestivalPrefs(master = true)
    private val rules = CalendarRules
    private fun asset() = FestivalCatalogParser.parse(File("src/main/assets/festivals.json").readText())!!

    // Expansion -----------------------------------------------------------------------------------------------

    @Test fun fixedRollsAcrossTheYearBoundary() {
        val f = fest("ny", Recurrence.Fixed(1, 1))
        assertEquals(listOf(LocalDate.of(2027, 1, 1)), FestivalExpander.dates(f, LocalDate.of(2026, 12, 25), LocalDate.of(2027, 1, 8), rules))
        val occ = Occurrence(f, LocalDate.of(2027, 1, 1))
        assertEquals("ny_2027", occ.key)
    }

    @Test fun leapDayIsSkippedInCommonYears() {
        val f = fest("leap", Recurrence.Fixed(2, 29))
        assertTrue(FestivalExpander.dates(f, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 3, 31), rules).isEmpty())
        assertEquals(1, FestivalExpander.dates(f, LocalDate.of(2028, 2, 1), LocalDate.of(2028, 3, 31), rules).size)
    }

    @Test fun thanksgivingIsTheFourthThursdayOfNovember() {
        val f = fest("tg", Recurrence.NthWeekday(11, DayOfWeek.THURSDAY, 4))
        fun on(y: Int) = FestivalExpander.dates(f, LocalDate.of(y, 11, 1), LocalDate.of(y, 11, 30), rules)
        assertEquals(listOf(LocalDate.of(2025, 11, 27)), on(2025))
        assertEquals(listOf(LocalDate.of(2026, 11, 26)), on(2026))
        assertEquals(listOf(LocalDate.of(2027, 11, 25)), on(2027))
    }

    @Test fun aFifthWeekdayThatDoesNotExistIsSkipped() {
        val f = fest("x", Recurrence.NthWeekday(2, DayOfWeek.MONDAY, 5)) // Feb 2026 has four Mondays
        assertTrue(FestivalExpander.dates(f, LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28), rules).isEmpty())
    }

    @Test fun tableHitsAndMisses() {
        val f = fest("easter", Recurrence.Table(listOf(LocalDate.of(2026, 4, 5), LocalDate.of(2027, 3, 28))))
        assertEquals(listOf(LocalDate.of(2026, 4, 5)), FestivalExpander.dates(f, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 14), rules))
        assertTrue(FestivalExpander.dates(f, LocalDate.of(2028, 4, 1), LocalDate.of(2028, 4, 14), rules).isEmpty()) // 2028 not in the table
    }

    @Test fun everyCalendarRuleGivesADateForEveryYearUpToTwentySixty() {
        for (id in listOf("lunar_new_year", "holi", "diwali")) {
            val f = asset().festivals.first { it.id == id }
            for (y in 2026..2060) assertTrue("$id $y", FestivalExpander.dates(f, LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31), rules).isNotEmpty())
        }
    }

    // Dedup -----------------------------------------------------------------------------------------------------

    @Test fun dedupKeyStopsTheSameYearFiringTwice() {
        val cat = FestivalCatalog(1, listOf(fest("xmas", Recurrence.Fixed(12, 25))))
        val now = ZonedDateTime.of(2026, 12, 20, 12, 0, 0, 0, kolkata)
        assertEquals(1, FestivalPlanner.plan(cat, on, now, emptySet(), 0, rules).size)
        assertTrue(FestivalPlanner.plan(cat, on, now, setOf("xmas_2026"), 0, rules).isEmpty())
        // next year's key is different
        val next = ZonedDateTime.of(2027, 12, 20, 12, 0, 0, 0, kolkata)
        assertEquals(1, FestivalPlanner.plan(cat, on, next, setOf("xmas_2026"), 0, rules).size)
    }

    @Test fun pruneForgetsOldKeys() {
        val kept = FestivalPlanner.prune(setOf("a_2024", "b_2025", "c_2026"), LocalDate.of(2026, 12, 4))
        assertEquals(setOf("b_2025", "c_2026"), kept) // 31 Dec 2024 is more than 400 days back
    }

    // Time maths --------------------------------------------------------------------------------------------------

    @Test fun quietHoursClampTo0900() {
        assertEquals(LocalTime.of(9, 0), FestivalPlanner.clampQuiet(LocalTime.of(7, 59)))
        assertEquals(LocalTime.of(9, 0), FestivalPlanner.clampQuiet(LocalTime.of(21, 1)))
        assertEquals(LocalTime.of(9, 0), FestivalPlanner.clampQuiet(LocalTime.of(0, 5)))
        assertEquals(LocalTime.of(8, 0), FestivalPlanner.clampQuiet(LocalTime.of(8, 0)))
        assertEquals(LocalTime.of(21, 0), FestivalPlanner.clampQuiet(LocalTime.of(21, 0)))
        assertEquals(LocalTime.of(13, 30), FestivalPlanner.clampQuiet(LocalTime.of(13, 30)))
    }

    @Test fun springForwardDelayIsRealElapsedTime() {
        // US spring-forward 2026-03-08: from Sat 12:00 to Sun 12:00 local is 23 real hours, not 24.
        val now = ZonedDateTime.of(2026, 3, 7, 12, 0, 0, 0, ny)
        val send = FestivalPlanner.sendTime(LocalDate.of(2026, 3, 8), LocalTime.of(12, 0), false, ny)
        assertEquals(Duration.ofHours(23), FestivalPlanner.delay(now, send))
    }

    @Test fun fallBackDelayIsRealElapsedTime() {
        // US fall-back 2026-11-01: from Sat 12:00 to Sun 12:00 local is 25 real hours.
        val now = ZonedDateTime.of(2026, 10, 31, 12, 0, 0, 0, ny)
        val send = FestivalPlanner.sendTime(LocalDate.of(2026, 11, 1), LocalTime.of(12, 0), false, ny)
        assertEquals(Duration.ofHours(25), FestivalPlanner.delay(now, send))
    }

    @Test fun aSendTimeInTheSpringForwardGapStillExists() {
        // 02:30 does not exist on 2026-03-08 in New York; quiet hours move it to 09:00 anyway, and 09:00 is valid.
        val send = FestivalPlanner.sendTime(LocalDate.of(2026, 3, 8), LocalTime.of(2, 30), false, ny)
        assertEquals(LocalTime.of(9, 0), send.toLocalTime())
    }

    @Test fun dayBeforeMovesTheSendDate() {
        val s = FestivalPlanner.sendTime(LocalDate.of(2026, 12, 25), LocalTime.of(9, 0), true, kolkata)
        assertEquals(LocalDate.of(2026, 12, 24), s.toLocalDate())
    }

    // Planning --------------------------------------------------------------------------------------------------

    @Test fun oneNotificationPerDayHighestPriorityWinsOthersFoldIn() {
        val cat = FestivalCatalog(1, listOf(fest("low", Recurrence.Fixed(12, 25), prio = 1), fest("high", Recurrence.Fixed(12, 25), prio = 9)))
        val plan = FestivalPlanner.plan(cat, on, ZonedDateTime.of(2026, 12, 20, 12, 0, 0, 0, kolkata), emptySet(), 0, rules)
        assertEquals(1, plan.size)
        assertEquals("high", plan[0].winner.festival.id)
        assertEquals(listOf("low"), plan[0].also.map { it.festival.id })
        assertTrue(FestivalPlanner.body(plan[0], "Sam").endsWith("Also: LOW"))
        assertEquals(listOf("high_2026", "low_2026"), plan[0].keys)
    }

    @Test fun capsAtTenKeepingHigherPriorityThenNearest() {
        val list = (1..14).map { fest("f$it", Recurrence.Fixed(12, 10 + (it % 14)), prio = it) }
        val plan = FestivalPlanner.plan(FestivalCatalog(1, list), on, ZonedDateTime.of(2026, 12, 9, 12, 0, 0, 0, kolkata), emptySet(), 0, rules)
        assertEquals(10, plan.size)
        assertFalse(plan.any { it.winner.festival.priority <= 4 }) // the four lowest are dropped
    }

    @Test fun horizonIsFourteenDays() {
        val cat = FestivalCatalog(1, listOf(fest("near", Recurrence.Fixed(12, 18)), fest("far", Recurrence.Fixed(12, 25))))
        val plan = FestivalPlanner.plan(cat, on, ZonedDateTime.of(2026, 12, 4, 12, 0, 0, 0, kolkata), emptySet(), 0, rules)
        assertEquals(listOf("near"), plan.map { it.winner.festival.id }) // 25 Dec is 21 days away
    }

    @Test fun masterSwitchStopsEverything() {
        val cat = FestivalCatalog(1, listOf(fest("a", Recurrence.Fixed(12, 8))))
        val now = ZonedDateTime.of(2026, 12, 4, 12, 0, 0, 0, kolkata)
        assertEquals(1, FestivalPlanner.plan(cat, on, now, emptySet(), 0, rules).size)
        assertTrue(FestivalPlanner.plan(cat, FestivalPrefs(master = false), now, emptySet(), 0, rules).isEmpty())
    }

    @Test fun categoryTogglesAndDisabledEntriesAreSkipped() {
        val cat = FestivalCatalog(1, listOf(
            fest("c", Recurrence.Fixed(12, 8), cat = FestivalCategory.CULTURAL),
            fest("f", Recurrence.Fixed(12, 9), cat = FestivalCategory.FUN),
            fest("off", Recurrence.Fixed(12, 10), enabled = false),
        ))
        val now = ZonedDateTime.of(2026, 12, 4, 12, 0, 0, 0, kolkata)
        assertEquals(listOf("f"), FestivalPlanner.plan(cat, on.copy(cultural = false), now, emptySet(), 0, rules).map { it.winner.festival.id })
    }

    @Test fun staleInstallsAreSkippedAfterNinetyDays() {
        val cat = FestivalCatalog(1, listOf(fest("a", Recurrence.Fixed(12, 8))))
        val now = ZonedDateTime.of(2026, 12, 4, 12, 0, 0, 0, kolkata)
        val ms = now.toInstant().toEpochMilli()
        assertEquals(1, FestivalPlanner.plan(cat, on, now, emptySet(), ms - Duration.ofDays(89).toMillis(), rules).size)
        assertTrue(FestivalPlanner.plan(cat, on, now, emptySet(), ms - Duration.ofDays(91).toMillis(), rules).isEmpty())
    }

    @Test fun blankNameBecomesChief() {
        assertEquals("Hi Chief", FestivalPlanner.render("Hi {username}", "  ", "X", 2026))
        assertEquals("Hi Chief", FestivalPlanner.render("Hi {username}", null, "X", 2026))
        assertEquals("Hi Sam", FestivalPlanner.render("Hi {username}", " Sam ", "X", 2026))
    }
}
