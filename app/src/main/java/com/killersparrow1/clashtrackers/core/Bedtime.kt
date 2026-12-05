package com.killersparrow1.clashtrackers.core

import java.time.Instant
import java.time.ZoneId

/** When the player sleeps, as minutes after midnight (local time). `start == end` means "never asleep". */
data class SleepWindow(val startMin: Int = 23 * 60, val endMin: Int = 7 * 60) {
    private fun minuteOfDay(epoch: Long, zone: ZoneId): Int {
        val t = Instant.ofEpochSecond(epoch).atZone(zone)
        return t.hour * 60 + t.minute
    }

    fun asleep(epoch: Long, zone: ZoneId): Boolean {
        if (startMin == endMin) return false
        val m = minuteOfDay(epoch, zone)
        return if (startMin < endMin) m in startMin until endMin else m >= startMin || m < endMin
    }

    /** The next time (strictly after [epoch]) the clock reads [minute]. */
    private fun nextAt(epoch: Long, minute: Int, zone: ZoneId): Long {
        val now = Instant.ofEpochSecond(epoch).atZone(zone)
        var day = now.toLocalDate()
        var candidate = day.atTime(minute / 60, minute % 60).atZone(zone)
        while (!candidate.toInstant().isAfter(now.toInstant())) {
            day = day.plusDays(1)
            candidate = day.atTime(minute / 60, minute % 60).atZone(zone)
        }
        return candidate.toEpochSecond()
    }

    /** [epoch] itself when awake, otherwise the moment the sleep window ends. */
    fun nextAwake(epoch: Long, zone: ZoneId): Long = if (asleep(epoch, zone)) nextAt(epoch, endMin, zone) else epoch

    /** The start of the next sleep window after [epoch]. */
    fun nextSleepStart(epoch: Long, zone: ZoneId): Long = nextAt(epoch, startMin, zone)
}

/** BB_BUILDER and STAR_LAB are the Builder Base's builders and Star Laboratory. */
enum class PlanSlot { BUILDER, LAB, PET, BB_BUILDER, STAR_LAB }

/** One upgrade the player could start in a free slot ([count] copies of the same item at the same level). */
data class PlanCandidate(
    val id: Int,
    /** The level it would be upgraded TO (1 = a new building or an unlock). */
    val level: Int,
    val count: Int,
    val seconds: Long,
    val cost: Long,
    /** 0 Gold, 1 Elixir, 2 Dark Elixir, 3 Gold or Elixir, 4 Builder Gold, 5 Builder Elixir. */
    val resource: Int,
    val finishAt: Long,
    /** d defense, a army, r resource, p permanent (see [MaxItem.category]). */
    val category: Char = 'p',
)

enum class PlanSort { FINISH, COST_HIGH, COST_LOW }

/**
 * What the Bedtime list shows. An empty set means "all". [resources] holds 0 Gold, 1 Elixir, 2 Dark Elixir
 * (an item payable in Gold or Elixir matches both); [onlyNew] keeps only new buildings (level 1).
 */
data class PlanFilter(
    val categories: Set<Char> = emptySet(),
    val resources: Set<Int> = emptySet(),
    val onlyNew: Boolean = false,
    val sort: PlanSort = PlanSort.FINISH,
) {
    fun accepts(c: PlanCandidate): Boolean {
        // Builder Gold and Builder Elixir count as Gold and Elixir.
        val resource = when (c.resource) { 4 -> 0; 5 -> 1; else -> c.resource }
        return (categories.isEmpty() || c.category in categories) &&
            (!onlyNew || c.level == 1) &&
            (resources.isEmpty() || resource in resources || (resource == 3 && (0 in resources || 1 in resources)))
    }

    fun sorted(list: List<PlanCandidate>): List<PlanCandidate> = when (sort) {
        PlanSort.FINISH -> list.sortedWith(compareBy({ it.finishAt }, { it.id }))
        PlanSort.COST_HIGH -> list.sortedWith(compareByDescending<PlanCandidate> { it.cost }.thenBy { it.finishAt }.thenBy { it.id })
        PlanSort.COST_LOW -> list.sortedWith(compareBy({ it.cost }, { it.finishAt }, { it.id }))
    }
}

/** What to start in a slot that frees at [freeAt] so it runs through the night and ends while the player is awake. */
data class BedtimePlan(val startAt: Long, val wakeAt: Long, val items: List<PlanCandidate>)

object Bedtime {
    private fun kinds(slot: PlanSlot): Set<Char> = when (slot) {
        PlanSlot.BUILDER -> setOf('b', 'h')
        PlanSlot.LAB -> setOf('l')
        PlanSlot.PET -> setOf('p')
        PlanSlot.BB_BUILDER -> setOf('B', 'M')
        PlanSlot.STAR_LAB -> setOf('S')
    }

    /** Which Gold Pass reduction applies to a slot (see [GoldPassReduction.percentFor]). */
    fun category(slot: PlanSlot): JobCategory = when (slot) {
        PlanSlot.BUILDER -> JobCategory.BUILDER
        PlanSlot.LAB -> JobCategory.LAB
        PlanSlot.PET -> JobCategory.PET
        PlanSlot.BB_BUILDER -> JobCategory.BB_BUILDER
        PlanSlot.STAR_LAB -> JobCategory.STAR_LAB
    }

    /** The Builder Hall level (the Builder Base's "Town Hall"); null when there is no Builder Base. A Builder Hall being upgraded still counts at its current level. */
    fun builderHall(export: VillageExport): Int? {
        val level = export.ownedLevels[GameIds.BUILDER_HALL]?.maxOrNull() ?: return null
        return (if (export.jobs.any { it.dataId == GameIds.BUILDER_HALL }) level - 1 else level).takeIf { it >= 1 }
    }

    /**
     * Base times with the player's [goldPass] reduction (no potions or helpers), so finish times are estimates.
     * A candidate must still be running when the next sleep starts and finish while the player is awake.
     * Items already being upgraded are left out (one copy per running job).
     */
    fun plan(
        data: MaxData,
        export: VillageExport,
        slot: PlanSlot,
        freeAt: Long,
        window: SleepWindow,
        zone: ZoneId,
        limit: Int = 12,
        filter: PlanFilter = PlanFilter(),
        goldPass: GoldPassReduction = GoldPassReduction.NONE,
    ): BedtimePlan? {
        val builderBase = slot == PlanSlot.BB_BUILDER || slot == PlanSlot.STAR_LAB
        val townHall = if (builderBase) builderHall(export) ?: return null
        else export.townHallLevel?.coerceIn(1, data.maxTownHall.coerceAtLeast(1)) ?: return null
        if (data.items.isEmpty() || export.ownedLevels.isEmpty()) return null
        val startAt = window.nextAwake(freeAt, zone)
        val wakeAt = window.nextAwake(window.nextSleepStart(startAt, zone), zone)
        val kinds = kinds(slot)
        val category = category(slot)
        val out = ArrayList<PlanCandidate>()
        for ((id, item) in data.items) {
            if (item.kind !in kinds) continue
            val maxLevel = item.steps.indexOfLast { it.townHall <= townHall } + 1
            if (maxLevel == 0) continue
            val count = if (item.counts == null) 1 else item.counts.getOrElse(townHall) { item.counts.lastOrNull() ?: 0 }
            if (count == 0) continue
            val owned = (export.ownedLevels[id] ?: emptyList()).sortedDescending().take(count).toMutableList()
            // Builder Base troops and heroes are unlocked by other buildings, so only the ones you own are levelled.
            if (item.kind == 'S' || item.kind == 'M') { if (owned.isEmpty()) continue }
            val missingLevel = if (item.kind == 'l') 1 else 0
            while (owned.size < count) owned += missingLevel
            // A copy that is being upgraded right now is listed at its next level: take it out of the candidates.
            for (job in export.jobs) if (job.dataId == id) owned.remove(job.targetLevel)
            for ((level, copies) in owned.groupingBy { it }.eachCount()) {
                if (level >= maxLevel) continue
                val step = item.steps[level]
                if (step.seconds <= 0) continue
                val seconds = goldPass.reduce(step.seconds, category)
                val finishAt = startAt + seconds
                if (finishAt < wakeAt || window.asleep(finishAt, zone)) continue
                out += PlanCandidate(id, level + 1, copies, seconds, step.cost, step.resource, finishAt, item.category)
            }
        }
        return BedtimePlan(startAt, wakeAt, filter.sorted(out.filter(filter::accepts)).take(limit))
    }

    /** "12h", "14h 30m", "2d 4h". */
    fun durationLabel(seconds: Long, dayUnit: String = "d"): String {
        val days = seconds / 86_400
        val hours = seconds % 86_400 / 3600
        val minutes = seconds % 3600 / 60
        return when {
            days > 0 -> if (hours > 0) "$days$dayUnit ${hours}h" else "$days$dayUnit"
            hours > 0 -> if (minutes > 0) "${hours}h ${minutes}m" else "${hours}h"
            else -> "${minutes}m"
        }
    }
}
