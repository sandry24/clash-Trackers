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
        sleep: SleepWindow? = null, d: MaxData = data,
    ) = UpgradeRecommender.compute(d, e, builders, now, { e.timestamp + it.remainingAtT0 }, gold, sleep, utc)!!

    @Test fun tracksComeFromTheData() {
        fun item(k: Char, c: Char) = MaxItem(k, null, emptyList(), c)
        assertEquals(TrackType.HERO, UpgradeRecommender.trackOf(28000099, item('h', 'a')))
        assertEquals(TrackType.OFFENSE, UpgradeRecommender.trackOf(armyCamp, item('b', 'a')))
        assertEquals(TrackType.DEFENSES, UpgradeRecommender.trackOf(cannon, item('b', 'd')))
        assertEquals(TrackType.DEFENSES, UpgradeRecommender.trackOf(1000100, item('b', 'c')))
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

    @Test fun picksSpreadOverTheTracksThatAreBehind() {
        // Left to target: Queen 5 d (100%), King 2.5 d (75%), Cannons 7 d (75% of 20 d), Army Camp 3 d (100%).
        // Clock = 17.5 d / 2 builders = 8.75 d. Offense needs 3 / (8.75 * 0.4) = 0.86 builders, defenses 0.8, Queen 0.57.
        val rec = run(export(baseLevels))
        assertEquals(3, rec.picks.size)
        assertEquals(armyCamp, rec.picks[0].itemId)
        assertEquals(TrackType.OFFENSE, rec.picks[0].reason.track.type)
        assertEquals(cannon, rec.picks[1].itemId)
        assertEquals(0, rec.picks[1].reason.activeBuilders) // nobody on defenses yet
        // The third waits for the first builder back (the Army Camp, after a day) and goes to the Queen.
        assertEquals(queen, rec.picks[2].itemId)
        assertEquals(day, rec.picks[2].startAt)
        assertEquals(5, rec.picks[2].fromLevel)
        assertEquals((8.75 * day).toLong(), rec.thReadyAt)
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
        // The same hero is never suggested twice in one list either.
        assertTrue(rec.picks.groupBy { it.itemId }.filterKeys { it == king }.values.all { it.size == 1 })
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

    @Test fun timesUseTheGoldPassBuilderBoost() {
        val rec = run(export(baseLevels), gold = GoldPassReduction(builderPercent = 20, researchPercent = 15))
        assertEquals(Math.round(day * 0.8), rec.picks[0].seconds)
        assertEquals(rec.picks[0].startAt + rec.picks[0].seconds, rec.picks[0].finishAt)
    }

    @Test fun prefersAnUpgradeThatEndsWhileAwake() {
        // Two Cannons at 1 and 2: the next steps take 16 h and 12 h. From 08:00 the long one ends at midnight.
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{"$cannon":{"k":"b","c":"d","n":[0,2],"l":[[86400,1,0,1],[57600,1,0,1],[43200,1,0,1],[86400,1,0,1]]}}}""",
        )
        val now = LocalDateTime.of(2026, 11, 14, 8, 0).toEpochSecond(utc)
        val e = export(mapOf(cannon to listOf(1, 2)))
        val sleep = SleepWindow(23 * 60, 7 * 60)
        val awake = run(e, builders = 1, now = now, sleep = sleep, d = d).picks.first()
        assertEquals(2, awake.fromLevel)
        assertFalse(awake.finishesInBedtime)
        // Without a bedtime the longest one goes first.
        val longest = run(e, builders = 1, now = now, d = d).picks.first()
        assertEquals(1, longest.fromLevel)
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

    @Test fun theApprenticeGoesWithTheBuilderHeIsOn() {
        // Two builders: one free now, one on a Cannon (with the Apprentice) until tomorrow.
        val job = Job(JobCategory.BUILDER, JobSource.BUILDING, cannon, 2, remainingAtT0 = day, helperLinked = true)
        val e = export(baseLevels + (cannon to listOf(3, 2)), listOf(job), mapOf(cannon to listOf(2)))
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
        // Only defenses are behind. The Cannon at 1 is below half of the one at 4, so it goes before it.
        val owned = mapOf(queen to listOf(10), king to listOf(10), cannon to listOf(4, 1), armyCamp to listOf(5), goldMine to listOf(3))
        val picks = run(export(owned)).picks
        assertEquals(cannon, picks[0].itemId)
        assertEquals(1, picks[0].fromLevel)
        assertEquals(4, picks[0].reason.catchUpBest)
        // Once it is upgrading, the one at 4 is an ordinary pick.
        val next = picks.first { it.itemId == cannon && it.fromLevel == 4 }
        assertNull(next.reason.catchUpBest)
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
        // Air Defense (lower id) and Inferno Tower both take 78 h; the Inferno costs more, so it goes first.
        val d = MaxData.fromJson(
            """{"maxTh":1,"items":{
                "1000012":{"k":"b","c":"d","n":null,"l":[[3600,1,0,1],[280800,3800000,0,1]]},
                "1000027":{"k":"b","c":"d","n":null,"l":[[3600,1,0,1],[280800,4500000,0,1]]}
            }}""",
        )
        val picks = run(export(mapOf(1000012 to listOf(1), 1000027 to listOf(1))), builders = 2, d = d).picks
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
}
