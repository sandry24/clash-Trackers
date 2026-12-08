package com.killersparrow1.clashtrackers.core

/**
 * What the Next upgrades widget remembers about the Builder's Apprentice between refreshes (one per account).
 * The export only says where he works right now; after his upgrade finishes he is unassigned until his cooldown ends,
 * so the upgrade he is meant for has to be remembered or the widget would hand him to another builder.
 */
data class ApprenticeMemory(
    /** The pick last shown with the Apprentice badge: its item and the level it goes to. */
    val pickItem: Int? = null,
    val pickLevel: Int? = null,
    /** Builder job keys running when that pick was shown: only an upgrade started after that can be it. */
    val knownJobs: Set<String> = emptySet(),
    /** The running upgrade he is meant for, kept until he is assigned (to anything) or it finishes. */
    val targetKey: String? = null,
)

enum class ApprenticeMode {
    /** Working on [ApprenticeStatus.job] (auto-assigned, from the export, or linked in the app). */
    ASSIGNED,
    /** Not assigned and still on cooldown until [ApprenticeStatus.readyAt]. */
    WAITING,
    /** Not assigned and available now. */
    READY,
}

data class ApprenticeStatus(
    val mode: ApprenticeMode,
    /** ASSIGNED: the upgrade he works on. Otherwise the upgrade he is meant for, or null when it is not started yet. */
    val job: Job?,
    /** When he can next be assigned (now or later). */
    val readyAt: Long,
    /** Seconds saved per session (his level in hours). */
    val savingSec: Long,
    /** When [job] finishes (with his sessions when he is on it). */
    val jobEndsAt: Long? = null,
    /** One of his session start times (the end of the cooldown in the export). */
    val sessionAt: Long = readyAt,
)

/** Where the Apprentice goes when his builder frees up, for [UpgradeRecommender]. */
data class ApprenticeSlot(
    /** When the builder carrying him frees up; null = he goes with the first pick. */
    val freeAt: Long?,
    val savingSec: Long,
    /**
     * When his cooldown ends (now or later). While he stays on upgrades his sessions repeat every [period] from here;
     * when he is free and waiting, his next session is the moment he is assigned.
     */
    val sessionAt: Long,
    val period: Long,
) {
    /**
     * When an upgrade of [seconds] started at [startAt] finishes with him on it from [joinAt] (he may still be busy on
     * another upgrade when it starts) to the end.
     */
    fun finish(startAt: Long, seconds: Long, joinAt: Long = startAt): Long {
        if (savingSec <= 0 || period <= 0) return startAt + seconds
        var s = firstSession(maxOf(startAt, joinAt))
        var end = startAt + seconds
        while (s < end) {
            end = maxOf(end - savingSec, s)
            s += period
        }
        return end
    }

    /**
     * His first session on an upgrade he is assigned to at [from]: when his cooldown ends (after the upgrade he is on
     * until [freeAt], the next session time after it), or at once if he is ready by then.
     */
    fun firstSession(from: Long): Long {
        if (period <= 0) return maxOf(sessionAt, from)
        var ready = sessionAt
        if (freeAt != null && ready < freeAt) ready += ((freeAt - ready + period - 1) / period) * period
        return maxOf(ready, from)
    }
}

object ApprenticePlanner {
    /**
     * Works out where the Apprentice stands and updates [memory].
     * [linkKey]: the builder job he is linked to (export or in-app link). [jobFinish] gives a job's finish time.
     * [idleBuilders]: builders free right now; when there are none and nothing was planned for him, he is pointed at the
     * running upgrade with the most time left instead of waiting for a builder.
     * [hero]: the hero he should be on ([UpgradeRecommender.apprenticeHero]: the bottleneck hero, or one being upgraded);
     * while it is upgrading he is meant for it, otherwise for its next level (the badged pick). An upgrade he is already
     * assigned to is never taken from him.
     */
    fun resolve(
        export: VillageExport,
        linkKey: String?,
        memory: ApprenticeMemory,
        now: Long,
        jobFinish: (Job) -> Long,
        idleBuilders: Int,
        savingOverride: Long? = null,
        hero: Int? = null,
    ): Pair<ApprenticeStatus?, ApprenticeMemory> {
        val helper = export.helper(GameIds.HELPER_BUILDERS_APPRENTICE) ?: return null to ApprenticeMemory()
        val saving = savingOverride ?: (helper.level * 3600L)
        val sessionAt = export.timestamp + helper.cooldown
        val readyAt = maxOf(sessionAt, now)
        val running = export.builderJobs.filter { !it.isGoblin && jobFinish(it) > now }

        running.firstOrNull { it.key == linkKey }?.let { job ->
            return ApprenticeStatus(ApprenticeMode.ASSIGNED, job, readyAt, saving, jobFinish(job), sessionAt) to memory.copy(targetKey = null)
        }
        val mode = if (readyAt <= now) ApprenticeMode.READY else ApprenticeMode.WAITING
        var target: Job?
        if (hero != null) {
            // He stays on his hero: meant for its running upgrade, or for its next level (the badged pick) when none is
            // running or it ends before a whole session fits (the rest of that session would be lost).
            target = running.firstOrNull { it.dataId == hero && jobFinish(it) - readyAt >= saving }
        } else {
            target = memory.targetKey?.let { key -> running.firstOrNull { it.key == key } }
            if (target == null && memory.pickItem != null) {
                target = running.filter { it.key !in memory.knownJobs && it.dataId == memory.pickItem && it.targetLevel == memory.pickLevel }
                    .maxByOrNull { jobFinish(it) }
            }
            if (target == null && mode == ApprenticeMode.READY && idleBuilders == 0) target = running.maxByOrNull { jobFinish(it) }
        }
        return ApprenticeStatus(mode, target, readyAt, saving, target?.let(jobFinish), sessionAt) to memory.copy(targetKey = target?.key)
    }

    /** The memory after showing [pick] with the Apprentice badge while [jobs] are running. */
    fun remember(memory: ApprenticeMemory, pick: UpgradePick?, jobs: List<Job>): ApprenticeMemory {
        if (pick == null) return memory
        if (memory.pickItem == pick.itemId && memory.pickLevel == pick.toLevel) return memory
        return memory.copy(pickItem = pick.itemId, pickLevel = pick.toLevel, knownJobs = jobs.map { it.key }.toSet())
    }
}
