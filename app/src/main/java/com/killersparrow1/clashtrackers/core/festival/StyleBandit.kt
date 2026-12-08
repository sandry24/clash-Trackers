package com.killersparrow1.clashtrackers.core.festival

import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.random.Random

/** What is known about one style: how often it was sent and how much this user seems to like it (0..1, starts at 0.5). */
data class StyleStat(val pulls: Int = 0, val affinity: Double = 0.5)

/** UCB1 over the wish styles: the style with the best liked-so-far score plus a bonus for styles tried little. */
object StyleBandit {
    const val MORE_LIKE_THIS = 0.2
    const val DISMISS_PENALTY = 0.10
    const val DISMISS_PENALTY_RAGEBAIT = 0.05
    /** Exploration constant; 0.5 suits scores in 0..1. */
    const val EXPLORATION = 0.5

    fun adjusted(s: StyleStat, delta: Double) = s.copy(affinity = (s.affinity + delta).coerceIn(0.0, 1.0))

    fun score(s: StyleStat, totalPulls: Int, c: Double = EXPLORATION): Double =
        s.affinity + c * sqrt(ln(totalPulls + 1.0) / (s.pulls + 1.0))

    /** The best style of [allowed]; [last] is skipped unless it is the only one. Ties are broken randomly. */
    fun choose(
        allowed: List<WishStyle>, stats: Map<WishStyle, StyleStat>, last: WishStyle? = null,
        random: Random = Random, c: Double = EXPLORATION,
    ): WishStyle {
        require(allowed.isNotEmpty())
        val pool = allowed.filter { it != last }.ifEmpty { allowed }
        val total = stats.values.sumOf { it.pulls }
        val scored = pool.map { it to score(stats[it] ?: StyleStat(), total, c) }
        val best = scored.maxOf { it.second }
        return scored.filter { it.second >= best - 1e-9 }.map { it.first }.let { it[random.nextInt(it.size)] }
    }

    fun encode(stats: Map<WishStyle, StyleStat>): String =
        stats.entries.joinToString(";") { "${it.key.key},${it.value.pulls},${"%.4f".format(java.util.Locale.ROOT, it.value.affinity)}" }

    fun decode(text: String?): Map<WishStyle, StyleStat> {
        if (text.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<WishStyle, StyleStat>()
        for (part in text.split(';')) {
            val f = part.split(',')
            val style = WishStyle.of(f.getOrNull(0)) ?: continue
            val pulls = f.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0) ?: continue
            val aff = f.getOrNull(2)?.toDoubleOrNull()?.coerceIn(0.0, 1.0) ?: continue
            out[style] = StyleStat(pulls, aff)
        }
        return out
    }
}
