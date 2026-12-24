package com.killersparrow1.clashtrackers.core

enum class JobCategory {
    BUILDER, LAB, PET,
    /** Builder Base (night village) builders. They have no helpers or potions here. */
    BB_BUILDER,
    /** Builder Base Star Laboratory troop upgrades. */
    STAR_LAB,
}

/** Where in the export a job was found. */
enum class JobSource {
    BUILDING, MODULE, TRAP, HERO, GUARDIAN, UNIT, SPELL, SIEGE_MACHINE, PET,
    BB_BUILDING, BB_TRAP, BB_HERO, BB_UNIT,
}

/**
 * One running upgrade from the export.
 *
 * @param currentLevel `lvl` from the export; 0 means the building is under construction.
 * @param remainingAtT0 the export's `timer`: raw seconds remaining at the export timestamp
 *   (never includes future helper sessions).
 * @param helperLinked `helper_recurrent: true` on the item.
 * @param parentDataId for crafted-defense modules: the parent defense's `data` (e.g. 1000097).
 * @param typeDataId for crafted-defense modules: the `types[].data` the module belongs to.
 * @param isGoblin `"extra": true` — done by the event Goblin Builder (a temporary extra builder),
 *   not one of the regular builders.
 * @param helperTimer `helper_timer`: seconds left in the helper hour running on this item right now
 *   (0 = no session running).
 * @param occurrence 0-based index among jobs with the same category + data + target level,
 *   so two identical upgrades (e.g. two Wizard Towers → 17) get distinct keys.
 */
data class Job(
    val category: JobCategory,
    val source: JobSource,
    val dataId: Int,
    val currentLevel: Int,
    val remainingAtT0: Long,
    val helperLinked: Boolean,
    val parentDataId: Int? = null,
    val typeDataId: Int? = null,
    val occurrence: Int = 0,
    val isGoblin: Boolean = false,
    val helperTimer: Long = 0,
) {
    val targetLevel: Int get() = currentLevel + 1
    val isNewBuilding: Boolean get() = currentLevel == 0
    val key: String get() = "$category:$dataId:$targetLevel#$occurrence"
}

data class Helper(val dataId: Int, val level: Int, val cooldown: Long)

data class VillageExport(
    val tag: String,
    /** UNIX seconds when the export was copied — T0 for the timer engine. */
    val timestamp: Long,
    val townHallLevel: Int?,
    /** Sum of `cnt` over Builder's Hut entries (1000015). */
    val builderHutCount: Int,
    /** B.O.B's Hut (1000064) present → one extra builder. */
    val hasBobsHut: Boolean = false,
    val helpers: List<Helper>,
    val jobs: List<Job>,
    /**
     * Categories whose helper has `helper_recurrent: true` on an item with no `timer`, i.e. the helper
     * is assigned to something already finished and is effectively idle (e.g. a spell in export 3).
     */
    val helperOnFinishedItem: Set<JobCategory> = emptySet(),
    /** `boosts.builder_boost`: seconds left on an active home-village builder potion at T0, or null. */
    val builderBoostRemaining: Long? = null,
    /** `boosts.lab_boost`: seconds left on an active research potion at T0, or null. */
    val labBoostRemaining: Long? = null,
    /** The pet potion's `boosts.*pet*boost*` field (name not yet confirmed from a real export), or null. */
    val petBoostRemaining: Long? = null,
    /** `boosts.builder_consumable`: seconds left on an active Builder Bite (2x builders) at T0, or null. */
    val builderBiteRemaining: Long? = null,
    /** `boosts.lab_consumable`: seconds left on an active Study Soup (4x Laboratory) at T0, or null. */
    val studySoupRemaining: Long? = null,
    /** Clock Tower (Builder Base) level; null when the export has no Clock Tower. */
    val clockTowerLevel: Int? = null,
    /** `boosts.clocktower_boost`: seconds of the 10x boost left; null when absent, zero or no Clock Tower. */
    val clockTowerBoostRemaining: Long? = null,
    /** `boosts.clocktower_cooldown`: seconds until the Clock Tower can be used again; null when absent, zero or no Clock Tower. */
    val clockTowerCooldownRemaining: Long? = null,
    /**
     * Home-village items the player owns, for the "Road to max" card: data id -> one level per owned copy
     * (an upgrade in progress counts as its next level). Covers buildings, traps, guardians, troops, spells,
     * siege machines, heroes and pets; empty for exports that carry none of them.
     */
    val ownedLevels: Map<Int, List<Int>> = emptyMap(),
    /** The real levels (before the +1 above) of the copies being upgraded right now, per data id; Road to max counts those as not done yet. */
    val upgradingLevels: Map<Int, List<Int>> = emptyMap(),
    /** Home-village buildings that carry a `gear_up` field in the export (Cannon, Archer Tower, Mortar once geared up). */
    val gearedUp: Set<Int> = emptySet(),
    /** The village has a Star Laboratory (it is listed in `buildings2`, or the export has Builder Base troops). */
    val hasStarLab: Boolean = false,
    /** Star Laboratory level when `buildings2` lists it. */
    val starLabLevel: Int? = null,
    /** `building_variants`: Town Hall 19 themes the account owns (game ids 119000000-2). It is an owned list; the export does not say which one is shown. */
    val buildingVariants: List<Int> = emptyList(),
    /** Home village Laboratory level when `buildings` lists it. */
    val labLevel: Int? = null,
) {
    /** Builders derived from the export: huts + B.O.B. Null if no huts were found. */
    val derivedTotalBuilders: Int?
        get() = if (builderHutCount > 0) builderHutCount + (if (hasBobsHut) 1 else 0) else null

    val builderJobs: List<Job> get() = jobs.filter { it.category == JobCategory.BUILDER }
    /** Builder jobs done by the regular builders (excludes the Goblin Builder). */
    val regularBuilderJobs: List<Job> get() = builderJobs.filter { !it.isGoblin }
    val labJobs: List<Job> get() = jobs.filter { it.category == JobCategory.LAB }
    val petJobs: List<Job> get() = jobs.filter { it.category == JobCategory.PET }
    /** Builder Base upgrades done by the night village builders (`buildings2`, `traps2`, `heroes2`). */
    val bbBuilderJobs: List<Job> get() = jobs.filter { it.category == JobCategory.BB_BUILDER }
    /** Builder Base Star Laboratory upgrades (`units2`). */
    val starLabJobs: List<Job> get() = jobs.filter { it.category == JobCategory.STAR_LAB }

    /** The spec says at most one; extras (shouldn't happen) are still kept in [jobs]. */
    /** The regular lab job (the Lab Assistant's default target); the Goblin researcher's job is only used if it is the only one. */
    val labJob: Job? get() = labJobs.firstOrNull { !it.isGoblin } ?: labJobs.firstOrNull()
    val petJob: Job? get() = petJobs.firstOrNull()

    fun helper(dataId: Int): Helper? = helpers.firstOrNull { it.dataId == dataId }

    /** All helpers share the same cooldown; null if the export has no helpers. */
    val helperCooldown: Long? get() = helpers.firstOrNull()?.cooldown

    /** First helper activation after T0. Repeats every 86400 s. */
    val nextHelperActivation: Long? get() = helperCooldown?.let { timestamp + it }
}

sealed interface ParseResult {
    data class Success(val export: VillageExport) : ParseResult
    data class Invalid(val reason: String) : ParseResult
}
