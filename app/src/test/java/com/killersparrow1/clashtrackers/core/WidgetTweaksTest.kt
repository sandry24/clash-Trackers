package com.killersparrow1.clashtrackers.core

import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Clock Tower potion length, widget finish times, Gold Pass in the Bedtime plan and the B.O.B planner's level offsets. */
class WidgetTweaksTest {
    private val utc = ZoneOffset.UTC
    private fun at(h: Int, m: Int = 0, day: Int = 14) = LocalDateTime.of(2026, 11, day, h, m).toEpochSecond(utc)

    // ---- Clock Tower potion: 30 minutes per tap ----

    @Test fun clockTowerPotionAddsThirtyMinutes() {
        val synced = (SyncLogic.apply(AppState(), SampleExports.text("export_4.json")) as SyncLogic.Outcome.Synced).state
        val now = synced.export!!.timestamp + 100
        val s = BoostSettings()
        val one = WidgetActions.addBoost(synced, BoostType.CLOCK_TOWER_POTION, now, s)
        val two = WidgetActions.addBoost(one, BoostType.CLOCK_TOWER_POTION, now + 5, s)
        val windows = two.boosts.filter { it.type == BoostType.CLOCK_TOWER_POTION && it.end > now }
        assertTrue(windows.isNotEmpty())
        windows.takeLast(2).forEach { assertEquals(30 * 60L, it.end - it.start) }
        // The second one is queued right after the first.
        assertEquals(windows[windows.size - 2].end, windows.last().start)
        // Other potions still last an hour.
        val potion = WidgetActions.addBoost(synced, BoostType.RESEARCH_POTION, now, s).boosts.last()
        assertEquals(3600L, potion.end - potion.start)
    }

    @Test fun clockTowerPotionKeepsItsTenTimesSpeed() {
        // 30 minutes at 10x saves 4.5 hours of Builder Base work.
        val job = Job(JobCategory.BB_BUILDER, JobSource.BUILDING, 1000044, 5, remainingAtT0 = 10 * 3600L, helperLinked = false)
        val export = VillageExport("#T", 0, 10, 5, helpers = emptyList(), jobs = listOf(job))
        val boosts = BoostStacking.add(emptyList(), BoostType.CLOCK_TOWER_POTION, 0, ClockTowerData.POTION_DURATION_SEC)
        assertEquals(10 * 3600L - 9 * 1800L, TimerEngine().finishTime(job, export, HelperLinks(), boosts))
    }

    // ---- Finish time label ----

    @Test fun finishLabelShowsTheClockTime() {
        assertEquals("23:40", FinishLabel.text(at(23, 40), at(20, 0), utc, Locale.US))
        assertEquals("11:40 PM", FinishLabel.text(at(23, 40), at(20, 0), utc, Locale.US, use24h = false))
        // Another day: the weekday too (14 Nov 2026 is a Saturday).
        assertEquals("Mon 09:15", FinishLabel.text(at(9, 15, 16), at(8, 0, 14), utc, Locale.US))
        // Even less than 24 hours away: 13:00 tomorrow is not 13:00 today.
        assertEquals("Sun 13:00", FinishLabel.text(at(13, 0, 15), at(20, 0, 14), utc, Locale.US))
        assertEquals("Sun 00:30", FinishLabel.text(at(0, 30, 15), at(23, 50, 14), utc, Locale.US))
    }

    @Test fun finishLabelWarnsInsideBedtime() {
        val sleep = SleepWindow(23 * 60, 7 * 60)
        assertTrue(FinishLabel.inBedtime(at(3), sleep, utc))
        assertFalse(FinishLabel.inBedtime(at(12), sleep, utc))
    }

    @Test fun nextRowIsTheSoonestRunningTimerIncludingBuilderBase() {
        val text = SampleExports.text("export_4.json")
        val state = (SyncLogic.apply(AppState(), text) as SyncLogic.Outcome.Synced).state
        val model = WidgetModelBuilder.build(state, AppSettings(), SampleExports.names, SampleExports.times, state.export!!.timestamp + 60)
        val running = model.allRows.filter { it.kind == RowKind.RUNNING && it.finishAt != null }
        assertNotNull(model.nextRow)
        assertEquals(running.minOf { it.finishAt!! }, model.nextRow!!.finishAt)
    }

    // ---- Bedtime plan with the Gold Pass ----

    private val planData = MaxData.fromJson(
        """{"maxTh":2,"items":{"1":{"k":"b","n":null,"l":[[21600,10,0,1],[50000,20,0,1]]}}}""",
    )

    @Test fun bedtimePlanUsesTheGoldPassReduction() {
        val export = VillageExport("#T", 0, 1, 5, helpers = emptyList(), jobs = emptyList(), ownedLevels = mapOf(1 to listOf(1)))
        val sleep = SleepWindow(23 * 60, 7 * 60)
        val base = Bedtime.plan(planData, export, PlanSlot.BUILDER, at(21), sleep, utc)!!.items.single()
        val gold = Bedtime.plan(planData, export, PlanSlot.BUILDER, at(21), sleep, utc, goldPass = GoldPassReduction(builderPercent = 20))!!.items.single()
        assertEquals(50_000L, base.seconds)
        // 50,000 s at -20% is 40,000 s (11 h 6 m 40 s), rounded down to 10 minutes: 11 h.
        assertEquals(39_600L, gold.seconds)
        assertEquals(at(21) + 39_600L, gold.finishAt)
        // Research percent does not touch builder upgrades.
        val research = Bedtime.plan(planData, export, PlanSlot.BUILDER, at(21), sleep, utc, goldPass = GoldPassReduction(researchPercent = 20))!!.items.single()
        assertEquals(50_000L, research.seconds)
    }

    // ---- B.O.B planner ----

    /**
     * Two Star Lab troops: 10 (all 20 levels, 1 h each, Builder Elixir) and 11 (unlocked late: only levels 17..20 listed).
     * Battle Machine 20 has 35 levels, Battle Copter 21 starts at 15 (21 levels listed). One defence, B.O.B Control.
     */
    private val bobData = MaxData.fromJson(
        buildString {
            fun levels(n: Int, res: Int, first: List<Long> = listOf(0, 0)) =
                (listOf("[${first[0]},${first[1]},$res,1]") + (2..n).map { "[3600,100,$res,1]" }).joinToString(",", "[", "]")
            append("""{"maxTh":10,"items":{""")
            append(""""4000031":{"k":"S","c":"a","n":null,"l":${levels(20, 5)}},""")
            append(""""4000106":{"k":"S","c":"a","n":null,"l":${levels(4, 5)}},""")
            append(""""28000003":{"k":"M","c":"a","n":null,"l":${levels(35, 5)}},""")
            append(""""28000005":{"k":"M","c":"a","n":null,"l":${levels(21, 5)}},""")
            append(""""1000044":{"k":"B","c":"d","n":null,"l":${levels(10, 4, listOf(60, 100))}},""")
            append(""""1000065":{"k":"B","c":"r","n":null,"l":${levels(5, 4, listOf(60, 100))}}""")
            append("}}")
        },
    )

    private fun bobExport(owned: Map<Int, List<Int>>) = VillageExport(
        "#T", 0, 16, 5, helpers = emptyList(), jobs = emptyList(),
        ownedLevels = owned + mapOf(GameIds.BUILDER_HALL to listOf(10)),
    )

    @Test fun bobSuggestsYourHighestTroopEvenWhenItStartsAtAHighLevel() {
        // Electrofire Wizard (4000106) at in-game level 17 is the highest troop; the data lists only its levels 17..20.
        val plan = BobPlanner.compute(bobData, bobExport(mapOf(4000031 to listOf(7), 4000106 to listOf(17))))!!
        val troop = plan.rows.single { it.kind == BobKind.TROOP }
        assertEquals(4000106, troop.itemId)
        assertEquals(17, troop.have)
        assertFalse(troop.done)
        assertEquals(3600L, troop.seconds) // one level, 17 -> 18
        assertEquals(5, troop.resource) // Builder Elixir
    }

    @Test fun bobTroopAtEighteenIsDone() {
        val plan = BobPlanner.compute(bobData, bobExport(mapOf(4000106 to listOf(20))))!!
        assertTrue(plan.rows.single { it.kind == BobKind.TROOP }.done)
    }

    @Test fun bobHeroesUseInGameLevelsAndBuilderElixir() {
        // Battle Copter at 22 + Battle Machine at 20 = 42: three levels to go.
        val plan = BobPlanner.compute(bobData, bobExport(mapOf(28000003 to listOf(20), 28000005 to listOf(22))))!!
        val heroes = plan.rows.single { it.kind == BobKind.HEROES }
        assertFalse(heroes.done)
        assertEquals(3 * 3600L, heroes.seconds)
        assertEquals(45, heroes.machineTarget + heroes.copterTarget)
        assertEquals(5, heroes.resource)
        assertNull(heroes.needsBuilderHall)
    }

    @Test fun bobTimesUseTheGoldPass() {
        val owned = mapOf(4000106 to listOf(17), 1000044 to listOf(8))
        val gp = GoldPassReduction(builderPercent = 20, researchPercent = 10)
        val base = BobPlanner.compute(bobData, bobExport(owned))!!
        val gold = BobPlanner.compute(bobData, bobExport(owned), gp)!!
        fun secs(p: BobPlan, k: BobKind) = p.rows.first { it.kind == k }.seconds
        assertEquals(3000L, secs(gold, BobKind.TROOP)) // 1 h at -10% research: 54 m, down to 50 m
        assertEquals(2400L, secs(gold, BobKind.DEFENCE)) // 1 h at -20% builder: 48 m, down to 40 m
        assertEquals(38 * 3600L, secs(gold, BobKind.GEAR_UP)) // Cannon gear-up, 2 days at -20%: 38.4 h, down to the hour
        assertEquals(base.rows.first { it.kind == BobKind.TROOP }.cost, gold.rows.first { it.kind == BobKind.TROOP }.cost) // costs unchanged
    }

    @Test fun bobTotalsSplitBuilderGoldAndBuilderElixir() {
        val plan = BobPlanner.compute(bobData, bobExport(mapOf(4000106 to listOf(17), 1000044 to listOf(8), 1000065 to listOf(4),
            28000003 to listOf(20), 28000005 to listOf(22))))!!
        // Elixir: troop 17 -> 18 and three hero levels. Gold: defence 8 -> 9 and B.O.B Control 4 -> 5.
        assertEquals(4 * 100L, plan.builderElixir)
        assertEquals(2 * 100L, plan.builderGold)
    }
}
