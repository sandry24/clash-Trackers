package com.killersparrow1.clashtrackers.widget

import android.content.Context
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.ui.theme.AppFont
import com.killersparrow1.clashtrackers.ui.theme.AppFontStore

/**
 * Picks the widget layout for the font chosen in Settings. RemoteViews cannot change a typeface at run time, so each
 * layout that uses Lilita One has a copy with the system font (`_sys`) and one with the Clash font (`_sc`).
 * The minimal widget keeps its own dot-matrix font. Lilita One layouts are the originals.
 */
object WidgetFonts {
    @Volatile private var app: Context? = null

    fun init(context: Context) { app = context.applicationContext }

    private val variants: Map<Int, Pair<Int, Int>> = mapOf(
        R.layout.widget_list_header to (R.layout.widget_list_header_sys to R.layout.widget_list_header_sc),
        R.layout.widget_next to (R.layout.widget_next_sys to R.layout.widget_next_sc),
        R.layout.widget_next_row to (R.layout.widget_next_row_sys to R.layout.widget_next_row_sc),
        R.layout.widget_road to (R.layout.widget_road_sys to R.layout.widget_road_sc),
        R.layout.widget_road_row to (R.layout.widget_road_row_sys to R.layout.widget_road_row_sc),
        R.layout.widget_root_scroll to (R.layout.widget_root_scroll_sys to R.layout.widget_root_scroll_sc),
        R.layout.widget_root_small to (R.layout.widget_root_small_sys to R.layout.widget_root_small_sc),
        R.layout.widget_row to (R.layout.widget_row_sys to R.layout.widget_row_sc),
        R.layout.widget_row_compact to (R.layout.widget_row_compact_sys to R.layout.widget_row_compact_sc),
        R.layout.widget_tile to (R.layout.widget_tile_sys to R.layout.widget_tile_sc),
    )

    /** [base] is the Lilita One layout; the result is its copy for the chosen font. */
    fun layout(base: Int): Int {
        val ctx = app ?: return base
        val pair = variants[base] ?: return base
        return when (AppFontStore.get(ctx)) {
            AppFont.CLASH -> base
            AppFont.SYSTEM -> pair.first
            AppFont.SUPERCELL -> pair.second
        }
    }

    /** A text size for code that sets it at run time: the Clash font runs large, so it is scaled down like the layout copies. */
    fun size(dp: Float): Float {
        val ctx = app ?: return dp
        return if (AppFontStore.get(ctx) == AppFont.SUPERCELL) dp * AppFontStore.SUPERCELL_SCALE else dp
    }
}
