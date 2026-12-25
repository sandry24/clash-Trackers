package com.killersparrow1.clashtrackers.core

import java.time.ZoneId

/**
 * Groups of builder work the recommender balances. Every item is placed from the bundled data (kind and category),
 * so new Town Halls, buildings and heroes are picked up without code changes.
 */
enum class TrackType {
    HERO, OFFENSE, STORAGES,
    /** Air Defense and every defense that unlocks at TH9 or later (X-Bow, Inferno, Eagle, Scattershot, ...). */
    KEY_DEFENSES,
    /** The other defenses and traps. */
    DEFENSES,
    OTHER,
    /**
     * Resource buildings (Gold Mines, Elixir Collectors, Dark Elixir Drills): a low target, so they keep up a little at
     * every Town Hall, and the last place extra builder time goes once every group is at its target.
     */
    FILLER,
}

/** One track: a single hero (each hero is its own chain, one builder at a time) or a whole group. */
data class TrackId(val type: TrackType, val heroId: Int? = null)

/**
 * How far a track is and how far it should get before the next Town Hall.
 * [target] and [done] are shares of the track's upgrade time at this Town Hall (0..1).
 * [leftToTarget] is builder seconds (Gold Pass applied) still needed to reach [target].
 */
data class TrackStatus(
    val id: TrackId,
    val target: Double,
    val done: Double,
    val leftToTarget: Long,
    /** Builders this track should have busy to finish on time. */
    val idealBuilders: Double,
    /** All upgrade seconds of the track at this Town Hall, for combining tracks. */
    val total: Long = 0,
)

/** Why a pick was made, for the widget to put in words. */
data class PickReason(
    val track: TrackId,
    val idealBuilders: Double,
    /** Builders on this track when the pick starts, counting earlier picks. */
    val activeBuilders: Int,
    /** A hero whose chain alone sets the TH-ready date. */
    val critical: Boolean = false,
    /** Every track is on schedule (or at its target): this one just keeps a builder busy. */
    val filler: Boolean = false,
    /** A built copy far behind the others of its kind (the best one's level is this): it goes first. Not for a copy not built yet. */
    val catchUpBest: Int? = null,
    /** Picked ahead of the balancing: the Laboratory building, the Hero Hall, a building not built yet, or offense. */
    val priority: PickPriority? = null,
    /** The group the balancing chose had nothing that ends while you are awake, so this group (also behind) went instead. */
    val awakeInsteadOf: TrackId? = null,
)

enum class PickPriority { LAB, HERO_HALL, OFFENSE, NEW_BUILDING }

/**
 * What the player can change in the Upgrades tab. The defaults are the semi-rush plan.
 * Targets are shares (0..1) of a track's upgrade time at the current Town Hall.
 */
data class PlanConfig(
    /** Target per hero; heroes not listed (also future ones) use [defaultHeroTarget]. */
    val heroTargets: Map<Int, Double> = UpgradeRecommender.HERO_TARGETS,
    val defaultHeroTarget: Double = UpgradeRecommender.DEFAULT_HERO_TARGET,
    /** Target per group of buildings. */
    val targets: Map<TrackType, Double> = UpgradeRecommender.TARGETS,
    /** The Laboratory and the Hero Hall go first whenever they can be upgraded. */
    val labFirst: Boolean = true,
    /**
     * Main heroes (the Queen and the Warden by default) get a builder whenever they are free, like the bottleneck
     * hero, even when the level ends at night. Any other hero waits its turn until its chain sets the date, whatever
     * its target: a 100% target says how far it goes, not that it jumps the queue. Empty: every hero waits its turn,
     * which leaves them idle for long stretches and makes them the last thing running if anything slips.
     */
    val mainHeroes: Set<Int> = UpgradeRecommender.MAIN_HEROES,
    /**
     * At most this many heroes upgrading at once (0 = no limit), so enough are left to attack with. Counts running
     * hero upgrades too. A low limit can push the TH-ready date back: the hero work then needs that many builders'
     * worth of time on its own.
     */
    val heroLimit: Int = 0,
    /** Offense buildings go before everything but the Lab and the hero priority. */
    val offenseFirst: Boolean = true,
    /**
     * When no hero sets the TH-ready date, the Apprentice stays on a hero that is upgrading (the Queen, then the Warden,
     * then the one with the most left). Off: he goes with the next upgrade. The bottleneck hero always gets him.
     */
    val apprenticeOnHeroes: Boolean = true,
    /** When nothing in the chosen group ends while you are awake, another group behind goes instead. */
    val awakeSwitch: Boolean = true,
    /** A copy below half the level of its best sibling goes first. */
    val catchUp: Boolean = true,
    /**
     * Heroes on a break (CWL, a war): never suggested, and the Apprentice works elsewhere. Their levels still count for
     * the TH-ready date, since they are still needed.
     */
    val heroBreaks: Set<Int> = emptySet(),
    /** The event Goblin Builder is in the village: suggest an upgrade for him too. */
    val goblinBuilder: Boolean = false,
    /** The event Goblin Researcher is in the village: suggest a research for him too (see [LabPlanner]). */
    val goblinResearcher: Boolean = false,
) {
    fun target(track: TrackId): Double =
        if (track.type == TrackType.HERO) heroTargets[track.heroId] ?: defaultHeroTarget
        else targets[track.type] ?: 0.75

    companion object {
        val DEFAULT = PlanConfig()
    }
}

data class UpgradePick(
    val itemId: Int,
    val fromLevel: Int,
    val toLevel: Int,
    /** Upgrade time with the Gold Pass builder boost. */
    val seconds: Long,
    /** When a builder is free for it. */
    val startAt: Long,
    val finishAt: Long,
    val finishesInBedtime: Boolean,
    val reason: PickReason,
    /** The Builder's Apprentice goes on this one for its whole run ([finishAt] includes his sessions). */
    val withApprentice: Boolean = false,
    /** The price for this level with the Gold Pass builder boost, in [resource]: 0 Gold, 1 Elixir, 2 Dark Elixir. */
    val cost: Long = 0,
    val resource: Int = 0,
)

data class Recommendation(
    val townHall: Int,
    val picks: List<UpgradePick>,
    /** Estimated moment every track reaches its target, with all builders busy. */
    val thReadyAt: Long,
    /** Every track is at its target already. */
    val ready: Boolean,
    val tracks: List<TrackStatus>,
    val builders: Int,
    /** What the builder upgrades starting in the next [UpgradeRecommender.SOON] cost, by resource (0 Gold, 1 Elixir, 2 Dark Elixir). */
    val soonCost: Map<Int, Long> = emptyMap(),
    /** What the event Goblin Builder should do next; null when he is not used or nothing is left for him. */
    val goblin: UpgradePick? = null,
)

/**
 * Suggests the next builder upgrades so heroes and the village reach a sensible level for the next Town Hall
 * at the same time. Running upgrades count as done for the picks; the date waits for the ones a track still needs.
 * Walls, the laboratory's research,
 * pets, hero equipment and the Town Hall itself are left out.
 *
 * The plan (a semi-rush): every track has a target share of its upgrade time. The clock is the longer of (all work
 * left to the targets / builders) and the longest hero chain, since a hero takes one builder at a time.
 * Each free builder takes, in order:
 *  1. the Laboratory building, then the Hero Hall, whenever they can be upgraded;
 *  2. the bottleneck hero: one whose chain alone would set the TH-ready date (the Apprentice stays on it);
 *  3. a building not built yet (with [PlanConfig.catchUp]): it counts as needed whatever its group's target, and a
 *     layout can only place what is built;
 *  4. every hero in [PlanConfig.mainHeroes], the longest chain first; while [PlanConfig.heroLimit] heroes are
 *     upgrading, no hero is picked (in 2 or 4);
 *  5. offense buildings, until they are all maxed;
 *  6. otherwise the track furthest below its share: a track with work X needs X / clock builders, and the track's
 *     count goes up before the next pick, so the picks spread over the tracks that are behind.
 * For 3, 5 and 6: when nothing in that track would end while you are awake, the next track behind that has such an
 * upgrade goes instead. Other heroes are tracks like any other: the Apprentice never changes what gets built.
 *
 * The Apprentice ([apprenticeHero]): on the bottleneck hero if there is one, since every hour he saves there is an hour
 * off the date. Otherwise the builders' workload sets the date and an hour he saves counts the same anywhere, so he
 * stays on a hero that is upgrading (it is back sooner), or goes with the next upgrade that starts once he is free.
 *
 * The event Goblin Builder (when he is used) is one builder more, for his next upgrade only: nobody knows how long he
 * stays. He takes his turn with the others in order of when they are free, so he gets what the next builder would have
 * got. He leaves the Apprentice's hero to a regular builder, since the Apprentice cannot work with him, and he does not
 * move the TH-ready date.
 */
object UpgradeRecommender {
    const val QUEEN = 28000001
    const val WARDEN = 28000002
    private const val TOWN_HALL = 1000001
    private const val CRAFTING_STATION = 1000097
    private val STORAGES = setOf(1000003, 1000005, 1000024)
    private const val TRAP_IDS_FROM = 12_000_000
    private const val LABORATORY = 1000007
    private const val HERO_HALL = 1000071
    private const val AIR_DEFENSE = 1000012
    /** Defenses that unlock at this Town Hall or later are key defenses (with [AIR_DEFENSE]). */
    const val KEY_DEFENSE_FROM_TH = 9

    /** Targets per track. Heroes not listed (also future ones) use [DEFAULT_HERO_TARGET]. */
    val HERO_TARGETS = mapOf(QUEEN to 1.0, WARDEN to 1.0)

    /** The heroes that never wait for a builder, by default. */
    val MAIN_HEROES = setOf(QUEEN, WARDEN)
    const val DEFAULT_HERO_TARGET = 0.75
    val TARGETS = mapOf(
        TrackType.OFFENSE to 1.0,
        TrackType.STORAGES to 1.0,
        TrackType.KEY_DEFENSES to 1.0,
        TrackType.DEFENSES to 0.5,
        TrackType.OTHER to 0.75,
        // Low: collectors bring in little next to raids, but this keeps them from being frozen for good.
        TrackType.FILLER to 0.3,
    )
    /** A candidate within this share of the longest one may be chosen instead of it when it ends outside bedtime. */
    private const val BEDTIME_SLACK = 0.5
    /** A copy this many levels below its best sibling (or below half of it) is caught up first. */
    private const val CATCH_UP_GAP = 3
    /**
     * Value tier of each building in Other defenses: 3 for the defenses that matter most against air and in war, 2 for
     * the Archer Tower, and anything not listed (Cannon, Mortar, the ground traps, newer traps) is 1. Each tier has its
     * own share of its upgrade time to reach ([TIER_WEIGHTS] times the group's target); among the buildings below
     * theirs, the higher tier goes first, the longest upgrade first, and in the bottom tier the building furthest below
     * its share. The top two tiers at their shares make up only some 86% of the group's target, so the group always
     * needs work from the bottom tier too: the time goes mostly to the valuable defenses, yet none is left behind for
     * good (each new Town Hall lowers a lagging building's share, so it comes back below its own).
     */
    private val DEFENSE_VALUE = mapOf(
        1000011 to 3, // Wizard Tower
        1000032 to 3, // Bomb Tower
        1000019 to 3, // Hidden Tesla
        1000028 to 3, // Air Sweeper
        12000005 to 3, // Air Bomb
        12000006 to 3, // Seeking Air Mine
        12000016 to 3, // Tornado Trap
        1000009 to 2, // Archer Tower
    )
    /**
     * Per tier, times the group's target (65%, 45% and 30% at the default 50%), so the slider moves every tier. Together
     * about the group's target: from TH12 to TH16 the top tier is some 55% of the group's time, the Archer Towers 11 to
     * 16%, the rest about 30%.
     */
    private val TIER_WEIGHTS = mapOf(3 to 1.3, 2 to 0.9, 1 to 0.6)
    /** Bottom-tier buildings this close to the one furthest below its share count as level with it. */
    private const val BOTTOM_BAND = 0.1
    private fun value(e: Entry) = if (e.track.type == TrackType.DEFENSES) DEFENSE_VALUE[e.id] ?: 1 else 0
    private fun tierTarget(e: Entry, group: Double) = (TIER_WEIGHTS.getValue(value(e)) * group).coerceAtMost(1.0)
    private fun doneShare(e: Entry) = if (e.total <= 0) 1.0 else (e.total - e.left()).toDouble() / e.total
    /** How far a building of Other defenses is below its tier's share (negative when past it); 0 for any other. */
    private fun belowBy(e: Entry, group: Double) =
        if (e.track.type != TrackType.DEFENSES) 0.0 else tierTarget(e, group) - doneShare(e)

    /** [running]: this copy is being upgraded now (its [level] already counts that upgrade). */
    /** [until]: not free before then (a hero still on its running upgrade). */
    private class Copy(val level: Int, var busy: Boolean, var running: Boolean = false, var until: Long = 0L)
    private class Choice(val entry: Entry, val copy: Copy, val awake: Boolean, val catchUp: Boolean, val finishAt: Long)
    private class Entry(val id: Int, val item: MaxItem, val maxLevel: Int, val track: TrackId, val copies: MutableList<Copy>, val gold: GoldPassReduction) {
        fun secs(i: Int) = gold.reduce(item.steps[i].seconds, JobCategory.BUILDER)
        val total: Long = copies.size * (0 until maxLevel).sumOf { secs(it) }
        fun left(): Long = copies.sumOf { c -> (c.level until maxLevel).sumOf { secs(it) } }
    }

    fun trackOf(id: Int, item: MaxItem): TrackType? {
        if (id == TOWN_HALL) return null
        return when (item.kind) {
            'h' -> TrackType.HERO
            'b' -> when {
                id in STORAGES -> TrackType.STORAGES
                item.category == 'a' -> TrackType.OFFENSE
                // Crafted defense modules belong to the Crafting Station (TH17), a key defense.
                item.category == 'c' -> TrackType.KEY_DEFENSES
                item.category == 'd' ->
                    if (id == AIR_DEFENSE || (item.steps.firstOrNull()?.townHall ?: 0) >= KEY_DEFENSE_FROM_TH) TrackType.KEY_DEFENSES
                    else TrackType.DEFENSES
                item.category == 'p' && id >= TRAP_IDS_FROM -> TrackType.DEFENSES
                item.category == 'r' -> TrackType.FILLER
                else -> TrackType.OTHER
            }
            else -> null // walls, research, pets, equipment, Builder Base
        }
    }

    fun target(track: TrackId): Double = PlanConfig.DEFAULT.target(track)

    private fun townHall(data: MaxData, export: VillageExport): Int? =
        export.townHallLevel?.coerceIn(1, data.maxTownHall.coerceAtLeast(1))

    private fun buildEntries(
        data: MaxData, export: VillageExport, th: Int, goldPass: GoldPassReduction, config: PlanConfig, jobFinish: ((Job) -> Long)? = null,
    ): MutableList<Entry> {
        val entries = mutableListOf<Entry>()
        for ((id, item) in data.items) {
            val type = trackOf(id, item) ?: continue
            val maxLevel = item.steps.indexOfLast { it.townHall <= th } + 1
            if (maxLevel == 0) continue
            if (item.category == 'c' && !export.ownedLevels.containsKey(CRAFTING_STATION)) continue
            val n = if (item.counts == null) 1 else item.counts.getOrElse(th) { item.counts.lastOrNull() ?: 0 }
            if (n == 0) continue
            // Owned levels already count a running upgrade as its next level, so its work is treated as done.
            val levels = (export.ownedLevels[id] ?: emptyList()).sortedDescending().take(n).toMutableList()
            while (levels.size < n) levels += 0
            val copies = levels.map { Copy(it.coerceAtMost(maxLevel), false) }.toMutableList()
            // A hero you have not unlocked comes with the Hero Hall, not from a builder.
            if (type == TrackType.HERO) copies.filter { it.level == 0 }.forEach { it.busy = true }
            // A hero on a break is not suggested.
            if (type == TrackType.HERO && id in config.heroBreaks) copies.forEach { it.busy = true }
            for (real in export.upgradingLevels[id].orEmpty()) copies.firstOrNull { !it.busy && it.level == (real + 1).coerceAtMost(maxLevel) }?.let { it.busy = true; it.running = true }
            val track = TrackId(type, if (type == TrackType.HERO) id else null)
            entries += Entry(id, item, maxLevel, track, copies, goldPass)
        }
        // A hero being upgraded cannot take a second builder; its next level can start once that upgrade ends.
        for (e in entries.filter { it.track.type == TrackType.HERO }) {
            val jobs = export.builderJobs.filter { it.dataId == e.id }
            if (jobs.isEmpty()) continue
            if (jobFinish == null) { e.copies.forEach { it.busy = true }; continue }
            val end = jobs.maxOf(jobFinish)
            e.copies.forEach { c -> if (c.running) c.busy = false; c.until = maxOf(c.until, end) }
        }
        return entries
    }

    /** [withRunning]: as if the running upgrades had not started (to see whether the track still needs them). */
    private fun leftToTarget(track: TrackId, list: List<Entry>, config: PlanConfig, withRunning: Boolean = false): Long {
        val total = list.sumOf { it.total }
        val running = if (!withRunning) 0L else list.sumOf { e -> e.copies.filter { it.running && it.level > 0 }.sumOf { e.secs(it.level - 1) } }
        val left = list.sumOf { it.left() } + running
        val toTarget = (left - Math.round((1 - config.target(track)) * total)).coerceAtLeast(0)
        // A building you have not built yet is always needed, whatever the group's target.
        return maxOf(toTarget, unbuilt(track, list))
    }

    /** Builder seconds to build every copy not built yet (level 0) in a group; heroes are unlocked, not built. */
    private fun unbuilt(track: TrackId, list: List<Entry>): Long =
        if (track.type == TrackType.HERO) 0L
        // At least a second each, so an instant build (a trap) still counts.
        else list.sumOf { e -> e.copies.count { it.level == 0 } * e.secs(0).coerceAtLeast(1) }

    /** When several heroes are upgrading, the Apprentice prefers these, in this order. */
    /** The window for [Recommendation.soonCost] and [LabPlan.soonCost]: the loot to have ready for the next day. */
    const val SOON = 24 * 3600L

    /** At most this many picks are planned (only [count] are kept; the rest only count for [SOON]). */
    private const val MAX_PICKS = 200

    val APPRENTICE_HEROES = listOf(QUEEN, WARDEN)

    /** The work left per track and how long the builders need for it. */
    private class Pace(val byTrack: Map<TrackId, List<Entry>>, val left0: Map<TrackId, Long>, val waits: Map<TrackId, Long>, val loadClock: Long) {
        /** A hero's chain: it takes one builder at a time, after its running upgrade. */
        fun chain0(track: TrackId): Long = waits.getValue(track) + left0.getValue(track)

        /**
         * The hero whose chain alone would set the TH-ready date (longer than the builders need for all the work), if
         * any. Not one on a break: its next levels are not suggested, so he could not stay on it.
         */
        fun bottleneck(config: PlanConfig): Int? = left0.keys
            .filter { it.type == TrackType.HERO && it.heroId !in config.heroBreaks }
            .maxByOrNull { chain0(it) }?.takeIf { chain0(it) > loadClock }?.heroId
    }

    /** [rate]: the Apprentice's saving per second (his sessions count as that much of an extra builder). */
    private fun pace(entries: List<Entry>, export: VillageExport, workers: Int, now: Long, jobFinish: (Job) -> Long, rate: Double, config: PlanConfig): Pace {
        val byTrack = entries.groupBy { it.track }
        val left0 = byTrack.mapValues { (k, v) -> leftToTarget(k, v, config) }
        // Running upgrades count as done, but a track that would be short of its target without them is only there
        // when they finish: their time left still counts (a hero levelling for 5 more days is 5 days from done).
        val itemTrack = entries.associate { it.id to it.track }
        val runningLeft = export.regularBuilderJobs.mapNotNull { j -> itemTrack[j.dataId]?.let { it to (jobFinish(j) - now).coerceAtLeast(0) } }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
        val waits = byTrack.mapValues { (track, list) ->
            if (leftToTarget(track, list, config, withRunning = true) <= 0) 0L else runningLeft[track] ?: 0L
        }
        val work = left0.values.sum() + waits.values.sum()
        return Pace(byTrack, left0, waits, Math.round(work / (workers + rate)))
    }

    /**
     * The hero the Builder's Apprentice should be on, or null when he goes with the next upgrade that starts once he is
     * free: the bottleneck hero ([Pace.bottleneck]); otherwise, with [PlanConfig.apprenticeOnHeroes], a hero being
     * upgraded (even one on a break: it is back sooner) with at least a session's worth left when he is next ready,
     * the Queen first, then the Warden, then the one with the most time left.
     * [savingSec] and [period]: what one session saves and how often he works.
     */
    fun apprenticeHero(
        data: MaxData, export: VillageExport, builders: Int, now: Long, jobFinish: (Job) -> Long,
        savingSec: Long, period: Long,
        goldPass: GoldPassReduction = GoldPassReduction.NONE, config: PlanConfig = PlanConfig.DEFAULT,
    ): Int? {
        val th = townHall(data, export) ?: return null
        val entries = buildEntries(data, export, th, goldPass, config, jobFinish)
        if (entries.isEmpty()) return null
        val rate = if (period > 0) savingSec.toDouble() / period else 0.0
        pace(entries, export, builders.coerceAtLeast(1), now, jobFinish, rate, config).bottleneck(config)?.let { return it }
        if (!config.apprenticeOnHeroes) return null
        val readyAt = maxOf(now, export.timestamp + (export.helper(GameIds.HELPER_BUILDERS_APPRENTICE)?.cooldown ?: 0L))
        val upgrading = entries.filter { e ->
            e.track.type == TrackType.HERO && export.regularBuilderJobs.any { it.dataId == e.id && jobFinish(it) - readyAt >= savingSec }
        }
        return APPRENTICE_HEROES.firstOrNull { q -> upgrading.any { it.id == q } }
            ?: upgrading.maxByOrNull { e -> e.left() }?.id
    }

    /**
     * [builders]: regular builders (not the Goblin). [jobFinish] gives a running builder job's finish time (with boosts).
     * Null when the export has no Town Hall or no levels.
     */
    fun compute(
        data: MaxData,
        export: VillageExport,
        builders: Int,
        now: Long,
        jobFinish: (Job) -> Long,
        goldPass: GoldPassReduction = GoldPassReduction.NONE,
        sleep: SleepWindow? = null,
        zone: ZoneId = ZoneId.systemDefault(),
        count: Int = 3,
        /**
         * The Builder's Apprentice. He stays on the bottleneck hero's upgrades if there is one; otherwise he goes with
         * the builder that frees at [ApprenticeSlot.freeAt] (when the upgrade he is on or meant for ends).
         */
        apprentice: ApprenticeSlot? = null,
        config: PlanConfig = PlanConfig.DEFAULT,
        /** When the event Goblin Builder is free (now, or when his running upgrade ends); null when he is not used. */
        goblinAt: Long? = null,
    ): Recommendation? {
        val th = townHall(data, export) ?: return null
        if (data.items.isEmpty() || export.ownedLevels.isEmpty()) return null
        val workers = builders.coerceAtLeast(1)

        val entries = buildEntries(data, export, th, goldPass, config, jobFinish)
        if (entries.isEmpty()) return null
        val itemTrack = entries.associate { it.id to it.track }

        // The Apprentice saves `rate` seconds per second: his sessions take work off the builders, as if they had `rate`
        // of an extra builder, and he stays on the bottleneck hero if there is one.
        val rate = if (apprentice != null && apprentice.period > 0) apprentice.savingSec.toDouble() / apprentice.period else 0.0
        val pace = pace(entries, export, workers, now, jobFinish, rate, config)
        val byTrack = pace.byTrack
        val left0 = pace.left0
        val home = if (rate > 0) pace.bottleneck(config) else null
        // How long each hero chain takes: the hero he stays on goes faster by his sessions.
        fun chain(track: TrackId): Long = pace.waits.getValue(track) +
            if (track.type == TrackType.HERO && track.heroId == home) Math.round(left0.getValue(track) / (1 + rate)) else left0.getValue(track)
        val heroMax = left0.keys.filter { it.type == TrackType.HERO }.maxOfOrNull { chain(it) } ?: 0L
        // With a hero limit the hero work also needs that many builders' worth of time (his sessions mostly help there).
        val heroLanes = if (config.heroLimit <= 0) 0L else Math.round(
            left0.keys.filter { it.type == TrackType.HERO }.sumOf { chain(it) }.toDouble() / (config.heroLimit + rate),
        )
        val clock = maxOf(pace.loadClock, heroMax, heroLanes)
        fun ideal(track: TrackId, left: Long): Double =
            if (clock <= 0) 0.0 else left.toDouble() / clock

        val statuses = byTrack.map { (k, v) ->
            val total = v.sumOf { it.total }
            val done = if (total > 0) (total - v.sumOf { it.left() }).toDouble() / total else 1.0
            TrackStatus(k, config.target(k), done, left0.getValue(k), ideal(k, left0.getValue(k)), total)
        }.sortedWith(compareBy({ it.id.type.ordinal }, { it.id.heroId ?: 0 }))

        // Builders: idle ones are free now; busy ones in order of their finish.
        val running = export.regularBuilderJobs.map { it to jobFinish(it) }.sortedBy { it.second }
        val idle = (workers - running.size).coerceAtLeast(0)
        // When each builder is next free; a pick's builder comes back when the pick finishes.
        // Each entry: free time, and whether the Apprentice comes with that builder.
        val free = (List(idle) { now to false } + running.map { maxOf(it.second, now) to false }).sortedBy { it.first }.toMutableList()
        if (apprentice != null && home == null && free.isNotEmpty()) {
            val at = apprentice.freeAt?.let { f -> free.indices.minBy { kotlin.math.abs(free[it].first - maxOf(f, now)) } } ?: 0
            free[at] = free[at].first to true
        }

        val picks = mutableListOf<UpgradePick>()
        var goblin: UpgradePick? = null
        var goblinFree = goblinAt?.let { maxOf(it, now) }
        // The upgrade the Goblin Builder is on now: not a regular builder, but a hero with him is upgrading all the same.
        val goblinRunning = export.builderJobs.filter { it.isGoblin }.map { it to jobFinish(it) }
        // Picks past [count] are only added up for [soonCost]: they never change the first ones.
        val soonCost = mutableMapOf<Int, Long>()
        val soonEnd = now + SOON
        // Where the Apprentice stands; after an upgrade with him his next session follows from that one.
        var slot = apprentice
        val pickedTracks = mutableListOf<Pair<TrackId, Long>>()
        for (i in 0 until MAX_PICKS) {
            if (free.isEmpty()) break
            // A builder that frees up while you sleep gets its next upgrade when you wake up.
            // The Goblin Builder takes this turn when he is free before the next regular builder.
            val byGoblin = goblinFree != null && goblinFree < free.first().first
            val (freeAt, rides) = if (byGoblin) goblinFree!! to false else free.first()
            // A builder already free when you look starts now, even in your bedtime: you are awake to start it, and the
            // pick still prefers one that ends while you are awake (one that runs through the night).
            val startAt = if (freeAt <= now) now else sleep?.nextAwake(freeAt, zone) ?: freeAt
            if (picks.size >= count && startAt >= soonEnd && goblinFree == null) break
            if (byGoblin) goblinFree = null else free.removeAt(0)
            // Builders still busy on each track when this pick starts.
            val active = running.filter { it.second > startAt }.mapNotNull { itemTrack[it.first.dataId] } +
                pickedTracks.filter { it.second > startAt }.map { it.first }
            // At the hero limit no hero is picked: this builder takes a building.
            val heroesActive = active.count { it.type == TrackType.HERO } +
                goblinRunning.count { it.second > startAt && itemTrack[it.first.dataId]?.type == TrackType.HERO }
            val heroesFull = config.heroLimit > 0 && heroesActive >= config.heroLimit
            val options = byTrack.keys.filter { t ->
                (!heroesFull || t.type != TrackType.HERO) && !(byGoblin && home != null && t.heroId == home) && candidates(byTrack.getValue(t), startAt).isNotEmpty()
            }
            if (options.isEmpty()) { if (heroesFull || byGoblin) continue else break }
            val behind = options.filter { leftToTarget(it, byTrack.getValue(it), config) > 0 }
            val labEntry = if (!config.labFirst) null else entries.firstOrNull { it.id == LABORATORY && candidates(listOf(it), startAt).isNotEmpty() }
            val hallEntry = if (!config.labFirst) null else entries.firstOrNull { it.id == HERO_HALL && candidates(listOf(it), startAt).isNotEmpty() }
            // Tracks behind, most in need of a builder first.
            val byNeed = compareBy<TrackId>({ t -> ideal(t, left0.getValue(t)) - active.count { it == t } }, { t -> leftToTarget(t, byTrack.getValue(t), config) }).reversed()
            val heroesBehind = behind.filter { it.type == TrackType.HERO && chain(it) > 0 }
            // The hero that sets the TH-ready date (or carries the Apprentice), and the main heroes, longest chain first.
            val bottleneckHero = heroesBehind.filter { chain(it) >= clock || it.heroId == home }.maxByOrNull { chain(it) }
            val mainHero = heroesBehind.filter { it.heroId in config.mainHeroes }.maxByOrNull { chain(it) }
            val offense = if (!config.offenseFirst) null else behind.firstOrNull { it.type == TrackType.OFFENSE }
            // A group with a building not built yet (with the catch-up switch on), most in need first.
            val newTrack = if (!config.catchUp) null else behind
                .filter { t -> t.type != TrackType.HERO && candidates(byTrack.getValue(t), startAt).any { it.second.level == 0 } }
                .sortedWith(byNeed).firstOrNull()
            var track: TrackId
            val filler: Boolean
            var priority: PickPriority? = null
            var ranked = emptyList<TrackId>()
            var onlyNew = false
            if (labEntry != null) {
                // 1. The Laboratory building whenever it can go up: it unlocks the next research levels.
                track = labEntry.track
                filler = false
                priority = PickPriority.LAB
            } else if (hallEntry != null) {
                // 1b. The Hero Hall, likewise: the next hero levels need it.
                track = hallEntry.track
                filler = false
                priority = PickPriority.HERO_HALL
            } else if (bottleneckHero != null) {
                // 2. The hero that sets the TH-ready date never waits. With the Apprentice on the bottleneck hero its
                //    chain can come in just under the builders' workload; it is still his, so it still never waits.
                track = bottleneckHero
                filler = false
            } else if (newTrack != null) {
                // 3. A building not built yet: it is needed whatever its group's target, its first levels are cheap and
                //    quick, and a layout can only place what is built. It goes before the main heroes: they are not on
                //    the TH-ready date, so they lose a day at most. If it would end at night, a main hero takes this
                //    builder instead (below); without one, offense and then the tracks behind stand by for a bedtime switch.
                track = newTrack
                filler = false
                onlyNew = true
                priority = PickPriority.NEW_BUILDING
                ranked = listOf(newTrack) + listOfNotNull(offense) + behind.filter { it != newTrack && it != offense }.sortedWith(byNeed)
            } else if (mainHero != null) {
                // 4. A main hero, before anything else.
                track = mainHero
                filler = false
            } else if (offense != null) {
                // 5. Offense before the rest; the tracks behind stand by for a bedtime switch.
                track = offense
                filler = false
                priority = PickPriority.OFFENSE
                ranked = listOf(offense) + behind.filter { it != offense }.sortedWith(byNeed)
            } else if (behind.isNotEmpty()) {
                // 6. The track furthest behind; the others behind, in order, stand by for a bedtime switch.
                ranked = behind.sortedWith(byNeed)
                track = ranked.first()
                filler = false
            } else {
                // Everything is at its target: keep builders busy, non-filler work first, the most left first.
                track = options.maxWith(compareBy<TrackId>({ it.type != TrackType.FILLER }, { t -> byTrack.getValue(t).sumOf { it.left() } }))
                filler = true
            }
            // He goes on the bottleneck hero's next level; without one, on this builder's pick if he rides with it.
            fun carries(t: TrackId) = !byGoblin && if (home != null) priority != PickPriority.LAB && t.type == TrackType.HERO && t.heroId == home else rides
            fun best(e: Entry) = e.copies.maxOf { it.level }
            /** The pick within a track's [list]. */
            fun choose(list: List<Entry>, withApprentice: Boolean, onlyNew: Boolean = false): Choice {
                // Copies far behind their siblings (a new X-Bow at 1 next to ones at 5) go first, however short:
                // the time-weighted target would otherwise be reached without them.
                val all = candidates(list, startAt).filter { !onlyNew || it.second.level == 0 }
                val catchUp = if (!config.catchUp) emptyList() else all.filter { (e, c) -> c.level * 2 < best(e) || c.level + CATCH_UP_GAP <= best(e) }
                val him = slot
                fun ends(e: Entry, c: Copy) =
                    if (withApprentice && him != null) him.finish(startAt, e.secs(c.level), joinAt = him.freeAt ?: startAt)
                    else startAt + e.secs(c.level)
                fun awake(e: Entry, c: Copy) = sleep == null || !sleep.asleep(ends(e, c), zone)
                // Catch-ups: a copy below half of its best sibling, or CATCH_UP_GAP levels below it.
                // Within one building the lowest copy goes first (three Teslas at 8 before the one at 9): the same time
                // buys more levels while the group is below its target, the cheaper ones first, and the copies stay even.
                // 1. The longest catch-up that ends while you are awake (there are usually short ones that fit).
                // 2. Otherwise the usual pick among the lowest copies: the longest upgrade, or one at least half as long
                //    that ends while awake.
                //    A higher copy of the same building never stands in for its lowest one.
                // 3. Nothing ends while awake: the longest of the lowest copies (shown with "!"); the catch-ups wait for a slot that fits.
                // Longer first; equal times go to the costlier one (Inferno before X-Bow before Air Defense at 78 h).
                val byLength = compareBy<Pair<Entry, Copy>>({ (e, c) -> e.secs(c.level) }, { (e, c) -> e.item.steps[c.level].cost })
                val ordinary = all.filter { it !in catchUp }.ifEmpty { all }
                val lowest = ordinary.filter { (e, c) -> ordinary.none { (e2, c2) -> e2 === e && c2.level < c.level } }
                // In Other defenses the buildings below their tier's share, the most valuable tier first (Wizard Towers
                // before Cannons); when all are at theirs, by tier alone. In the bottom tier the building furthest below
                // its share goes first, or the long Cannon and Mortar levels would take all its time and the cheap
                // traps never move; the top tiers keep longest first, which keeps long upgrades off the end.
                val group = config.target(TrackId(TrackType.DEFENSES))
                val pool = lowest.filter { (e, _) -> e.track.type != TrackType.DEFENSES || e.total <= 0 || belowBy(e, group) > 0 }
                    .ifEmpty { lowest }
                val tier = pool.maxOf { value(it.first) }
                val inTier = pool.filter { value(it.first) == tier }
                val furthest = inTier.maxOf { belowBy(it.first, group) }
                val normal = if (tier != 1) inTier else inTier.filter { belowBy(it.first, group) >= furthest - BOTTOM_BAND }
                val longest = normal.maxOf { (e, c) -> e.secs(c.level) }
                fun fits(e: Entry, c: Copy) = awake(e, c) && e.secs(c.level) >= longest * BEDTIME_SLACK
                val (entry, copy) = catchUp.filter { (e, c) -> awake(e, c) }.maxWithOrNull(byLength)
                    ?: normal.filter { (e, c) -> fits(e, c) }.maxWithOrNull(byLength)
                    ?: normal.maxWith(byLength)
                return Choice(entry, copy, awake(entry, copy), catchUp.any { it.first === entry && it.second === copy }, ends(entry, copy))
            }
            var withApprentice = carries(track)
            var choice = choose(
                when (priority) {
                    PickPriority.LAB -> listOf(labEntry!!)
                    PickPriority.HERO_HALL -> listOf(hallEntry!!)
                    else -> byTrack.getValue(track)
                },
                withApprentice,
                onlyNew,
            )
            if (onlyNew && config.awakeSwitch && !choice.awake && mainHero != null) {
                // A new building that would end at night gives this builder to the main hero, as if it were not there:
                // a bedtime switch must not put a lower group ahead of him. The next builder tries the building again.
                track = mainHero
                priority = null
                withApprentice = carries(mainHero)
                choice = choose(byTrack.getValue(mainHero), withApprentice)
                ranked = emptyList()
            }
            var awakeInsteadOf: TrackId? = null
            if (config.awakeSwitch && !choice.awake && ranked.size > 1) {
                // Nothing in the chosen track ends while you are awake: the next track behind with an upgrade that does.
                // Its work is needed before the next Town Hall anyway, and the skipped track stays behind for the next builder.
                ranked.drop(1).firstNotNullOfOrNull { t -> choose(byTrack.getValue(t), carries(t)).takeIf { it.awake }?.let { t to it } }?.let { (t, c) ->
                    awakeInsteadOf = track
                    priority = null
                    track = t
                    withApprentice = carries(t)
                    choice = c
                }
            }
            val entry = choice.entry
            val copy = choice.copy
            val secs = entry.secs(copy.level)
            val reason = PickReason(
                track, ideal(track, left0.getValue(track)), active.count { it == track },
                critical = track.type == TrackType.HERO && chain(track) > 0 && chain(track) >= clock, filler = filler,
                catchUpBest = if (choice.catchUp && copy.level > 0) best(entry) else null,
                priority = priority,
                awakeInsteadOf = awakeInsteadOf,
            )
            val finishAt = choice.finishAt
            val step = entry.item.steps[copy.level]
            val pick = UpgradePick(
                entry.id, copy.level, copy.level + 1, secs, startAt, finishAt, !choice.awake, reason, withApprentice,
                entry.gold.price(step.cost, JobCategory.BUILDER), step.resource,
            )
            if (byGoblin) goblin = pick else if (picks.size < count) picks += pick
            if (startAt < soonEnd) soonCost.merge(pick.resource, pick.cost, Long::plus)
            // The picked copy counts as done for the next picks, like a running upgrade. A hero takes one builder at a
            // time: his next level can go on once this one ends, like a hero whose upgrade is running.
            entry.copies[entry.copies.indexOf(copy)] =
                if (entry.track.type == TrackType.HERO) Copy(copy.level + 1, false, until = finishAt) else Copy(copy.level + 1, true)
            pickedTracks += track to finishAt
            slot?.takeIf { withApprentice }?.let { s -> slot = s.copy(sessionAt = s.firstSession(maxOf(startAt, s.freeAt ?: startAt)), freeAt = finishAt) }
            // He stays with this builder's upgrade, so he comes back with the builder.
            if (!byGoblin) free += finishAt to (withApprentice && home == null)
            free.sortBy { it.first }
        }
        return Recommendation(th, picks, now + clock, clock <= 0, statuses, workers, soonCost, goblin)
    }

    /** Next level of every copy free at [at] below the cap, one per distinct level of an item. */
    private fun candidates(list: List<Entry>, at: Long): List<Pair<Entry, Copy>> = list.flatMap { e ->
        e.copies.filter { !it.busy && it.until <= at && it.level < e.maxLevel }
            .distinctBy { it.level }.map { e to it }
    }
}
