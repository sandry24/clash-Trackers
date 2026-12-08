package com.killersparrow1.clashtrackers.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.res.ResourcesCompat
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.ui.theme.AppFont
import com.killersparrow1.clashtrackers.ui.theme.AppFontStore
import kotlin.math.ceil

/**
 * Some launchers ignore a font set in a widget layout, so the texts that carry the look (timer names, levels, the
 * player title) are drawn into a small image with the chosen font and shown instead of the TextView. With the system
 * font nothing is drawn: the plain TextView is used. Countdowns stay TextViews because they tick live.
 */
object WidgetTextImage {
    private fun typeface(ctx: Context, font: AppFont): Typeface? = when (font) {
        AppFont.SUPERCELL -> ResourcesCompat.getFont(ctx, R.font.clash_regular)
        AppFont.CLASH -> ResourcesCompat.getFont(ctx, R.font.lilita_one)
        AppFont.SYSTEM -> null
    }

    /** A piece of text: [sizeDp] is the Lilita One size (scaled for Clash), [color] its colour. */
    class Part(val text: String, val sizeDp: Float, val color: Int)

    /** Fills [imgId] with [parts] and hides [textId]; returns false (and shows the TextView) when the font is the system one. */
    fun apply(
        ctx: Context, rv: RemoteViews, textId: Int, imgId: Int, parts: List<Part>,
        maxWidthDp: Float, shadow: Boolean = true,
    ): Boolean {
        val font = AppFontStore.get(ctx)
        val tf = typeface(ctx, font)
        val density = ctx.resources.displayMetrics.density
        if (tf == null || parts.isEmpty() || parts.all { it.text.isEmpty() }) {
            rv.setViewVisibility(imgId, View.GONE)
            rv.setViewVisibility(textId, if (parts.isEmpty()) View.GONE else View.VISIBLE)
            return false
        }
        val scale = if (font == AppFont.SUPERCELL) AppFontStore.SUPERCELL_SCALE else 1f
        val pad = (2 * density)
        var remaining = maxWidthDp * density - 2 * pad
        val paints = parts.map { p ->
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = tf; textSize = p.sizeDp * scale * density; color = p.color
                if (shadow) setShadowLayer(1.6f * density, 0f, density, 0xF0000000.toInt())
            }
        }
        val shown = ArrayList<CharSequence>()
        parts.forEachIndexed { i, p ->
            val t = TextUtils.ellipsize(p.text, paints[i], remaining.coerceAtLeast(0f), TextUtils.TruncateAt.END)
            shown += t
            remaining -= paints[i].measureText(t, 0, t.length)
        }
        val widths = shown.mapIndexed { i, t -> paints[i].measureText(t, 0, t.length) }
        val big = paints.maxByOrNull { it.textSize }!!
        val fm = big.fontMetrics
        val w = ceil(widths.sum() + 2 * pad).toInt().coerceAtLeast(1)
        val h = ceil(fm.descent - fm.ascent + 2 * pad).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val baseline = pad - fm.ascent
        var x = pad
        shown.forEachIndexed { i, t ->
            c.drawText(t, 0, t.length, x, baseline, paints[i])
            x += widths[i]
        }
        rv.setImageViewBitmap(imgId, bmp)
        rv.setViewVisibility(imgId, View.VISIBLE)
        rv.setViewVisibility(textId, View.GONE)
        return true
    }
}
