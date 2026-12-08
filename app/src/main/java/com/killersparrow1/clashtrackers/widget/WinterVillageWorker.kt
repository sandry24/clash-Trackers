package com.killersparrow1.clashtrackers.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.killersparrow1.clashtrackers.core.WinterVillage
import com.killersparrow1.clashtrackers.sync.SyncRunner
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Redraws the widgets the moment the Winter Village window closes, so they go back to their old theme at 27 Dec 00:00. */
class WinterVillageWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { SyncRunner.refreshWidgets(applicationContext, "winter") }
        return Result.success()
    }

    companion object {
        private const val NAME = "winter_village_end"

        fun schedule(c: Context, now: ZonedDateTime = ZonedDateTime.now()) {
            val wm = WorkManager.getInstance(c.applicationContext)
            val end = WinterVillage.closesAt(now)
            if (end == null) { wm.cancelUniqueWork(NAME); return }
            val delay = Duration.between(now.toInstant(), end.toInstant()).toMillis().coerceAtLeast(0) + 1_000
            wm.enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<WinterVillageWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build())
        }
    }
}
