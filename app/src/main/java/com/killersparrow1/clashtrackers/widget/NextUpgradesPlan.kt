package com.killersparrow1.clashtrackers.widget

import android.content.Context
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.core.AppSettings
import com.killersparrow1.clashtrackers.core.ApprenticeMode
import com.killersparrow1.clashtrackers.core.ApprenticePlanner
import com.killersparrow1.clashtrackers.core.ApprenticeSlot
import com.killersparrow1.clashtrackers.core.ApprenticeStatus
import com.killersparrow1.clashtrackers.core.FinishLabel
import com.killersparrow1.clashtrackers.core.GameIds
import com.killersparrow1.clashtrackers.core.HelperLinks
import com.killersparrow1.clashtrackers.core.Job
import com.killersparrow1.clashtrackers.core.JobCategory
import com.killersparrow1.clashtrackers.core.LabPick
import com.killersparrow1.clashtrackers.core.LabPlan
import com.killersparrow1.clashtrackers.core.LabPlanner
import com.killersparrow1.clashtrackers.core.NameMap
import com.killersparrow1.clashtrackers.core.PickPriority
import com.killersparrow1.clashtrackers.core.Recommendation
import com.killersparrow1.clashtrackers.core.TimerEngine
import com.killersparrow1.clashtrackers.core.TrackId
import com.killersparrow1.clashtrackers.core.TrackType
import com.killersparrow1.clashtrackers.core.UpgradePick
import com.killersparrow1.clashtrackers.core.UpgradeRecommender
import com.killersparrow1.clashtrackers.data.MaxDataStore
import com.killersparrow1.clashtrackers.data.StateRepository
import com.killersparrow1.clashtrackers.sync.ApprenticePlanStore
import com.killersparrow1.clashtrackers.sync.GoldPassStore
import com.killersparrow1.clashtrackers.sync.LabListStore
import com.killersparrow1.clashtrackers.sync.PlanConfigStore
import com.killersparrow1.clashtrackers.sync.SleepStore
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The upgrade plan for one village, shared by the Next upgrades widget and the Upgrades tab so both always show the
 * same picks: the account's timers, Gold Pass, bedtime, the Apprentice plan and the Upgrades tab's settings, plus the
 * lab plan from the Upgrades tab's priority list. The event Goblin Builder and Goblin Researcher get their own pick when
 * they are switched on there.
 */
object NextUpgradesPlan {
    /** [heroBreaks]: heroes on a break in the Upgrades tab (shown as a reminder). [lab]: the lab plan. */
    data class Result(val rec: Recommendation?, val apprentice: ApprenticeStatus?, val heroBreaks: Set<Int> = emptySet(), val lab: LabPlan? = null)

    /**
     * The first [count] builder picks and [labCount] lab picks for [tag]. Also remembers which upgrade the Apprentice
     * is meant for.
     */
    suspend fun compute(context: Context, repo: StateRepository, tag: String, now: Long, count: Int = 3, labCount: Int = 5): Result {
        val app = context.applicationContext
        val state = repo.getAccountState(tag)
        val export = state.export ?: return Result(null, null)
        val acct = repo.getAccountSettings(tag)
        val builders = AppSettings(totalBuildersOverride = acct.totalBuildersOverride).totalBuilders(export)
        val engine = TimerEngine(acct.boosts)
        val data = MaxDataStore.get(app)
        val config = PlanConfigStore.get(app)
        val goldPass = GoldPassStore.reduction(app, tag)
        fun finishWith(links: HelperLinks): (Job) -> Long =
            { engine.finishTime(it, export, links, state.boosts, state.activeBoosts.modifiers, state.eventSettings.events) }
        // Where the Apprentice is, or the upgrade he is meant for (remembered until he is assigned).
        val idle = (builders - export.regularBuilderJobs.count { finishWith(state.links)(it) > now }).coerceAtLeast(0)
        val saving = engine.settings.apprenticeSavingSecOverride
            ?: ((export.helper(GameIds.HELPER_BUILDERS_APPRENTICE)?.level ?: 0) * 3600L)
        val hero = UpgradeRecommender.apprenticeHero(
            data, export, builders, now, finishWith(state.links), saving, engine.settings.helperPeriodSec, goldPass, config,
        )
        val (status, memory) = ApprenticePlanner.resolve(
            export, state.links.apprenticeJobKey, ApprenticePlanStore.get(app, tag), now, finishWith(state.links), idle,
            engine.settings.apprenticeSavingSecOverride, hero,
        )
        // The upgrade meant for him gets his sessions from when he is ready, like an assigned one.
        val links = status?.job?.let { state.links.copy(apprenticeJobKey = it.key) } ?: state.links
        val jobFinish = finishWith(links)
        val slot = status?.let { st -> ApprenticeSlot(st.job?.let(jobFinish), st.savingSec, st.readyAt, engine.settings.helperPeriodSec) }
        val rec = UpgradeRecommender.compute(
            data, export, builders, now, jobFinish,
            goldPass = goldPass, sleep = SleepStore.get(app), zone = ZoneId.systemDefault(), count = count, apprentice = slot, config = config,
            goblinAt = if (config.goblinBuilder) export.builderJobs.filter { it.isGoblin }.maxOfOrNull(jobFinish)?.coerceAtLeast(now) ?: now else null,
        )
        ApprenticePlanStore.set(app, tag, ApprenticePlanner.remember(memory, rec?.picks?.firstOrNull { it.withApprentice }, export.builderJobs))
        // The lab: free after the research running now (with the Lab Assistant on it) and the Laboratory's own upgrade.
        val labFinish = { job: Job -> if (job.category == JobCategory.LAB) finishWith(state.links)(job) else jobFinish(job) }
        val labFree = LabPlanner.labFreeAt(export, now, labFinish)
        val assistantSaving = engine.settings.labAssistantSavingSecOverride
            ?: ((export.helper(GameIds.HELPER_LAB_ASSISTANT)?.level ?: 0) * 3600L)
        val assistant = export.nextHelperActivation?.takeIf { assistantSaving > 0 }
            ?.let { ApprenticeSlot(null, assistantSaving, it, engine.settings.helperPeriodSec) }
        val lab = runCatching {
            LabPlanner.compute(
                data, export, LabListStore.get(app), now, labFree, goldPass, assistant, SleepStore.get(app), ZoneId.systemDefault(),
                count = labCount, awakeSwitch = config.awakeSwitch,
                goblinAt = if (config.goblinResearcher) LabPlanner.goblinFreeAt(export, now, labFinish) else null, finish = labFinish,
            )
        }.getOrNull()
        return Result(rec, status, config.heroBreaks, lab)
    }
}

/** The words the widget and the Upgrades tab use for the plan. [ctx] should be wrapped in the app's language. */
internal object NextUpgradesText {
    class Units(val d: String, val h: String, val m: String) {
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

    fun units(ctx: Context) = Units(ctx.getString(R.string.time_day_short), ctx.getString(R.string.time_hour_short), ctx.getString(R.string.time_minute_short))

    /** "TH-ready ~Tue 19 Jan · 44 d", or "Ready for Town Hall 13" once every track is at its target. */
    fun ready(ctx: Context, rec: Recommendation, now: Long, zone: ZoneId, locale: Locale): String =
        if (rec.ready) ctx.getString(R.string.next_ready_now, rec.townHall + 1)
        else ctx.getString(
            R.string.next_ready_at,
            DateTimeFormatter.ofPattern("EEE d MMM", locale).format(Instant.ofEpochSecond(rec.thReadyAt).atZone(zone)),
            "${(rec.thReadyAt - now + 43_200) / 86_400} ${units(ctx).d}",
        )

    /** "1 hero on a break: Archer Queen", or null when no hero is on a break. */
    fun breaks(ctx: Context, heroes: Set<Int>, names: NameMap): String? {
        if (heroes.isEmpty()) return null
        return ctx.resources.getQuantityString(R.plurals.next_heroes_on_break, heroes.size, heroes.size, heroes.sorted().joinToString(", ") { names.name(it) })
    }

    fun title(ctx: Context, names: NameMap, pick: UpgradePick): String {
        val itemName = names.name(pick.itemId)
        return if (pick.fromLevel == 0) ctx.getString(R.string.next_pick_new, itemName)
        else ctx.getString(R.string.next_pick_title, itemName, pick.fromLevel, pick.toLevel)
    }

    /** A clock time, with the weekday when it is not today. */
    fun clock(at: Long, now: Long, zone: ZoneId, locale: Locale, use24h: Boolean): String =
        FinishLabel.text(at, now, zone, locale, use24h)

    /** "20h 24m · Apprentice · starts Sun 9:29 PM · ends Mon 11:53 AM" (the bedtime "!" is added by the caller). */
    fun detail(ctx: Context, pick: UpgradePick, now: Long, zone: ZoneId, locale: Locale, use24h: Boolean): String {
        val u = units(ctx)
        val length = if (pick.withApprentice) "${u.format(pick.seconds)} · ${ctx.getString(R.string.next_pick_apprentice)}" else u.format(pick.seconds)
        return timing(ctx, length, pick.startAt, pick.finishAt, now, zone, locale, use24h)
    }

    private fun timing(ctx: Context, length: String, startAt: Long, finishAt: Long, now: Long, zone: ZoneId, locale: Locale, use24h: Boolean): String {
        val ends = clock(finishAt, now, zone, locale, use24h)
        return if (startAt > now + 60) ctx.getString(R.string.next_pick_starts, length, clock(startAt, now, zone, locale, use24h), ends)
        else ctx.getString(R.string.next_pick_ends, length, ends)
    }

    /** "Witch 4 → 5". */
    fun labTitle(ctx: Context, names: NameMap, pick: LabPick): String =
        ctx.getString(R.string.next_pick_title, names.name(pick.itemId), pick.fromLevel, pick.toLevel)

    /** "4d · starts Thu 14:10 · ends Mon 9:00" (the bedtime "!" is added by the caller). */
    fun labDetail(ctx: Context, pick: LabPick, now: Long, zone: ZoneId, locale: Locale, use24h: Boolean): String =
        timing(ctx, units(ctx).format(pick.seconds), pick.startAt, pick.finishAt, now, zone, locale, use24h)

    /**
     * Why a research was moved up (it ends while you're awake and the one above would not), else how much of the list is
     * done by the TH-ready date: "Lab · 14 of 28 done by TH-ready".
     */
    fun labReason(ctx: Context, pick: LabPick, plan: LabPlan, rec: Recommendation, names: NameMap): String {
        pick.awakeInsteadOf?.let { return ctx.getString(R.string.lab_reason_awake, names.name(it)) }
        return when {
            plan.rows.none { it.placed } -> ctx.getString(R.string.lab_reason_no_order)
            rec.ready -> ctx.getString(R.string.lab_reason_next)
            else -> ctx.getString(R.string.lab_reason_by_ready, plan.doneBy(rec.thReadyAt), plan.left.size)
        }
    }

    /** "Goblin Builder: X-Bow 5 → 6 · 4d · ends Tue 13:00", or null when he is switched off or has nothing to do. */
    fun goblinBuilderLine(ctx: Context, rec: Recommendation, names: NameMap, now: Long, zone: ZoneId, locale: Locale, use24h: Boolean): String? =
        rec.goblin?.let { ctx.getString(R.string.goblin_line, ctx.getString(R.string.goblin_builder), title(ctx, names, it), detail(ctx, it, now, zone, locale, use24h)) }

    /** The same for the Goblin Researcher. */
    fun goblinResearcherLine(ctx: Context, lab: LabPlan?, names: NameMap, now: Long, zone: ZoneId, locale: Locale, use24h: Boolean): String? =
        lab?.goblin?.let { ctx.getString(R.string.goblin_line, ctx.getString(R.string.goblin_researcher), labTitle(ctx, names, it), labDetail(ctx, it, now, zone, locale, use24h)) }

    /**
     * The loot to have ready for the next 24 hours: builder upgrades and research that start in that time, by resource
     * (Gold, Elixir, Dark Elixir), leaving out resources that are not needed.
     */
    fun soonCost(rec: Recommendation?, lab: LabPlan?): List<Pair<Int, Long>> {
        val total = mutableMapOf<Int, Long>()
        rec?.soonCost?.forEach { (r, c) -> total.merge(r, c, Long::plus) }
        lab?.soonCost?.forEach { (r, c) -> total.merge(r, c, Long::plus) }
        return total.filterValues { it > 0 }.toSortedMap().toList()
    }

    /** "Mon 2 Feb". */
    fun labDate(at: Long, zone: ZoneId, locale: Locale): String =
        DateTimeFormatter.ofPattern("EEE d MMM", locale).format(Instant.ofEpochSecond(at).atZone(zone))

    /** "2 Feb", for the lab list's short lines. */
    fun shortDate(at: Long, zone: ZoneId, locale: Locale): String =
        DateTimeFormatter.ofPattern("d MMM", locale).format(Instant.ofEpochSecond(at).atZone(zone))

    fun reason(ctx: Context, pick: UpgradePick, rec: Recommendation, names: NameMap): String {
        val r = pick.reason
        r.awakeInsteadOf?.let { return ctx.getString(R.string.next_reason_awake, trackLabel(ctx, it, names)) }
        r.catchUpBest?.let { return ctx.getString(R.string.next_reason_catchup, names.name(pick.itemId), it) }
        if (r.priority == PickPriority.LAB) return ctx.getString(R.string.next_reason_lab)
        if (r.priority == PickPriority.HERO_HALL) return ctx.getString(R.string.next_reason_hero_hall)
        if (r.priority == PickPriority.NEW_BUILDING) return ctx.getString(R.string.next_reason_new_building)
        if (r.priority == PickPriority.OFFENSE) {
            val offense = rec.tracks.firstOrNull { it.id == r.track }
            return ctx.getString(R.string.next_reason_offense, ((offense?.done ?: 0.0) * 100).toInt())
        }
        if (r.filler) return ctx.getString(R.string.next_reason_filler)
        if (r.critical) return ctx.getString(R.string.next_reason_critical)
        val label = trackLabel(ctx, r.track, names)
        val need = r.idealBuilders.roundToInt().coerceAtLeast(1)
        if (r.track.type != TrackType.HERO && need > r.activeBuilders) return ctx.getString(R.string.next_reason_need, label, need, r.activeBuilders)
        val status = rec.tracks.firstOrNull { it.id == r.track }
        return ctx.getString(R.string.next_reason_pct, label, ((status?.done ?: 0.0) * 100).toInt(), ((status?.target ?: 1.0) * 100).roundToInt())
    }

    fun trackLabel(ctx: Context, track: TrackId, names: NameMap): String = when (track.type) {
        TrackType.HERO -> track.heroId?.let { names.name(it) } ?: ctx.getString(R.string.next_track_heroes)
        TrackType.OFFENSE -> ctx.getString(R.string.next_track_offense)
        TrackType.STORAGES -> ctx.getString(R.string.next_track_storages)
        TrackType.KEY_DEFENSES -> ctx.getString(R.string.next_track_key)
        TrackType.DEFENSES -> ctx.getString(R.string.next_track_defenses)
        TrackType.OTHER -> ctx.getString(R.string.next_track_other)
        TrackType.FILLER -> ctx.getString(R.string.next_track_filler)
    }

    /**
     * Where the Apprentice is or should go: on an upgrade, or (unassigned) the upgrade meant for him and when he is ready.
     * Before that upgrade is started, it is the pick with the Apprentice badge.
     */
    fun apprenticeLine(ctx: Context, st: ApprenticeStatus?, rec: Recommendation, names: NameMap, now: Long, zone: ZoneId, locale: Locale, use24h: Boolean): String? {
        st ?: return null
        val job = st.job
        val pick = rec.picks.firstOrNull { it.withApprentice }
        val target = when {
            job != null -> ctx.getString(R.string.next_pick_title, names.name(job.dataId), job.currentLevel, job.targetLevel)
            pick != null -> title(ctx, names, pick)
            else -> ctx.getString(R.string.next_apprentice_next_upgrade)
        }
        return when (st.mode) {
            ApprenticeMode.ASSIGNED -> ctx.getString(R.string.next_apprentice_on, target, FinishLabel.text(st.jobEndsAt ?: now, now, zone, locale, use24h))
            ApprenticeMode.WAITING -> ctx.getString(R.string.next_apprentice_wait, FinishLabel.text(st.readyAt, now, zone, locale, use24h), target)
            ApprenticeMode.READY -> ctx.getString(R.string.next_apprentice_ready, target)
        }
    }
}
