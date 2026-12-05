package com.killersparrow1.clashtrackers.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.RemoteViews
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.core.AppSettings
import com.killersparrow1.clashtrackers.core.FinishLabel
import com.killersparrow1.clashtrackers.core.Recommendation
import com.killersparrow1.clashtrackers.core.TimerEngine
import com.killersparrow1.clashtrackers.core.TrackId
import com.killersparrow1.clashtrackers.core.TrackType
import com.killersparrow1.clashtrackers.core.UpgradePick
import com.killersparrow1.clashtrackers.core.UpgradeRecommender
import com.killersparrow1.clashtrackers.data.MaxDataStore
import com.killersparrow1.clashtrackers.data.Names
import com.killersparrow1.clashtrackers.data.StateRepository
import com.killersparrow1.clashtrackers.locale.LanguageManager
import com.killersparrow1.clashtrackers.sync.GoldPassStore
import com.killersparrow1.clashtrackers.sync.SleepStore
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The "Next upgrades" widget: the next three builder upgrades from [UpgradeRecommender], with the reason for each,
 * the estimated TH-ready date and how far each track is. It follows the widget's account (or the selected one) and theme,
 * and is redrawn by [WidgetUpdater.updateAll] on syncs and timer finishes.
 */
class NextUpgradesReceiver : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = refresh(context)

    private fun refresh(context: Context) {
        val pending = goAsync()
        scope.launch {
            try {
                NextUpgradesUpdater.updateAll(context, force = true)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}

object NextUpgradesUpdater {
    private val lastDrawn = java.util.concurrent.ConcurrentHashMap<Int, Int>()

    fun ids(context: Context): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, NextUpgradesReceiver::class.java))

    /** Re-renders every placed Next upgrades widget; returns how many there are. */
    suspend fun updateAll(context: Context, force: Boolean = false): Int {
        val app = context.applicationContext
        val ids = ids(app)
        if (ids.isEmpty()) return 0
        val repo = StateRepository(app)
        val manager = AppWidgetManager.getInstance(app)
        val accounts = repo.accounts.first()
        val fallback = repo.selectedAccountTag.first() ?: accounts.firstOrNull()?.tag
        val data = MaxDataStore.get(app)
        val renderer = WidgetRenderer(app)
        val sleep = SleepStore.get(app)
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis() / 1000
        val engine = TimerEngine()
        for (id in ids) {
            val tag = repo.getWidgetAccount(id) ?: fallback
            val name = accounts.firstOrNull { it.tag == tag }?.displayName
            val state = tag?.let { repo.getAccountState(it) }
            val export = state?.export
            val builders = if (tag == null) 1 else
                AppSettings(totalBuildersOverride = repo.getAccountSettings(tag).totalBuildersOverride).totalBuilders(export)
            val rec = if (state != null && export != null) runCatching {
                UpgradeRecommender.compute(
                    data, export, builders, now,
                    jobFinish = { engine.finishTime(it, export, state.links, state.boosts, state.activeBoosts.modifiers, state.eventSettings.events) },
                    goldPass = GoldPassStore.reduction(app, tag), sleep = sleep, zone = zone,
                )
            }.getOrNull() else null
            val theme = repo.getWidgetTheme(id)
            // Only send the widget when something it shows has changed (times to the minute).
            val signature = java.util.Objects.hash(
                rec?.picks?.map { listOf(it.itemId, it.fromLevel, it.startAt / 60, it.finishesInBedtime, it.reason) },
                rec?.thReadyAt?.div(3600), rec?.tracks?.map { (it.done * 100).roundToInt() },
                theme, tag, name, java.util.Locale.getDefault(), now / 86_400,
            )
            if (!force && lastDrawn[id] == signature) continue
            runCatching { manager.updateAppWidget(id, render(app, renderer, rec, theme, name, now, zone)) }
                .onSuccess { lastDrawn[id] = signature }
        }
        return ids.size
    }

    private fun render(context: Context, renderer: WidgetRenderer, rec: Recommendation?, theme: String, name: String?, now: Long, zone: ZoneId): RemoteViews {
        val ctx = LanguageManager.wrap(context)
        val t = renderer.palette(theme)
        val rv = RemoteViews(context.packageName, R.layout.widget_next)
        rv.setInt(R.id.panel, "setBackgroundResource", t.panel)
        rv.setTextColor(R.id.who, t.text)
        rv.setTextColor(R.id.ready, t.sub)
        rv.setTextColor(R.id.empty, t.text)
        rv.setTextColor(R.id.footer, t.sub)
        rv.setTextViewText(R.id.who, listOfNotNull(name, ctx.getString(R.string.next_widget_title)).joinToString(" · "))
        rv.removeAllViews(R.id.body)

        if (rec == null) {
            rv.setViewVisibility(R.id.body, View.GONE)
            rv.setViewVisibility(R.id.ready, View.GONE)
            rv.setViewVisibility(R.id.footer, View.GONE)
            rv.setViewVisibility(R.id.empty, View.VISIBLE)
            rv.setTextViewText(R.id.empty, ctx.getString(R.string.road_widget_empty))
            rv.setOnClickPendingIntent(R.id.panel, syncIntent(context))
            return rv
        }
        rv.setOnClickPendingIntent(R.id.panel, openAppIntent(context))
        val locale = ctx.resources.configuration.locales[0]
        val use24h = android.text.format.DateFormat.is24HourFormat(context)
        val units = Units(ctx.getString(R.string.time_day_short), ctx.getString(R.string.time_hour_short), ctx.getString(R.string.time_minute_short))

        rv.setViewVisibility(R.id.ready, View.VISIBLE)
        rv.setTextViewText(
            R.id.ready,
            if (rec.ready) ctx.getString(R.string.next_ready_now, rec.townHall + 1)
            else ctx.getString(
                R.string.next_ready_at,
                DateTimeFormatter.ofPattern("EEE d MMM", locale).format(Instant.ofEpochSecond(rec.thReadyAt).atZone(zone)),
                "${(rec.thReadyAt - now + 43_200) / 86_400} ${units.d}",
            ),
        )

        val names = Names.get(context)
        if (rec.picks.isEmpty()) {
            rv.setViewVisibility(R.id.body, View.GONE)
            rv.setViewVisibility(R.id.empty, View.VISIBLE)
            rv.setTextViewText(R.id.empty, ctx.getString(R.string.next_nothing))
        } else {
            rv.setViewVisibility(R.id.empty, View.GONE)
            rv.setViewVisibility(R.id.body, View.VISIBLE)
            val icons = WidgetIcons.get(context)
            val iconPx = (28 * context.resources.displayMetrics.density).toInt() * 2
            for (pick in rec.picks) {
                val r = RemoteViews(context.packageName, R.layout.widget_next_row)
                r.setInt(R.id.row, "setBackgroundResource", t.rowSlot)
                val itemName = names.name(pick.itemId)
                r.setTextViewText(
                    R.id.title,
                    if (pick.fromLevel == 0) ctx.getString(R.string.next_pick_new, itemName)
                    else ctx.getString(R.string.next_pick_title, itemName, pick.fromLevel, pick.toLevel),
                )
                r.setTextColor(R.id.title, t.text)
                val ends = finish(pick, now, zone, locale, use24h, t.error)
                val length = units.format(pick.seconds)
                val detail = if (pick.startAt > now + 60)
                    expand(ctx.getString(R.string.next_pick_starts, length, FinishLabel.text(pick.startAt, now, zone, locale, use24h), "\u0000"), ends)
                else expand(ctx.getString(R.string.next_pick_ends, length, "\u0000"), ends)
                r.setTextViewText(R.id.detail, detail)
                r.setTextColor(R.id.detail, t.sub)
                r.setTextViewText(R.id.reason, reason(ctx, pick, rec, names))
                r.setTextColor(R.id.reason, t.sub)
                val bmp = icons.bitmapForLevel(pick.itemId, pick.toLevel, iconPx)
                if (bmp != null) r.setImageViewBitmap(R.id.icon, bmp) else r.setViewVisibility(R.id.icon, View.GONE)
                rv.addView(R.id.body, r)
            }
        }

        // Track shares: heroes together (by upgrade time), then the groups that have work at this Town Hall.
        val parts = mutableListOf<String>()
        val heroes = rec.tracks.filter { it.id.type == TrackType.HERO && it.total > 0 }
        if (heroes.isNotEmpty()) {
            val total = heroes.sumOf { it.total }.toDouble()
            parts += "${ctx.getString(R.string.next_track_heroes)} ${(heroes.sumOf { it.done * it.total } / total * 100).toInt()}%"
        }
        for (type in listOf(TrackType.OFFENSE, TrackType.DEFENSES, TrackType.STORAGES, TrackType.OTHER)) {
            val s = rec.tracks.firstOrNull { it.id.type == type && it.total > 0 } ?: continue
            parts += "${trackLabel(ctx, s.id, names)} ${(s.done * 100).toInt()}%"
        }
        rv.setViewVisibility(R.id.footer, if (parts.isEmpty()) View.GONE else View.VISIBLE)
        rv.setTextViewText(R.id.footer, parts.joinToString(" · "))
        return rv
    }

    private class Units(val d: String, val h: String, val m: String) {
        /** `3d 4h`, `5h 20m` or `20m`. */
        fun format(seconds: Long): String {
            val days = seconds / 86_400
            val hours = (seconds % 86_400) / 3600
            val mins = (seconds % 3600) / 60
            return when {
                days > 0 -> if (hours > 0) "$days$d $hours$h" else "$days$d"
                hours > 0 -> if (mins > 0) "$hours$h $mins$m" else "$hours$h"
                else -> "${mins.coerceAtLeast(1)}$m"
            }
        }
    }

    /** The finish clock time, with a red `!` when it lands in bedtime. */
    private fun finish(pick: UpgradePick, now: Long, zone: ZoneId, locale: java.util.Locale, use24h: Boolean, error: Int): CharSequence {
        val sb = SpannableStringBuilder(FinishLabel.text(pick.finishAt, now, zone, locale, use24h))
        if (pick.finishesInBedtime) {
            val start = sb.length
            sb.append(" !")
            sb.setSpan(ForegroundColorSpan(error), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(StyleSpan(android.graphics.Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    /** Puts [value] where the placeholder character sits in [text], keeping its spans. */
    private fun expand(text: String, value: CharSequence): CharSequence {
        val at = text.indexOf('\u0000')
        if (at < 0) return text
        return SpannableStringBuilder(text.substring(0, at)).append(value).append(text.substring(at + 1))
    }

    private fun reason(ctx: Context, pick: UpgradePick, rec: Recommendation, names: com.killersparrow1.clashtrackers.core.NameMap): String {
        val r = pick.reason
        if (r.filler) return ctx.getString(R.string.next_reason_filler)
        if (r.critical) return ctx.getString(R.string.next_reason_critical)
        val label = trackLabel(ctx, r.track, names)
        val need = r.idealBuilders.roundToInt().coerceAtLeast(1)
        if (r.track.type != TrackType.HERO && need > r.activeBuilders) return ctx.getString(R.string.next_reason_need, label, need, r.activeBuilders)
        val status = rec.tracks.firstOrNull { it.id == r.track }
        return ctx.getString(R.string.next_reason_pct, label, ((status?.done ?: 0.0) * 100).toInt(), ((status?.target ?: 1.0) * 100).roundToInt())
    }

    private fun trackLabel(ctx: Context, track: TrackId, names: com.killersparrow1.clashtrackers.core.NameMap): String = when (track.type) {
        TrackType.HERO -> track.heroId?.let { names.name(it) } ?: ctx.getString(R.string.next_track_heroes)
        TrackType.OFFENSE -> ctx.getString(R.string.next_track_offense)
        TrackType.STORAGES -> ctx.getString(R.string.next_track_storages)
        TrackType.DEFENSES -> ctx.getString(R.string.next_track_defenses)
        TrackType.OTHER -> ctx.getString(R.string.next_track_other)
        TrackType.FILLER -> ctx.getString(R.string.next_track_filler)
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(context, com.killersparrow1.clashtrackers.MainActivity::class.java)
        return PendingIntent.getActivity(context, 13, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun syncIntent(context: Context): PendingIntent {
        val intent = Intent(context, com.killersparrow1.clashtrackers.sync.SyncActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(com.killersparrow1.clashtrackers.sync.SyncActivity.EXTRA_WIDGET_TAP, true)
        return PendingIntent.getActivity(context, 14, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
