package com.killersparrow1.clashtrackers.core.festival

import kotlin.random.Random

enum class Trait(val key: Char) { AGREEABLENESS('A'), NEUROTICISM('N'), EXTRAVERSION('E'), OPENNESS('O') }

/** One answer card; [score] is 0..3 for the trait of its question. */
data class Answer(val text: String, val score: Int)

data class Question(val id: String, val trait: Trait, val prompt: String, val answers: List<Answer>)

/** The Quick Clash Check-in: ten Clash situations, four answers each. */
object QuestionBank {
    val all: List<Question> = listOf(
        Question("A1", Trait.AGREEABLENESS, "A clanmate 1-stars with E-Drags. Your move?", listOf(
            Answer("Clean it up and say \"nice try!\"", 3), Answer("Share a funnel tip", 2), Answer("Silent replay stare", 1), Answer("Essay in clan chat", 0))),
        Question("A2", Trait.AGREEABLENESS, "A clanmate posts your base layout as \"theirs\".", listOf(
            Answer("Share the trap spots too", 3), Answer("Layouts belong to the streets", 2), Answer("Side-eye", 1), Answer("\"Bro, that's my base\"", 0))),
        Question("A3", Trait.AGREEABLENESS, "A new member asks \"how do I raid?\" for the 4th time.", listOf(
            Answer("Explain it step by step", 3), Answer("Link my earlier message", 2), Answer("\"Scroll up\"", 1), Answer("Pretend to be offline", 0))),
        Question("N1", Trait.NEUROTICISM, "Your builder finished 12 minutes ago.", listOf(
            Answer("Queue the next upgrade", 0), Answer("Check storage first", 1), Answer("12 minutes GONE!", 2), Answer("Recalculate the whole schedule", 3))),
        Question("N2", Trait.NEUROTICISM, "Loot cart: 11 gold and 1 gem.", listOf(
            Answer("A free gem is a free gem", 0), Answer("Collect it", 1), Answer("Screenshot the disrespect", 2), Answer("Rant about shields", 3))),
        Question("N3", Trait.NEUROTICISM, "99% and 2 stars, but one Builder Hut survived.", listOf(
            Answer("Laugh it off", 0), Answer("Replay it, bring an Archer next time", 1), Answer("Close the app and stare at the wall", 2), Answer("Replay it all day", 3))),
        Question("E1", Trait.EXTRAVERSION, "Raid Weekend opens.", listOf(
            Answer("Hype up the chat", 3), Answer("Drop a \"gl\"", 2), Answer("Six silent hits", 1), Answer("Chat muted", 0))),
        Question("E2", Trait.EXTRAVERSION, "A new troop drops.", listOf(
            Answer("Spam friendly challenges", 3), Answer("Share a replay", 2), Answer("Watch a YouTube breakdown", 1), Answer("Ignore it until CWL", 0))),
        Question("O1", Trait.OPENNESS, "A balance patch nerfs your main army.", listOf(
            Answer("Try 3 weird new armies", 3), Answer("Copy the fresh meta", 2), Answer("Wait for the pros", 1), Answer("Same army anyway", 0))),
        Question("O2", Trait.OPENNESS, "Patch notes drop.", listOf(
            Answer("Read every stat", 3), Answer("Skim hero and troop changes", 2), Answer("Reddit TL;DR", 1), Answer("Find out mid-war", 0))),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id }
}

/** What the answers so far say. Traits are 0..1; a trait with no answers is 0.5 and unknown. */
data class PersonalityProfile(
    val agreeableness: Double, val neuroticism: Double, val extraversion: Double, val openness: Double,
    val personalityKnown: Boolean, val extraversionKnown: Boolean, val opennessKnown: Boolean,
) {
    companion object {
        /** [answers]: question id to the score of the chosen card. */
        fun of(answers: Map<String, Int>): PersonalityProfile {
            fun trait(t: Trait): Double? {
                val s = QuestionBank.all.filter { it.trait == t }.mapNotNull { answers[it.id] }
                return if (s.isEmpty()) null else s.sum().toDouble() / (s.size * 3)
            }
            val a = trait(Trait.AGREEABLENESS); val n = trait(Trait.NEUROTICISM); val e = trait(Trait.EXTRAVERSION); val o = trait(Trait.OPENNESS)
            return PersonalityProfile(a ?: 0.5, n ?: 0.5, e ?: 0.5, o ?: 0.5, a != null && n != null, e != null, o != null)
        }
    }
}

/** When the check-in shows: one question, at most once a day, every 3 to 6 days. */
object CheckInSchedule {
    const val DAY_MS = 86_400_000L
    const val MIN_DAYS = 3
    const val MAX_DAYS = 6

    fun nextDue(now: Long, random: Random = Random): Long = now + random.nextLong(MIN_DAYS * DAY_MS, MAX_DAYS * DAY_MS + 1)

    /** True when a question should be shown now. [asked] are the ids already shown for this version. */
    fun due(
        now: Long, today: Long, dueAt: Long, lastQuestionDay: Long, scheduledVersion: Long, completedVersion: Long,
        version: Long, unanswered: Int,
    ): Boolean = scheduledVersion == version && completedVersion != version && unanswered > 0 && now >= dueAt && today != lastQuestionDay

    /** One unasked question: an agreeableness and a neuroticism question come first, then any of the rest. */
    fun pick(asked: Set<String>, random: Random = Random): Question? {
        val left = QuestionBank.all.filter { it.id !in asked }
        if (left.isEmpty()) return null
        fun missing(t: Trait) = QuestionBank.all.none { it.trait == t && it.id in asked }
        val firsts = left.filter { (it.trait == Trait.AGREEABLENESS && missing(Trait.AGREEABLENESS)) || (it.trait == Trait.NEUROTICISM && missing(Trait.NEUROTICISM)) }
        return (firsts.ifEmpty { left }).let { it[random.nextInt(it.size)] }
    }
}
