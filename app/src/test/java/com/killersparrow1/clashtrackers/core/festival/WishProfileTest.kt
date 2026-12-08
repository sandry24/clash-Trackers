package com.killersparrow1.clashtrackers.core.festival

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WishProfileTest {
    private val day = CheckInSchedule.DAY_MS

    @Test fun bankHasTenQuestionsWithFourScoredAnswers() {
        assertEquals(10, QuestionBank.all.size)
        for (q in QuestionBank.all) assertEquals(q.id, setOf(0, 1, 2, 3), q.answers.map { it.score }.toSet())
    }

    @Test fun traitsAreTheMeanOverThree() {
        val p = PersonalityProfile.of(mapOf("A1" to 3, "A2" to 1, "N1" to 0))
        assertEquals(2.0 / 3, p.agreeableness, 1e-9)
        assertEquals(0.0, p.neuroticism, 1e-9)
        assertTrue(p.personalityKnown)
        assertFalse(p.extraversionKnown)
        assertEquals(0.5, p.extraversion, 1e-9)
    }

    @Test fun personalityNeedsBothAAndN() {
        assertFalse(PersonalityProfile.of(mapOf("A1" to 3, "E1" to 3)).personalityKnown)
        assertFalse(PersonalityProfile.of(emptyMap()).personalityKnown)
    }

    @Test fun nextQuestionIsThreeToSixDaysOut() {
        repeat(200) { i ->
            val d = CheckInSchedule.nextDue(1_000, Random(i)) - 1_000
            assertTrue(d in 3 * day..6 * day)
        }
    }

    @Test fun dueOnlyOncePerDayAndNotBeforeTheDate() {
        fun due(now: Long, today: Long, dueAt: Long = 100, last: Long = -1, done: Long = -1, left: Int = 5) =
            CheckInSchedule.due(now, today, dueAt, last, 7, done, 7, left)
        assertFalse(due(now = 50, today = 1))
        assertTrue(due(now = 150, today = 1))
        assertFalse(due(now = 150, today = 1, last = 1)) // already asked today
        assertFalse(due(now = 150, today = 1, done = 7)) // finished for this version
        assertFalse(due(now = 150, today = 1, left = 0))
        assertFalse(CheckInSchedule.due(150, 1, 100, -1, 6, -1, 7, 5)) // scheduled for an older version
    }

    @Test fun anAAndAnNQuestionComeFirst() {
        val first = (0 until 40).map { CheckInSchedule.pick(emptySet(), Random(it))!!.trait }.toSet()
        assertEquals(setOf(Trait.AGREEABLENESS, Trait.NEUROTICISM), first)
        val afterA = CheckInSchedule.pick(setOf("A1"), Random(1))!!
        assertEquals(Trait.NEUROTICISM, afterA.trait)
        assertNull(CheckInSchedule.pick(QuestionBank.all.map { it.id }.toSet()))
    }

    // Ragebait gate --------------------------------------------------------------------------------------------

    private val now = 100 * day
    private fun input(
        opted: Boolean = true, id: String = "halloween", fun_: Boolean = true, template: Boolean = true, last: Long = 0, blocked: Long = 0,
        churn: Long = 0, known: Boolean = true, a: Double = 0.5, n: Double = 0.5,
    ) = RagebaitInput(opted, fun_, id, template, now, last, blocked, churn, known, a, n)

    @Test fun gatePassesWhenEverythingHolds() = assertTrue(RagebaitGate.evaluate(input()).passed)

    @Test fun everyTestCanFailOnItsOwn() {
        assertFalse(RagebaitGate.evaluate(input(opted = false)).passed)
        assertFalse(RagebaitGate.evaluate(input(fun_ = false)).passed)
        assertFalse(RagebaitGate.evaluate(input(id = "diwali")).passed)
        assertFalse(RagebaitGate.evaluate(input(template = false)).passed)
        assertFalse(RagebaitGate.evaluate(input(last = now - 10 * day)).passed)
        assertTrue(RagebaitGate.evaluate(input(last = now - 31 * day)).passed)
        assertFalse(RagebaitGate.evaluate(input(churn = now - 30 * day)).passed)
        assertTrue(RagebaitGate.evaluate(input(churn = now - 61 * day)).passed)
        assertFalse(RagebaitGate.evaluate(input(known = false)).passed)
        assertFalse(RagebaitGate.evaluate(input(a = 0.8)).passed)
        assertFalse(RagebaitGate.evaluate(input(n = 0.7)).passed)
        assertFalse(RagebaitGate.evaluate(input(blocked = now + day)).passed)
    }

    @Test fun failuresAreNamed() {
        val r = RagebaitGate.evaluate(input(opted = false, known = false))
        assertTrue("ragebait_opted_in" in r.failed && "personality_known" in r.failed)
    }

    @Test fun optInByStreakAndLapse() {
        assertFalse(RagebaitGate.streakOptsIn(2, 5))
        assertTrue(RagebaitGate.streakOptsIn(3, 3))
        assertFalse(RagebaitGate.optInLapsed(now, now - 89 * day))
        assertTrue(RagebaitGate.optInLapsed(now, now - 91 * day))
        assertFalse(RagebaitGate.optInLapsed(now, 0)) // never opened: nothing to lapse from
    }

    // Behaviour ------------------------------------------------------------------------------------------------

    private fun snap(vararg g: Pair<String, Long>) = VillageSnapshot(17, groups = g.associate { it.first to GroupLevels(it.second, 100) })

    @Test fun playstyles() {
        assertEquals(Playstyle.RUSHER, BehaviorModel.playstyle(snap("buildings" to 90, "heroes" to 40)))
        assertEquals(Playstyle.MAXER, BehaviorModel.playstyle(snap("buildings" to 95, "heroes" to 90, "walls" to 88, "troops" to 99)))
        assertEquals(Playstyle.BALANCED, BehaviorModel.playstyle(snap("buildings" to 70, "heroes" to 60)))
        assertEquals(Playstyle.BALANCED, BehaviorModel.playstyle(null))
    }

    @Test fun engagementAndChurn() {
        assertEquals(Engagement.LOW, BehaviorModel.engagement(1))
        assertEquals(Engagement.HIGH, BehaviorModel.engagement(12))
        assertTrue(BehaviorModel.churnRisk(20.0, 0, 0, 5) >= BehaviorModel.CHURN_SIGNAL)
        assertTrue(BehaviorModel.churnRisk(0.0, 15, 0, 5) < 0.1f)
    }

    @Test fun behaviourOnlyReordersRulesNeverTheText() {
        fun rule(id: String, prio: Int, field: String, v: Any) =
            WishRule(id, prio, Condition(field, Operator.EQUALS, v), mapOf(WishStyle.MEME to "text $id"))
        val f = Festival("x", "X", FestivalCategory.FUN, Recurrence.Fixed(1, 1), java.time.LocalTime.NOON, "t", "plain", 1, true, listOf("plain"), 1,
            Personalization(true, listOf(rule("walls", 100, "walls.isMaxed", false), rule("hero", 90, "heroes.isMaxed", false))))
        val village = VillageSnapshot(17, groups = mapOf("walls" to GroupLevels(5, 10), "heroes" to GroupLevels(5, 10)))
        val date = java.time.LocalDate.of(2026, 1, 1)
        assertEquals("walls", FestivalPersonalizer.compose(f, date, village, "A", allowed = listOf(WishStyle.MEME)).ruleId)
        val rusher = UserBehaviorProfile(playstyle = Playstyle.RUSHER)
        assertEquals("hero", FestivalPersonalizer.compose(f, date, village, "A", allowed = listOf(WishStyle.MEME), behavior = rusher).ruleId)
    }
}
