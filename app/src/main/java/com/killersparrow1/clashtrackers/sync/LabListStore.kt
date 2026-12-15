package com.killersparrow1.clashtrackers.sync

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * The lab list from the Upgrades tab: the troops, spells and siege machines to research, top first. One list for every
 * village (it describes the armies you play). Kept apart from [PlanConfigStore] so "Reset to defaults" leaves it alone.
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
