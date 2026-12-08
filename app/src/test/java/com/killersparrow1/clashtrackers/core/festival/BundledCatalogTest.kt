package com.killersparrow1.clashtrackers.core.festival

import java.io.File
import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/** Reads the real assets/festivals.json that ships in the app. */
class BundledCatalogTest {
    private fun load(): FestivalCatalog {
        val f = listOf("src/main/assets/festivals.json", "app/src/main/assets/festivals.json").map(::File).first { it.exists() }
        return FestivalCatalogParser.parse(f.readText()) ?: error("festivals.json must parse")
    }

    private val approvedRagebait = setOf("halloween", "free_loot_day", "wall_upgrade_day", "builder_potion_day", "clan_games", "raid_weekend", "archer_queen_day", "april_fools")

    @Test fun twentyOneFestivalsWithPersonalization() {
        val c = load()
        assertEquals(21, c.festivals.size)
        val dynamic = setOf("raid_weekend", "clan_games", "war_league_fest", "gold_rush", "capital_raids_fest")
        assertTrue("game mechanics belong to the Clash tab, not here", c.festivals.none { it.id in dynamic })
        for (f in c.festivals) {
            val p = f.personalization ?: error("${f.id} has no personalization")
            assertTrue(f.id, p.rules.isNotEmpty())
            assertTrue(f.id, f.bodyTemplates.isNotEmpty())
        }
    }

    @Test fun everyRuleHasTheSixEverydayStylesAndRagebaitOnlyOnTheApprovedEight() {
        for (f in load().festivals) for (r in f.personalization!!.rules) {
            for (s in WishStyle.EVERYDAY) assertTrue("${f.id}/${r.id} lacks ${s.key}", s in r.messages)
            if (WishStyle.RAGEBAIT in r.messages) assertTrue("${f.id} must not have ragebait", f.id in approvedRagebait)
        }
    }

    @Test fun styleTextsDifferWithinARule() {
        for (f in load().festivals) for (r in f.personalization!!.rules) {
            val texts = WishStyle.entries.mapNotNull { r.messages[it] }
            assertEquals("${f.id}/${r.id} repeats a text across styles", texts.size, texts.toSet().size)
        }
    }

    @Test fun everyFestivalHasADateInTheNextTwoYears() {
        val from = LocalDate.of(2026, 12, 5)
        for (f in load().festivals) {
            val d = FestivalExpander.dates(f, from, from.plusYears(2), CalendarRules)
            assertTrue("${f.id} never happens", d.isNotEmpty())
        }
    }
}
