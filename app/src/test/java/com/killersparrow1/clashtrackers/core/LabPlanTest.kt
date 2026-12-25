package com.killersparrow1.clashtrackers.core

import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lab plan from the Upgrades tab's priority list. */
class LabPlanTest {
    private val day = 86_400L
    private val hour = 3600L
    private val utc = ZoneOffset.UTC
    private val witch = 4000015
    private val edrag = 4000059
    private val golem = 4000013
    private val giant = 4000003
    private val rage = 26000002

    /** Level steps of [secs] each; the first [atTh1] need Town Hall 1, the rest Town Hall 2. */
    private fun levels(n: Int, secs: Long, atTh1: Int = n) =
        (1..n).joinToString(",", "[", "]") { "[$secs,100,1,${if (it <= atTh1) 1 else 2}]" }

    private val data = MaxData.fromJson(
        """{"maxTh":2,"items":{
            "$witch":{"k":"l","c":"a","n":null,"l":${levels(5, day)}},
            "$edrag":{"k":"l","c":"a","n":null,"l":${levels(4, 2 * day, atTh1 = 3)}},
            "$golem":{"k":"l","c":"a","n":null,"l":${levels(5, 10 * hour)}},
            "$giant":{"k":"l","c":"a","n":null,"l":${levels(5, day)}},
            "$rage":{"k":"l","c":"a","n":null,"l":${levels(3, day)}},
            "${GameIds.LABORATORY}":{"k":"b","c":"a","n":null,"l":${levels(5, day)}}
        }}""",
    )

    private fun export(owned: Map<Int, List<Int>>, jobs: List<Job> = emptyList(), th: Int = 1) =
        VillageExport("#T", 0, th, 2, helpers = emptyList(), jobs = jobs, ownedLevels = owned)

    private val village = mapOf(witch to listOf(3), edrag to listOf(1), golem to listOf(2), giant to listOf(1), rage to listOf(3))

    @Test fun followsTheListTopFirstEachToItsMax() {
        val plan = LabPlanner.compute(data, export(village), listOf(witch, edrag), now = 0, count = 4)
        // Witch 3 -> 5 (two days), then the Electro Dragon 1 -> 3 (its 4th level needs Town Hall 2).
        assertEquals(listOf(witch to 4, witch to 5, edrag to 2, edrag to 3), plan.picks.map { it.itemId to it.toLevel })
        assertEquals(listOf(0L, day, 2 * day, 4 * day), plan.picks.map { it.startAt })
        assertEquals(2 * day, plan.rows.first { it.itemId == witch }.doneAt)
        assertEquals(6 * day, plan.rows.first { it.itemId == edrag }.doneAt)
    }

    @Test fun eachResearchCarriesThePriceOfItsLevel() {
        val file = java.io.File("src/main/assets/max_data.json")
        org.junit.Assume.assumeTrue(file.isFile)
        val real = MaxData.fromJson(file.readText())
        val lightning = 26000000
        val e = VillageExport("#T", 0, 12, 2, helpers = emptyList(), jobs = emptyList(), ownedLevels = mapOf(lightning to listOf(5), witch to listOf(2)))
        val plan = LabPlanner.compute(real, e, listOf(lightning, witch), now = 0, count = 10)
        assertTrue(plan.picks.isNotEmpty())
        for (p in plan.picks) {
            val step = real.items.getValue(p.itemId).steps[p.fromLevel]
            assertEquals(step.cost, p.cost)
            assertEquals(step.resource, p.resource)
        }
        assertEquals(1, plan.picks.first { it.itemId == lightning }.resource)
        assertEquals(2, plan.picks.first { it.itemId == witch }.resource)
        // The Gold Pass research boost takes its share off the price as well as the time.
        val boosted = LabPlanner.compute(real, e, listOf(lightning), now = 0, count = 1, goldPass = GoldPassReduction(researchPercent = 15))
        assertEquals(Math.round(real.items.getValue(lightning).steps[5].cost * 0.85), boosted.picks.single().cost)
    }

    @Test fun theNext24HoursAddUpEveryResearchStartingByThen() {
        // Golem research takes 10 h (100 Elixir each): at 0, 10 h and 20 h, so three in the next day, even with one shown.
        val plan = LabPlanner.compute(data, export(village), listOf(golem), now = 0, count = 1)
        assertEquals(1, plan.picks.size)
        assertEquals(mapOf(1 to 300L), plan.soonCost)
    }

    @Test fun everythingElseUnlockedFollowsThePlayersOrderSoTheLabNeverStops() {
        val plan = LabPlanner.compute(data, export(village), listOf(rage, giant), now = 0, count = 100)
        // Rage is at its max (3), so the Giant comes first; then what the player never placed, in the game's order.
        assertEquals(listOf(giant, golem, witch, edrag), plan.picks.map { it.itemId }.distinct())
        assertEquals(4 + 3 + 2 + 2, plan.picks.size)
        assertEquals(listOf(rage, giant, golem, witch, edrag), plan.rows.map { it.itemId })
        assertEquals(listOf(true, true, false, false, false), plan.rows.map { it.placed })
        // A maxed one keeps its place but is not in what is left to do.
        assertTrue(plan.rows.first().maxed)
        assertEquals(listOf(giant, golem, witch, edrag), plan.open.map { it.itemId })
    }

    @Test fun oneNotUnlockedYetKeepsItsPlaceAndIsPassedOver() {
        val plan = LabPlanner.compute(data, export(village - witch), listOf(witch, giant), now = 0, count = 1)
        assertEquals(giant, plan.picks.single().itemId)
        assertTrue(plan.rows.first().locked)
        assertEquals(listOf(witch), LabPlanner.locked(data, export(village - witch)))
        assertNull(plan.rows.first().doneAt)
        // It is listed with the open ones, but not counted as research left.
        assertEquals(witch, plan.open.first().itemId)
        assertFalse(plan.left.any { it.itemId == witch })
        // Without being placed it is not in the list at all.
        assertFalse(witch in LabPlanner.order(data, export(village - witch), listOf(giant)))
    }

    @Test fun theThReadyDateFallsBeforeTheFirstOneNotDoneByThen() {
        // Witch done at day 2, Electro Dragon at day 6 (its next level at day 4), then the rest.
        val plan = LabPlanner.compute(data, export(village), listOf(witch, edrag), now = 0)
        assertEquals(1, plan.markerIn(plan.open, 5 * day))
        assertEquals(1, plan.doneBy(5 * day))
        assertEquals(2, plan.rows.first { it.itemId == edrag }.levelAt(5 * day))
        assertEquals(0, plan.markerIn(plan.open, day))
        // Everything is done long before: the line goes under the last one.
        assertEquals(plan.open.size, plan.markerIn(plan.open, 1_000 * day))
        assertEquals(4, plan.left.size)
        assertEquals(4, plan.doneBy(1_000 * day))
    }

    @Test fun movingPutsItAtThePlaceShownAndKeepsTheMaxedOnesWhereTheyAre() {
        // Order: witch, rage (maxed, not shown), edrag, golem; the last two were never placed.
        val order = listOf(witch, rage, edrag, golem, giant)
        val shown = listOf(witch, edrag, golem, giant)
        // Up one: in front of the Witch.
        assertEquals(listOf(edrag, witch, rage), LabPlanner.move(order, 3, shown, edrag, 0))
        // Down one: right behind the next one shown.
        assertEquals(listOf(rage, edrag, witch), LabPlanner.move(order, 3, shown, witch, 1))
        // One never placed joins the order; the others stay unplaced.
        assertEquals(listOf(giant, witch, rage, edrag), LabPlanner.move(order, 3, shown, giant, 0))
        // To the very bottom: everything above it is placed too, or it could not stay there.
        assertEquals(listOf(rage, edrag, golem, giant, witch), LabPlanner.move(order, 3, shown, witch, 3))
        assertEquals(LabPlanner.move(order, 3, shown, witch, 3), LabPlanner.move(order, 3, shown, witch, 99))
    }

    @Test fun pastingAListPutsWhatWasLeftOutBehindIt() {
        assertEquals(listOf(golem, witch, rage, edrag), LabPlanner.replace(listOf(witch, rage, edrag), listOf(golem, witch)))
    }

    @Test fun theGoblinResearcherTakesTheNextOneTheLabIsNotOn() {
        // Both free now: the lab takes the Witch, he takes the Electro Dragon (one research only).
        val both = LabPlanner.compute(data, export(village), listOf(witch, edrag), now = 0, count = 3, goblinAt = 0)
        assertEquals(witch to 4, both.picks[0].itemId to both.picks[0].toLevel)
        assertEquals(edrag to 2, both.goblin!!.itemId to both.goblin!!.toLevel)
        assertEquals(0L, both.goblin!!.startAt)
        assertEquals(2 * day, both.goblin!!.finishAt)
        // The lab then goes on with the Witch, and with the Electro Dragon once his level is done.
        assertEquals(listOf(witch to 5, edrag to 3), both.picks.drop(1).map { it.itemId to it.toLevel })
        assertEquals(4 * day, both.rows.first { it.itemId == edrag }.doneAt)
        assertEquals(200L, both.soonCost[1])
        // The lab busy until day 3: he is free first and takes the top one.
        val busy = LabPlanner.compute(data, export(village), listOf(witch, edrag), now = 0, freeAt = 3 * day, count = 1, goblinAt = 0)
        assertEquals(witch, busy.goblin!!.itemId)
        assertNull(LabPlanner.compute(data, export(village), listOf(witch), now = 0).goblin)
    }

    @Test fun theLabLeavesWhatTheGoblinIsOnUntilHeIsDone() {
        // He is taking the Witch to 4 for 2 more days (the export counts the running level: 3 -> 4 in progress reads as 4).
        val job = Job(JobCategory.LAB, JobSource.UNIT, witch, 3, remainingAtT0 = 2 * day, helperLinked = false, isGoblin = true)
        val e = export(village + (witch to listOf(4)), listOf(job))
        val finish = { j: Job -> j.remainingAtT0 }
        val plan = LabPlanner.compute(data, e, listOf(witch, edrag), now = 0, count = 2, finish = finish)
        assertEquals(edrag, plan.picks[0].itemId)
        assertEquals(witch to 5, plan.picks[1].itemId to plan.picks[1].toLevel)
        assertEquals(2 * day, plan.picks[1].startAt)
        assertEquals(2 * day, LabPlanner.goblinFreeAt(e, 0, finish))
        // Nothing else left: the lab waits for him.
        val only = export(mapOf(witch to listOf(4)), listOf(job))
        assertEquals(2 * day, LabPlanner.compute(data, only, listOf(witch), now = 0, finish = finish).picks.single().startAt)
    }

    @Test fun aNewTownHallAddsTheNewLevelsByItself() {
        val owned = village + (witch to listOf(5)) + (edrag to listOf(3))
        assertFalse(LabPlanner.compute(data, export(owned), listOf(witch, edrag), now = 0, count = 50).picks.any { it.itemId == edrag })
        val next = LabPlanner.compute(data, export(owned, th = 2), listOf(witch, edrag), now = 0, count = 1)
        assertEquals(listOf(edrag to 4), next.picks.map { it.itemId to it.toLevel })
    }

    @Test fun withoutAnOrderTheLabStillHasSomethingToDo() {
        val plan = LabPlanner.compute(data, export(village), emptyList(), now = 0)
        assertEquals(giant, plan.picks.first().itemId)
        assertTrue(plan.rows.none { it.placed })
    }

    @Test fun theLabIsBusyWithTheRunningResearchAndTheLabUpgrade() {
        val research = Job(JobCategory.LAB, JobSource.UNIT, giant, 1, remainingAtT0 = 5 * hour, helperLinked = false)
        val labUpgrade = Job(JobCategory.BUILDER, JobSource.BUILDING, GameIds.LABORATORY, 4, remainingAtT0 = 2 * day, helperLinked = false)
        val goblin = Job(JobCategory.LAB, JobSource.SPELL, rage, 2, remainingAtT0 = 9 * day, helperLinked = false, isGoblin = true)
        val finish = { j: Job -> j.remainingAtT0 }
        assertEquals(5 * hour, LabPlanner.labFreeAt(export(village, listOf(research, goblin)), 0, finish))
        assertEquals(2 * day, LabPlanner.labFreeAt(export(village, listOf(research, labUpgrade)), 0, finish))
        assertEquals(0L, LabPlanner.labFreeAt(export(village), 0, finish))
        val plan = LabPlanner.compute(data, export(village), listOf(witch), now = 0, freeAt = 5 * hour)
        assertEquals(5 * hour, plan.picks.first().startAt)
    }

    @Test fun goldPassAndTheLabAssistantShortenResearch() {
        val gold = GoldPassReduction(researchPercent = 20)
        val plan = LabPlanner.compute(data, export(village), listOf(witch), now = 0, goldPass = gold, count = 1)
        assertEquals(19 * hour + 10 * 60, plan.picks.single().seconds) // 1 day at -20%: 19 h 12 m, down to 19 h 10 m
        // A level 4 assistant every 23 hours, first at 1 h: one session (4 h saved) before the 1-day research ends.
        val assistant = ApprenticeSlot(null, 4 * hour, hour, 23 * hour)
        val helped = LabPlanner.compute(data, export(village), listOf(witch), now = 0, assistant = assistant, count = 1).picks.single()
        assertEquals(day - 4 * hour, helped.finishAt)
        // Starting at 2 h, his sessions follow on from 1 h every 23 h: the one at 24 h finishes the last 2 h.
        val later = LabPlanner.compute(data, export(village), listOf(witch), now = 2 * hour, assistant = assistant, count = 1).picks.single()
        assertEquals(24 * hour, later.finishAt)
    }

    @Test fun aResearchEndingInBedtimeGivesWayToOneFurtherDownThatEndsAwake() {
        val sleep = SleepWindow(23 * 60, 7 * 60)
        val now = LocalDateTime.of(2026, 12, 15, 14, 0).toEpochSecond(utc)
        // The Witch (1 day) would end at 14:00 tomorrow, fine; force a night end with a start at 20:00.
        val evening = LocalDateTime.of(2026, 12, 15, 20, 0).toEpochSecond(utc)
        val list = listOf(golem, witch)
        // Golem 10 h from 20:00 ends at 06:00 (asleep); the Witch, next in the list, ends at 20:00 tomorrow.
        val plan = LabPlanner.compute(data, export(village), list, now = now, freeAt = evening, sleep = sleep, zone = utc, count = 2)
        assertEquals(witch, plan.picks[0].itemId)
        assertEquals(golem, plan.picks[0].awakeInsteadOf)
        assertFalse(plan.picks[0].finishesInBedtime)
        // The Golem stays at the top, and is not skipped twice in a row: it goes next even though it ends at night again.
        assertEquals(golem, plan.picks[1].itemId)
        assertTrue(plan.picks[1].finishesInBedtime)
        // With the switch off, the list order is kept and the night end is flagged.
        val kept = LabPlanner.compute(data, export(village), list, now = now, freeAt = evening, sleep = sleep, zone = utc, awakeSwitch = false)
        assertEquals(golem, kept.picks[0].itemId)
        assertTrue(kept.picks[0].finishesInBedtime)
    }

    @Test fun aLabFreeingInBedtimeStartsAtWakeUpButOneFreeNowStartsNow() {
        val sleep = SleepWindow(23 * 60, 7 * 60)
        val night = LocalDateTime.of(2026, 12, 15, 23, 30).toEpochSecond(utc)
        val wake = LocalDateTime.of(2026, 12, 16, 7, 0).toEpochSecond(utc)
        val free = LabPlanner.compute(data, export(village), listOf(witch), now = night, sleep = sleep, zone = utc)
        assertEquals(night, free.picks.first().startAt)
        val later = LabPlanner.compute(data, export(village), listOf(witch), now = night, freeAt = night + hour, sleep = sleep, zone = utc)
        assertEquals(wake, later.picks.first().startAt)
    }
}
