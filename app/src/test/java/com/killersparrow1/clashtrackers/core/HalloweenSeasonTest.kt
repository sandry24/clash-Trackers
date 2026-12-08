package com.killersparrow1.clashtrackers.core

import java.time.LocalDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HalloweenSeasonTest {
    @Test fun windowEdges() {
        assertFalse(HalloweenSeason.inWindow(LocalDateTime.of(2026, 10, 23, 23, 59)))
        assertTrue(HalloweenSeason.inWindow(LocalDateTime.of(2026, 10, 24, 0, 0)))
        assertTrue(HalloweenSeason.inWindow(LocalDateTime.of(2026, 10, 31, 12, 0)))
        assertTrue(HalloweenSeason.inWindow(LocalDateTime.of(2026, 11, 1, 23, 59)))
        assertFalse(HalloweenSeason.inWindow(LocalDateTime.of(2026, 11, 2, 0, 0)))
    }
}
