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
import com.killersparrow1.clashtrackers.sync.PlanConfigStore
import com.killersparrow1.clashtrackers.sync.SleepStore
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The upgrade plan for one village, shared by the Next upgrades widget and the Upgrades tab so both always show the
 * same picks: the account's timers, Gold Pass, bedtime, the Apprentice plan and the Upgrades tab's settings.
 */
object NextUpgradesPlan {
    /** [heroBreaks]: heroes on a break in the Upgrades tab (shown as a reminder). */
    data class Result(val rec: Recommendation?, val apprentice: ApprenticeStatus?, val heroBreaks: Set<Int> = emptySet())

    /** The first [count] picks for [tag]. Also remembers which upgrade the Apprentice is meant for. */
    suspend fun compute(context: Context, repo: StateRepository, tag: String, now: Long, count: Int = 3): Result {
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
        )
        ApprenticePlanStore.set(app, tag, ApprenticePlanner.remember(memory, rec?.picks?.firstOrNull { it.withApprentice }, export.builderJobs))
        return Result(rec, status, config.heroBreaks)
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
    fun clock(at: Long, now: Long, zone: ZoneId, locale: Locale, use24h: Boolean): String {
        val time = if (use24h) "HH:mm" else "h:mm a"
        val day = Instant.ofEpochSecond(at).atZone(zone).toLocalDate()
        val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
        return DateTimeFormatter.ofPattern(if (day == today) time else "EEE $time", locale).format(Instant.ofEpochSecond(at).atZone(zone))
    }

    /** "20h 24m · Apprentice · starts Sun 9:29 PM · ends Mon 11:53 AM" (the bedtime "!" is added by the caller). */
    fun detail(ctx: Context, pick: UpgradePick, now: Long, zone: ZoneId, locale: Locale, use24h: Boolean): String {
        val u = units(ctx)
        val length = if (pick.withApprentice) "${u.format(pick.seconds)} · ${ctx.getString(R.string.next_pick_apprentice)}" else u.format(pick.seconds)
        val ends = clock(pick.finishAt, now, zone, locale, use24h)
        return if (pick.startAt > now + 60) ctx.getString(R.string.next_pick_starts, length, clock(pick.startAt, now, zone, locale, use24h), ends)
        else ctx.getString(R.string.next_pick_ends, length, ends)
    }

    fun reason(ctx: Context, pick: UpgradePick, rec: Recommendation, names: NameMap): String {
        val r = pick.reason
        r.awakeInsteadOf?.let { return ctx.getString(R.string.next_reason_awake, trackLabel(ctx, it, names)) }
        r.catchUpBest?.let { return ctx.getString(R.string.next_reason_catchup, names.name(pick.itemId), it) }
        if (r.priority == PickPriority.LAB) return ctx.getString(R.string.next_reason_lab)
        if (r.priority == PickPriority.HERO_HALL) return ctx.getString(R.string.next_reason_hero_hall)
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
