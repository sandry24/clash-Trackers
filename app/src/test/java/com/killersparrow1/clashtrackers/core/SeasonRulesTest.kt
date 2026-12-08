package com.killersparrow1.clashtrackers.core

import java.time.LocalDate
import java.time.MonthDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SeasonRulesTest {
    private val repoFile = java.io.File("../config/seasons.json")

    @Test fun theFileInTheRepoMatchesTheBuiltInDates() {
        val rules = SeasonRules.parse(repoFile.readText())
        assertNotNull(rules)
        for (day in generateSequence(LocalDate.of(2026, 1, 1)) { it.plusDays(1) }.takeWhile { it.year == 2026 }) {
            assertEquals("$day", SeasonRules.pick(day, SeasonRules.DEFAULT), SeasonRules.pick(day, SeasonRules.effective(rules)))
        }
    }

    @Test fun aFileCanMoveOrSwitchOffADecoration() {
        val rules = SeasonRules.parse(
            """{"version":1,"decor":[{"id":"WITCH_HAT","from":"10-20","to":"10-25"},{"id":"PARTY_HAT","enabled":false,"from":"12-31","to":"01-02"}]}""",
        )!!
        val eff = SeasonRules.effective(rules)
        assertEquals(Decor.WITCH_HAT, SeasonRules.pick(LocalDate.of(2026, 10, 21), eff))
        assertNull(SeasonRules.pick(LocalDate.of(2026, 10, 30), eff))
        assertNull(SeasonRules.pick(LocalDate.of(2026, 12, 31), eff))
        assertEquals(Decor.SANTA_HAT, SeasonRules.pick(LocalDate.of(2026, 12, 22), eff))
    }

    @Test fun badEntriesAreSkippedAndBadFilesRejected() {
        assertNull(SeasonRules.parse("not json"))
        assertNull(SeasonRules.parse("""{"version":2,"decor":[]}"""))
        // Unknown decoration, a window longer than 14 days and a bad date are all dropped.
        assertNull(SeasonRules.parse("""{"version":1,"decor":[{"id":"NOPE","from":"01-01","to":"01-02"},{"id":"WITCH_HAT","from":"09-01","to":"11-01"},{"id":"DIYA","from":"13-40","to":"01-01"}]}"""))
    }

    @Test fun windowsWrapOverNewYear() {
        val r = SeasonRule(Decor.PARTY_HAT, MonthDay.of(12, 31), MonthDay.of(1, 2))
        assertEquals(true, r.matches(LocalDate.of(2027, 1, 1)))
        assertEquals(false, r.matches(LocalDate.of(2027, 1, 3)))
    }
}
