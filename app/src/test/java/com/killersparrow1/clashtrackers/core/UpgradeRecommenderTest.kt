package com.killersparrow1.clashtrackers.core

import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Next upgrades widget's recommender, on a small made-up village. */
class UpgradeRecommenderTest {
    private val day = 86_400L
    private val utc = ZoneOffset.UTC
    private val queen = UpgradeRecommender.QUEEN
    private val king = 28000000
    private val cannon = 1000008
    private val armyCamp = 1000000
    private val goldMine = 1000002
    private val wizardTower = 1000011
    private val bombTower = 1000032

    private fun levels(n: Int, secs: Long) = (1..n).joinToString(",", "[", "]") { "[$secs,100,0,1]" }

    /** Town Hall 1 with two heroes (10 levels of 1 day), two Cannons (5 levels of 2 days), an Army Camp and a Gold Mine. */
    private val data = MaxData.fromJson(
        """{"maxTh":1,"items":{
            "1000001":{"k":"b","c":"p","n":null,"l":${levels(3, day)}},
            "$queen":{"k":"h","c":"a","n":null,"l":${levels(10, day)}},
            "$king":{"k":"h","c":"a","n":null,"l":${levels(10, day)}},
            "$cannon":{"k":"b","c":"d","n":[0,2],"l":${levels(5, 2 * day)}},
            "$armyCamp":{"k":"b","c":"a","n":null,"l":${levels(5, day)}},
            "$goldMine":{"k":"b","c":"r","n":null,"l":${levels(3, 3600)}},
            "26000000":{"k":"l","c":"a","n":null,"l":${levels(5, day)}},
            "1000010":{"k":"w","c":"p","n":null,"l":${levels(5, 0)}}
        }}""",
    )

    private val baseLevels = mapOf(queen to listOf(5), king to listOf(5), cannon to listOf(2, 2), armyCamp to listOf(2), goldMine to listOf(1))

    private fun export(owned: Map<Int, List<Int>>, jobs: List<Job> = emptyList(), upgrading: Map<Int, List<Int>> = emptyMap()) =
        VillageExport("#T", 0, 1, 2, helpers = emptyList(), jobs = jobs, ownedLevels = owned, upgradingLevels = upgrading)

    private fun run(
        e: VillageExport, builders: Int = 2, now: Long = 0, gold: GoldPassReduction = GoldPassReduction.NONE,
        sleep: SleepWindow? = null, d: MaxData = data, config: PlanConfig = PlanConfig.DEFAULT, count: Int = 3,
    ) = UpgradeRecommender.compute(d, e, builders, now, { e.timestamp + it.remainingAtT0 }, gold, sleep, utc, count = count, config = config)!!

    /** The defaults, with heroes waiting their turn (to test the rest of the order without the Queen jumping it). */
    private val heroesWait = PlanConfig(mainHeroes = emptySet())

    @Test fun tracksComeFromTheData() {
        fun item(k: Char, c: Char) = MaxItem(k, null, emptyList(), c)
        assertEquals(TrackType.HERO, UpgradeRecommender.trackOf(28000099, item('h', 'a')))
        assertEquals(TrackType.OFFENSE, UpgradeRecommender.trackOf(armyCamp, item('b', 'a')))
        assertEquals(TrackType.DEFENSES, UpgradeRecommender.trackOf(cannon, item('b', 'd')))
        assertEquals(TrackType.KEY_DEFENSES, UpgradeRecommender.trackOf(1000100, item('b', 'c')))
        // Key defenses: Air Defense, and every defense that unlocks at TH9 or later (from the data).
        fun defense(unlockTh: Int) = MaxItem('b', null, listOf(MaxStep(3600, 1, 0, unlockTh)), 'd')
        assertEquals(TrackType.KEY_DEFENSES, UpgradeRecommender.trackOf(1000012, defense(4)))
        assertEquals(TrackType.KEY_DEFENSES, UpgradeRecommender.trackOf(1000021, defense(9)))
        assertEquals(TrackType.KEY_DEFENSES, UpgradeRecommender.trackOf(1000999, defense(20)))
        assertEquals(TrackType.DEFENSES, UpgradeRecommender.trackOf(1000013, defense(3)))
        assertEquals(TrackType.DEFENSES, UpgradeRecommender.trackOf(1000032, defense(8)))
        assertEquals(TrackType.DEFENSES, UpgradeRecommender.trackOf(12000005, item('b', 'p')))
        assertEquals(TrackType.STORAGES, UpgradeRecommender.trackOf(1000005, item('b', 'r')))
        assertEquals(TrackType.FILLER, UpgradeRecommender.trackOf(goldMine, item('b', 'r')))
        assertEquals(TrackType.OTHER, UpgradeRecommender.trackOf(1000070, item('b', 'p')))
        // Left out: the Town Hall, walls, research, pets, equipment and the Builder Base.
        assertNull(UpgradeRecommender.trackOf(1000001, item('b', 'p')))
        assertNull(UpgradeRecommender.trackOf(1000010, item('w', 'p')))
        assertNull(UpgradeRecommender.trackOf(26000000, item('l', 'a')))
        assertNull(UpgradeRecommender.trackOf(73000000, item('p', 'a')))
        assertNull(UpgradeRecommender.trackOf(90000000, item('e', 'a')))
        assertNull(UpgradeRecommender.trackOf(1000044, item('B', 'd')))
    }

    @Test fun offenseFirstThenPicksSpreadOverTheTracksThatAreBehind() {
        // Left to target: Queen 5 d (100%), King 2.5 d (75%), Cannons 2 d (50% of 20 d), Army Camp 3 d (100%).
        // Clock = 12.5 d / 2 builders = 6.25 d. Queen needs 5 / 6.25 = 0.8 builders, King 0.4, Cannons 0.32.
        val rec = run(export(baseLevels), config = heroesWait)
        assertEquals(3, rec.picks.size)
        // Offense goes before everything else.
        assertEquals(armyCamp, rec.picks[0].itemId)
        assertEquals(PickPriority.OFFENSE, rec.picks[0].reason.priority)
        // The Army Camp is taken, so the other builder goes to the track furthest behind: the Queen.
        assertEquals(queen, rec.picks[1].itemId)
        assertEquals(0L, rec.picks[1].startAt)
        assertNull(rec.picks[1].reason.priority)
        // The third waits for the first builder back (after a day). The Queen's level ends then too, and she is still
        // furthest behind, so her next level goes on: the list shows what each builder will really do next.
        assertEquals(queen, rec.picks[2].itemId)
        assertEquals(6, rec.picks[2].fromLevel)
        assertEquals(day, rec.picks[2].startAt)
        assertEquals((6.25 * day).toLong(), rec.thReadyAt)
        assertFalse(rec.ready)
        // Nothing from the Town Hall, the lab or the walls.
        assertTrue(rec.picks.none { it.itemId in setOf(1000001, 26000000, 1000010) })
    }

    @Test fun runningUpgradesCountAsDoneAndTheirCopyIsNotSuggested() {
        // One Cannon is going 2 -> 3: the export lists it at 3 and says its real level is 2.
        val job = Job(JobCategory.BUILDER, JobSource.BUILDING, cannon, 2, remainingAtT0 = 2 * day, helperLinked = false)
        val rec = run(export(baseLevels + (cannon to listOf(3, 2)), listOf(job), mapOf(cannon to listOf(2))))
        assertTrue(rec.picks.none { it.itemId == cannon && it.fromLevel == 3 })
        val defenses = rec.tracks.single { it.id.type == TrackType.DEFENSES }
        assertEquals(0.5, defenses.done, 1e-9) // 10 of 20 days done, the running level included
        // One builder is idle: the first pick starts now, the next when the Cannon is done.
        assertEquals(0L, rec.picks[0].startAt)
    }

    @Test fun aHeroBeingUpgradedIsNotSuggested() {
        val job = Job(JobCategory.BUILDER, JobSource.HERO, queen, 5, remainingAtT0 = 3 * day, helperLinked = false)
        val rec = run(export(baseLevels + (queen to listOf(6)), listOf(job), mapOf(queen to listOf(5))), builders = 3)
        assertTrue(rec.picks.none { it.itemId == queen })
        // A hero takes one builder at a time: when he shows up again in the list, it is his next level, after this one ends.
        val kings = rec.picks.filter { it.itemId == king }
        kings.zipWithNext().forEach { (a, b) -> assertTrue(b.startAt >= a.finishAt); assertEquals(a.toLevel, b.fromLevel) }
    }

    @Test fun whenEveryTrackIsAtItsTargetItIsReadyAndKeepsBuildersBusy() {
        val rec = run(export(mapOf(queen to listOf(10), king to listOf(8), cannon to listOf(5, 4), armyCamp to listOf(5), goldMine to listOf(1))))
        assertTrue(rec.ready)
        assertEquals(0L, rec.thReadyAt)
        assertTrue(rec.picks.isNotEmpty())
        assertTrue(rec.picks.all { it.reason.filler })
        // Real work before the resource buildings.
        assertTrue(rec.picks.take(2).none { it.itemId == goldMine })
    }

    @Test fun resourceBuildingsHaveTheirOwnTarget() {
        val owned = mapOf(queen to listOf(10), king to listOf(8), cannon to listOf(5, 4), armyCamp to listOf(5), goldMine to listOf(1))
        // A third of the Gold Mine's time is done: at the default 30% it is on schedule.
        assertTrue(run(export(owned)).ready)
        // Raised to 90%, it is a group behind like any other: not ready, and its pick is real work, not filler.
        val high = run(export(owned), config = PlanConfig(targets = UpgradeRecommender.TARGETS + (TrackType.FILLER to 0.9)))
        assertFalse(high.ready)
        val mine = high.picks.first { it.itemId == goldMine }
        assertFalse(mine.reason.filler)
        assertEquals(0.9, high.tracks.single { it.id.type == TrackType.FILLER }.target, 1e-9)
    }

    @Test fun eachPickCarriesThePriceOfItsLevel() {
        val file = java.io.File("src/main/assets/max_data.json")
        org.junit.Assume.assumeTrue(file.isFile)
        val real = MaxData.fromJson(file.readText())
        val owned = mapOf(1000011 to listOf(5), 28000001 to listOf(20), 28000002 to listOf(10))
        val e = VillageExport("#T", 0, 12, 2, helpers = emptyList(), jobs = emptyList(), ownedLevels = owned)
        val rec = run(e, builders = 3, d = real)
        assertTrue(rec.picks.isNotEmpty())
        for (p in rec.picks) {
            val step = real.items.getValue(p.itemId).steps[p.fromLevel]
            assertEquals(step.cost, p.cost)
            assertEquals(step.resource, p.resource)
        }
        // Every pick has a price: building a new one costs something too.
        assertTrue(rec.picks.all { it.cost > 0 })
        // The Gold Pass builder boost takes its share off the price as well as the time.
        val boosted = run(e, builders = 3, d = real, gold = GoldPassReduction(builderPercent = 20))
        val first = boosted.picks.first()
        assertEquals(Math.round(real.items.getValue(first.itemId).steps[first.fromLevel].cost * 0.8), first.cost)
    }

    @Test fun theNext24HoursAddUpEveryPickStartingByThenNotJustTheShownOnes() {
        // Two free builders take a 1-day upgrade each now (100 Gold each); their next picks start a day later, outside.
        val one = run(export(baseLevels), builders = 2, config = heroesWait, count = 1)
        assertEquals(1, one.picks.size)
        assertEquals(mapOf(0 to 200L), one.soonCost)
        // Showing more picks changes neither the first one nor the total.
        val three = run(export(baseLevels), builders = 2, config = heroesWait, count = 3)
        assertEquals(one.picks.first(), three.picks.first())
        assertEquals(one.soonCost, three.soonCost)
        assertEquals(one.thReadyAt, three.thReadyAt)
    }

    @Test fun timesUseTheGoldPassBuilderBoost() {
        val rec = run(export(baseLevels), gold = GoldPassReduction(builderPercent = 20, researchPercent = 15))
        // 1 day at -20% is 19 h 12 m, rounded down to 10 minutes like the game: 19 h 10 m.
        assertEquals(19 * 3600L + 10 * 60, rec.picks[0].seconds)
        assertEquals(rec.picks[0].startAt + rec.picks[0].seconds, rec.picks[0].finishAt)
    }

    @Test fun prefersAnUpgradeThatEndsWhileAwake() {
        // A Wizard Tower and a Bomb Tower at 1 (the same value tier): their next steps take 16 h and 12 h.
        // From 08:00 the long one ends at midnight.
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$wizardTower":{"k":"b","c":"d","n":[0,1],"l":[[86400,1,0,1],[57600,1,0,1],[86400,1,0,1]]},
                "$bombTower":{"k":"b","c":"d","n":[0,1],"l":[[86400,1,0,1],[43200,1,0,1],[86400,1,0,1]]}
            }}""",
        )
        val now = LocalDateTime.of(2026, 11, 14, 8, 0).toEpochSecond(utc)
        val e = export(mapOf(wizardTower to listOf(1), bombTower to listOf(1)))
        val sleep = SleepWindow(23 * 60, 7 * 60)
        val awake = run(e, builders = 1, now = now, sleep = sleep, d = d).picks.first()
        assertEquals(bombTower, awake.itemId)
        assertFalse(awake.finishesInBedtime)
        // Without a bedtime the longest one goes first.
        val longest = run(e, builders = 1, now = now, d = d).picks.first()
        assertEquals(wizardTower, longest.itemId)
    }

    @Test fun aBuilderFreedDuringBedtimeStartsAtWakeUp() {
        // The only builder finishes the Army Camp at 02:00; the next upgrade can only be started at 07:00.
        val now = LocalDateTime.of(2026, 11, 14, 22, 0).toEpochSecond(utc)
        val job = Job(JobCategory.BUILDER, JobSource.BUILDING, armyCamp, 2, remainingAtT0 = 4 * 3600L, helperLinked = false)
        val e = VillageExport("#T", now, 1, 1, helpers = emptyList(), jobs = listOf(job), ownedLevels = baseLevels + (armyCamp to listOf(3)), upgradingLevels = mapOf(armyCamp to listOf(2)))
        val first = run(e, builders = 1, now = now, sleep = SleepWindow(23 * 60, 7 * 60)).picks.first()
        assertEquals(LocalDateTime.of(2026, 11, 15, 7, 0).toEpochSecond(utc), first.startAt)
        // Without a bedtime it starts the moment the builder is free.
        assertEquals(now + 4 * 3600L, run(e, builders = 1, now = now).picks.first().startAt)
    }

    @Test fun aBuilderAlreadyFreeStartsNowEvenInBedtime() {
        // 23:30, in the bedtime: one builder is free now, the other is on the Army Camp until 02:00.
        val now = LocalDateTime.of(2026, 11, 14, 23, 30).toEpochSecond(utc)
        val job = Job(JobCategory.BUILDER, JobSource.BUILDING, armyCamp, 2, remainingAtT0 = (2.5 * 3600).toLong(), helperLinked = false)
        val e = VillageExport("#T", now, 1, 2, helpers = emptyList(), jobs = listOf(job), ownedLevels = baseLevels + (armyCamp to listOf(3)), upgradingLevels = mapOf(armyCamp to listOf(2)))
        val picks = run(e, builders = 2, now = now, sleep = SleepWindow(23 * 60, 7 * 60)).picks
        // You are looking at it, so the free builder's pick starts now, not at 07:00.
        assertEquals(now, picks[0].startAt)
        // The builder that frees at 02:00, while you sleep, still waits for 07:00.
        assertEquals(LocalDateTime.of(2026, 11, 15, 7, 0).toEpochSecond(utc), picks[1].startAt)
    }

    @Test fun withEveryHeroAtItsTargetTheApprenticeGoesWithTheBuilderHeIsOn() {
        // Two builders: one free now, one on a Cannon (with the Apprentice) until tomorrow. The heroes are done.
        val job = Job(JobCategory.BUILDER, JobSource.BUILDING, cannon, 2, remainingAtT0 = day, helperLinked = true)
        val e = export(baseLevels + (queen to listOf(10)) + (king to listOf(8)) + (cannon to listOf(3, 2)), listOf(job), mapOf(cannon to listOf(2)))
        val slot = ApprenticeSlot(freeAt = day, savingSec = 6 * 3600L, sessionAt = 3600L, period = 23 * 3600L)
        val picks = UpgradeRecommender.compute(data, e, 2, 0, { e.timestamp + it.remainingAtT0 }, apprentice = slot)!!.picks
        assertFalse(picks[0].withApprentice)
        assertEquals(0L, picks[0].startAt)
        val his = picks.first { it.withApprentice }
        assertEquals(day, his.startAt)
        // A session lands inside his upgrade (at 24 h, then every 23 h), so it ends earlier.
        assertEquals(slot.finish(day, his.seconds), his.finishAt)
        assertTrue(his.finishAt < his.startAt + his.seconds)
    }

        @Test fun aCopyFarBehindItsSiblingsGoesFirst() {
        // Only defenses are behind. The Cannon at 1 is below half of the one at 3, so it goes before it.
        val owned = mapOf(queen to listOf(10), king to listOf(10), cannon to listOf(3, 1), armyCamp to listOf(5), goldMine to listOf(3))
        val picks = run(export(owned)).picks
        assertEquals(cannon, picks[0].itemId)
        assertEquals(1, picks[0].fromLevel)
        assertEquals(3, picks[0].reason.catchUpBest)
        // Once it is upgrading, the one at 3 is an ordinary pick.
        val next = picks.first { it.itemId == cannon && it.fromLevel == 3 }
        assertNull(next.reason.catchUpBest)
    }

    @Test fun theLowestCopyOfABuildingGoesFirstEvenWhenAHigherOneWouldEndWhileAwake() {
        // Four Cannons at 4, 3, 3, 3 (none far enough behind for a catch-up). Level 3 -> 4 takes 16 h, 4 -> 5 takes 24 h.
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$cannon":{"k":"b","c":"d","n":[0,4],"l":[[3600,1,0,1],[3600,1,0,1],[3600,1,0,1],[57600,1,0,1],[86400,1,0,1]]}
            }}""",
        )
        val owned = export(mapOf(cannon to listOf(4, 3, 3, 3)))
        val now = LocalDateTime.of(2026, 11, 14, 8, 0).toEpochSecond(utc)
        fun first(s: SleepWindow?) = run(owned, builders = 1, now = now, sleep = s, d = d).picks.first()
        // A Cannon at 3, though the one at 4 takes longer.
        val plain = first(null)
        assertEquals(cannon, plain.itemId)
        assertEquals(3, plain.fromLevel)
        assertNull(plain.reason.catchUpBest)
        // 3 -> 4 ends at midnight and 4 -> 5 would end at 08:00: still the one at 3, shown as ending in bedtime.
        val night = first(SleepWindow(23 * 60, 7 * 60))
        assertEquals(3, night.fromLevel)
        assertTrue(night.finishesInBedtime)
    }

    @Test fun otherDefensesGoByValueThenByLength() {
        // A Cannon (lowest tier, 30% share) with longer levels than a Wizard Tower (top tier, 65%), both below their
        // shares: the Wizard Tower goes first.
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$cannon":{"k":"b","c":"d","n":null,"l":[[172800,1,0,1],[172800,1,0,1],[172800,1,0,1]]},
                "$wizardTower":{"k":"b","c":"d","n":null,"l":[[86400,1,0,1],[86400,1,0,1],[86400,1,0,1]]}
            }}""",
        )
        assertEquals(wizardTower, run(export(mapOf(cannon to listOf(1), wizardTower to listOf(1))), builders = 1, d = d).picks.first().itemId)
        // Once the Wizard Tower is maxed, the Cannon.
        assertEquals(cannon, run(export(mapOf(cannon to listOf(1), wizardTower to listOf(3))), builders = 1, d = d).picks.first().itemId)
        // The Wizard Tower at 2 of 3 is past its tier's 65%, the Cannon at 1 of 4 below its 30%: the Cannon goes, so a
        // low tier is never left behind for good (a new Town Hall's levels lower its share again).
        val four = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$cannon":{"k":"b","c":"d","n":null,"l":[[172800,1,0,1],[172800,1,0,1],[172800,1,0,1],[172800,1,0,1]]},
                "$wizardTower":{"k":"b","c":"d","n":null,"l":[[86400,1,0,1],[86400,1,0,1],[86400,1,0,1]]}
            }}""",
        )
        assertEquals(cannon, run(export(mapOf(cannon to listOf(1), wizardTower to listOf(2))), builders = 1, d = four).picks.first().itemId)
        // With the Cannon at 2 of 4 (50%, past its 30%), the Wizard Tower again.
        assertEquals(wizardTower, run(export(mapOf(cannon to listOf(2), wizardTower to listOf(2))), builders = 1, d = four).picks.first().itemId)
        // The tier shares follow the group's slider: at 80% the Wizard Tower aims for 100%, so at 2 of 3 it goes first.
        val high = PlanConfig(targets = UpgradeRecommender.TARGETS + (TrackType.DEFENSES to 0.8))
        assertEquals(wizardTower, run(export(mapOf(cannon to listOf(1), wizardTower to listOf(2))), builders = 1, d = four, config = high).picks.first().itemId)
    }

    @Test fun inTheBottomTierTheBuildingFurthestBelowItsShareGoesFirst() {
        // Cannon and Spring Trap are both bottom tier (30%). The Cannon at 1 of 4 (25%) has the longer level, but the
        // Spring Trap at 1 of 10 (10%) is further below its share, so it goes first: cheap traps don't wait forever.
        val spring = 12000001
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$cannon":{"k":"b","c":"d","n":null,"l":[[172800,1,0,1],[172800,1,0,1],[172800,1,0,1],[172800,1,0,1]]},
                "$spring":{"k":"b","c":"p","n":null,"l":${levels(10, 3600)}}
            }}""",
        )
        assertEquals(spring, run(export(mapOf(cannon to listOf(1), spring to listOf(1))), builders = 1, d = d).picks.first().itemId)
        // With the Spring Trap at 3 of 10 (30%, at its share), the Cannon.
        assertEquals(cannon, run(export(mapOf(cannon to listOf(1), spring to listOf(3))), builders = 1, d = d).picks.first().itemId)
    }

    @Test fun aCopyThreeLevelsBehindItsBestIsCaughtUp() {
        // Levels 1-4 take 1 h, 5-8 a day each. A Cannon at 4 next to one at 7 is not below half of 7, but 3 levels behind.
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$cannon":{"k":"b","c":"d","n":[0,2],"l":[[3600,1,0,1],[3600,1,0,1],[3600,1,0,1],[3600,1,0,1],[86400,1,0,1],[86400,1,0,1],[86400,1,0,1],[86400,1,0,1]]}
            }}""",
        )
        val behind = run(export(mapOf(cannon to listOf(7, 4))), builders = 1, d = d).picks.first()
        assertEquals(4, behind.fromLevel)
        assertEquals(7, behind.reason.catchUpBest)
        // Two levels behind is close enough: an ordinary pick (still the lowest copy first).
        val close = run(export(mapOf(cannon to listOf(7, 5))), builders = 1, d = d).picks.first()
        assertEquals(5, close.fromLevel)
        assertNull(close.reason.catchUpBest)
    }

    @Test fun aBuildingNotBuiltYetIsNeededWhateverItsGroupsTarget() {
        // One Cannon at 5 is half of the Cannons' time, their 50% target, but the second Cannon is not built yet.
        // The Queen is furthest behind (5 d), yet building the new Cannon (2 d) goes first; it also counts in the date.
        val owned = mapOf(queen to listOf(5), king to listOf(10), cannon to listOf(5), armyCamp to listOf(5), goldMine to listOf(3))
        val rec = run(export(owned), builders = 1, config = heroesWait)
        assertEquals(cannon, rec.picks[0].itemId)
        assertEquals(0, rec.picks[0].fromLevel)
        // Shown as a new building, not as catching up with the Cannon at 5.
        assertEquals(PickPriority.NEW_BUILDING, rec.picks[0].reason.priority)
        assertNull(rec.picks[0].reason.catchUpBest)
        assertEquals(7 * day, rec.thReadyAt)
        // Only the building is needed, not catching it up past the target: the Queen goes next.
        assertEquals(queen, rec.picks[1].itemId)
        // With the catch-up switch off it is not jumped ahead, but it still counts as needed.
        val off = UpgradeRecommender.compute(data, export(owned), 1, 0, { it.remainingAtT0 }, config = heroesWait.copy(catchUp = false))!!
        assertEquals(queen, off.picks[0].itemId)
        assertEquals(7 * day, off.thReadyAt)
    }

    @Test fun aHeroComesBackInTheListWhenHisLevelEnds() {
        // Only the Queen is behind. One builder: her next level follows when this one ends, on the same builder.
        val owned = mapOf(queen to listOf(5), king to listOf(10), cannon to listOf(5, 5), armyCamp to listOf(5), goldMine to listOf(3))
        val picks = run(export(owned), builders = 1).picks
        assertEquals(listOf(5, 6, 7), picks.map { it.fromLevel })
        assertTrue(picks.all { it.itemId == queen })
        picks.zipWithNext().forEach { (a, b) -> assertEquals(a.finishAt, b.startAt) }
    }

    @Test fun aCatchUpIsOnlyChosenWhenItEndsWhileAwake() {
        // Archer Tower at 1 next to 5: its next level is 16 h. Cannon at 1 next to 4: 4 h. Cannon 4 -> 5: 30 h.
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "1000009":{"k":"b","c":"d","n":[0,2],"l":[[3600,1,0,1],[57600,1,0,1],[3600,1,0,1],[3600,1,0,1],[3600,1,0,1]]},
                "$cannon":{"k":"b","c":"d","n":[0,2],"l":[[3600,1,0,1],[14400,1,0,1],[108000,1,0,1],[108000,1,0,1],[108000,1,0,1]]}
            }}""",
        )
        val now = LocalDateTime.of(2026, 11, 14, 8, 0).toEpochSecond(utc)
        val sleep = SleepWindow(23 * 60, 7 * 60)
        fun first(owned: Map<Int, List<Int>>, s: SleepWindow? = sleep) =
            run(export(owned), builders = 1, now = now, sleep = s, d = d).picks.first()
        // The Archer Tower would end at midnight, so the Cannon catch-up (ends 12:00) goes instead.
        val a = first(mapOf(1000009 to listOf(5, 1), cannon to listOf(4, 1)))
        assertEquals(cannon, a.itemId)
        assertEquals(1, a.fromLevel)
        assertEquals(4, a.reason.catchUpBest)
        assertFalse(a.finishesInBedtime)
        // No catch-up fits: the usual pick (Cannon 4 -> 5, ends 14:00 the next day), not a catch-up ending at night.
        val b = first(mapOf(1000009 to listOf(5, 1), cannon to listOf(4, 4)))
        assertEquals(cannon, b.itemId)
        assertEquals(4, b.fromLevel)
        assertNull(b.reason.catchUpBest)
        // Without a bedtime the longest catch-up goes first.
        assertEquals(1000009, first(mapOf(1000009 to listOf(5, 1), cannon to listOf(4, 1)), null).itemId)
        // Nothing ends while awake (Cannon 4 -> 5 takes 18 h here, ending at 02:00): the ordinary pick, not the catch-up.
        val night = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "1000009":{"k":"b","c":"d","n":[0,2],"l":[[3600,1,0,1],[57600,1,0,1],[3600,1,0,1],[3600,1,0,1],[3600,1,0,1]]},
                "$cannon":{"k":"b","c":"d","n":[0,2],"l":[[3600,1,0,1],[14400,1,0,1],[64800,1,0,1],[64800,1,0,1],[64800,1,0,1]]}
            }}""",
        )
        val c = run(export(mapOf(1000009 to listOf(5, 1), cannon to listOf(4, 4))), builders = 1, now = now, sleep = sleep, d = night).picks.first()
        assertEquals(cannon, c.itemId)
        assertEquals(4, c.fromLevel)
        assertTrue(c.finishesInBedtime)
        assertNull(c.reason.catchUpBest)
    }

        @Test fun equalTimesGoToTheCostlierUpgrade() {
        // Air Defense (lower id) and Inferno Tower (both key defenses) take 78 h; the Inferno costs more, so it goes first.
        val d = MaxData.fromJson(
            """{"maxTh":10,"items":{
                "1000012":{"k":"b","c":"d","n":null,"l":[[3600,1,0,10],[280800,3800000,0,10]]},
                "1000027":{"k":"b","c":"d","n":null,"l":[[3600,1,0,10],[280800,4500000,0,10]]}
            }}""",
        )
        val e = VillageExport("#T", 0, 10, 2, helpers = emptyList(), jobs = emptyList(), ownedLevels = mapOf(1000012 to listOf(1), 1000027 to listOf(1)))
        val picks = run(e, builders = 2, d = d).picks
        assertEquals(listOf(1000027, 1000012), picks.map { it.itemId })
    }

        @Test fun newHeroesGetTheirOwnTrackWithTheDefaultTarget() {
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{"$queen":{"k":"h","c":"a","n":null,"l":${levels(10, day)}},"28000099":{"k":"h","c":"a","n":null,"l":${levels(10, day)}}}}""",
        )
        val rec = run(export(mapOf(queen to listOf(5), 28000099 to listOf(3))), d = d)
        val newHero = rec.tracks.single { it.id == TrackId(TrackType.HERO, 28000099) }
        assertEquals(UpgradeRecommender.DEFAULT_HERO_TARGET, newHero.target, 1e-9)
        assertEquals(1.0, rec.tracks.single { it.id.heroId == queen }.target, 1e-9)
        // Each hero takes one builder at most: with 3 builders only two picks are heroes, one each.
        val picks = run(export(mapOf(queen to listOf(5), 28000099 to listOf(3))), builders = 3, d = d).picks
        assertEquals(picks.map { it.itemId }.distinct().size, picks.size)
    }

    @Test fun theLabGoesFirstWheneverItCanBeUpgraded() {
        val lab = 1000007
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$queen":{"k":"h","c":"a","n":null,"l":${levels(10, day)}},
                "$armyCamp":{"k":"b","c":"a","n":null,"l":${levels(5, day)}},
                "$lab":{"k":"b","c":"a","n":null,"l":${levels(5, day / 2)}}
            }}""",
        )
        // Queen 5 d left, the most of any chain (clock = max(9.5 d / 3, 5 d)): she sets the TH-ready date.
        val owned = mapOf(queen to listOf(5), armyCamp to listOf(2), lab to listOf(2))
        val picks = run(export(owned), builders = 3, d = d).picks
        // 1. Lab, 2. the hero that sets the date, 3. offense.
        assertEquals(listOf(lab, queen, armyCamp), picks.map { it.itemId })
        assertEquals(PickPriority.LAB, picks[0].reason.priority)
        assertTrue(picks[1].reason.critical)
        assertEquals(PickPriority.OFFENSE, picks[2].reason.priority)
        // While the Lab is upgrading it is not suggested again.
        val job = Job(JobCategory.BUILDER, JobSource.BUILDING, lab, 2, remainingAtT0 = day, helperLinked = false)
        val busy = run(export(owned + (lab to listOf(3)), listOf(job), mapOf(lab to listOf(2))), builders = 3, d = d).picks
        assertTrue(busy.none { it.itemId == lab && it.startAt == 0L })
    }

    @Test fun keyDefensesAreMaxedAndTheOthersGoHalfway() {
        val d = MaxData.fromJson(
            """{"maxTh":9,"items":{
                "1000021":{"k":"b","c":"d","n":null,"l":[[3600,1,0,9],[3600,1,0,9]]},
                "$cannon":{"k":"b","c":"d","n":null,"l":[[3600,1,0,1],[3600,1,0,1]]}
            }}""",
        )
        val e = VillageExport("#T", 0, 9, 2, helpers = emptyList(), jobs = emptyList(), ownedLevels = mapOf(1000021 to listOf(1), cannon to listOf(1)))
        val rec = run(e, d = d)
        assertEquals(1.0, rec.tracks.single { it.id.type == TrackType.KEY_DEFENSES }.target, 1e-9)
        assertEquals(0.5, rec.tracks.single { it.id.type == TrackType.DEFENSES }.target, 1e-9)
        // The Cannon is at half already; the X-Bow still has a level to go.
        assertEquals(1000021, rec.picks[0].itemId)
        assertFalse(rec.picks[0].reason.filler)
    }

    /** Level 6: 6 h every 23 h. */
    private val apprentice = ApprenticeSlot(freeAt = null, savingSec = 6 * 3600L, sessionAt = 3600L, period = 23 * 3600L)

    private fun apprenticeHero(e: VillageExport, builders: Int, d: MaxData = data, config: PlanConfig = PlanConfig.DEFAULT) =
        UpgradeRecommender.apprenticeHero(d, e, builders, 0, { e.timestamp + it.remainingAtT0 }, apprentice.savingSec, apprentice.period, config = config)

    @Test fun theApprenticeStaysOnTheBottleneckHeroAndBringsTheDateForward() {
        // Work left 12.5 d (Queen 5 d, King 2.5 d): four builders need about 3 d, so the Queen's 5 d chain sets the date.
        val slot = apprentice
        val e = export(baseLevels)
        assertEquals(queen, apprenticeHero(e, builders = 4))
        val rec = UpgradeRecommender.compute(data, e, 4, 0, { e.timestamp + it.remainingAtT0 }, apprentice = slot)!!
        // Only the Queen's pick carries him, and she goes first (even before offense): she never waits.
        val his = rec.picks.single { it.withApprentice }
        assertEquals(queen, his.itemId)
        assertEquals(queen, rec.picks[0].itemId)
        assertEquals(slot.finish(his.startAt, his.seconds), his.finishAt)
        // His sessions shorten her chain, and with it the date.
        val rate = 6.0 / 23
        assertEquals(Math.round(5 * day / (1 + rate)), rec.thReadyAt)
        assertTrue(rec.thReadyAt < run(e, builders = 4).thReadyAt)
        // While he is busy on another upgrade until tomorrow, the Queen's level only gets his sessions from then.
        val busy = UpgradeRecommender.compute(data, e, 4, 0, { e.timestamp + it.remainingAtT0 }, apprentice = slot.copy(freeAt = 2 * day))!!
        val late = busy.picks.single { it.withApprentice }
        assertEquals(slot.copy(freeAt = 2 * day).finish(late.startAt, late.seconds, joinAt = 2 * day), late.finishAt)
        assertTrue(late.finishAt > his.finishAt)
    }

    @Test fun withoutABottleneckHeroTheApprenticeGoesWithTheNextUpgradeAndHeroesWaitTheirTurn() {
        // Two builders need 6.25 d for the 12.5 d of work: longer than the Queen's 5 d, so no hero sets the date.
        val e = export(baseLevels)
        assertNull(apprenticeHero(e, builders = 2))
        val rec = UpgradeRecommender.compute(data, e, 2, 0, { e.timestamp + it.remainingAtT0 }, apprentice = apprentice, config = heroesWait)!!
        // With heroes waiting their turn the Queen does not jump the queue: offense goes first, and he goes with it.
        assertEquals(armyCamp, rec.picks[0].itemId)
        assertTrue(rec.picks[0].withApprentice)
        // When that ends he goes with that builder's next upgrade: never on two at once.
        rec.picks.filter { it.withApprentice }.zipWithNext().forEach { (a, b) -> assertTrue(b.startAt >= a.finishAt) }
        // His hours count wherever he is: as 6/23 of an extra builder.
        assertEquals(Math.round(12.5 * day / (2 + 6.0 / 23)), rec.thReadyAt)
        assertTrue(rec.thReadyAt < run(e).thReadyAt)
    }

    @Test fun mainHeroesNeverWaitButSideHeroesDo() {
        // No hero sets the date (6.25 d of work for 2 builders, the Queen's chain is 5 d), yet the Queen (100% target)
        // goes first, before offense. The King (75%) still waits his turn: the other builder goes to offense.
        val e = export(baseLevels)
        val on = run(e)
        assertEquals(queen, on.picks[0].itemId)
        assertNull(on.picks[0].reason.priority)
        assertEquals(armyCamp, on.picks[1].itemId)
        assertEquals(PickPriority.OFFENSE, on.picks[1].reason.priority)
        // When her level ends she goes straight on again.
        val next = on.picks.first { it.itemId == queen && it.fromLevel == 6 }
        assertEquals(on.picks[0].finishAt, next.startAt)
        // Even a level that ends at night: from 08:00 her 20-hour level ends at 04:00, and it still goes first, with the "!".
        val night = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$queen":{"k":"h","c":"a","n":null,"l":${levels(10, 20 * 3600L)}},
                "$armyCamp":{"k":"b","c":"a","n":null,"l":${levels(5, 3600L)}}
            }}""",
        )
        val now = LocalDateTime.of(2026, 11, 14, 8, 0).toEpochSecond(utc)
        val q = run(export(mapOf(queen to listOf(5), armyCamp to listOf(2))), builders = 1, now = now, sleep = SleepWindow(23 * 60, 7 * 60), d = night).picks.first()
        assertEquals(queen, q.itemId)
        assertTrue(q.finishesInBedtime)
        // Switched off: offense first, as before.
        assertEquals(armyCamp, run(e, config = heroesWait).picks[0].itemId)
        // The same date either way: only the order changes.
        assertEquals(run(e, config = heroesWait).thReadyAt, on.thReadyAt)
    }

    @Test fun aSideHeroAtA100PercentTargetStillWaitsUnlessTicked() {
        // The King at 100% goes as far as the Queen, but is not a main hero: the second builder goes to offense.
        val e = export(baseLevels)
        val full = PlanConfig(heroTargets = UpgradeRecommender.HERO_TARGETS + (king to 1.0))
        val untick = run(e, config = full)
        assertEquals(queen, untick.picks[0].itemId)
        assertEquals(armyCamp, untick.picks[1].itemId)
        // Ticked, he never waits either: both builders go to heroes.
        val ticked = run(e, config = full.copy(mainHeroes = setOf(queen, king)))
        assertEquals(setOf(queen, king), ticked.picks.take(2).map { it.itemId }.toSet())
        // The target alone still counts for the date: the same work either way.
        assertEquals(untick.thReadyAt, ticked.thReadyAt)
    }

    @Test fun aBuildingNotBuiltYetGoesBeforeTheMainHeroes() {
        // The second Cannon is not built. With one builder the Queen's 5 days are not on the TH-ready date, so the
        // new Cannon goes first (a layout can only place what is built), then the Queen, then offense.
        val e = export(baseLevels + (cannon to listOf(2)))
        val one = run(e, builders = 1)
        assertEquals(cannon, one.picks[0].itemId)
        assertEquals(0, one.picks[0].fromLevel)
        assertEquals(PickPriority.NEW_BUILDING, one.picks[0].reason.priority)
        assertEquals(queen, one.picks[1].itemId)
        // Two not built: both say "new building", the second never "catching up" with the first.
        val two = run(export(baseLevels + (cannon to emptyList())), builders = 2, config = heroesWait)
        val built = two.picks.filter { it.itemId == cannon && it.fromLevel == 0 }
        assertEquals(2, built.size)
        built.forEach { assertEquals(PickPriority.NEW_BUILDING, it.reason.priority); assertNull(it.reason.catchUpBest) }
    }

    @Test fun aNewBuildingThatEndsAtNightGivesItsBuilderToTheMainHero() {
        // 06:00, asleep until 07:00, one builder free now. The new Cannon (2 days) and the Queen (1 day) would both end
        // at night; only the Gold Mine (1 h) ends while awake. The bedtime switch must not put the Gold Mine ahead of
        // the Queen: a main hero takes the builder, even at night, and the Cannon waits for the next builder.
        val e = export(baseLevels + (cannon to listOf(2)))
        val rec = run(e, builders = 1, now = 6 * 3600L, sleep = SleepWindow(22 * 60, 7 * 60))
        assertEquals(queen, rec.picks[0].itemId)
        assertNull(rec.picks[0].reason.awakeInsteadOf)
    }

    @Test fun aBottleneckHeroStillGoesBeforeANewBuilding() {
        // With many builders the Queen's chain alone sets the TH-ready date: she never waits, not even for a new building.
        val e = export(baseLevels + (cannon to listOf(2)))
        val many = run(e, builders = 6)
        assertEquals(queen, many.picks[0].itemId)
        assertEquals(cannon, many.picks[1].itemId)
        assertEquals(0, many.picks[1].fromLevel)
    }

    @Test fun theHeroLimitKeepsHeroesFreeToAttackWith() {
        val e = export(baseLevels)
        val both = PlanConfig(heroTargets = UpgradeRecommender.HERO_TARGETS + (king to 1.0), mainHeroes = setOf(queen, king))
        val one = run(e, config = both.copy(heroLimit = 1), count = 12)
        // One hero at a time: the second builder takes a building even though the King never waits.
        assertEquals(queen, one.picks[0].itemId)
        assertEquals(armyCamp, one.picks[1].itemId)
        val heroes = one.picks.filter { it.itemId == queen || it.itemId == king }
        heroes.forEach { a -> heroes.filter { it !== a }.forEach { b -> assertTrue(b.startAt >= a.finishAt || b.finishAt <= a.startAt) } }
        // The hero work then takes one builder's worth of time on its own: 10 d (Queen 5 d + King 5 d).
        assertTrue(one.thReadyAt >= 10 * day)
        assertTrue(one.thReadyAt > run(e, config = both).thReadyAt)
        // A running hero upgrade counts toward the limit.
        val job = Job(JobCategory.BUILDER, JobSource.HERO, queen, 5, remainingAtT0 = 3 * day, helperLinked = false)
        val busy = run(export(baseLevels + (queen to listOf(6)), listOf(job), mapOf(queen to listOf(5))), config = both.copy(heroLimit = 1))
        assertTrue(busy.picks.filter { it.startAt < 3 * day }.none { it.itemId == king })
        // No limit (0): both heroes at once, as before.
        assertEquals(setOf(queen, king), run(e, config = both).picks.take(2).map { it.itemId }.toSet())
    }

    @Test fun theGoblinBuilderGetsTheUpgradeTheNextFreeBuilderWouldHaveGot() {
        val finish = { j: Job -> j.remainingAtT0 }
        fun plan(e: VillageExport, goblinAt: Long?, builders: Int = 1, apprentice: ApprenticeSlot? = null, config: PlanConfig = PlanConfig.DEFAULT, count: Int = 3) =
            UpgradeRecommender.compute(data, e, builders, 0, finish, zone = utc, count = count, config = config, goblinAt = goblinAt, apprentice = apprentice)!!
        val camp = Job(JobCategory.BUILDER, JobSource.BUILDING, armyCamp, 2, remainingAtT0 = 3 * day, helperLinked = false)
        val busy = export(baseLevels + (armyCamp to listOf(3)), listOf(camp), mapOf(armyCamp to listOf(2)))
        // Not used: no pick for him, and the builder's plan is as it was.
        val without = plan(busy, null)
        assertNull(without.goblin)
        assertEquals(queen, without.picks[0].itemId)
        // Free now, while the only builder is busy for 3 days: he takes the Queen, and the builder goes on after that.
        val with = plan(busy, 0)
        assertEquals(queen, with.goblin!!.itemId)
        assertEquals(0L, with.goblin!!.startAt)
        assertEquals(3, with.picks.size)
        assertEquals(3 * day, with.picks[0].startAt)
        // Her next level comes after his: 5 -> 6 is not suggested twice.
        assertFalse(with.picks.any { it.itemId == queen && it.toLevel == with.goblin!!.toLevel })
        // He is not a permanent builder: the date stays.
        assertEquals(without.thReadyAt, with.thReadyAt)
        // With a builder free as well, the builder goes first.
        val both = plan(export(baseLevels), 0)
        assertEquals(queen, both.picks[0].itemId)
        assertFalse(both.goblin!!.itemId == queen)
        // His own running upgrade ends first; then he gets a pick, however many builder picks are asked for.
        assertEquals(5 * day, plan(busy, 5 * day, count = 1).goblin!!.startAt)
        // A hero he is on counts toward the hero limit.
        val his = Job(JobCategory.BUILDER, JobSource.HERO, king, 4, remainingAtT0 = 4 * day, helperLinked = false, isGoblin = true)
        val onKing = export(baseLevels, listOf(his), mapOf(king to listOf(4)))
        assertTrue(plan(onKing, null, config = PlanConfig(heroLimit = 1)).picks.filter { it.startAt < 4 * day }.none { it.itemId == queen })
    }

    @Test fun theGoblinBuilderLeavesTheApprenticesHeroToABuilder() {
        val finish = { j: Job -> j.remainingAtT0 }
        // Six builders and little other work: the Queen's chain sets the date, so the Apprentice belongs on her.
        val e = export(baseLevels + (queen to listOf(1)), (1..6).map { Job(JobCategory.BUILDER, JobSource.TRAP, 12_000_000 + it, 1, remainingAtT0 = day, helperLinked = false) })
        val slot = ApprenticeSlot(null, 4 * 3600L, 0, 23 * 3600L)
        val rec = UpgradeRecommender.compute(data, e, 6, 0, finish, zone = utc, apprentice = slot, goblinAt = 0)!!
        assertTrue(rec.picks[0].withApprentice)
        assertEquals(queen, rec.picks[0].itemId)
        assertFalse(rec.goblin!!.itemId == queen)
        assertFalse(rec.goblin!!.withApprentice)
    }

    @Test fun withoutABottleneckTheApprenticeStaysOnAHeroThatIsUpgrading() {
        val warden = UpgradeRecommender.WARDEN
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$queen":{"k":"h","c":"a","n":null,"l":${levels(10, day)}},
                "$warden":{"k":"h","c":"a","n":null,"l":${levels(10, day)}},
                "$king":{"k":"h","c":"a","n":null,"l":${levels(10, day)}}
            }}""",
        )
        fun job(id: Int, left: Long) = Job(JobCategory.BUILDER, JobSource.HERO, id, 5, remainingAtT0 = left, helperLinked = false)
        fun hero(jobs: List<Job>, builders: Int = 1, config: PlanConfig = PlanConfig.DEFAULT, q: Int = 6, w: Int = 6, k: Int = 1): Int? {
            val running = jobs.associate { it.dataId to listOf(5) }
            return apprenticeHero(export(mapOf(queen to listOf(q), warden to listOf(w), king to listOf(k)), jobs, running), builders, d, config)
        }
        // A bottleneck hero (Queen 9 d to go, the builders need about 3 d) gets him, upgrading or not.
        assertEquals(queen, hero(emptyList(), builders = 3, q = 1, w = 9, k = 9))
        // One builder: the workload sets the date. Both upgrading: the Queen first; only the Warden: the Warden.
        assertEquals(queen, hero(listOf(job(queen, 2 * day), job(warden, 2 * day))))
        assertEquals(warden, hero(listOf(job(warden, 2 * day)), q = 5))
        // A break does not matter for a running upgrade: it is back sooner.
        assertEquals(warden, hero(listOf(job(warden, 2 * day)), q = 5, config = PlanConfig(heroBreaks = setOf(warden))))
        // Less than a session's worth left: not worth his session. No hero upgrading, or the switch off: the next upgrade.
        assertNull(hero(listOf(job(warden, 3 * 3600L)), q = 5))
        assertNull(hero(emptyList(), q = 5, w = 5))
        assertNull(hero(listOf(job(warden, 2 * day)), q = 5, config = PlanConfig(apprenticeOnHeroes = false)))
    }

    @Test fun whenNothingInTheTrackEndsWhileAwakeAnotherTrackBehindGoes() {
        // Key defense (X-Bow, TH9): its next level takes 16 h, from 08:00 it ends at midnight. Cannon (other defenses,
        // behind its 50%): 4 h, ends at 12:00. The key defenses are further behind, but the Cannon ends while awake.
        val d = MaxData.fromJson(
            """{"maxTh":9,"items":{
                "1000021":{"k":"b","c":"d","n":null,"l":[[3600,1,0,9],[57600,1,0,9],[57600,1,0,9]]},
                "$cannon":{"k":"b","c":"d","n":null,"l":[[14400,1,0,1],[14400,1,0,1],[14400,1,0,1],[14400,1,0,1]]}
            }}""",
        )
        val now = LocalDateTime.of(2026, 11, 14, 8, 0).toEpochSecond(utc)
        val e = VillageExport("#T", now, 9, 1, helpers = emptyList(), jobs = emptyList(), ownedLevels = mapOf(1000021 to listOf(1), cannon to listOf(1)))
        val sleep = SleepWindow(23 * 60, 7 * 60)
        val first = run(e, builders = 1, now = now, sleep = sleep, d = d).picks.first()
        assertEquals(cannon, first.itemId)
        assertFalse(first.finishesInBedtime)
        assertEquals(TrackId(TrackType.KEY_DEFENSES), first.reason.awakeInsteadOf)
        // Without a bedtime the key defense goes first.
        val plain = run(e, builders = 1, now = now, d = d).picks.first()
        assertEquals(1000021, plain.itemId)
        assertNull(plain.reason.awakeInsteadOf)
        // No other track behind has an upgrade ending while awake: the key defense anyway, with the "!".
        val alone = VillageExport("#T", now, 9, 1, helpers = emptyList(), jobs = emptyList(), ownedLevels = mapOf(1000021 to listOf(1), cannon to listOf(3)))
        val night = run(alone, builders = 1, now = now, sleep = sleep, d = d).picks.first()
        assertEquals(1000021, night.itemId)
        assertTrue(night.finishesInBedtime)
    }

    @Test fun theUpgradesTabSettingsChangeThePlan() {
        val lab = 1000007
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$queen":{"k":"h","c":"a","n":null,"l":${levels(10, day)}},
                "$armyCamp":{"k":"b","c":"a","n":null,"l":${levels(5, day)}},
                "$lab":{"k":"b","c":"a","n":null,"l":${levels(5, day / 2)}},
                "$cannon":{"k":"b","c":"d","n":[0,2],"l":${levels(5, 2 * day)}}
            }}""",
        )
        val e = export(mapOf(queen to listOf(5), armyCamp to listOf(2), lab to listOf(2), cannon to listOf(4, 1)))
        fun plan(c: PlanConfig, builders: Int = 3) =
            UpgradeRecommender.compute(d, e, builders, 0, { e.timestamp + it.remainingAtT0 }, count = builders, config = c)!!
        // Defaults: Lab, then the Queen (she sets the date), then offense.
        assertEquals(listOf(lab, queen, armyCamp), plan(PlanConfig.DEFAULT).picks.map { it.itemId })
        // Lab first off: the Lab is just part of offense.
        assertEquals(queen, plan(PlanConfig(labFirst = false)).picks[0].itemId)
        // Targets: a 100% target on other defenses shows in the track and adds to the date.
        val full = plan(PlanConfig(targets = UpgradeRecommender.TARGETS + (TrackType.DEFENSES to 1.0)))
        assertEquals(1.0, full.tracks.single { it.id.type == TrackType.DEFENSES }.target, 1e-9)
        assertTrue(full.thReadyAt > plan(PlanConfig.DEFAULT).thReadyAt)
        // A hero's own target.
        assertEquals(0.5, plan(PlanConfig(heroTargets = mapOf(queen to 0.5))).tracks.single { it.id.heroId == queen }.target, 1e-9)
        // Catch-up off: the Cannon at 1 is no longer a catch-up (defenses at 100% so they are behind).
        val defs = UpgradeRecommender.TARGETS + (TrackType.DEFENSES to 1.0)
        assertTrue(plan(PlanConfig(targets = defs, catchUp = false), builders = 5).picks.none { it.reason.catchUpBest != null })
        assertTrue(plan(PlanConfig(targets = defs), builders = 5).picks.any { it.reason.catchUpBest != null })
    }

    @Test fun runningUpgradesStillCountInTheDate() {
        // The Queen is levelling 5 -> 6 with 3 days left; 4 more days after that. Her chain is 7 days, not 4.
        val job = Job(JobCategory.BUILDER, JobSource.HERO, queen, 5, remainingAtT0 = 3 * day, helperLinked = false)
        val rec = run(export(baseLevels + (queen to listOf(6)), listOf(job), mapOf(queen to listOf(5))), builders = 3)
        assertEquals(7 * day, rec.thReadyAt)
        assertTrue(rec.tracks.single { it.id.heroId == queen }.done < 1.0)
        // Everything at target once the Queen's last level is done: not ready until it is.
        val last = Job(JobCategory.BUILDER, JobSource.HERO, queen, 9, remainingAtT0 = 2 * day, helperLinked = false)
        val owned = mapOf(queen to listOf(10), king to listOf(8), cannon to listOf(5, 4), armyCamp to listOf(5), goldMine to listOf(1))
        val almost = run(export(owned, listOf(last), mapOf(queen to listOf(9))))
        assertFalse(almost.ready)
        assertEquals(2 * day, almost.thReadyAt)
        // A running upgrade the track does not need (already past its target without it) does not hold the date.
        val extra = Job(JobCategory.BUILDER, JobSource.BUILDING, cannon, 4, remainingAtT0 = 2 * day, helperLinked = false)
        assertTrue(run(export(owned + (queen to listOf(10)), listOf(extra), mapOf(cannon to listOf(4)))).ready)
    }

    @Test fun theHeroHallGoesFirstLikeTheLab() {
        val lab = 1000007
        val hall = 1000071
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$lab":{"k":"b","c":"a","n":null,"l":${levels(5, day / 2)}},
                "$hall":{"k":"b","c":"a","n":null,"l":${levels(5, day / 2)}},
                "$queen":{"k":"h","c":"a","n":null,"l":${levels(10, day)}},
                "$armyCamp":{"k":"b","c":"a","n":null,"l":${levels(5, 2 * day)}}
            }}""",
        )
        val e = export(mapOf(lab to listOf(2), hall to listOf(2), queen to listOf(5), armyCamp to listOf(2)))
        val rec = run(e, builders = 3, d = d)
        assertEquals(listOf(lab, hall, queen), rec.picks.map { it.itemId })
        assertEquals(PickPriority.HERO_HALL, rec.picks[1].reason.priority)
        // Switched off in the Upgrades tab: both are ordinary offense.
        val off = UpgradeRecommender.compute(d, e, 3, 0, { e.timestamp + it.remainingAtT0 }, config = PlanConfig(labFirst = false))!!
        assertTrue(off.picks.none { it.reason.priority == PickPriority.LAB || it.reason.priority == PickPriority.HERO_HALL })
    }

    @Test fun offenseThatWouldEndAtNightMakesWayForATrackThatEndsWhileAwake() {
        // Army Camp: next level 16 h, from 08:00 it ends at midnight. Cannon (behind its 50%): 4 h, ends at 12:00.
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$armyCamp":{"k":"b","c":"a","n":null,"l":[[3600,1,0,1],[57600,1,0,1],[57600,1,0,1]]},
                "$cannon":{"k":"b","c":"d","n":null,"l":[[14400,1,0,1],[14400,1,0,1],[14400,1,0,1],[14400,1,0,1]]}
            }}""",
        )
        val now = LocalDateTime.of(2026, 11, 14, 8, 0).toEpochSecond(utc)
        val e = VillageExport("#T", now, 1, 1, helpers = emptyList(), jobs = emptyList(), ownedLevels = mapOf(armyCamp to listOf(1), cannon to listOf(1)))
        val sleep = SleepWindow(23 * 60, 7 * 60)
        val first = run(e, builders = 1, now = now, sleep = sleep, d = d).picks.first()
        assertEquals(cannon, first.itemId)
        assertEquals(TrackId(TrackType.OFFENSE), first.reason.awakeInsteadOf)
        assertNull(first.reason.priority)
        // Without a bedtime, offense first as before.
        val plain = run(e, builders = 1, now = now, d = d).picks.first()
        assertEquals(armyCamp, plain.itemId)
        assertEquals(PickPriority.OFFENSE, plain.reason.priority)
    }

    @Test fun aReadyApprenticeWorksAsSoonAsHeIsAssigned() {
        val hour = 3600L
        // Ready since 10:00, put on an upgrade at 14:00: his first session is at 14:00, not 23 h after 10:00.
        val ready = ApprenticeSlot(freeAt = null, savingSec = 6 * hour, sessionAt = 10 * hour, period = 23 * hour)
        assertEquals(28 * hour, ready.finish(14 * hour, 20 * hour))
        // On another upgrade until 20:00: his cooldown runs on from his last session there (10:00), so 33:00.
        val busy = ApprenticeSlot(freeAt = 20 * hour, savingSec = 6 * hour, sessionAt = 10 * hour, period = 23 * hour)
        assertEquals(33 * hour, busy.firstSession(20 * hour))
        assertEquals(44 * hour, busy.finish(20 * hour, 30 * hour, joinAt = 20 * hour))
    }

    @Test fun aHeroGoesOnAgainAsSoonAsItsRunningUpgradeEnds() {
        // The Queen goes 5 -> 6 until day 1; the King is at his target. Two builders.
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "$queen":{"k":"h","c":"a","n":null,"l":${levels(10, day)}},
                "$king":{"k":"h","c":"a","n":null,"l":${levels(10, day)}}
            }}""",
        )
        val job = Job(JobCategory.BUILDER, JobSource.HERO, queen, 5, remainingAtT0 = day, helperLinked = false)
        val e = export(mapOf(queen to listOf(6), king to listOf(9)), listOf(job), mapOf(queen to listOf(5)))
        val picks = run(e, builders = 2, d = d).picks
        // The builder free now does not get her; the next one, free when she is, does.
        assertEquals(0L, picks[0].startAt)
        assertTrue(picks[0].itemId != queen)
        assertEquals(queen, picks[1].itemId)
        assertEquals(6, picks[1].fromLevel)
        assertEquals(day, picks[1].startAt)
        assertEquals(1, picks.count { it.itemId == queen })
    }

    @Test fun aHeroOnABreakIsNotSuggestedButStillCountsForTheDate() {
        val e = export(baseLevels)
        val normal = run(e, builders = 3)
        assertTrue(normal.picks.any { it.itemId == queen })
        val config = PlanConfig(heroBreaks = setOf(queen))
        val paused = UpgradeRecommender.compute(data, e, 3, 0, { e.timestamp + it.remainingAtT0 }, sleep = null, zone = utc, config = config)!!
        assertTrue(paused.picks.none { it.itemId == queen })
        assertEquals(normal.thReadyAt, paused.thReadyAt)
        // She is the bottleneck with four builders, but on a break the Apprentice does not wait for her.
        assertEquals(queen, apprenticeHero(e, builders = 4))
        assertNull(apprenticeHero(e, builders = 4, config = config))
    }
}
