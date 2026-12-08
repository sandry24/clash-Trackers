package com.killersparrow1.clashtrackers.core.festival

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FestivalCatalogTest {
    private fun asset(): FestivalCatalog {
        val text = File("src/main/assets/festivals.json").readText()
        return FestivalCatalogParser.parse(text)!!
    }

    private fun entry(id: String, name: String = "N", extra: String = "") = """
        {"id":"$id","name":"$name","category":"fun","recurrence":{"type":"fixed","month":3,"day":4},
         "notifyLocalTime":"09:00","titleTemplate":"T {username}","bodyTemplate":"B","priority":5,"enabled":true$extra}"""

    @Test fun bundledCatalogParsesWithAllTwentyOneEntries() {
        val c = asset()
        assertEquals(21, c.festivals.size)
        assertTrue(c.festivals.map { it.id }.containsAll(listOf("new_year", "lunar_new_year", "holi", "diwali", "halloween", "clashmas", "april_fools")))
    }

    @Test fun newCatalogueRecurrenceKindsAreRead() {
        val c = asset().festivals.associateBy { it.id }
        assertEquals(Recurrence.Fixed(1, 1), c.getValue("new_year").recurrence)
        assertEquals(Recurrence.Rule("lunar_new_year"), c.getValue("lunar_new_year").recurrence)
        assertEquals(Recurrence.Rule("holi"), c.getValue("holi").recurrence)
        assertEquals(Recurrence.Rule("diwali"), c.getValue("diwali").recurrence)
        assertEquals(3, c.getValue("new_year").durationDays)
    }

    @Test fun remoteWinsByIdAndAddsNewEntries() {
        val a = asset()
        val remote = FestivalCatalogParser.parse("""{"version":7,"festivals":[${entry("clashmas", "Remote Xmas")},${entry("extra_day")}]}""")!!
        val m = FestivalCatalogParser.merge(a, remote)
        assertEquals("Remote Xmas", m.festivals.first { it.id == "clashmas" }.name)
        assertEquals(22, m.festivals.size)
        assertEquals(7, m.version)
    }

    @Test fun invalidRemoteFallsBackToAsset() {
        val a = asset()
        for (bad in listOf(
            "not json",
            """{"festivals":[{"id":"x"}]}""",
            """{"festivals":[${entry("a")},${entry("a")}]}""", // duplicate id
            """{"festivals":[{"id":"x","name":"N","category":"religion","recurrence":{"type":"fixed","month":1,"day":1},"notifyLocalTime":"09:00","titleTemplate":"t","bodyTemplate":"b","priority":1,"enabled":true}]}""",
            """{"festivals":[{"id":"x","name":"N","category":"fun","recurrence":{"type":"fixed","month":13,"day":1},"notifyLocalTime":"09:00","titleTemplate":"t","bodyTemplate":"b","priority":1,"enabled":true}]}""",
            """{"festivals":[{"id":"x","name":"N","category":"fun","recurrence":{"type":"table","dates":["2026-02-30"]},"notifyLocalTime":"09:00","titleTemplate":"t","bodyTemplate":"b","priority":1,"enabled":true}]}""",
        )) {
            assertNull(bad, FestivalCatalogParser.parse(bad))
            assertEquals(a, FestivalCatalogParser.merge(a, FestivalCatalogParser.parse(bad)))
        }
    }

    @Test fun remoteCanDisableAnEntry() {
        val remote = FestivalCatalogParser.parse("""{"festivals":[${entry("clashmas", extra = "").replace("\"enabled\":true", "\"enabled\":false")}]}""")!!
        val m = FestivalCatalogParser.merge(asset(), remote)
        assertTrue(!m.festivals.first { it.id == "clashmas" }.enabled)
    }

    @Test fun weekdayAcceptsNamesAndNumbers() {
        val r = """{"festivals":[{"id":"w","name":"N","category":"fun","recurrence":{"type":"nth_weekday","month":11,"weekday":4,"nth":4},"notifyLocalTime":"09:00","titleTemplate":"t","bodyTemplate":"b","priority":1,"enabled":true}]}"""
        assertNotNull(FestivalCatalogParser.parse(r))
    }
}
