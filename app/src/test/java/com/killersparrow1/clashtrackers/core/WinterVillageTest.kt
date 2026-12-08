package com.killersparrow1.clashtrackers.core

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WinterVillageTest {
    private fun at(y: Int, m: Int, d: Int, h: Int, mi: Int, s: Int, nano: Int = 0) = LocalDateTime.of(y, m, d, h, mi, s, nano)

    @Test fun windowBoundaries() {
        assertFalse(WinterVillage.inWindow(at(2026, 12, 19, 23, 59, 59, 999_000_000)))
        assertTrue(WinterVillage.inWindow(at(2026, 12, 20, 0, 0, 0)))
        assertTrue(WinterVillage.inWindow(at(2026, 12, 26, 23, 59, 59, 999_000_000)))
        assertFalse(WinterVillage.inWindow(at(2026, 12, 27, 0, 0, 0)))
    }

    @Test fun otherMonthsAreOutside() {
        assertFalse(WinterVillage.inWindow(at(2026, 11, 22, 12, 0, 0)))
        assertFalse(WinterVillage.inWindow(at(2027, 1, 22, 12, 0, 0)))
    }

    @Test fun remoteCanOnlyDisable() {
        val inside = at(2026, 12, 22, 12, 0, 0)
        val outside = at(2026, 12, 28, 12, 0, 0)
        assertTrue(WinterVillage.isActive(inside, null))
        assertTrue(WinterVillage.isActive(inside, true))
        assertFalse(WinterVillage.isActive(inside, false))
        // "enabled" outside the window must not widen it.
        assertFalse(WinterVillage.isActive(outside, true))
        assertFalse(WinterVillage.isActive(outside, null))
    }

    @Test fun usesTheDeviceZoneWallClock() {
        // 20 Dec 00:00 in Kolkata is still 19 Dec in New York.
        val instant = ZonedDateTime.of(2026, 12, 20, 0, 0, 0, 0, ZoneId.of("Asia/Kolkata")).toInstant()
        assertTrue(WinterVillage.inWindow(instant.atZone(ZoneId.of("Asia/Kolkata"))))
        assertFalse(WinterVillage.inWindow(instant.atZone(ZoneId.of("America/New_York"))))
    }

    @Test fun themeIdFallsBackToDefault() {
        assertEquals("winter_village", WinterVillage.themeId(null))
        assertEquals("winter_village", WinterVillage.themeId("  "))
        assertEquals("winter_village", WinterVillage.themeId("neon"))
        assertEquals("winter_village_2027", WinterVillage.themeId("winter_village_2027"))
        assertTrue(WinterVillage.isWinter("winter_village_2027"))
        assertFalse(WinterVillage.isWinter("dark"))
    }

    @Test fun closesAtMidnightAfterThe26th() {
        val z = ZoneId.of("Asia/Kolkata")
        assertEquals(ZonedDateTime.of(2026, 12, 27, 0, 0, 0, 0, z), WinterVillage.closesAt(ZonedDateTime.of(2026, 12, 22, 9, 0, 0, 0, z)))
        assertEquals(null, WinterVillage.closesAt(ZonedDateTime.of(2026, 12, 27, 0, 0, 0, 0, z)))
        assertEquals(null, WinterVillage.closesAt(ZonedDateTime.of(2026, 12, 4, 9, 0, 0, 0, z)))
    }
}

class ClashmasTreeYearTest {
    private val bundled = (2012..2025).toList()

    @org.junit.Test fun usesTheCurrentYearWhenItExists() {
        org.junit.Assert.assertEquals(2025, com.killersparrow1.clashtrackers.widget.ClashmasTree.pickYear(bundled, 2025))
        org.junit.Assert.assertEquals(2026, com.killersparrow1.clashtrackers.widget.ClashmasTree.pickYear(bundled + 2026, 2026))
    }

    @org.junit.Test fun fallsBackToTheNewestEarlierYear() {
        org.junit.Assert.assertEquals(2025, com.killersparrow1.clashtrackers.widget.ClashmasTree.pickYear(bundled, 2026))
        org.junit.Assert.assertEquals(2025, com.killersparrow1.clashtrackers.widget.ClashmasTree.pickYear(bundled, 2040))
    }

    @org.junit.Test fun nothingAvailableMeansNoTree() {
        org.junit.Assert.assertNull(com.killersparrow1.clashtrackers.widget.ClashmasTree.pickYear(emptyList(), 2026))
        org.junit.Assert.assertNull(com.killersparrow1.clashtrackers.widget.ClashmasTree.pickYear(bundled, 2011))
    }
}

class ClashmasTreeWikiUrlTest {
    @org.junit.Test fun wikiUrlMatchesTheKnownTwentyTwentySixFile() {
        org.junit.Assert.assertEquals(
            "https://static.wikia.nocookie.net/clashofclans/images/4/4d/Clashmas_Tree_2026.png/revision/latest/scale-to-width-down/160",
            com.killersparrow1.clashtrackers.widget.ClashmasTree.wikiUrl(2026),
        )
    }
}
