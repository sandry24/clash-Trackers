package com.killersparrow1.clashtrackers.sync

import android.content.Context
import com.killersparrow1.clashtrackers.core.ApprenticeMemory

/** The Next upgrades widget's memory of where the Builder's Apprentice should go next, per account (this phone only). */
object ApprenticePlanStore {
    private const val PREFS = "apprentice_plan"

    fun get(context: Context, tag: String): ApprenticeMemory {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return ApprenticeMemory(
            pickItem = p.getInt("$tag.item", -1).takeIf { it >= 0 },
            pickLevel = p.getInt("$tag.level", -1).takeIf { it >= 0 },
            knownJobs = p.getStringSet("$tag.known", null)?.toSet() ?: emptySet(),
            targetKey = p.getString("$tag.target", null),
        )
    }

    fun set(context: Context, tag: String, memory: ApprenticeMemory) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("$tag.item", memory.pickItem ?: -1)
            .putInt("$tag.level", memory.pickLevel ?: -1)
            .putStringSet("$tag.known", memory.knownJobs)
            .putString("$tag.target", memory.targetKey)
            .apply()
    }
}
