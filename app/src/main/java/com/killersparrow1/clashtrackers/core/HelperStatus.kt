package com.killersparrow1.clashtrackers.core

enum class HelperState {
    /** A helper hour is running on an upgrade (`helper_timer` on the linked job). */
    WORKING,
    /** Not working and the cooldown is over. */
    READY,
    /** `helper_cooldown` is still counting down. */
    COOLDOWN,
    /** The export gives no cooldown for this helper (Alchemist, Prospector), so only its level is known. */
    LEVEL_ONLY,
}

/** @param until epoch seconds: when the running hour ends (WORKING) or the helper is ready again (COOLDOWN). */
data class HelperStatus(val dataId: Int, val level: Int, val state: HelperState, val until: Long?, val job: Job? = null)

/**
 * What each helper in the export is doing right now. The cooldown and `helper_timer` are read as the engine reads them
 * ([TimerEngine]): both count from the export's timestamp. Only helpers the export lists are returned, so the
 * Prospector (Gold Pass) appears only for accounts that have it.
 */
object HelperStatuses {
    fun compute(export: VillageExport, now: Long): List<HelperStatus> {
        val links = HelperLinks.fromExport(export)
        val apprenticeJob = export.builderJobs.firstOrNull { it.key == links.apprenticeJobKey }
        val assistantJob = export.labJobs.firstOrNull { it.key == links.labAssistantJobKey }
        return ORDER.mapNotNull { id ->
            val h = export.helper(id) ?: return@mapNotNull null
            val job = when (id) {
                GameIds.HELPER_BUILDERS_APPRENTICE -> apprenticeJob
                GameIds.HELPER_LAB_ASSISTANT -> assistantJob
                else -> null
            }
            val workingUntil = job?.helperTimer?.takeIf { it > 0 }?.let { export.timestamp + it }
            val readyAt = export.timestamp + h.cooldown
            when {
                workingUntil != null && now < workingUntil -> HelperStatus(id, h.level, HelperState.WORKING, workingUntil, job)
                id != GameIds.HELPER_BUILDERS_APPRENTICE && id != GameIds.HELPER_LAB_ASSISTANT ->
                    HelperStatus(id, h.level, HelperState.LEVEL_ONLY, null)
                h.cooldown > 0 && now < readyAt -> HelperStatus(id, h.level, HelperState.COOLDOWN, readyAt)
                else -> HelperStatus(id, h.level, HelperState.READY, null)
            }
        }
    }

    val ORDER = listOf(
        GameIds.HELPER_BUILDERS_APPRENTICE, GameIds.HELPER_LAB_ASSISTANT,
        GameIds.HELPER_ALCHEMIST, GameIds.HELPER_PROSPECTOR,
    )
}
