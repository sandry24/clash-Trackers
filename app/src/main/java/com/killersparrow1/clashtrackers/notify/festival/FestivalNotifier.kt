package com.killersparrow1.clashtrackers.notify.festival

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.killersparrow1.clashtrackers.MainActivity
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.core.festival.Planned
import com.killersparrow1.clashtrackers.notify.Notifier

object FestivalNotifier {
    const val CHANNEL = "festival_wishes"
    const val CHANNEL_SILENT = "festival_wishes_silent"

    private fun ensureChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.festival_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }
        if (nm.getNotificationChannel(CHANNEL_SILENT) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_SILENT, c.getString(R.string.festival_channel_silent), NotificationManager.IMPORTANCE_LOW)
                    .apply { setSound(null, null); enableVibration(false) },
            )
        }
    }

    /** Posts the notification (the name is read now, not when the job was scheduled). Returns false when it could not be shown. */
    fun post(c: Context, p: Planned, username: String?, silent: Boolean, text: String? = null, style: com.killersparrow1.clashtrackers.core.festival.WishStyle? = null): Boolean {
        if (!Notifier.allowed(c)) return false
        ensureChannels(c)
        val open = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val body = com.killersparrow1.clashtrackers.core.festival.FestivalPlanner.body(p, username, text)
        val nid = "festival_${p.winner.key}".hashCode()
        val posted = System.currentTimeMillis()
        val builder = NotificationCompat.Builder(c, if (silent) CHANNEL_SILENT else CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(com.killersparrow1.clashtrackers.core.festival.FestivalPlanner.title(p, username))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, c.getString(R.string.notif_action_open), Notifier.openIntent(c))
            .setDeleteIntent(FestivalActionReceiver.intent(c, FestivalActionReceiver.ACTION_DISMISSED, nid, style, posted))
        val n = builder.build()
        return try {
            NotificationManagerCompat.from(c).notify(nid, n); true
        } catch (_: SecurityException) { false }
    }
}
