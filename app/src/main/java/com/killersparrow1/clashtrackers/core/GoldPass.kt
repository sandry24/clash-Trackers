package com.killersparrow1.clashtrackers.core

import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Gold Pass time reductions the player set by hand (the game's export doesn't include them).
 * Only used for estimates the export can't give, such as a job's full length for its progress bar:
 * the exported remaining time already has the reduction in it, so it is never applied to that again.
 */
data class GoldPassReduction(val builderPercent: Int = 0, val researchPercent: Int = 0) {
    /**
     * Percent off for a job: the builder boost for Home Village and Builder Base builders, the research boost for the
     * Laboratory and the Star Laboratory; 0 for pets.
     */
    fun percentFor(category: JobCategory): Int = when (category) {
        JobCategory.BUILDER, JobCategory.BB_BUILDER -> builderPercent
        JobCategory.LAB, JobCategory.STAR_LAB -> researchPercent
        JobCategory.PET -> 0
    }

    /**
     * An upgrade time of [base] seconds with the boost taken off, rounded down as the game does: an upgrade under 30
     * minutes keeps its seconds (rounded up), one up to a day goes down to 10 minutes, a longer one down to the hour.
     * 12 h at 20% is 9 h 30 m (not 9 h 36 m), 1 day at 10% is 21 h 30 m, 20 m at 20% is 16 m.
     */
    fun reduce(base: Long, category: JobCategory): Long {
        val p = percentFor(category).coerceIn(0, MAX_PERCENT)
        if (p == 0) return base
        val cut = base * (100 - p) / 100.0
        val step = when {
            base < 30 * 60 -> return ceil(cut).toLong()
            base <= 86_400 -> 600
            else -> 3600
        }
        return floor(cut / step).toLong() * step
    }

    /** A price with the boost taken off: the builder and research boosts make upgrades cheaper as well as faster. */
    fun price(base: Long, category: JobCategory): Long {
        val p = percentFor(category).coerceIn(0, MAX_PERCENT)
        return Math.round(base * (100 - p) / 100.0)
    }

    companion object {
        val NONE = GoldPassReduction()
        val CHOICES = listOf(0, 10, 15, 20)
        private const val MAX_PERCENT = 20
    }
}

object GoldPassLogic {
    /** The Gold Pass season is a calendar month: "2026-11". */
    fun monthKey(epochSec: Long): String {
        val d = Instant.ofEpochSecond(epochSec).atZone(ZoneOffset.UTC)
        return "%04d-%02d".format(d.year, d.monthValue)
    }

    /** Ask once per month: when nothing is saved for the current month yet. */
    fun needsAsk(savedMonth: String?, currentMonth: String, askEnabled: Boolean): Boolean =
        askEnabled && savedMonth != currentMonth

    /**
     * Season days (1 = the 1st) when the next builder-boost step is expected to unlock. Not confirmed against the
     * game, so it only drives a dismissible reminder, never the numbers on the timers.
     */
    val TIER_DAYS = listOf(4 to 15, 8 to 20)

    /** 1-based day of the month (UTC) for [epochSec]. */
    fun dayOfSeason(epochSec: Long): Int = Instant.ofEpochSecond(epochSec).atZone(ZoneOffset.UTC).dayOfMonth

    /** The builder percent worth asking about today, or null when the player is already there or has no Gold Pass. */
    fun bannerTarget(day: Int, gold: Boolean, builderPercent: Int): Int? {
        if (!gold) return null
        val target = TIER_DAYS.lastOrNull { day >= it.first }?.second ?: return null
        return target.takeIf { it > builderPercent }
    }
}
