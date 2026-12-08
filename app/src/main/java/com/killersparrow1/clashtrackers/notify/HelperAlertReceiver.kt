package com.killersparrow1.clashtrackers.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fires when a helper is ready, and re-plans after a reboot, an app update or a clock/time-zone change. */
class HelperAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { HelperAlerts.fire(context) }
    }
}
