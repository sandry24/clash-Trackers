package com.killersparrow1.clashtrackers.core.festival

import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class FestivalPersonalizerTest {
    private fun rule(id: String, prio: Int, field: String, op: Operator, value: Any, text: String) =
        WishRule(id, prio, Condition(field, op, value), WishStyle.EVERYDAY.associateWith { "$text ${it.key}" } + (WishStyle.RAGEBAIT to "$text rage"))

    private val festival = Festival(
        "x", "Test Day", FestivalCategory.FUN, Recurrence.Fixed(1, 1), LocalTime.of(10, 0), "T", "plain {username}", 5, true,
        listOf("plain {username}"), 1,
        Personalization(true, listOf(
            rule("idle", 100, "builders.free", Operator.GREATER_THAN, 0.0, "{idleBuilders} idle on {th}"),
            rule("walls", 90, "walls.isMaxed", Operator.EQUALS, false, "walls open"),
            rule("maxed", 80, "progressionState", Operator.EQUALS, "FULLY_MAXED", "maxed {th}"),
            rule("prog", 60, "progressionState", Operator.EQUALS, "PROGRESSING", "grind {th}"),
        )),
    )
    private val date = LocalDate.of(2026, 12, 25)

    private fun village(walls: Boolean, free: Int = 0, heroesMaxed: Boolean = walls) = VillageSnapshot(
        17, builderTotal = 6, builderBusy = 6 - free,
        groups = mapOf("walls" to GroupLevels(if (walls) 10 else 5, 10), "heroes" to GroupLevels(if (heroesMaxed) 10 else 5, 10)),
    )

    @Test fun noVillageUsesThePlainTemplate() {
        val c = FestivalPersonalizer.compose(festival, date, null, "Ann")
        assertEquals("plain Ann", c.text); assertNull(c.ruleId)
    }

    @Test fun highestPriorityRuleThatHoldsWinsAndFillsPlaceholders() {
        val c = FestivalPersonalizer.compose(festival, date, village(walls = false, free = 2), "Ann")
        assertEquals("idle", c.ruleId)
        assertTrue(c.text, c.text.startsWith("2 idle on TH17"))
    }

    @Test fun maxedVillageNeverGetsAnUpgradeRule() {
        // Walls maxed and no free builder: only the maxed rule may speak, whatever else would hold.
        val c = FestivalPersonalizer.compose(festival, date, village(walls = true, free = 0), "Ann")
        assertEquals("maxed", c.ruleId)
        val withFree = FestivalPersonalizer.compose(festival, date, village(walls = true, free = 3), "Ann")
        assertEquals("maxed", withFree.ruleId) // "idle" asks for an upgrade, so it is held back in a maxed village
    }

    @Test fun unfinishedStatesAreProgressing() {
        val s = village(walls = false)
        assertEquals(Progression.PROGRESSING, VillageFacts.progression(s))
        val partial = s.copy(groups = mapOf("heroes" to GroupLevels(10, 10), "walls" to GroupLevels(2, 10)))
        assertEquals(Progression.PARTIALLY_MAXED, VillageFacts.progression(partial))
        assertTrue(FestivalPersonalizer.matches(Condition("progressionState", Operator.EQUALS, "PROGRESSING"), VillageFacts.facts(partial)))
        val near = s.copy(groups = mapOf("walls" to GroupLevels(97, 100)))
        assertEquals(Progression.NEARLY_MAXED, VillageFacts.progression(near))
    }

    @Test fun unknownIsNeverMaxed() {
        val s = VillageSnapshot(17)
        assertEquals(Progression.UNKNOWN, VillageFacts.progression(s))
        assertTrue("progressionState" !in VillageFacts.facts(s))
        assertEquals("plain Ann", FestivalPersonalizer.compose(festival, date, s, "Ann").text)
    }

    @Test fun ruleWithAnUnavailableFactOrPlaceholderIsSkipped() {
        val f = festival.copy(personalization = Personalization(true, listOf(rule("ch", 100, "capitalHall.level", Operator.LESS_THAN, 8.0, "CH{capitalHall}"))))
        assertEquals("plain Ann", FestivalPersonalizer.compose(f, date, village(false), "Ann").text) // no capital hall in the import
        val withCh = village(false).copy(capitalHallLevel = 5)
        assertTrue(FestivalPersonalizer.compose(f, date, withCh, "Ann").text.startsWith("CH5"))
    }

    @Test fun recentRulesAreAvoidedAndRagebaitIsNeverPicked() {
        val v = village(walls = false, free = 1)
        val c = FestivalPersonalizer.compose(festival, date, v, "Ann", recentRules = listOf("idle"))
        assertEquals("walls", c.ruleId)
        repeat(50) { i ->
            val s = FestivalPersonalizer.compose(festival, date.plusDays(i.toLong()), v, "Ann", random = Random(i)).style
            assertNotEquals(WishStyle.RAGEBAIT, s)
        }
    }

    @Test fun styleAvoidsTheLastOne() {
        repeat(30) { i ->
            val c = FestivalPersonalizer.compose(festival, date, village(false, 1), "Ann", lastStyle = WishStyle.MEME, random = Random(i))
            assertNotEquals(WishStyle.MEME, c.style)
        }
    }

    @Test fun itemKeys() {
        assertEquals("electroDragon", VillageFacts.itemKey("Electro Dragon"))
        assertEquals("pekka", VillageFacts.itemKey("P.E.K.K.A"))
        assertEquals(listOf("hog"), VillageFacts.aliases("hogRider"))
    }
}
