package com.killersparrow1.clashtrackers.core.festival

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** The user's choices from Settings > Notifications > Festival wishes. */
data class FestivalPrefs(
    val master: Boolean = true,
    val cultural: Boolean = true,
    val fun_: Boolean = true,
    val app: Boolean = true,
    /** Send on the evening-before date instead of the day itself. */
    val dayBefore: Boolean = false,
    val silent: Boolean = false,
) {
    fun allows(c: FestivalCategory) = when (c) {
        FestivalCategory.CULTURAL -> cultural
        FestivalCategory.FUN -> fun_
        FestivalCategory.APP -> app
    }
}

/** One notification to send: [winner], plus the festivals of the same day folded into its text. */
data class Planned(val winner: Occurrence, val also: List<Occurrence>, val sendAt: ZonedDateTime) {
    val keys: List<String> get() = listOf(winner.key) + also.map { it.key }
}

object FestivalPlanner {
    const val HORIZON_DAYS = 14L
    const val MAX_PENDING = 10
    const val STALE_DAYS = 90L
    const val PRUNE_DAYS = 400L
    const val FALLBACK_NAME = "Chief"

    private val QUIET_START = LocalTime.of(8, 0)
    private val QUIET_END = LocalTime.of(21, 0)
    private val CLAMP_TO = LocalTime.of(9, 0)

    /** A time outside 08:00-21:00 becomes 09:00; the bounds themselves are allowed. */
    fun clampQuiet(t: LocalTime): LocalTime = if (t.isBefore(QUIET_START) || t.isAfter(QUIET_END)) CLAMP_TO else t

    /**
     * Wall-clock send time on [date] (the day before when [dayBefore]) in [zone]. A time that does not exist on a
     * spring-forward day moves to the next valid instant; one that happens twice on a fall-back day uses the first.
     */
    fun sendTime(date: LocalDate, notify: LocalTime, dayBefore: Boolean, zone: ZoneId): ZonedDateTime {
        val day = if (dayBefore) date.minusDays(1) else date
        return ZonedDateTime.of(LocalDateTime.of(day, clampQuiet(notify)), zone)
    }

    /** Real elapsed time until [send], measured between instants so a DST change in between is accounted for. */
    fun delay(now: ZonedDateTime, send: ZonedDateTime): Duration = Duration.between(now.toInstant(), send.toInstant())

    fun displayName(name: String?): String = name?.trim()?.takeIf { it.isNotEmpty() } ?: FALLBACK_NAME

    fun render(template: String, username: String?, festivalName: String, year: Int): String =
        template.replace("{username}", displayName(username)).replace("{name}", festivalName).replace("{year}", year.toString())

    /** [text] is the personalized wish when there is one; otherwise the festival's plain text for the date. */
    fun body(p: Planned, username: String?, text: String? = null): String {
        val base = text ?: FestivalPersonalizer.plain(p.winner.festival, p.winner.date, username)
        return if (p.also.isEmpty()) base else "$base Also: ${p.also.joinToString(", ") { it.festival.name }}"
    }

    fun title(p: Planned, username: String?): String =
        render(p.winner.festival.titleTemplate, username, p.winner.festival.name, p.winner.date.year)

    /**
     * The notifications to keep pending. Rules: the wishes switched on (always, in the app); the app opened in the last 90
     * days; only enabled festivals of enabled categories; send time still ahead and inside 14 days; dedup keys
     * already sent are skipped; one notification per calendar day (highest priority wins, the others are folded into
     * it); at most 10, higher priority first then nearest date.
     */
    fun plan(
        catalog: FestivalCatalog,
        prefs: FestivalPrefs,
        now: ZonedDateTime,
        notified: Set<String>,
        lastOpenAtMillis: Long,
        rules: CalendarRules,
    ): List<Planned> {
        if (!prefs.master) return emptyList()
        if (lastOpenAtMillis > 0 && now.toInstant().toEpochMilli() - lastOpenAtMillis > TimeUnit.DAYS.toMillis(STALE_DAYS)) return emptyList()
        val zone = now.zone
        val today = now.toLocalDate()
        val limit = today.plusDays(HORIZON_DAYS)
        val candidates = FestivalExpander.occurrences(catalog.copy(festivals = catalog.festivals.filter { it.enabled && prefs.allows(it.category) }), today, limit.plusDays(1), rules)
            .filter { it.key !in notified }
            .map { it to sendTime(it.date, it.festival.notifyLocalTime, prefs.dayBefore, zone) }
            .filter { (_, at) -> at.isAfter(now) && !at.toLocalDate().isAfter(limit) }

        val byDay = candidates.groupBy { it.second.toLocalDate() }
        val planned = byDay.values.map { day ->
            val sorted = day.sortedWith(compareByDescending<Pair<Occurrence, ZonedDateTime>> { it.first.festival.priority }.thenBy { it.first.festival.id })
            Planned(sorted.first().first, sorted.drop(1).map { it.first }, sorted.first().second)
        }
        return planned
            .sortedWith(compareByDescending<Planned> { it.winner.festival.priority }.thenBy { it.sendAt })
            .take(MAX_PENDING)
            .sortedBy { it.sendAt }
    }

    /** Dedup keys older than about 400 days are forgotten (the year of a key is all it keeps, so its 31 December counts). */
    fun prune(notified: Set<String>, today: LocalDate): Set<String> = notified.filterTo(HashSet()) { key ->
        val year = key.substringAfterLast('_').take(4).toIntOrNull() ?: return@filterTo false
        !LocalDate.of(year, 12, 31).isBefore(today.minusDays(PRUNE_DAYS))
    }
}
