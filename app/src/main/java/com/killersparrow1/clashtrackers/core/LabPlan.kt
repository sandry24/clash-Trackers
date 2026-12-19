package com.killersparrow1.clashtrackers.core

import java.time.ZoneId
import java.time.ZoneOffset

/**
 * One research the lab plan suggests: [itemId] from [fromLevel] to [toLevel], [seconds] long (Gold Pass taken off),
 * from [startAt] to [finishAt] (the Lab Assistant's sessions taken off).
 *
 * @param awakeInsteadOf the troop or spell higher in the list that was skipped because its research would end in bedtime.
 * @param position where the item is in the player's list (0 = the top).
 */
data class LabPick(
    val itemId: Int,
    val fromLevel: Int,
    val toLevel: Int,
    val seconds: Long,
    val startAt: Long,
    val finishAt: Long,
    val finishesInBedtime: Boolean,
    val position: Int,
    val awakeInsteadOf: Int? = null,
    /** The price for this level with the Gold Pass research boost, in [resource]: 1 Elixir, 2 Dark Elixir. */
    val cost: Long = 0,
    val resource: Int = 1,
)

/**
 * The lab plan: the next [picks] from the player's ordered list.
 *
 * @param listEmpty the player has not chosen any troops or spells yet.
 * @param doneAt when everything in the list is at its max for this Town Hall; null when the list is empty.
 * @param freeAt when the lab can start the next research (after the running one, or after the Laboratory's own upgrade).
 */
data class LabPlan(
    val picks: List<LabPick>,
    val listEmpty: Boolean,
    val doneAt: Long?,
    val freeAt: Long,
    /** What the research starting in the next [UpgradeRecommender.SOON] costs, by resource (1 Elixir, 2 Dark Elixir). */
    val soonCost: Map<Int, Long> = emptyMap(),
)

/**
 * Plans the Laboratory from an ordered list the player picks: each troop or spell is researched to its max for the
 * current Town Hall, top of the list first. Troops and spells not in the list are skipped. At a new Town Hall the new
 * levels join the plan by themselves; the list only changes when the player changes it.
 *
 * The lab runs one research at a time. A research ending in bedtime gives way to one of the next [AWAKE_LOOKAHEAD]
 * in the list that ends while the player is awake (with the bedtime switch on); the skipped one stays at the top and
 * is not skipped twice in a row, so the list order always wins in the end.
 */
object LabPlanner {
    /** How far down the list a research that ends while awake may come from. */
    const val AWAKE_LOOKAHEAD = 2

    /** Guards the plan against bad data: far more researches than any list can hold. */
    private const val MAX_STEPS = 2_000

    /** Slack before the lab counts as late: estimates this far apart are the same day in practice. */
    private const val LATE_SLACK = 12 * 3600L

    /**
     * How many days after the TH-ready date [thReadyAt] the lab list is done ([doneAt]), rounded, or null when it is done
     * by then (within half a day) or either date is unknown.
     */
    fun daysLate(doneAt: Long?, thReadyAt: Long?): Int? {
        if (doneAt == null || thReadyAt == null) return null
        val late = doneAt - thReadyAt
        return if (late <= LATE_SLACK) null else ((late + 43_200) / 86_400).toInt().coerceAtLeast(1)
    }

    /** The highest level of a lab item at Town Hall [th]. */
    fun maxLevel(item: MaxItem, th: Int): Int = item.steps.count { it.townHall <= th }

    /** The troop's or spell's level, a research in progress counted as done; null when it is not unlocked. */
    fun level(export: VillageExport, id: Int): Int? = export.ownedLevels[id]?.maxOrNull()?.takeIf { it > 0 }

    /** Troops, spells and siege machines the village has unlocked, with their level and max at this Town Hall. */
    fun owned(data: MaxData, export: VillageExport): List<Triple<Int, Int, Int>> {
        val th = export.townHallLevel ?: return emptyList()
        return data.items.entries
            .filter { it.value.kind == 'l' }
            .mapNotNull { (id, item) -> level(export, id)?.let { Triple(id, it, maxLevel(item, th)) } }
            .filter { it.third > 0 }
    }

    /**
     * When the lab can take a new research: after the research running now and after the Laboratory's own upgrade
     * (neither can run while the other does). The event Goblin researcher's job does not hold the lab.
     */
    fun labFreeAt(export: VillageExport, now: Long, finish: (Job) -> Long): Long {
        val research = export.labJobs.filter { !it.isGoblin }.maxOfOrNull(finish) ?: now
        val building = export.builderJobs.filter { it.dataId == GameIds.LABORATORY }.maxOfOrNull(finish) ?: now
        return maxOf(now, research, building)
    }

    /**
     * The next [count] researches for [list] (item ids, top first), and when the whole list is done.
     *
     * @param freeAt when the lab is free (see [labFreeAt]).
     * @param assistant the Lab Assistant's sessions (its [ApprenticeSlot.sessionAt] is his next session); null without one.
     * @param sleep bedtime: a lab that frees in bedtime starts at wake-up; one free now starts now.
     */
    fun compute(
        data: MaxData,
        export: VillageExport,
        list: List<Int>,
        now: Long,
        freeAt: Long = now,
        goldPass: GoldPassReduction = GoldPassReduction.NONE,
        assistant: ApprenticeSlot? = null,
        sleep: SleepWindow? = null,
        zone: ZoneId = ZoneOffset.UTC,
        count: Int = 5,
        awakeSwitch: Boolean = true,
    ): LabPlan {
        val th = export.townHallLevel
        // The list's unlocked items with their level and max, in the player's order.
        val entries = list.distinct().mapNotNull { id ->
            val item = data.items[id]?.takeIf { it.kind == 'l' } ?: return@mapNotNull null
            val lvl = level(export, id) ?: return@mapNotNull null
            Triple(id, item, intArrayOf(lvl, if (th == null) lvl else maxLevel(item, th)))
        }
        val picks = mutableListOf<LabPick>()
        val soonCost = mutableMapOf<Int, Long>()
        var t = maxOf(freeAt, now)
        var doneAt: Long? = if (list.isEmpty()) null else t
        fun ends(item: MaxItem, level: Int, startAt: Long): Pair<Long, Long> {
            val secs = goldPass.reduce(item.steps[level].seconds, JobCategory.LAB)
            val end = assistant?.copy(freeAt = startAt)?.finish(startAt, secs) ?: (startAt + secs)
            return secs to end
        }
        fun awake(at: Long) = sleep == null || !sleep.asleep(at, zone)
        var lastSkipped: Int? = null
        repeat(MAX_STEPS) {
            val left = entries.withIndex().filter { (_, e) -> e.third[0] < e.third[1] }
            if (left.isEmpty()) return LabPlan(picks, list.isEmpty(), doneAt, maxOf(freeAt, now), soonCost)
            // A lab already free starts now, even in bedtime (you are looking at it); one that frees later waits for wake-up.
            val startAt = if (t <= now) now else sleep?.nextAwake(t, zone) ?: t
            val top = left.first()
            var chosen = top
            var skipped: Int? = null
            val (_, topEnd) = ends(top.value.second, top.value.third[0], startAt)
            if (awakeSwitch && !awake(topEnd) && top.value.first != lastSkipped) {
                left.drop(1).take(AWAKE_LOOKAHEAD)
                    .firstOrNull { (_, e) -> awake(ends(e.second, e.third[0], startAt).second) }
                    ?.let { chosen = it; skipped = top.value.first }
            }
            lastSkipped = skipped
            val (id, item, lv) = chosen.value
            val (secs, end) = ends(item, lv[0], startAt)
            val step = item.steps[lv[0]]
            val cost = goldPass.price(step.cost, JobCategory.LAB)
            if (picks.size < count) picks += LabPick(id, lv[0], lv[0] + 1, secs, startAt, end, !awake(end), chosen.index, skipped, cost, step.resource)
            if (startAt < now + UpgradeRecommender.SOON) soonCost.merge(step.resource, cost, Long::plus)
            lv[0]++
            t = end
            doneAt = end
        }
        return LabPlan(picks, list.isEmpty(), null, maxOf(freeAt, now), soonCost)
    }
}
