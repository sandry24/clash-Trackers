package com.killersparrow1.clashtrackers.notify.festival

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.killersparrow1.clashtrackers.core.festival.CalendarRules
import com.killersparrow1.clashtrackers.core.festival.FestivalPlanner
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Keeps one WorkManager job pending per upcoming festival (within 14 days, at most 10). Called on app launch, after
 * boot, an app update, a date or time-zone change, a catalog version change and after each send. Each call replaces
 * the pending set, so removed or disabled festivals disappear.
 */
object FestivalScheduler {
    const val TAG_ALL = "festival"
    const val KEY_ID = "id"
    const val KEY_DATE = "date"
    const val KEY_ALSO = "also"
    const val KEY_SEND_AT = "sendAt"

    fun tag(id: String, year: Int) = "festival_${id}_$year"

    suspend fun reschedule(context: Context, now: ZonedDateTime = ZonedDateTime.now()) {
        val c = context.applicationContext
        val wm = WorkManager.getInstance(c)
        val store = FestivalStore(c)
        store.prune(now.toLocalDate())
        com.killersparrow1.clashtrackers.widget.WinterVillageWorker.schedule(c, now) // widgets go back to their old theme when the window closes
        wm.cancelAllWorkByTag(TAG_ALL)
        if (store.stopped()) return // "Stop these" was pressed on a wish
        val plan = FestivalPlanner.plan(
            FestivalCatalogLoader.load(c), store.prefs(), now, store.notified(), store.lastOpenAt(), CalendarRules,
        )
        for (p in plan) {
            val delay = FestivalPlanner.delay(now, p.sendAt).toMillis().coerceAtLeast(0)
            val data = Data.Builder()
                .putString(KEY_ID, p.winner.festival.id)
                .putString(KEY_DATE, p.winner.date.toString())
                .putStringArray(KEY_ALSO, p.also.map { "${it.festival.id}|${it.date}" }.toTypedArray())
                .putLong(KEY_SEND_AT, p.sendAt.toInstant().toEpochMilli())
                .build()
            val req = OneTimeWorkRequestBuilder<FestivalWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .addTag(TAG_ALL)
                .addTag(tag(p.winner.festival.id, p.winner.date.year))
                .setInputData(data)
                .build()
            wm.enqueueUniqueWork(tag(p.winner.festival.id, p.winner.date.year), ExistingWorkPolicy.REPLACE, req)
        }
    }
}
