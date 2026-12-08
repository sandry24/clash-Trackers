package com.killersparrow1.clashtrackers.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.killersparrow1.clashtrackers.MainActivity
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.core.GameIds
import com.killersparrow1.clashtrackers.core.VillageExport
import com.killersparrow1.clashtrackers.widget.WidgetAlarm

/**
 * "Your Builder's Apprentice / Lab Assistant is ready" alerts. The ready time is the export time plus the helper's
 * cooldown. After each sync the upcoming times of every account are stored and one alarm is kept for the next one.
 * Each helper has its own channel so it can have its own sound: put `helper_apprentice` / `helper_lab_assistant`
 * (.ogg, .mp3 or .wav) in res/raw and the channel uses it, otherwise the default notification sound plays.
 */
object HelperAlerts {
    private const val PREFS = "helper_alerts"
    private const val ACTION = "com.killersparrow1.clashtrackers.HELPER_ALERT"

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(c: Context) = p(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, on: Boolean) { p(c).edit().putBoolean("enabled", on).apply(); schedule(c) }

    /** One upcoming ready time. [key] makes it fire once per cooldown. */
    data class Entry(val tag: String, val helperId: Int, val readyAt: Long, val account: String) {
        val key get() = "$tag|$helperId|$readyAt"
        fun encode() = "$tag|$helperId|$readyAt|$account"
        companion object {
            fun decode(s: String): Entry? {
                val f = s.split("|", limit = 4)
                if (f.size < 4) return null
                return Entry(f[0], f[1].toIntOrNull() ?: return null, f[2].toLongOrNull() ?: return null, f[3])
            }
        }
    }

    /** Ready times of the two helpers that have a cooldown, if still in the future at [now]. */
    fun upcoming(export: VillageExport?, tag: String, account: String, now: Long): List<Entry> {
        val e = export ?: return emptyList()
        return listOf(GameIds.HELPER_BUILDERS_APPRENTICE, GameIds.HELPER_LAB_ASSISTANT).mapNotNull { id ->
            val h = e.helper(id) ?: return@mapNotNull null
            val at = e.timestamp + h.cooldown
            if (h.cooldown > 0 && at > now) Entry(tag, id, at, account) else null
        }
    }

    private fun stored(c: Context): List<Entry> = (p(c).getStringSet("entries", emptySet()) ?: emptySet()).mapNotNull(Entry::decode)
    private fun fired(c: Context): Set<String> = p(c).getStringSet("fired", emptySet()) ?: emptySet()

    /** Replaces the stored times with those from the latest sync of every account, then sets the alarm. */
    fun plan(c: Context, entries: List<Entry>) {
        p(c).edit().putStringSet("entries", entries.map { it.encode() }.toSet()).apply()
        schedule(c)
    }

    private fun pending(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, 32, Intent(c, HelperAlertReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun schedule(c: Context) {
        val ctx = c.applicationContext
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(ctx)
        val now = System.currentTimeMillis() / 1000
        val next = if (!enabled(ctx)) null
        else stored(ctx).filter { it.key !in fired(ctx) }.map { it.readyAt }.filter { it > now }.minOrNull()
        if (next == null) { am.cancel(pi); return }
        val atMs = next * 1000
        try {
            if (WidgetAlarm.canScheduleExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
        }
    }

    /** Shows the helpers that are ready, remembers them, and sets the next alarm. */
    fun fire(c: Context) {
        val ctx = c.applicationContext
        val now = System.currentTimeMillis() / 1000
        val due = if (!enabled(ctx)) emptyList() else stored(ctx).filter { it.readyAt <= now && it.key !in fired(ctx) }
        if (due.isNotEmpty()) {
            val multi = stored(ctx).map { it.tag }.distinct().size > 1
            if (Notifier.allowed(ctx)) due.forEach { post(ctx, it, multi) }
            val keep = (fired(ctx) + due.map { it.key }).toList().takeLast(40).toSet()
            p(ctx).edit().putStringSet("fired", keep).apply()
        }
        schedule(ctx)
    }

    private fun channelFor(c: Context, helperId: Int): String {
        val apprentice = helperId == GameIds.HELPER_BUILDERS_APPRENTICE
        val id = if (apprentice) "helper_apprentice_v1" else "helper_lab_assistant_v1"
        val nm = c.getSystemService(NotificationManager::class.java) ?: return id
        if (nm.getNotificationChannel(id) == null) {
            val lctx = com.killersparrow1.clashtrackers.locale.LanguageManager.wrap(c)
            val ch = NotificationChannel(
                id,
                lctx.getString(if (apprentice) R.string.helper_apprentice else R.string.helper_lab_assistant),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = lctx.getString(R.string.helper_channel_desc) }
            val raw = c.resources.getIdentifier(if (apprentice) "helper_apprentice" else "helper_lab_assistant", "raw", c.packageName)
            if (raw != 0) {
                val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                ch.setSound(Uri.parse("android.resource://${c.packageName}/$raw"), attrs)
            }
            nm.createNotificationChannel(ch)
        }
        return id
    }

    private fun post(c: Context, e: Entry, multi: Boolean) {
        val apprentice = e.helperId == GameIds.HELPER_BUILDERS_APPRENTICE
        val name = c.getString(if (apprentice) R.string.helper_apprentice else R.string.helper_lab_assistant)
        val title = c.getString(R.string.helper_alert_ready, name)
        val open = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(c, channelFor(c, e.helperId))
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(title)
            .setContentText(if (multi && e.account.isNotBlank()) e.account else c.getString(R.string.helper_alert_tap))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try { NotificationManagerCompat.from(c).notify(("helper" + e.key).hashCode(), n) } catch (_: SecurityException) { }
    }
}
