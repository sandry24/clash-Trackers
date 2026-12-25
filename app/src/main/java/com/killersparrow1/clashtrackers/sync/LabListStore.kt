package com.killersparrow1.clashtrackers.sync

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * The player's order for the lab from the Upgrades tab: troops, spells and siege machines, top first. What is not in it
 * follows behind (see [com.killersparrow1.clashtrackers.core.LabPlanner.order]). One order for every village (it describes
 * the armies you play). Kept apart from [PlanConfigStore] so "Reset to defaults" leaves it alone.
 */
object LabListStore {
    private const val PREFS = "lab_list"
    private const val KEY = "items"

    /** Bumped on every save so screens that read it redraw. */
    var version by mutableIntStateOf(0)
        private set

    fun get(context: Context): List<Int> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.distinct().orEmpty()

    fun save(context: Context, list: List<Int>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, list.distinct().joinToString(",")).apply()
        version++
    }
}
