package com.killersparrow1.clashtrackers.widget

import android.content.Context
import com.killersparrow1.clashtrackers.core.Decor
import com.killersparrow1.clashtrackers.core.SeasonDecor
import java.time.LocalDate

/** Android side of [SeasonDecor], with a developer override. */
object SeasonDecorGate {
    private const val PREFS = "season_decor"

    fun current(c: Context, today: LocalDate = LocalDate.now()): Decor? = forced(c) ?: (if (WinterVillageGate.forced(c)) Decor.SANTA_HAT else null) ?: SeasonDecor.forDate(today, com.killersparrow1.clashtrackers.core.SeasonRules.effective(com.killersparrow1.clashtrackers.update.SeasonConfigUpdater.stored(c)))

    fun forced(c: Context): Decor? = p(c).getString("debug_decor", null)?.let { n -> Decor.entries.firstOrNull { it.name == n } }
    fun setForced(c: Context, d: Decor?) { p(c).edit().apply { if (d == null) remove("debug_decor") else putString("debug_decor", d.name) }.apply() }

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
