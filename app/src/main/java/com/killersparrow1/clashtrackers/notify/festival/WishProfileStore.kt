package com.killersparrow1.clashtrackers.notify.festival

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.killersparrow1.clashtrackers.core.festival.BehaviorModel
import com.killersparrow1.clashtrackers.core.festival.CheckInSchedule
import com.killersparrow1.clashtrackers.core.festival.Engagement
import com.killersparrow1.clashtrackers.core.festival.PersonalityProfile
import com.killersparrow1.clashtrackers.core.festival.Playstyle
import com.killersparrow1.clashtrackers.core.festival.QuestionBank
import com.killersparrow1.clashtrackers.core.festival.UserBehaviorProfile
import com.killersparrow1.clashtrackers.core.festival.VillageSnapshot
import kotlin.random.Random
import kotlinx.coroutines.flow.first

private val Context.wishProfileStore: DataStore<Preferences> by preferencesDataStore(name = "wish_profile")

/** The check-in answers, the ragebait bookkeeping and the behaviour profile. All on this phone, none of it sent anywhere. */
class WishProfileStore(context: Context) {
    private val store = context.applicationContext.wishProfileStore

    private object K {
        // Check-in
        val DUE_AT = longPreferencesKey("personality_next_question_due_at")
        val LAST_DAY = longPreferencesKey("personality_last_question_day")
        val SCHED_VERSION = longPreferencesKey("personality_quiz_scheduled_version")
        val COMPLETED_VERSION = longPreferencesKey("personality_quiz_completed_for_version")
        val STARTED_AT = longPreferencesKey("personality_started_at")
        val COMPLETED_AT = longPreferencesKey("personality_completed_at")
        val QUESTION_IDS = stringPreferencesKey("personality_question_ids")
        val ANSWERS = stringPreferencesKey("personality_partial_answers")
        val AGREEABLENESS = doublePreferencesKey("agreeableness_score")
        val NEUROTICISM = doublePreferencesKey("neuroticism_score")
        val EXTRAVERSION = doublePreferencesKey("extraversion_score")
        val OPENNESS = doublePreferencesKey("openness_score")
        val KNOWN = booleanPreferencesKey("personality_known")
        val E_KNOWN = booleanPreferencesKey("personality_extraversion_known")
        val O_KNOWN = booleanPreferencesKey("personality_openness_known")
        // Ragebait
        val OPTED_IN = booleanPreferencesKey("ragebait_opted_in")
        val BLOCKED_UNTIL = longPreferencesKey("ragebait_blocked_until")
        val LAST_RAGEBAIT = longPreferencesKey("last_ragebait_sent_at")
        val RAGEBAIT_COUNT = intPreferencesKey("ragebait_send_count")
        val ROAST_STREAK = intPreferencesKey("roast_more_like_streak")
        val ROAST_TIMES = stringPreferencesKey("roast_interaction_times")
        val CHURN_SIGNAL_AT = longPreferencesKey("last_churn_signal_at")
        // Behaviour
        val PLAYSTYLE = stringPreferencesKey("playstyle")
        val ENGAGEMENT = stringPreferencesKey("engagement")
        val CATEGORY_BIAS = stringPreferencesKey("category_bias_json")
        val CHURN_RISK = floatPreferencesKey("churn_risk")
        val IDLE_SECONDS = longPreferencesKey("builder_idle_seconds_7d")
        val IDLE_SAMPLED_AT = longPreferencesKey("builder_idle_sampled_at")
        val OPENS = stringPreferencesKey("session_open_times")
        val SESSION_OPENS_7D = intPreferencesKey("session_opens_7d")
    }

    private fun ids(s: String?) = (s ?: "").split(',').filter { it.isNotEmpty() }.toSet()
    private fun answers(s: String?): Map<String, Int> = (s ?: "").split(',').mapNotNull {
        val (k, v) = it.split('=').takeIf { p -> p.size == 2 } ?: return@mapNotNull null
        v.toIntOrNull()?.takeIf { n -> n in 0..3 && QuestionBank.byId(k) != null }?.let { n -> k to n }
    }.toMap()
    private fun times(s: String?) = (s ?: "").split(',').mapNotNull { it.toLongOrNull() }

    // ---- Check-in -------------------------------------------------------------------------------------------

    suspend fun answerMap(): Map<String, Int> = answers(store.data.first()[K.ANSWERS])
    suspend fun profile(): PersonalityProfile = PersonalityProfile.of(answerMap())

    /** First launch or a new app version: schedule the first question 3 to 6 days out and make every question askable again. */
    suspend fun ensureScheduled(version: Long, now: Long, random: Random = Random) {
        store.edit { p ->
            if ((p[K.SCHED_VERSION] ?: -1L) == version) return@edit
            p[K.SCHED_VERSION] = version
            p[K.DUE_AT] = CheckInSchedule.nextDue(now, random)
            p.remove(K.QUESTION_IDS)
            p.remove(K.LAST_DAY)
            if ((p[K.STARTED_AT] ?: 0L) == 0L) p[K.STARTED_AT] = now
        }
    }

    /** The question to show now, or null. Nothing is written until it is answered. */
    suspend fun dueQuestion(version: Long, now: Long, today: Long, random: Random = Random) = store.data.first().let { p ->
        val asked = ids(p[K.QUESTION_IDS])
        val left = QuestionBank.all.size - asked.size
        if (!CheckInSchedule.due(now, today, p[K.DUE_AT] ?: Long.MAX_VALUE, p[K.LAST_DAY] ?: -1L, p[K.SCHED_VERSION] ?: -1L, p[K.COMPLETED_VERSION] ?: -1L, version, left)) null
        else CheckInSchedule.pick(asked, random)
    }

    /** An answer was chosen: remember it, score the traits, and schedule the next question. */
    suspend fun recordAnswer(questionId: String, score: Int, version: Long, now: Long, today: Long, random: Random = Random) {
        store.edit { p ->
            val asked = ids(p[K.QUESTION_IDS]) + questionId
            val a = answers(p[K.ANSWERS]) + (questionId to score)
            p[K.QUESTION_IDS] = asked.joinToString(",")
            p[K.ANSWERS] = a.entries.joinToString(",") { "${it.key}=${it.value}" }
            val prof = PersonalityProfile.of(a)
            p[K.AGREEABLENESS] = prof.agreeableness; p[K.NEUROTICISM] = prof.neuroticism
            p[K.EXTRAVERSION] = prof.extraversion; p[K.OPENNESS] = prof.openness
            p[K.KNOWN] = prof.personalityKnown; p[K.E_KNOWN] = prof.extraversionKnown; p[K.O_KNOWN] = prof.opennessKnown
            p[K.LAST_DAY] = today
            p[K.DUE_AT] = CheckInSchedule.nextDue(now, random)
            if (asked.size >= QuestionBank.all.size) { p[K.COMPLETED_VERSION] = version; p[K.COMPLETED_AT] = now }
        }
    }

    suspend fun resetPersonality() {
        store.edit { p ->
            listOf(K.DUE_AT, K.LAST_DAY, K.SCHED_VERSION, K.COMPLETED_VERSION, K.STARTED_AT, K.COMPLETED_AT, K.QUESTION_IDS, K.ANSWERS,
                K.AGREEABLENESS, K.NEUROTICISM, K.EXTRAVERSION, K.OPENNESS, K.KNOWN, K.E_KNOWN, K.O_KNOWN).forEach { p.remove(it) }
        }
    }

    // ---- Ragebait -------------------------------------------------------------------------------------------

    suspend fun optedIn(): Boolean = store.data.first()[K.OPTED_IN] ?: false
    suspend fun setOptedIn(on: Boolean) { store.edit { if (on) it[K.OPTED_IN] = true else it.remove(K.OPTED_IN) } }
    suspend fun blockedUntil(): Long = store.data.first()[K.BLOCKED_UNTIL] ?: 0L
    suspend fun block(until: Long) { store.edit { it[K.BLOCKED_UNTIL] = until } }
    suspend fun lastRagebaitAt(): Long = store.data.first()[K.LAST_RAGEBAIT] ?: 0L
    suspend fun ragebaitSent(now: Long) { store.edit { it[K.LAST_RAGEBAIT] = now; it[K.RAGEBAIT_COUNT] = (it[K.RAGEBAIT_COUNT] ?: 0) + 1 } }
    suspend fun lastChurnSignalAt(): Long = store.data.first()[K.CHURN_SIGNAL_AT] ?: 0L

    /** A "More like this" on a roast counts toward the streak; one on any other style (or a quick dismissal of a roast) ends it. */
    suspend fun roastMoreLikeThis(now: Long): Boolean {
        var opt = false
        store.edit { p ->
            val streak = (p[K.ROAST_STREAK] ?: 0) + 1
            val recent = (times(p[K.ROAST_TIMES]) + now).filter { now - it <= 30 * com.killersparrow1.clashtrackers.core.festival.RagebaitGate.DAY_MS }.takeLast(20)
            p[K.ROAST_STREAK] = streak
            p[K.ROAST_TIMES] = recent.joinToString(",")
            if (com.killersparrow1.clashtrackers.core.festival.RagebaitGate.streakOptsIn(streak, recent.size)) { p[K.OPTED_IN] = true; opt = true }
        }
        return opt
    }

    suspend fun endRoastStreak() { store.edit { it[K.ROAST_STREAK] = 0 } }

    suspend fun resetRagebait() {
        store.edit { p -> listOf(K.OPTED_IN, K.BLOCKED_UNTIL, K.LAST_RAGEBAIT, K.RAGEBAIT_COUNT, K.ROAST_STREAK, K.ROAST_TIMES, K.CHURN_SIGNAL_AT).forEach { p.remove(it) } }
    }

    // ---- Behaviour --------------------------------------------------------------------------------------------

    suspend fun behavior(): UserBehaviorProfile = store.data.first().let { p ->
        UserBehaviorProfile(
            playstyle = p[K.PLAYSTYLE]?.let { runCatching { Playstyle.valueOf(it) }.getOrNull() } ?: Playstyle.BALANCED,
            engagement = p[K.ENGAGEMENT]?.let { runCatching { Engagement.valueOf(it) }.getOrNull() } ?: Engagement.MEDIUM,
            categoryBias = (p[K.CATEGORY_BIAS] ?: "").split(',').mapNotNull {
                val (k, v) = it.split('=').takeIf { x -> x.size == 2 } ?: return@mapNotNull null
                v.toFloatOrNull()?.let { f -> k to f }
            }.toMap(),
            churnRisk = p[K.CHURN_RISK] ?: 0f,
        )
    }

    suspend fun sessionOpens7d(): Int = store.data.first()[K.SESSION_OPENS_7D] ?: 0
    suspend fun builderIdleSeconds7d(): Long = store.data.first()[K.IDLE_SECONDS] ?: 0L

    /**
     * The app was opened (or a wish is being prepared): note the session, add the idle-builder time since the last sample,
     * and recompute the profile from the village. Safe to call often.
     */
    suspend fun observe(now: Long, snapshot: VillageSnapshot?, activeByCategory: Map<String, Int>, lastOpenAt: Long, countSession: Boolean) {
        store.edit { p ->
            val week = 7 * CheckInSchedule.DAY_MS
            var opens = times(p[K.OPENS]).filter { now - it < week }
            if (countSession && (opens.lastOrNull() ?: 0L) + 60_000 < now) opens = opens + now // opening twice in a minute is one session
            p[K.OPENS] = opens.takeLast(200).joinToString(",")
            p[K.SESSION_OPENS_7D] = opens.size
            // Idle builder time: free builders times the time since the last sample (at most a day), with the week fading out.
            val last = p[K.IDLE_SAMPLED_AT] ?: 0L
            var idle = p[K.IDLE_SECONDS] ?: 0L
            if (snapshot?.builderTotal != null && snapshot.builderBusy != null) {
                val free = (snapshot.builderTotal - snapshot.builderBusy).coerceAtLeast(0)
                if (last > 0) {
                    val dt = ((now - last) / 1000).coerceIn(0L, 86_400L)
                    idle = (idle * (1.0 - dt / (7 * 86_400.0))).toLong().coerceAtLeast(0L) + free * dt
                }
                p[K.IDLE_SAMPLED_AT] = now
            }
            p[K.IDLE_SECONDS] = idle
            val engagement = BehaviorModel.engagement(opens.size)
            val days = if (lastOpenAt > 0) (now - lastOpenAt) / CheckInSchedule.DAY_MS.toDouble() else 0.0
            val churn = BehaviorModel.churnRisk(days, opens.size, idle, snapshot?.builderTotal)
            if (churn >= BehaviorModel.CHURN_SIGNAL) p[K.CHURN_SIGNAL_AT] = now
            p[K.PLAYSTYLE] = BehaviorModel.playstyle(snapshot).name
            p[K.ENGAGEMENT] = engagement.name
            p[K.CHURN_RISK] = churn
            val bias = BehaviorModel.categoryBias(activeByCategory)
            if (bias.isNotEmpty()) p[K.CATEGORY_BIAS] = bias.entries.joinToString(",") { "${it.key}=${"%.3f".format(java.util.Locale.ROOT, it.value)}" }
        }
    }

    suspend fun resetBehavior() {
        store.edit { p -> listOf(K.PLAYSTYLE, K.ENGAGEMENT, K.CATEGORY_BIAS, K.CHURN_RISK, K.IDLE_SECONDS, K.IDLE_SAMPLED_AT, K.OPENS, K.SESSION_OPENS_7D, K.CHURN_SIGNAL_AT).forEach { p.remove(it) } }
    }

    suspend fun inspect(): String = store.data.first().let { p ->
        val prof = PersonalityProfile.of(answers(p[K.ANSWERS]))
        val b = behavior()
        fun f(d: Double) = "%.2f".format(java.util.Locale.ROOT, d)
        buildString {
            appendLine("personality_known=${prof.personalityKnown} (E known=${prof.extraversionKnown}, O known=${prof.opennessKnown})")
            appendLine("A=${f(prof.agreeableness)} N=${f(prof.neuroticism)} E=${f(prof.extraversion)} O=${f(prof.openness)}")
            appendLine("answered=${answers(p[K.ANSWERS]).size}/${QuestionBank.all.size}, asked this version=${ids(p[K.QUESTION_IDS]).size}")
            appendLine("next question due=${p[K.DUE_AT] ?: 0L}, last day=${p[K.LAST_DAY] ?: -1L}")
            appendLine("playstyle=${b.playstyle} engagement=${b.engagement} churnRisk=${f(b.churnRisk.toDouble())}")
            appendLine("top categories=" + b.categoryBias.entries.sortedByDescending { it.value }.take(3).joinToString { "${it.key} ${f(it.value.toDouble())}" })
            appendLine("opens 7d=${p[K.SESSION_OPENS_7D] ?: 0}, builder idle 7d=${(p[K.IDLE_SECONDS] ?: 0L) / 3600} h")
            appendLine("ragebait opted in=${p[K.OPTED_IN] ?: false}, sent=${p[K.RAGEBAIT_COUNT] ?: 0}, roast streak=${p[K.ROAST_STREAK] ?: 0}")
        }
    }
}
