package com.killersparrow1.clashtrackers.notify.festival

import android.content.Context
import com.killersparrow1.clashtrackers.core.RoadToMaxCalc
import com.killersparrow1.clashtrackers.core.VillageExport
import com.killersparrow1.clashtrackers.core.festival.GroupLevels
import com.killersparrow1.clashtrackers.core.festival.VillageFacts
import com.killersparrow1.clashtrackers.core.festival.VillageSnapshot
import com.killersparrow1.clashtrackers.data.MaxDataStore
import com.killersparrow1.clashtrackers.data.StateRepository

/** Turns the imported village into the plain [VillageSnapshot] the wish rules read. Only what the import really carries is filled in. */
object VillageSnapshotFactory {
    private val GROUP_NAMES = mapOf(
        'b' to "buildings", 'd' to "defences", 'w' to "walls", 'h' to "heroes", 'l' to "troops", 'x' to "spells",
        'm' to "siege", 'e' to "equipment", 't' to "traps", 'p' to "pets", 'c' to "crafted",
    )

    /** Null when no village has been imported yet. */
    suspend fun current(c: Context, nowSec: Long = System.currentTimeMillis() / 1000): VillageSnapshot? {
        val export = StateRepository(c.applicationContext).currentState().export ?: return null
        return build(c, export, nowSec)
    }

    fun build(c: Context, export: VillageExport, nowSec: Long): VillageSnapshot {
        val elapsed = (nowSec - export.timestamp).coerceAtLeast(0)
        val total = export.derivedTotalBuilders
        val busy = export.regularBuilderJobs.count { it.remainingAtT0 > elapsed }
        val lab = export.labJob
        val road = runCatching { RoadToMaxCalc.compute(MaxDataStore.get(c.applicationContext), export) }.getOrNull()
        val groups = HashMap<String, GroupLevels>()
        if (road != null) {
            for ((letter, name) in GROUP_NAMES) {
                val items = road.items.filter { it.group == letter }
                if (items.isEmpty()) continue
                val have = items.sumOf { it.levels.sumOf { l -> l.coerceAtMost(it.maxLevel).toLong() } }
                val max = items.sumOf { it.maxLevel.toLong() * it.count }
                val byItem = HashMap<String, Boolean>()
                for (i in items) {
                    val key = i.name?.let(VillageFacts::itemKey)?.takeIf { it.isNotEmpty() } ?: continue
                    byItem[key] = i.maxed
                    VillageFacts.aliases(key).forEach { byItem[it] = i.maxed }
                }
                groups[name] = GroupLevels(have, max, byItem)
            }
        }
        return VillageSnapshot(
            townHall = export.townHallLevel,
            builderTotal = total,
            builderBusy = if (total != null) busy else null,
            labBusy = if (export.labLevel != null || lab != null) (lab != null && lab.remainingAtT0 > elapsed) else null,
            groups = groups,
            activeByCategory = export.jobs.filter { it.remainingAtT0 > elapsed && !it.isGoblin }
                .groupingBy { when (it.category) { com.killersparrow1.clashtrackers.core.JobCategory.BUILDER -> "builders"; com.killersparrow1.clashtrackers.core.JobCategory.LAB -> "lab"; com.killersparrow1.clashtrackers.core.JobCategory.PET -> "pets"; else -> "other" } }
                .eachCount().filterKeys { it != "other" },
        )
    }
}
