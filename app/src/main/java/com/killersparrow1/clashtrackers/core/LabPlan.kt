package com.killersparrow1.clashtrackers.core

import java.time.ZoneId
import java.time.ZoneOffset

/**
 * One research the lab plan suggests: [itemId] from [fromLevel] to [toLevel], [seconds] long (Gold Pass taken off),
 * from [startAt] to [finishAt] (the Lab Assistant's sessions taken off).
 *
 * @param awakeInsteadOf the troop or spell higher in the list that was skipped because its research would end in bedtime.
 */
data class LabPick(
    val itemId: Int,
    val fromLevel: Int,
    val toLevel: Int,
    val seconds: Long,
    val startAt: Long,
    val finishAt: Long,
    val finishesInBedtime: Boolean,
    val awakeInsteadOf: Int? = null,
    /** The price for this level with the Gold Pass research boost, in [resource]: 1 Elixir, 2 Dark Elixir. */
    val cost: Long = 0,
    val resource: Int = 1,
)

/**
 * One troop, spell or siege machine in the priority list.
 *
 * @param level its level (a running research counted as done); null when it is not unlocked yet.
 * @param maxLevel its max at this Town Hall.
 * @param ends when each level still to do finishes, in order.
 * @param seconds the research left to its max, before the Gold Pass and the Lab Assistant.
 * @param placed the player put it here; false = it follows after the player's own order (just unlocked, or never placed).
 */
data class LabRow(val itemId: Int, val level: Int?, val maxLevel: Int, val ends: List<Long>, val placed: Boolean, val seconds: Long = 0) {
    val locked: Boolean get() = level == null
    val maxed: Boolean get() = level != null && level >= maxLevel
    /** When it reaches its max; null when it is maxed already or not unlocked. */
    val doneAt: Long? get() = ends.lastOrNull()
    /** The level it has at [at], following the plan. */
    fun levelAt(at: Long): Int = (level ?: 0) + ends.count { it <= at }
}

/**
 * The lab plan: the next [picks] of the lab and what it costs, and the whole priority list with its dates.
 *
 * @param rows the whole list, top first: the player's order, then everything the player has not placed.
 * @param goblin what the event Goblin Researcher should do next; null when he is switched off or nothing is left for him.
 * @param freeAt when the lab can start the next research (after the running one, or after the Laboratory's own upgrade).
 */
data class LabPlan(
    val picks: List<LabPick>,
    val rows: List<LabRow>,
    val freeAt: Long,
    /** What the research starting in the next [UpgradeRecommender.SOON] costs, by resource (1 Elixir, 2 Dark Elixir). */
    val soonCost: Map<Int, Long> = emptyMap(),
    val goblin: LabPick? = null,
) {
    /** What the list shows: everything with levels left at this Town Hall, and what the player placed before unlocking it. */
    val open: List<LabRow> get() = rows.filter { !it.maxed }
    /** The troops and spells with research left (unlocked). */
    val left: List<LabRow> get() = rows.filter { it.doneAt != null }
    /** How many of [left] reach their max by [at]. */
    fun doneBy(at: Long): Int = left.count { it.doneAt!! <= at }

    /**
     * Where [at] (the TH-ready date) falls in [open]: the place of the first row not finished by then, or the end of the
     * unlocked rows when everything is.
     */
    fun markerIn(rows: List<LabRow>, at: Long): Int =
        rows.indexOfFirst { it.doneAt != null && it.doneAt!! > at }.takeIf { it >= 0 } ?: (rows.indexOfLast { it.doneAt != null } + 1)
}

/**
 * Plans the Laboratory from the player's priority list. The lab should never stand still, so the list holds everything:
 * first the player's own order, then every other unlocked troop, spell and siege machine. Each is researched to its max
 * for the current Town Hall, top of the list first. One that is not unlocked yet is passed over until it is, and at a new
 * Town Hall the new levels join the plan by themselves; the order only changes when the player changes it.
 *
 * The lab runs one research at a time. A research ending in bedtime gives way to one of the next [AWAKE_LOOKAHEAD]
 * in the list that ends while the player is awake (with the bedtime switch on); the skipped one stays at the top and
 * is not skipped twice in a row, so the list order always wins in the end.
 *
 * The event Goblin Researcher runs a second research next to the lab, without the Lab Assistant. The two never work on
 * the same troop or spell at the same time. Only his next research is planned: nobody knows how long he stays.
 */
object LabPlanner {
    /** How far down the list a research that ends while awake may come from. */
    const val AWAKE_LOOKAHEAD = 2

    /** Guards the plan against bad data: far more researches than any list can hold. */
    private const val MAX_STEPS = 2_000

    /** The highest level of a lab item at Town Hall [th]. */
    fun maxLevel(item: MaxItem, th: Int): Int = item.steps.count { it.townHall <= th }

    /** The troop's or spell's level, a research in progress counted as done; null when it is not unlocked. */
    fun level(export: VillageExport, id: Int): Int? = export.ownedLevels[id]?.maxOrNull()?.takeIf { it > 0 }

    /** Has something to research at this Town Hall: event troops and squads can have a single level there. */
    private fun researched(item: MaxItem, th: Int) = item.kind == 'l' && maxLevel(item, th) > 1

    /**
     * The whole priority list as item ids: the player's order [placed], then every other unlocked troop, spell and siege
     * machine with research at this Town Hall, in the game's order.
     */
    fun order(data: MaxData, export: VillageExport, placed: List<Int>): List<Int> {
        val th = export.townHallLevel ?: return emptyList()
        val own = placed.distinct().filter { data.items[it]?.kind == 'l' }
        val rest = data.items.entries
            .filter { (id, item) -> researched(item, th) && id !in own && level(export, id) != null }
            .map { it.key }.sorted()
        return own + rest
    }

    /** Research time from [level] to [max]. */
    fun secondsLeft(item: MaxItem, level: Int, max: Int): Long =
        if (level >= max) 0 else item.steps.subList(level, max).sumOf { it.seconds }

    /** Troops, spells and siege machines that can be researched at this Town Hall but are not unlocked yet. */
    fun locked(data: MaxData, export: VillageExport): List<Int> {
        val th = export.townHallLevel ?: return emptyList()
        return data.items.entries
            .filter { (id, item) -> researched(item, th) && level(export, id) == null }
            .map { it.key }.sorted()
    }

    /**
     * Moves [id] to place [to] among the [visible] rows (0 = the top) of the full [order] (the first [placedCount] are the
     * player's). Returns the player's new order: as far as the last one they placed, so what was never placed stays unplaced.
     */
    fun move(order: List<Int>, placedCount: Int, visible: List<Int>, id: Int, to: Int): List<Int> {
        val shown = visible - id
        val at = to.coerceIn(0, shown.size)
        val without = order - id
        // In front of the row now at that place, or right behind the last one shown.
        val index = if (at < shown.size) without.indexOf(shown[at]) else shown.lastOrNull()?.let { without.indexOf(it) + 1 } ?: 0
        val moved = without.toMutableList().apply { add(index.coerceAtLeast(0), id) }
        val keep = if (order.indexOf(id) in 0 until placedCount) placedCount else placedCount + 1
        return moved.take(maxOf(keep, moved.indexOf(id) + 1))
    }

    /** The order after pasting [names] over [old]: what was left out follows behind, in the order it had. */
    fun replace(old: List<Int>, names: List<Int>): List<Int> = (names + old).distinct()

    /**
     * When the lab can take a new research: after the research running now and after the Laboratory's own upgrade
     * (neither can run while the other does). The event Goblin Researcher's job does not hold the lab.
     */
    fun labFreeAt(export: VillageExport, now: Long, finish: (Job) -> Long): Long {
        val research = export.labJobs.filter { !it.isGoblin }.maxOfOrNull(finish) ?: now
        val building = export.builderJobs.filter { it.dataId == GameIds.LABORATORY }.maxOfOrNull(finish) ?: now
        return maxOf(now, research, building)
    }

    /** When the Goblin Researcher can take a research: now, or when the one he is on ends. */
    fun goblinFreeAt(export: VillageExport, now: Long, finish: (Job) -> Long): Long =
        maxOf(now, export.labJobs.filter { it.isGoblin }.maxOfOrNull(finish) ?: now)

    /**
     * The next [count] researches for the priority list [placed] (item ids, top first; the rest follows, see [order]), and
     * when each troop and spell in it is done.
     *
     * @param freeAt when the lab is free (see [labFreeAt]).
     * @param assistant the Lab Assistant's sessions (its [ApprenticeSlot.sessionAt] is his next session); null without one.
     * @param sleep bedtime: a lab that frees in bedtime starts at wake-up; one free now starts now.
     * @param goblinAt when the Goblin Researcher is free (see [goblinFreeAt]); null when he is not used.
     * @param finish when a running research ends, so the same troop's next level waits for it.
     */
    fun compute(
        data: MaxData,
        export: VillageExport,
        placed: List<Int>,
        now: Long,
        freeAt: Long = now,
        goldPass: GoldPassReduction = GoldPassReduction.NONE,
        assistant: ApprenticeSlot? = null,
        sleep: SleepWindow? = null,
        zone: ZoneId = ZoneOffset.UTC,
        count: Int = 5,
        awakeSwitch: Boolean = true,
        goblinAt: Long? = null,
        finish: (Job) -> Long = { export.timestamp + it.remainingAtT0 },
    ): LabPlan {
        class Entry(val id: Int, val item: MaxItem, val start: Int?, val max: Int, val placed: Boolean) {
            var level = start ?: 0
            /** Its running research ends here: its next level cannot start before. */
            var until = 0L
            val ends = mutableListOf<Long>()
        }
        val th = export.townHallLevel
        val entries = order(data, export, placed).map { id ->
            val item = data.items.getValue(id)
            Entry(id, item, level(export, id), if (th == null) 0 else maxLevel(item, th), id in placed)
        }
        for (job in export.labJobs) entries.firstOrNull { it.id == job.dataId }?.let { it.until = maxOf(it.until, finish(job)) }

        val picks = mutableListOf<LabPick>()
        var goblin: LabPick? = null
        val soonCost = mutableMapOf<Int, Long>()
        var labAt = maxOf(freeAt, now)
        var goblinFree = goblinAt?.let { maxOf(it, now) }
        fun awake(at: Long) = sleep == null || !sleep.asleep(at, zone)
        var lastSkipped: Int? = null
        for (step in 0 until MAX_STEPS) {
            val left = entries.filter { it.start != null && it.level < it.max }
            if (left.isEmpty()) break
            // Whoever is free first takes the next research; the lab when both are (the Lab Assistant helps there).
            val byGoblin = goblinFree != null && goblinFree < labAt
            val at = if (byGoblin) goblinFree!! else labAt
            // A lab already free starts now, even in bedtime (you are looking at it); one that frees later waits for wake-up.
            val startAt = if (at <= now) now else sleep?.nextAwake(at, zone) ?: at
            val options = left.filter { it.until <= startAt }
            if (options.isEmpty()) {
                // All that is left is being researched by the other one: wait for the first to end.
                val next = left.minOf { it.until }
                if (byGoblin) goblinFree = next else labAt = next
                continue
            }
            fun ends(e: Entry): Pair<Long, Long> {
                val secs = goldPass.reduce(e.item.steps[e.level].seconds, JobCategory.LAB)
                val end = assistant?.takeIf { !byGoblin }?.copy(freeAt = startAt)?.finish(startAt, secs) ?: (startAt + secs)
                return secs to end
            }
            val top = options.first()
            var chosen = top
            var skipped: Int? = null
            if (awakeSwitch && !awake(ends(top).second) && (byGoblin || top.id != lastSkipped)) {
                options.drop(1).take(AWAKE_LOOKAHEAD).firstOrNull { awake(ends(it).second) }?.let { chosen = it; skipped = top.id }
            }
            val (secs, end) = ends(chosen)
            val levelStep = chosen.item.steps[chosen.level]
            val cost = goldPass.price(levelStep.cost, JobCategory.LAB)
            val pick = LabPick(chosen.id, chosen.level, chosen.level + 1, secs, startAt, end, !awake(end), skipped, cost, levelStep.resource)
            if (startAt < now + UpgradeRecommender.SOON) soonCost.merge(pick.resource, cost, Long::plus)
            chosen.level++
            chosen.until = end
            chosen.ends += end
            if (byGoblin) {
                goblin = pick
                goblinFree = null
            } else {
                lastSkipped = skipped
                if (picks.size < count) picks += pick
                labAt = end
            }
        }
        val rows = entries.map { LabRow(it.id, it.start, it.max, it.ends.toList(), it.placed, secondsLeft(it.item, it.start ?: 1, it.max)) }
        return LabPlan(picks, rows, maxOf(freeAt, now), soonCost, goblin)
    }
}
