package com.killersparrow1.clashtrackers.notify.festival

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.killersparrow1.clashtrackers.core.festival.FestivalPlanner
import com.killersparrow1.clashtrackers.core.festival.FestivalPrefs
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

private val Context.festivalStore: DataStore<Preferences> by preferencesDataStore(name = "festival")

/** Festival wishes settings and bookkeeping, in their own DataStore. */
class FestivalStore(context: Context) {
    companion object { const val KEEP_RULES = 8 }

    private val store = context.applicationContext.festivalStore

    private object K {
        val NOTIFIED = stringSetPreferencesKey("lastNotifiedFestivalIds")
        val LAST_OPEN = longPreferencesKey("lastOpenAt")
        val RECENT_RULES = stringPreferencesKey("recentWishRules")
        val LAST_STYLE = stringPreferencesKey("lastWishStyle")
        val STYLE_STATS = stringPreferencesKey("wishStyleStats")
        val STOPPED = booleanPreferencesKey("festival_wishes_stopped")
    }

    /** There are no festival settings: wishes are always on (they only show while notifications are allowed). */
    val prefsFlow: Flow<FestivalPrefs> = flowOf(FestivalPrefs())

    fun prefs(): FestivalPrefs = FestivalPrefs()

    suspend fun notified(): Set<String> = store.data.first()[K.NOTIFIED] ?: emptySet()

    /** Adds [keys] to the sent list (written after the notification is posted). */
    suspend fun markNotified(keys: Collection<String>) {
        store.edit { it[K.NOTIFIED] = (it[K.NOTIFIED] ?: emptySet()) + keys }
    }

    suspend fun prune(today: LocalDate) {
        store.edit { p ->
            val old = p[K.NOTIFIED] ?: return@edit
            val kept = FestivalPlanner.prune(old, today)
            if (kept.size != old.size) p[K.NOTIFIED] = kept
        }
    }

    /** The wish rules used most recently (newest first, at most [KEEP_RULES]), so the same line is not repeated. */
    suspend fun recentRules(): List<String> = (store.data.first()[K.RECENT_RULES] ?: "").split(',').filter { it.isNotEmpty() }

    suspend fun lastStyle(): com.killersparrow1.clashtrackers.core.festival.WishStyle? =
        com.killersparrow1.clashtrackers.core.festival.WishStyle.of(store.data.first()[K.LAST_STYLE])

    suspend fun recordWish(ruleId: String, style: com.killersparrow1.clashtrackers.core.festival.WishStyle) {
        store.edit { p ->
            val old = (p[K.RECENT_RULES] ?: "").split(',').filter { it.isNotEmpty() && it != ruleId }
            p[K.RECENT_RULES] = (listOf(ruleId) + old).take(KEEP_RULES).joinToString(",")
            p[K.LAST_STYLE] = style.key
            val stats = com.killersparrow1.clashtrackers.core.festival.StyleBandit.decode(p[K.STYLE_STATS]).toMutableMap()
            val cur = stats[style] ?: com.killersparrow1.clashtrackers.core.festival.StyleStat()
            stats[style] = cur.copy(pulls = cur.pulls + 1)
            p[K.STYLE_STATS] = com.killersparrow1.clashtrackers.core.festival.StyleBandit.encode(stats)
        }
    }

    suspend fun styleStats(): Map<com.killersparrow1.clashtrackers.core.festival.WishStyle, com.killersparrow1.clashtrackers.core.festival.StyleStat> =
        com.killersparrow1.clashtrackers.core.festival.StyleBandit.decode(store.data.first()[K.STYLE_STATS])

    /** Moves the liking for [style] by [delta] (clamped to 0..1). */
    suspend fun adjustAffinity(style: com.killersparrow1.clashtrackers.core.festival.WishStyle, delta: Double) {
        store.edit { p ->
            val stats = com.killersparrow1.clashtrackers.core.festival.StyleBandit.decode(p[K.STYLE_STATS]).toMutableMap()
            stats[style] = com.killersparrow1.clashtrackers.core.festival.StyleBandit.adjusted(stats[style] ?: com.killersparrow1.clashtrackers.core.festival.StyleStat(), delta)
            p[K.STYLE_STATS] = com.killersparrow1.clashtrackers.core.festival.StyleBandit.encode(stats)
        }
    }

    suspend fun resetStyleAffinity() { store.edit { it.remove(K.STYLE_STATS); it.remove(K.LAST_STYLE); it.remove(K.RECENT_RULES) } }

    /** "Stop these" on a wish: festival wishes stay off for good (until the app's data is cleared). */
    suspend fun stopped(): Boolean = store.data.first()[K.STOPPED] ?: false
    suspend fun setStopped(on: Boolean) { store.edit { if (on) it[K.STOPPED] = true else it.remove(K.STOPPED) } }

    suspend fun lastOpenAt(): Long = store.data.first()[K.LAST_OPEN] ?: 0L
    suspend fun touchOpened(now: Long = System.currentTimeMillis()) { store.edit { it[K.LAST_OPEN] = now } }

}
