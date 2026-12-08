package com.killersparrow1.clashtrackers.notify.festival

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.killersparrow1.clashtrackers.core.festival.FestivalExpander
import com.killersparrow1.clashtrackers.core.festival.FestivalPlanner
import com.killersparrow1.clashtrackers.core.festival.Occurrence
import com.killersparrow1.clashtrackers.core.festival.Planned
import com.killersparrow1.clashtrackers.data.StateRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Sends one festival notification, then re-plans. Everything is checked again here: switches, dedup, how late it runs. */
class FestivalWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        val store = FestivalStore(c)
        runCatching { send(c, store) }
        // Plan the next ones whatever happened above (a skipped or failed send must not stop later festivals).
        runCatching { FestivalScheduler.reschedule(c) }
        return Result.success()
    }

    private suspend fun send(c: Context, store: FestivalStore) {
        val id = inputData.getString(FestivalScheduler.KEY_ID) ?: return
        val date = inputData.getString(FestivalScheduler.KEY_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        val sendAt = inputData.getLong(FestivalScheduler.KEY_SEND_AT, 0L)
        val prefs = store.prefs()
        if (!prefs.master || store.stopped()) return
        // WorkManager can run late (Doze, battery saver); a wish that is half a day late is no longer a wish for today.
        if (sendAt > 0 && System.currentTimeMillis() - sendAt > TimeUnit.HOURS.toMillis(12)) return
        val catalog = FestivalCatalogLoader.load(c)
        val winner = catalog.festivals.firstOrNull { it.id == id }?.takeIf { it.enabled && prefs.allows(it.category) }?.let { Occurrence(it, date) } ?: return
        val notified = store.notified()
        if (winner.key in notified) return
        val also = (inputData.getStringArray(FestivalScheduler.KEY_ALSO) ?: emptyArray()).mapNotNull { s ->
            val (oid, od) = s.split("|").takeIf { it.size == 2 } ?: return@mapNotNull null
            val f = catalog.festivals.firstOrNull { it.id == oid }?.takeIf { it.enabled && prefs.allows(it.category) } ?: return@mapNotNull null
            Occurrence(f, runCatching { LocalDate.parse(od) }.getOrNull() ?: return@mapNotNull null).takeIf { it.key !in notified }
        }
        val planned = Planned(winner, also, Instant.ofEpochMilli(if (sendAt > 0) sendAt else System.currentTimeMillis()).atZone(ZoneId.systemDefault()))
        val name = StateRepository(c).currentSettings().displayName // read now, not when the job was scheduled
        val wish = FestivalWishes.compose(c, store, winner.festival, winner.date, name)
        if (FestivalNotifier.post(c, planned, name, prefs.silent, wish.text, wish.style)) {
            store.markNotified(planned.keys)
            if (wish.ruleId != null && wish.style != null) store.recordWish(wish.ruleId, wish.style)
            if (wish.style == com.killersparrow1.clashtrackers.core.festival.WishStyle.RAGEBAIT) WishProfileStore(c).ragebaitSent(System.currentTimeMillis())
        }
    }
}
