package com.killersparrow1.clashtrackers.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Next upgrades widget's Apprentice plan: where he is, where he should go, and that it is remembered. */
class ApprenticePlanTest {
    private val hour = 3600L
    private val airDefense = 1000012
    private val cannon = 1000008

    private fun job(id: Int, level: Int, left: Long, linked: Boolean = false) =
        Job(JobCategory.BUILDER, JobSource.BUILDING, id, level, remainingAtT0 = left, helperLinked = linked)

    private fun export(jobs: List<Job>, cooldown: Long = 10 * hour) =
        VillageExport("#T", 0, 12, 5, helpers = listOf(Helper(GameIds.HELPER_BUILDERS_APPRENTICE, 6, cooldown)), jobs = jobs)

    private fun resolve(e: VillageExport, memory: ApprenticeMemory = ApprenticeMemory(), now: Long = 0, idle: Int = 0, link: String? = null) =
        ApprenticePlanner.resolve(e, link ?: e.builderJobs.firstOrNull { it.helperLinked }?.key, memory, now, { e.timestamp + it.remainingAtT0 }, idle)

    @Test fun onAnUpgradeTheWholeTimeHeSavesHisLevelEverySession() {
        // 5 days, sessions every 23 h from 1 h in (1, 24, 47, 70 h: 24 h saved, 96 h). The session at 93 h finishes it.
        val slot = ApprenticeSlot(freeAt = 0, savingSec = 6 * hour, sessionAt = hour, period = 23 * hour)
        assertEquals(93 * hour, slot.finish(0, 120 * hour))
        // Started after a session, the next one counts from the 23 h cycle.
        assertEquals(10 * hour + 23 * hour - 6 * hour, slot.finish(10 * hour, 23 * hour))
    }

    @Test fun assignedFromTheExport() {
        val king = Job(JobCategory.BUILDER, JobSource.HERO, 28000000, 50, remainingAtT0 = 30 * hour, helperLinked = true)
        val (st, memory) = resolve(export(listOf(king, job(cannon, 11, 50 * hour))), ApprenticeMemory(targetKey = "old"))
        assertEquals(ApprenticeMode.ASSIGNED, st!!.mode)
        assertEquals(king.key, st.job!!.key)
        assertEquals(30 * hour, st.jobEndsAt)
        assertNull(memory.targetKey)
    }

    @Test fun theUpgradeStartedFromHisPickIsRememberedUntilHeIsAssigned() {
        // Shown: Air Defense 9 -> 10 with the Apprentice badge, while only the Cannon ran.
        val running = job(cannon, 11, 50 * hour)
        var memory = ApprenticePlanner.remember(ApprenticeMemory(), pick(airDefense, 9), listOf(running))
        // You start it; he is on cooldown, so the export shows him unassigned.
        val ad = job(airDefense, 9, 60 * hour)
        val (st, m2) = resolve(export(listOf(running, ad)), memory)
        assertEquals(ApprenticeMode.WAITING, st!!.mode)
        assertEquals(10 * hour, st.readyAt)
        assertEquals(ad.key, st.job!!.key)
        memory = m2
        // Later the badge moves to another pick and a longer upgrade starts elsewhere: he is still meant for the Air Defense.
        memory = ApprenticePlanner.remember(memory, pick(cannon, 12), listOf(running, ad))
        val longer = job(1000019, 8, 90 * hour)
        val (st2, _) = resolve(export(listOf(running, ad, longer), cooldown = 0), memory, now = 11 * hour)
        assertEquals(ApprenticeMode.READY, st2!!.mode)
        assertEquals(ad.key, st2.job!!.key)
    }

    @Test fun anOlderUpgradeOfTheSameKindIsNotTakenForHisPick() {
        val other = job(airDefense, 9, 20 * hour)
        val memory = ApprenticePlanner.remember(ApprenticeMemory(), pick(airDefense, 9), listOf(other))
        val (st, _) = resolve(export(listOf(other)), memory, idle = 1)
        assertNull(st!!.job)
    }

    @Test fun readyWithNothingPlannedAndNoFreeBuilderGoesOnTheLongestUpgrade() {
        val short = job(cannon, 11, 5 * hour)
        val long = job(airDefense, 9, 40 * hour)
        val (st, _) = resolve(export(listOf(short, long), cooldown = 0))
        assertEquals(ApprenticeMode.READY, st!!.mode)
        assertEquals(long.key, st.job!!.key)
        // With a free builder he waits for the badged pick instead.
        assertNull(resolve(export(listOf(short, long), cooldown = 0), idle = 1).first!!.job)
    }

    @Test fun noApprenticeNoLine() {
        val e = VillageExport("#T", 0, 12, 5, helpers = emptyList(), jobs = emptyList())
        assertNull(resolve(e).first)
    }

    private fun pick(id: Int, from: Int) = UpgradePick(
        id, from, from + 1, 10 * hour, 0, 10 * hour, false, PickReason(TrackId(TrackType.DEFENSES), 1.0, 0), withApprentice = true,
    )

    @Test fun rememberKeepsTheFirstSnapshotForTheSamePick() {
        val a = job(cannon, 11, hour)
        val m = ApprenticePlanner.remember(ApprenticeMemory(), pick(airDefense, 9), listOf(a))
        val again = ApprenticePlanner.remember(m, pick(airDefense, 9), listOf(a, job(airDefense, 9, hour)))
        assertEquals(setOf(a.key), again.knownJobs)
        assertTrue(ApprenticePlanner.remember(m, null, emptyList()) === m)
    }

    @Test fun withAHeroToDoHeIsMeantForItsUpgradeOnly() {
        val queen = UpgradeRecommender.QUEEN
        val queenJob = Job(JobCategory.BUILDER, JobSource.HERO, queen, 60, remainingAtT0 = 40 * hour, helperLinked = false)
        val longer = job(airDefense, 9, 90 * hour)
        // Unassigned while the Queen upgrades: he is meant for her, not for the longer Air Defense or an older plan.
        val memory = ApprenticeMemory(targetKey = longer.key)
        val (st, m) = ApprenticePlanner.resolve(export(listOf(queenJob, longer), cooldown = 0), null, memory, 0, { it.remainingAtT0 }, 0, hero = queen)
        assertEquals(queenJob.key, st!!.job!!.key)
        assertEquals(queenJob.key, m.targetKey)
        // The Queen is not upgrading: he waits for her next level (the badged pick) instead of joining another builder.
        val (st2, _) = ApprenticePlanner.resolve(export(listOf(longer), cooldown = 0), null, ApprenticeMemory(), 0, { it.remainingAtT0 }, 0, hero = queen)
        assertEquals(ApprenticeMode.READY, st2!!.mode)
        assertNull(st2.job)
        // Already assigned to something else: he stays there until it is done.
        val (st3, _) = ApprenticePlanner.resolve(export(listOf(queenJob, longer), cooldown = 0), longer.key, ApprenticeMemory(), 0, { it.remainingAtT0 }, 0, hero = queen)
        assertEquals(ApprenticeMode.ASSIGNED, st3!!.mode)
        assertEquals(longer.key, st3.job!!.key)
    }

    @Test fun joiningLaterOnlyCountsSessionsFromThen() {
        val slot = ApprenticeSlot(freeAt = null, savingSec = 6 * hour, sessionAt = hour, period = 23 * hour)
        // Sessions at 1, 24, 47, 70 and 93 h: joining at 30 h skips the first two.
        assertEquals(slot.finish(0, 120 * hour, joinAt = 30 * hour), ApprenticeSlot(null, 6 * hour, 47 * hour, 23 * hour).finish(30 * hour, 90 * hour))
        assertTrue(slot.finish(0, 120 * hour, joinAt = 30 * hour) > slot.finish(0, 120 * hour))
    }
}
