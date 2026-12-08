package com.killersparrow1.clashtrackers.core.festival

/** The local switch for ragebait. Off for everyone; only an explicit opt-in lifts it. There is no remote flag. */
const val FESTIVAL_RAGEBAIT_ENABLED = false

data class RagebaitInput(
    val optedIn: Boolean,
    val categoryFun: Boolean,
    val festivalId: String,
    val hasTemplate: Boolean,
    val now: Long,
    val lastSentAt: Long,
    val blockedUntil: Long,
    val lastChurnSignalAt: Long,
    val personalityKnown: Boolean,
    val agreeableness: Double,
    val neuroticism: Double,
)

data class GateResult(val passed: Boolean, val failed: List<String>)

object RagebaitGate {
    /** The festivals ragebait may ever appear on. */
    val APPROVED = setOf("halloween", "free_loot_day", "wall_upgrade_day", "builder_potion_day", "clan_games", "raid_weekend", "archer_queen_day", "april_fools")
    const val DAY_MS = 86_400_000L
    const val MIN_GAP_DAYS = 30
    const val CHURN_WINDOW_DAYS = 60
    const val MAX_AGREEABLENESS = 0.75
    const val MAX_NEUROTICISM = 0.65
    const val INACTIVE_DAYS = 90

    /** Runs before any style scoring: every test must pass or ragebait is not a candidate. Each failed test is named. */
    fun evaluate(i: RagebaitInput): GateResult {
        val f = ArrayList<String>()
        if (!i.optedIn) f += "ragebait_opted_in"
        if (!(FESTIVAL_RAGEBAIT_ENABLED || i.optedIn)) f += "festival_ragebait_enabled"
        if (!i.categoryFun) f += "category == fun"
        if (i.festivalId !in APPROVED) f += "festival in approved list"
        if (!i.hasTemplate) f += "has ragebait template"
        if (i.now < i.blockedUntil) f += "not blocked"
        if (i.lastSentAt > 0 && i.now - i.lastSentAt < MIN_GAP_DAYS * DAY_MS) f += "30 days since last ragebait"
        if (i.lastChurnSignalAt > 0 && i.now - i.lastChurnSignalAt < CHURN_WINDOW_DAYS * DAY_MS) f += "no churn signal in 60 days"
        if (!i.personalityKnown) f += "personality_known"
        if (i.agreeableness > MAX_AGREEABLENESS) f += "agreeableness <= 0.75"
        if (i.neuroticism > MAX_NEUROTICISM) f += "neuroticism <= 0.65"
        return GateResult(f.isEmpty(), f)
    }

    /** Opt-in by use: three roast "More like this" in a row, with at least two roast interactions in the last 30 days. */
    fun streakOptsIn(streak: Int, roastInteractions30d: Int) = streak >= 3 && roastInteractions30d >= 2

    /** An opt-in lapses after 90 days without opening the app. */
    fun optInLapsed(now: Long, lastOpenAt: Long) = lastOpenAt > 0 && now - lastOpenAt > INACTIVE_DAYS * DAY_MS
}
