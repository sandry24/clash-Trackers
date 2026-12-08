package com.killersparrow1.clashtrackers.core.festival

enum class Playstyle { RUSHER, MAXER, BALANCED }
enum class Engagement { LOW, MEDIUM, HIGH }

/** What the app has noticed about how this person plays. Only ever used to choose which message rule fires, never shown. */
data class UserBehaviorProfile(
    val playstyle: Playstyle = Playstyle.BALANCED,
    val engagement: Engagement = Engagement.MEDIUM,
    /** Category name (builders, lab, pets, ...) to 0..1 attention. */
    val categoryBias: Map<String, Float> = emptyMap(),
    val churnRisk: Float = 0f,
)

object BehaviorModel {
    private const val DAY_S = 86_400.0
    const val CHURN_SIGNAL = 0.6f

    fun engagement(sessionOpens7d: Int) = when {
        sessionOpens7d < 3 -> Engagement.LOW
        sessionOpens7d < 10 -> Engagement.MEDIUM
        else -> Engagement.HIGH
    }

    /** More exploring when the person barely opens the app, less once they do. */
    fun exploration(e: Engagement) = when (e) {
        Engagement.LOW -> 0.8
        Engagement.MEDIUM -> StyleBandit.EXPLORATION
        Engagement.HIGH -> 0.35
    }

    /**
     * Rusher: buildings far ahead of heroes (the Town Hall was raced). Maxer: every counted group close to done.
     * Anything else, or too little data, is balanced.
     */
    fun playstyle(s: VillageSnapshot?): Playstyle {
        s ?: return Playstyle.BALANCED
        fun share(name: String) = s.groups[name]?.takeIf { it.max > 0 }?.let { it.have.toDouble() / it.max }
        val build = share("buildings") ?: share("defences")
        val heroes = share("heroes")
        val shares = listOf("buildings", "defences", "heroes", "walls", "troops", "pets", "equipment").mapNotNull(::share)
        if (build != null && heroes != null && build >= 0.8 && heroes < 0.6 * build) return Playstyle.RUSHER
        if (shares.size >= 4 && shares.all { it >= 0.85 }) return Playstyle.MAXER
        return Playstyle.BALANCED
    }

    /** 0..1: a long absence counts most, a quiet week and builders left idle add a little. */
    fun churnRisk(daysSinceOpen: Double, sessionOpens7d: Int, builderIdleSeconds7d: Long, builders: Int?): Float {
        val absence = (daysSinceOpen / 14.0).coerceIn(0.0, 1.0) * 0.6
        val quiet = when (engagement(sessionOpens7d)) { Engagement.LOW -> 0.25; Engagement.MEDIUM -> 0.08; Engagement.HIGH -> 0.0 }
        val idle = if (builders != null && builders > 0) (builderIdleSeconds7d / (builders * 7 * DAY_S)).coerceIn(0.0, 1.0) * 0.15 else 0.0
        return (absence + quiet + idle).coerceIn(0.0, 1.0).toFloat()
    }

    /** Share of the running upgrades that are in each category: where the person keeps their builders busy. */
    fun categoryBias(active: Map<String, Int>): Map<String, Float> {
        val total = active.values.sum()
        return if (total == 0) emptyMap() else active.mapValues { it.value.toFloat() / total }
    }

    /** The first word of a rule's field is its category ("builders.free" -> builders). */
    fun categoryOf(field: String) = field.substringBefore('.')
}
