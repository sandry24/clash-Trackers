package com.killersparrow1.clashtrackers.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.killersparrow1.clashtrackers.MainActivity
import com.killersparrow1.clashtrackers.R
import com.killersparrow1.clashtrackers.core.FinishNotice

/** "Builder free: Inferno Tower" / "Lab free" / "Pet house free". */
object Notifier {
    /** Plays on the alarm volume and breaks through Do Not Disturb (the original channel, kept for existing users). */
    const val CHANNEL_ID = "finished_v4"
    /** Plays on the notification volume and is silenced by Do Not Disturb. */
    const val CHANNEL_QUIET = "finished_v5"
    /** Clock Tower ready: its own sound, one channel per Do Not Disturb choice (a channel's sound can't change once created). */
    const val CHANNEL_CLOCK = "clocktower_v2"
    const val CHANNEL_CLOCK_QUIET = "clocktower_v2_quiet"
    private const val PREFS = "notif_prefs"
    private const val KEY_RESPECT_DND = "respect_dnd"
    private const val KEY_HOME = "alerts_home"
    private const val KEY_BUILDER_BASE = "alerts_builder_base"
    private const val OLD_CHANNEL_ID = "finished"
    /** Channels made for earlier sound files: a channel keeps the sound it was created with, so a new file needs a new id. */
    private val RETIRED = listOf("finished_v2", "finished_v3", "clocktower_v1", "clocktower_v1_quiet")
    private const val CLASH_PACKAGE = "com.supercell.clashofclans"

    /** Whether finish alerts follow Do Not Disturb (default yes, so they stay quiet overnight). */
    fun respectDnd(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_RESPECT_DND, true)

    fun setRespectDnd(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_RESPECT_DND, on).apply()
    }

    /** Finish alerts for the home village (default on) and for the Builder Base (default on), switched separately. */
    fun homeAlerts(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_HOME, true)

    fun builderBaseAlerts(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_BUILDER_BASE, true)

    fun setHomeAlerts(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_HOME, on).apply()
    }

    fun setBuilderBaseAlerts(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_BUILDER_BASE, on).apply()
    }

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.deleteNotificationChannel(OLD_CHANNEL_ID)
        RETIRED.forEach { nm.deleteNotificationChannel(it) }
        if (nm.getNotificationChannel(CHANNEL_QUIET) == null) {
            val quiet = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val lctx = com.killersparrow1.clashtrackers.locale.LanguageManager.wrap(context)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_QUIET, lctx.getString(R.string.notif_channel_quiet), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = lctx.getString(R.string.notif_channel_quiet_desc)
                    setSound(Uri.parse("android.resource://${context.packageName}/${R.raw.finish_sound}"), quiet)
                },
            )
        }
        ensureClockChannels(context, nm)
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val soundUri = Uri.parse("android.resource://${context.packageName}/${R.raw.finish_sound}")
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                com.killersparrow1.clashtrackers.locale.LanguageManager.wrap(context).getString(R.string.notif_channel),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = com.killersparrow1.clashtrackers.locale.LanguageManager.wrap(context).getString(R.string.notif_channel_desc)
                setSound(soundUri, audioAttributes)
            },
        )
    }

    private fun ensureClockChannels(context: Context, nm: NotificationManager) {
        val lctx = com.killersparrow1.clashtrackers.locale.LanguageManager.wrap(context)
        val sound = Uri.parse("android.resource://${context.packageName}/${R.raw.clock_tower_ready}")
        fun make(id: String, name: String, usage: Int) {
            if (nm.getNotificationChannel(id) != null) return
            val attrs = AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            nm.createNotificationChannel(
                NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
                    description = lctx.getString(R.string.notif_channel_clock_desc)
                    setSound(sound, attrs)
                },
            )
        }
        make(CHANNEL_CLOCK_QUIET, lctx.getString(R.string.notif_channel_clock_quiet), AudioAttributes.USAGE_NOTIFICATION)
        make(CHANNEL_CLOCK, lctx.getString(R.string.notif_channel_clock), AudioAttributes.USAGE_ALARM)
    }

    /** True if the app may post notifications (runtime permission on Android 13+, and not blocked in settings). */
    fun allowed(context: Context): Boolean {
        val permission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return permission && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Posts one notification per finished job; returns false if notifications are blocked. */
    fun post(
        context: Context, notices: List<FinishNotice>, accountName: String?, accountTag: String?, multipleAccounts: Boolean,
        labLevel: Int? = null, petHouseLevel: Int? = null,
    ): Boolean {
        if (!allowed(context)) return false
        ensureChannel(context)
        val nm = NotificationManagerCompat.from(context)
        val channel = if (respectDnd(context)) CHANNEL_QUIET else CHANNEL_ID
        for ((index, n) in notices.withIndex()) {
            val titlePrefix = if (multipleAccounts && accountName != null) "$accountName ($accountTag): " else ""
            val isClock = n.jobKey.startsWith(com.killersparrow1.clashtrackers.core.FinishNotices.CLOCK_TOWER_KEY)
            val notifChannel = if (isClock) (if (respectDnd(context)) CHANNEL_CLOCK_QUIET else CHANNEL_CLOCK) else channel
            val notification = NotificationCompat.Builder(context, notifChannel)
                .setSmallIcon(R.drawable.ic_stat_timer)
                .setContentTitle("$titlePrefix${n.title}")
                .setContentText(n.text)
                .setStyle(inbox(n.text, if (multipleAccounts && accountName != null) "Village: $accountName ($accountTag)" else null))
                .addAction(0, context.getString(R.string.notif_action_open), openIntent(context))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                // Several upgrades finishing together: only the first one makes a sound.
                .setSilent(index > 0)
                .setContentIntent(appIntent(context))
                .apply { if (hasBuilderSticker(n.title)) stickerFor(context, n.title, labLevel, petHouseLevel)?.let { setLargeIcon(it) } }
                .build()
            try {
                val id = n.jobKey.hashCode() xor (accountTag?.hashCode() ?: 0)
                nm.notify(id, notification)
            } catch (e: SecurityException) {
                return false
            }
        }
        return true
    }

    /**
     * Developer check with real data: the selected village's next-finishing upgrade of [category], shown the way a real alert
     * would be. Returns false when that village has no such upgrade (the caller then sends the fixed sample).
     */
    suspend fun testWithVillage(context: Context, category: com.killersparrow1.clashtrackers.core.JobCategory): Boolean {
        val repo = com.killersparrow1.clashtrackers.data.StateRepository(context.applicationContext)
        val export = repo.currentState().export ?: return false
        val job = export.jobs.filter { it.category == category && !it.isGoblin }.minByOrNull { it.remainingAtT0 } ?: return false
        val notice = com.killersparrow1.clashtrackers.core.FinishNotices.notice(job, com.killersparrow1.clashtrackers.data.Names.get(context))
        return post(
            context, listOf(notice), null, null, false,
            labLevel = export.labLevel,
            petHouseLevel = export.ownedLevels[1000068]?.maxOrNull(),
        )
    }

    /** Developer sound check: one sample notification on the given channel (ids 7201+ keep them from replacing each other). */
    fun test(context: Context, channel: String, title: String, id: Int): Boolean {
        if (!allowed(context)) return false
        ensureChannel(context)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(title)
            .setContentText(if (title.startsWith("Builder free")) "Inferno Tower reached level 12." else "Sound check")
            .setStyle(inbox(if (title.startsWith("Builder free")) "Inferno Tower reached level 12." else "Sound check", "Sample alert, not your village"))
            .apply { if (hasBuilderSticker(title)) addAction(0, context.getString(R.string.notif_action_open), openIntent(context)) }
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(appIntent(context))
            .apply { if (hasBuilderSticker(title)) stickerFor(context, title, null, null)?.let { setLargeIcon(it) } }
            .build()
        return try { NotificationManagerCompat.from(context).notify(id, n); true } catch (e: SecurityException) { false }
    }

    private val stickers = HashMap<String, android.graphics.Bitmap>()

    /**
     * The picture on the right of an alert: the Laboratory (at its current level) for lab alerts, the Pet House for pet alerts,
     * else the builder waving. Levels come from the last export; without one, or before that level's art has been downloaded,
     * the bundled picture is used.
     */
    private fun stickerFor(context: Context, title: String, labLevel: Int?, petHouseLevel: Int?): android.graphics.Bitmap? {
        val size = (64 * context.resources.displayMetrics.density).toInt().coerceAtLeast(64)
        return when {
            title.startsWith("Lab ") -> com.killersparrow1.clashtrackers.widget.WidgetIcons.get(context).bitmapForLevel(1000007, labLevel, size)
            title.startsWith("Pet house") -> com.killersparrow1.clashtrackers.widget.WidgetIcons.get(context).bitmapForLevel(1000068, petHouseLevel, size)
            else -> sticker(context, "celebration/builder_wave.webp")
        }
    }

    /** The alert titles that get a picture: builder, lab, pet house and star lab alerts, not the Clock Tower one. */
    internal fun hasBuilderSticker(title: String) = FREE_TITLES.any { title.startsWith(it) }

    private val FREE_TITLES = listOf(
        "Builder free", "Builder is still free", "Lab free", "Lab is still free", "Pet house free",
        "Builder Base builder free", "Star Lab free", "Goblin Builder done",
    )

    /**
     * An asset picture for the notification. Android draws it as a still image, so an animated sticker shows its first frame.
     * Null (no picture) if it can't be read.
     */
    private fun sticker(context: Context, path: String): android.graphics.Bitmap? {
        stickers[path]?.let { return it }
        val size = (64 * context.resources.displayMetrics.density).toInt().coerceAtLeast(64)
        val bmp = runCatching {
            context.assets.open(path).use { android.graphics.BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return null
        val scaled = android.graphics.Bitmap.createScaledBitmap(bmp, size, size * bmp.height / bmp.width.coerceAtLeast(1), true)
        stickers[path] = scaled
        return scaled
    }

    /** Tapping a notification opens Clash of Clans if it's installed, otherwise this app. */
    internal fun openAppIntent(context: Context): PendingIntent = openIntent(context)

    /** Expanded layout: the text as short lines (one per sentence), then an optional extra line. */
    private fun inbox(text: String, extra: String?): NotificationCompat.InboxStyle {
        val style = NotificationCompat.InboxStyle()
        text.split('\n', '.').map { it.trim() }.filter { it.isNotEmpty() }.take(5).forEach { style.addLine(it) }
        extra?.let { style.addLine(it) }
        return style
    }

    /** Opens this app. A notification that has a button is shown expanded by Android, so alerts carry this one. */
    internal fun appIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    internal fun openIntent(context: Context): PendingIntent {
        val intent = context.packageManager.getLaunchIntentForPackage(CLASH_PACKAGE)
            ?: Intent(context, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
