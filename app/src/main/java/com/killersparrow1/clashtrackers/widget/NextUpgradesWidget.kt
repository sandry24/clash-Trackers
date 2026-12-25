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
import com.killersparrow1.clashtrackers.core.ApprenticeMode
import com.killersparrow1.clashtrackers.core.ApprenticePlanner
import com.killersparrow1.clashtrackers.core.ApprenticeSlot
import com.killersparrow1.clashtrackers.core.ApprenticeStatus
import com.killersparrow1.clashtrackers.core.GameIds
import com.killersparrow1.clashtrackers.core.HelperLinks
import com.killersparrow1.clashtrackers.core.Job
import com.killersparrow1.clashtrackers.core.FinishLabel
import com.killersparrow1.clashtrackers.core.LabPlan
import com.killersparrow1.clashtrackers.core.Recommendation
import com.killersparrow1.clashtrackers.core.TimerEngine
import com.killersparrow1.clashtrackers.core.TrackId
import com.killersparrow1.clashtrackers.core.PickPriority
import com.killersparrow1.clashtrackers.core.TrackType
import com.killersparrow1.clashtrackers.core.UpgradePick
import com.killersparrow1.clashtrackers.core.UpgradeRecommender
import com.killersparrow1.clashtrackers.data.MaxDataStore
import com.killersparrow1.clashtrackers.data.Names
import com.killersparrow1.clashtrackers.data.StateRepository
import com.killersparrow1.clashtrackers.locale.LanguageManager
import com.killersparrow1.clashtrackers.sync.ApprenticePlanStore
import com.killersparrow1.clashtrackers.sync.GoldPassStore
import com.killersparrow1.clashtrackers.sync.SleepStore
import com.killersparrow1.clashtrackers.ui.compact
import com.killersparrow1.clashtrackers.ui.resourceIcon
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
 * The "Next upgrades" widget: the next builder upgrade from [UpgradeRecommender] and the next research from the lab
 * priority list (and one line each for the event goblins when they are switched on), with the reason for each, the estimated TH-ready date and how far each track is. Tapping it opens the
 * Upgrades tab with the longer lists. It follows the widget's account (or the selected one) and theme,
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

/** Widest the drawn header title and pick titles may get, in dp (a 4-column widget is about 300 dp inside). */
private const val TITLE_WIDTH_DP = 280f
private const val PICK_WIDTH_DP = 240f

/** The widget's width (dp) from which the TH-ready line also shows the next 24 hours' loot. */
private const val SOON_MIN_WIDTH_DP = 300

/** Heights in dp: everything around the lines and rows, one small line, and a row with and without its reason. */
private const val FRAME_DP = 62
private const val LINE_DP = 16
private const val ROW_DP = 48
private const val SHORT_ROW_DP = 34

/** The icon and amount views for the next 24 hours' loot, in order. */
private val SOON_SLOTS = listOf(R.id.soon_icon_0 to R.id.soon_0, R.id.soon_icon_1 to R.id.soon_1, R.id.soon_icon_2 to R.id.soon_2)

/** Room the price takes right of a title: the resource icon and "12.5M". */
private const val COST_WIDTH_DP = 48f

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
        val renderer = WidgetRenderer(app)
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis() / 1000
        for (id in ids) {
            // The next 24 hours' loot shares the TH-ready line, so only a wide widget shows it (a narrow one keeps the date whole).
            val wide = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) >= SOON_MIN_WIDTH_DP
            // The height in portrait; 0 when the launcher does not say.
            val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
            val tag = repo.getWidgetAccount(id) ?: fallback
            val name = accounts.firstOrNull { it.tag == tag }?.displayName
            val state = tag?.let { repo.getAccountState(it) }
            val export = state?.export
            // The same plan as the Upgrades tab (account timers, Gold Pass, bedtime, Apprentice, the tab's settings).
            val plan = if (tag != null && export != null) runCatching { NextUpgradesPlan.compute(app, repo, tag, now) }.getOrNull() else null
            val rec = plan?.rec
            val apprentice = plan?.apprentice
            val lab = plan?.lab
            val theme = repo.getWidgetTheme(id)
            // Only send the widget when something it shows has changed (times to the minute).
            val signature = java.util.Objects.hash(
                rec?.picks?.map { listOf(it.itemId, it.fromLevel, it.startAt / 60, it.finishAt / 60, it.finishesInBedtime, it.reason, it.withApprentice) },
                lab?.picks?.firstOrNull()?.let { listOf(it.itemId, it.fromLevel, it.startAt / 60, it.finishAt / 60, it.finishesInBedtime, it.awakeInsteadOf) },
                lab?.goblin?.let { listOf(it.itemId, it.fromLevel, it.startAt / 60, it.finishAt / 60) },
                rec?.goblin?.let { listOf(it.itemId, it.fromLevel, it.startAt / 60, it.finishAt / 60) },
                rec?.let { r -> lab?.let { listOf(it.doneBy(r.thReadyAt), it.left.size, it.rows.none { row -> row.placed }) } }, wide, height, NextUpgradesText.soonCost(rec, lab).map { it.first to it.second / 100_000 },
                apprentice?.let { listOf(it.mode, it.job?.key, it.readyAt / 60) },
                rec?.thReadyAt?.div(3600), rec?.tracks?.map { listOf((it.done * 100).roundToInt(), (it.target * 100).roundToInt()) },
                theme, tag, name, java.util.Locale.getDefault(), now / 86_400, plan?.heroBreaks, WidgetFonts.layout(R.layout.widget_next),
            )
            if (!force && lastDrawn[id] == signature) continue
            runCatching { manager.updateAppWidget(id, render(app, renderer, rec, apprentice, lab, plan?.heroBreaks.orEmpty(), theme, name, now, zone, wide, height)) }
                .onSuccess { lastDrawn[id] = signature }
        }
        return ids.size
    }

    private fun render(
        context: Context, renderer: WidgetRenderer, rec: Recommendation?, apprentice: ApprenticeStatus?, lab: LabPlan?, heroBreaks: Set<Int>,
        theme: String, name: String?, now: Long, zone: ZoneId, wide: Boolean, height: Int,
    ): RemoteViews {
        val ctx = LanguageManager.wrap(context)
        val t = renderer.palette(theme)
        val rv = RemoteViews(context.packageName, WidgetFonts.layout(R.layout.widget_next))
        rv.setInt(R.id.panel, "setBackgroundResource", t.panel)
        rv.setTextColor(R.id.who, t.text)
        rv.setTextColor(R.id.ready, t.sub)
        rv.setTextColor(R.id.empty, t.text)
        rv.setTextColor(R.id.footer, t.sub)
        rv.setTextColor(R.id.apprentice, t.gold)
        rv.setViewVisibility(R.id.apprentice, View.GONE)
        for (line in listOf(R.id.goblin_builder, R.id.goblin_researcher)) {
            rv.setTextColor(line, t.goblin)
            rv.setViewVisibility(line, View.GONE)
        }
        rv.setTextColor(R.id.breaks, t.error)
        rv.setViewVisibility(R.id.breaks, View.GONE)
        // The launcher keeps the views of the last update when the layout is the same, so every 24 h amount is hidden
        // first: with fewer resources than last time, the old ones would otherwise stay on screen next to the new.
        rv.setViewVisibility(R.id.soon_label, View.GONE)
        for ((icon, text) in SOON_SLOTS) {
            rv.setViewVisibility(icon, View.GONE)
            rv.setViewVisibility(text, View.GONE)
        }
        val who = listOfNotNull(name, ctx.getString(R.string.next_widget_title)).joinToString(" · ")
        rv.setTextViewText(R.id.who, who)
        // Some launchers ignore fonts in widget layouts: the title is drawn as an image in the chosen font (not for the system font).
        WidgetTextImage.apply(context, rv, R.id.who, R.id.who_img, listOf(WidgetTextImage.Part(who, 14f, t.text)), maxWidthDp = TITLE_WIDTH_DP, shadow = false)
        rv.removeAllViews(R.id.body)

        if (rec == null) {
            rv.setViewVisibility(R.id.body, View.GONE)
            rv.setViewVisibility(R.id.ready_row, View.GONE)
            rv.setViewVisibility(R.id.footer, View.GONE)
            rv.setViewVisibility(R.id.empty, View.VISIBLE)
            rv.setTextViewText(R.id.empty, ctx.getString(R.string.road_widget_empty))
            rv.setOnClickPendingIntent(R.id.panel, syncIntent(context))
            return rv
        }
        rv.setOnClickPendingIntent(R.id.panel, openAppIntent(context))
        val locale = ctx.resources.configuration.locales[0]
        val use24h = android.text.format.DateFormat.is24HourFormat(context)

        rv.setViewVisibility(R.id.ready_row, View.VISIBLE)
        rv.setTextViewText(R.id.ready, NextUpgradesText.ready(ctx, rec, now, zone, locale))
        val soon = if (wide) NextUpgradesText.soonCost(rec, lab) else emptyList()
        if (soon.isNotEmpty()) {
            rv.setViewVisibility(R.id.soon_label, View.VISIBLE)
            rv.setTextViewText(R.id.soon_label, ctx.getString(R.string.next_soon_short))
            rv.setTextColor(R.id.soon_label, t.sub)
            soon.take(SOON_SLOTS.size).forEachIndexed { i, (resource, cost) ->
                val (icon, text) = SOON_SLOTS[i]
                rv.setImageViewResource(icon, resourceIcon(resource))
                rv.setViewVisibility(icon, View.VISIBLE)
                rv.setTextViewText(text, compact(cost))
                rv.setTextColor(text, t.sub)
                rv.setViewVisibility(text, View.VISIBLE)
            }
        }

        val names = Names.get(context)
        // A reminder while a hero is on a break, so it is not forgotten.
        val breaksLine = NextUpgradesText.breaks(ctx, heroBreaks, names)
        // The event goblins, a line each, so the two rows keep their place.
        val goblinLines = listOf(
            R.id.goblin_builder to NextUpgradesText.goblinBuilderLine(ctx, rec, names, now, zone, locale, use24h),
            R.id.goblin_researcher to NextUpgradesText.goblinResearcherLine(ctx, lab, names, now, zone, locale, use24h),
        )
        breaksLine?.let {
            rv.setViewVisibility(R.id.breaks, View.VISIBLE)
            rv.setTextViewText(R.id.breaks, it)
        }
        val apprenticeLine = NextUpgradesText.apprenticeLine(ctx, apprentice, rec, names, now, zone, locale, use24h)
        // In a low widget the least important text goes first, so nothing is cut in half: the reasons, then the shares.
        val rows = if (lab != null) 2 else 1
        val lines = goblinLines.count { it.second != null } + listOfNotNull(breaksLine, apprenticeLine).size
        val room = if (height <= 0) Int.MAX_VALUE else height - FRAME_DP - lines * LINE_DP
        val showReasons = room >= rows * ROW_DP + LINE_DP
        val showFooter = room >= rows * SHORT_ROW_DP + LINE_DP
        // Two rows: the next builder upgrade and the next research. The Upgrades tab (a tap away) has the longer lists.
        rv.setViewVisibility(R.id.empty, View.GONE)
        rv.setViewVisibility(R.id.body, View.VISIBLE)
        val icons = WidgetIcons.get(context)
        val iconPx = (28 * context.resources.displayMetrics.density).toInt() * 2
        fun row(
            itemId: Int?, level: Int?, title: String, detailText: String, bedtime: Boolean, reason: String,
            cost: Long = 0, resource: Int = 0,
        ) {
            val r = RemoteViews(context.packageName, WidgetFonts.layout(R.layout.widget_next_row))
            r.setInt(R.id.row, "setBackgroundResource", t.rowSlot)
            r.setTextViewText(R.id.title, title)
            r.setTextColor(R.id.title, t.text)
            // The price sits right of the title ("4.2M" and its resource), so the title gives up that much room.
            if (cost > 0) {
                r.setImageViewResource(R.id.cost_icon, resourceIcon(resource))
                r.setViewVisibility(R.id.cost_icon, View.VISIBLE)
                r.setTextViewText(R.id.cost, compact(cost))
                r.setTextColor(R.id.cost, t.sub)
                r.setViewVisibility(R.id.cost, View.VISIBLE)
            }
            val titleWidth = if (cost > 0) PICK_WIDTH_DP - COST_WIDTH_DP else PICK_WIDTH_DP
            WidgetTextImage.apply(context, r, R.id.title, R.id.title_img, listOf(WidgetTextImage.Part(title, 13f, t.text)), maxWidthDp = titleWidth, shadow = false)
            val detail = SpannableStringBuilder(detailText)
            if (bedtime) {
                // A red "!" when it ends in bedtime.
                val at = detail.length
                detail.append(" !")
                detail.setSpan(ForegroundColorSpan(t.error), at, detail.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                detail.setSpan(StyleSpan(android.graphics.Typeface.BOLD), at, detail.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            r.setTextViewText(R.id.detail, detail)
            r.setTextColor(R.id.detail, t.sub)
            r.setTextViewText(R.id.reason, reason)
            r.setViewVisibility(R.id.reason, if (showReasons) View.VISIBLE else View.GONE)
            r.setTextColor(R.id.reason, t.sub)
            val bmp = itemId?.let { icons.bitmapForLevel(it, level, iconPx) }
            if (bmp != null) r.setImageViewBitmap(R.id.icon, bmp) else r.setViewVisibility(R.id.icon, View.GONE)
            rv.addView(R.id.body, r)
        }
        val pick = rec.picks.firstOrNull()
        if (pick != null) {
            row(pick.itemId, pick.toLevel, NextUpgradesText.title(ctx, names, pick), NextUpgradesText.detail(ctx, pick, now, zone, locale, use24h),
                pick.finishesInBedtime, NextUpgradesText.reason(ctx, pick, rec, names), cost = pick.cost, resource = pick.resource)
        } else {
            row(null, null, ctx.getString(R.string.next_nothing), "", false, "")
        }
        if (lab != null) {
            val research = lab.picks.firstOrNull()
            when {
                research != null -> row(
                    research.itemId, research.toLevel, NextUpgradesText.labTitle(ctx, names, research),
                    NextUpgradesText.labDetail(ctx, research, now, zone, locale, use24h), research.finishesInBedtime,
                    NextUpgradesText.labReason(ctx, research, lab, rec, names),
                    cost = research.cost, resource = research.resource,
                )
                else -> row(GameIds.LABORATORY, null, ctx.getString(R.string.lab_done_title), ctx.getString(R.string.lab_done_detail), false, "")
            }
        }

        // Track shares: heroes together (by upgrade time), then the groups still short of their target at this Town Hall.
        // One line: finished groups drop out and the text shrinks to fit (down to 7sp) before it is cut.
        val parts = mutableListOf<String>()
        val heroes = rec.tracks.filter { it.id.type == TrackType.HERO && it.total > 0 }
        if (heroes.isNotEmpty()) {
            val total = heroes.sumOf { it.total }.toDouble()
            parts += "${ctx.getString(R.string.next_track_heroes)} ${(heroes.sumOf { it.done * it.total } / total * 100).toInt()}%"
        }
        val short = mapOf(
            TrackType.OFFENSE to R.string.next_track_offense,
            TrackType.KEY_DEFENSES to R.string.next_track_key_short,
            TrackType.DEFENSES to R.string.next_track_defenses_short,
            TrackType.STORAGES to R.string.next_track_storages,
            TrackType.FILLER to R.string.next_track_filler_short,
        )
        for ((type, label) in short) {
            val s = rec.tracks.firstOrNull { it.id.type == type && it.total > 0 && it.leftToTarget > 0 } ?: continue
            parts += "${ctx.getString(label)} ${(s.done * 100).toInt()}%"
        }
        for ((id, line) in goblinLines) {
            if (line == null) continue
            rv.setViewVisibility(id, View.VISIBLE)
            rv.setTextViewText(id, line)
        }
        apprenticeLine?.let {
            rv.setViewVisibility(R.id.apprentice, View.VISIBLE)
            rv.setTextViewText(R.id.apprentice, it)
        }
        rv.setViewVisibility(R.id.footer, if (parts.isEmpty() || !showFooter) View.GONE else View.VISIBLE)
        rv.setTextViewText(R.id.footer, parts.joinToString(" · "))
        return rv
    }

    /** Opens the app on the Upgrades tab. */
    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, com.killersparrow1.clashtrackers.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(com.killersparrow1.clashtrackers.MainActivity.EXTRA_OPEN_TAB, com.killersparrow1.clashtrackers.MainActivity.TAB_UPGRADES)
        return PendingIntent.getActivity(context, 13, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun syncIntent(context: Context): PendingIntent {
        val intent = Intent(context, com.killersparrow1.clashtrackers.sync.SyncActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(com.killersparrow1.clashtrackers.sync.SyncActivity.EXTRA_WIDGET_TAP, true)
        return PendingIntent.getActivity(context, 14, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
