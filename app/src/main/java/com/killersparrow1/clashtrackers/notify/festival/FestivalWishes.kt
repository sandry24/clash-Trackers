package com.killersparrow1.clashtrackers.notify.festival

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat
import com.killersparrow1.clashtrackers.core.festival.BehaviorModel
import com.killersparrow1.clashtrackers.core.festival.Composed
import com.killersparrow1.clashtrackers.core.festival.Festival
import com.killersparrow1.clashtrackers.core.festival.FestivalPersonalizer
import com.killersparrow1.clashtrackers.core.festival.FestivalCategory
import com.killersparrow1.clashtrackers.core.festival.GateResult
import com.killersparrow1.clashtrackers.core.festival.RagebaitGate
import com.killersparrow1.clashtrackers.core.festival.RagebaitInput
import com.killersparrow1.clashtrackers.core.festival.StyleBandit
import com.killersparrow1.clashtrackers.core.festival.WishStyle
import java.time.LocalDate

/** Picks the text of one wish from the imported village (or the plain template when there is none), avoiding recent lines. */
object FestivalWishes {
    /** The ragebait gate for [f] right now, with every failed test named. */
    suspend fun gate(c: Context, store: FestivalStore, f: Festival, now: Long = System.currentTimeMillis()): GateResult {
        val prof = WishProfileStore(c)
        var opted = prof.optedIn()
        if (opted && RagebaitGate.optInLapsed(now, store.lastOpenAt())) { prof.setOptedIn(false); opted = false }
        val p = prof.profile()
        return RagebaitGate.evaluate(
            RagebaitInput(
                optedIn = opted, categoryFun = f.category == FestivalCategory.FUN, festivalId = f.id,
                hasTemplate = f.personalization?.rules?.any { WishStyle.RAGEBAIT in it.messages } == true,
                now = now, lastSentAt = prof.lastRagebaitAt(), blockedUntil = prof.blockedUntil(), lastChurnSignalAt = prof.lastChurnSignalAt(),
                personalityKnown = p.personalityKnown, agreeableness = p.agreeableness, neuroticism = p.neuroticism,
            ),
        )
    }

    suspend fun compose(c: Context, store: FestivalStore, f: Festival, date: LocalDate, username: String?, forceStyle: WishStyle? = null): Composed {
        val snapshot = runCatching { VillageSnapshotFactory.current(c) }.getOrNull()
        val prof = WishProfileStore(c)
        runCatching { prof.observe(System.currentTimeMillis(), snapshot, snapshot?.activeByCategory.orEmpty(), store.lastOpenAt(), countSession = false) }
        val behavior = runCatching { prof.behavior() }.getOrDefault(com.killersparrow1.clashtrackers.core.festival.UserBehaviorProfile())
        val stats = store.styleStats()
        val last = store.lastStyle()
        // The ragebait gate runs first: a style that fails it is not a candidate at all, so UCB1 never sees it.
        val ragebait = runCatching { gate(c, store, f).passed }.getOrDefault(false)
        val allowed = when {
            forceStyle != null -> listOf(forceStyle)
            ragebait -> WishStyle.EVERYDAY + WishStyle.RAGEBAIT
            else -> WishStyle.EVERYDAY
        }
        return runCatching {
            FestivalPersonalizer.compose(
                f, date, snapshot, username, allowed = allowed, recentRules = store.recentRules(), lastStyle = last, behavior = behavior,
                choose = { pool -> StyleBandit.choose(pool, stats, last, c = BehaviorModel.exploration(behavior.engagement)) },
            )
        }.getOrElse { Composed(FestivalPersonalizer.plain(f, date, username), null, null) }
    }

    /** The app came to the front: note the session, refresh the behaviour profile and schedule the check-in on a first run or new version. */
    suspend fun onAppOpened(c: Context) {
        val now = System.currentTimeMillis()
        val store = FestivalStore(c)
        val last = store.lastOpenAt()
        val snapshot = runCatching { VillageSnapshotFactory.current(c) }.getOrNull()
        val prof = WishProfileStore(c)
        runCatching { prof.observe(now, snapshot, snapshot?.activeByCategory.orEmpty(), last, countSession = true) }
        store.touchOpened(now)
        prof.ensureScheduled(versionCode(c), now)
    }

    fun versionCode(c: Context): Long = runCatching { PackageInfoCompat.getLongVersionCode(c.packageManager.getPackageInfo(c.packageName, 0)) }.getOrDefault(0L)
}
