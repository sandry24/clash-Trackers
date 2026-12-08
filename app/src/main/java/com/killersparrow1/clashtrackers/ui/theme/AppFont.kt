package com.killersparrow1.clashtrackers.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.widget.RoadWidgetUpdater
import com.killersparrow1.clashtrackers.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The font of titles and headings, chosen in Settings > Personalization. */
enum class AppFont(val key: String) {
    /** Clash, Supercell's own font from the Fan Kit (`res/font/clash_regular.ttf`, `clash_bold.ttf`). The default. */
    SUPERCELL("supercell"),
    /** Lilita One, the bundled Clash-like font (Open Font License). */
    CLASH("clash"),
    /** The phone's own font. */
    SYSTEM("system");

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: SUPERCELL
    }
}

object AppFontStore {
    private const val PREFS = "app_font"
    private val state = mutableStateOf<AppFont?>(null)
    /** The official Clash font is about 1.1x taller and 1.35x wider than Lilita One at the same size, so its sizes are scaled down. */
    const val SUPERCELL_SCALE = 0.85f

    fun scale(font: AppFont): Float = if (font == AppFont.SUPERCELL) SUPERCELL_SCALE else 1f

    private val supercell = FontFamily(Font(R.font.clash_regular, FontWeight.Normal), Font(R.font.clash_bold, FontWeight.Bold))

    fun get(context: Context): AppFont {
        val current by state
        current?.let { return it }
        val loaded = AppFont.fromKey(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("font", null))
        state.value = loaded
        return loaded
    }

    /** Saves the choice and redraws the widgets, which use a layout copy per font (see WidgetFonts). */
    fun set(context: Context, font: AppFont) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("font", font.key).apply()
        state.value = font
        CoroutineScope(Dispatchers.Default).launch {
            runCatching { WidgetUpdater.updateAll(app, "font") }
            runCatching { RoadWidgetUpdater.updateAll(app, force = true) }
            runCatching { com.killersparrow1.clashtrackers.widget.NextUpgradesUpdater.updateAll(app, force = true) }
        }
    }

    fun family(context: Context): FontFamily = family(context, get(context))

    fun family(context: Context, font: AppFont): FontFamily = when (font) {
        AppFont.CLASH -> LilitaOne
        AppFont.SYSTEM -> FontFamily.Default
        AppFont.SUPERCELL -> supercell
    }
}
