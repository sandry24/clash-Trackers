package com.killersparrow1.clashtrackers.notify.festival

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.work.WorkManager
import com.killersparrow1.clashtrackers.core.festival.StyleBandit
import com.killersparrow1.clashtrackers.core.festival.WishStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The buttons on a festival wish ("More like this", "Stop these") and a swipe-away of it. Nothing is shown to the user. */
class FestivalActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = context.applicationContext
        val action = intent.action ?: return
        val nid = intent.getIntExtra(EXTRA_ID, 0)
        val style = WishStyle.of(intent.getStringExtra(EXTRA_STYLE))
        val posted = intent.getLongExtra(EXTRA_POSTED, 0L)
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val store = FestivalStore(c)
                when (action) {
                    ACTION_MORE -> {
                        val profile = WishProfileStore(c)
                        if (style != null) store.adjustAffinity(style, StyleBandit.MORE_LIKE_THIS)
                        when (style) {
                            WishStyle.ROAST -> profile.roastMoreLikeThis(System.currentTimeMillis())
                            WishStyle.RAGEBAIT -> { profile.setOptedIn(true); profile.endRoastStreak() }
                            else -> profile.endRoastStreak()
                        }
                        NotificationManagerCompat.from(c).cancel(nid)
                    }
                    ACTION_LESS -> {
                        if (style != null) store.adjustAffinity(style, -StyleBandit.MORE_LIKE_THIS)
                        val profile = WishProfileStore(c)
                        if (style == WishStyle.ROAST) profile.endRoastStreak()
                        if (style == WishStyle.RAGEBAIT) profile.block(System.currentTimeMillis() + 30 * 86_400_000L)
                        NotificationManagerCompat.from(c).cancel(nid)
                    }
                    ACTION_STOP -> {
                        store.setStopped(true)
                        WishProfileStore(c).setOptedIn(false)
                        WorkManager.getInstance(c).cancelAllWorkByTag(FestivalScheduler.TAG_ALL)
                        NotificationManagerCompat.from(c).cancel(nid)
                    }
                    ACTION_DISMISSED -> if (style != null && posted > 0 && System.currentTimeMillis() - posted < RAPID_MS) {
                        store.adjustAffinity(style, -(if (style == WishStyle.RAGEBAIT) StyleBandit.DISMISS_PENALTY_RAGEBAIT else StyleBandit.DISMISS_PENALTY))
                        val profile = WishProfileStore(c)
                        if (style == WishStyle.ROAST) profile.endRoastStreak()
                        if (style == WishStyle.RAGEBAIT) profile.block(System.currentTimeMillis() + 30 * 86_400_000L)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_MORE = "com.killersparrow1.clashtrackers.festival.MORE"
        const val ACTION_LESS = "com.killersparrow1.clashtrackers.festival.LESS"
        const val ACTION_STOP = "com.killersparrow1.clashtrackers.festival.STOP"
        const val ACTION_DISMISSED = "com.killersparrow1.clashtrackers.festival.DISMISSED"
        private const val EXTRA_ID = "nid"
        private const val EXTRA_STYLE = "style"
        private const val EXTRA_POSTED = "posted"
        /** A wish swiped away within this long counts as a quick dismissal. */
        private const val RAPID_MS = 10 * 60 * 1000L

        fun intent(c: Context, action: String, nid: Int, style: WishStyle?, posted: Long): PendingIntent {
            val i = Intent(c, FestivalActionReceiver::class.java).setAction(action)
                .putExtra(EXTRA_ID, nid).putExtra(EXTRA_STYLE, style?.key).putExtra(EXTRA_POSTED, posted)
            return PendingIntent.getBroadcast(c, nid * 31 + action.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
