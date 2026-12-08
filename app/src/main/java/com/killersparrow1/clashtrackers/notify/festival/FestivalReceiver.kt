package com.killersparrow1.clashtrackers.notify.festival

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Re-plans the festival wishes after a reboot, an app update, or a date / time-zone change. */
class FestivalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { FestivalScheduler.reschedule(context) } catch (_: Throwable) { } finally { pending.finish() }
        }
    }
}
