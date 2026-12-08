package com.killersparrow1.clashtrackers.widget

import android.content.Context
import com.killersparrow1.clashtrackers.core.WinterVillage
import java.time.ZonedDateTime

/** Android side of [WinterVillage]: reads the remote switch and remembers which theme a widget had before. */
object WinterVillageGate {
    private const val PREFS = "winter_village"

    fun active(c: Context, now: ZonedDateTime = ZonedDateTime.now()): Boolean =
        forced(c) || WinterVillage.inWindow(now)

    /** Developer options only: pretend the window is open, to try the theme outside 20-26 December. */
    fun forced(c: Context): Boolean = p(c).getBoolean("debug_force", false)
    fun setForced(c: Context, on: Boolean) { p(c).edit().putBoolean("debug_force", on).apply() }

    fun themeId(c: Context): String = WinterVillage.DEFAULT_ID

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Called when a widget (id 0 = the app-wide choice) switches to Winter Village: the theme to return to afterwards. */
    fun rememberPrevious(c: Context, appWidgetId: Int, theme: String) {
        if (WinterVillage.isWinter(theme)) return
        p(c).edit().putString("prev_$appWidgetId", theme).apply()
    }

    fun previous(c: Context, appWidgetId: Int): String =
        p(c).getString("prev_$appWidgetId", null) ?: p(c).getString("prev_0", null) ?: "material_you"
}
