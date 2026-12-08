package com.killersparrow1.clashtrackers.core.festival

import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** One festival on one date. [key] is the dedup key: the id and the year of the date. */
data class Occurrence(val festival: Festival, val date: LocalDate) {
    val key: String get() = if (festival.recurrence is Recurrence.Weekly || festival.recurrence is Recurrence.Monthly) "${festival.id}_$date" else "${festival.id}_${date.year}"
}

object FestivalExpander {
    /** Every date of [f] from [from] to [to], both included. */
    fun dates(f: Festival, from: LocalDate, to: LocalDate, rules: CalendarRules): List<LocalDate> {
        if (to.isBefore(from)) return emptyList()
        val r = f.recurrence
        val out = ArrayList<LocalDate>()
        when (r) {
            is Recurrence.Fixed -> for (y in from.year..to.year) {
                val d = runCatching { LocalDate.of(y, r.month, r.day) }.getOrNull() ?: continue // 29 Feb in a common year: skipped
                out += d
            }
            is Recurrence.NthWeekday -> for (y in from.year..to.year) {
                val d = LocalDate.of(y, r.month, 1).with(TemporalAdjusters.dayOfWeekInMonth(r.nth, r.weekday))
                if (d.monthValue == r.month) out += d // a 5th weekday that does not exist spills into the next month: skipped
            }
            is Recurrence.Table -> out += r.dates
            is Recurrence.Monthly -> {
                var d = from.withDayOfMonth(1)
                while (!d.isAfter(to)) { out += d.withDayOfMonth(r.day); d = d.plusMonths(1) }
            }
            is Recurrence.Weekly -> {
                var d = from.with(TemporalAdjusters.nextOrSame(r.weekday))
                while (!d.isAfter(to)) { out += d; d = d.plusWeeks(1) }
            }
            is Recurrence.Rule -> for (y in from.year..to.year) out += rules.datesIn(r.name, y, r.month, r.day)
        }
        return out.filter { !it.isBefore(from) && !it.isAfter(to) }.sorted()
    }

    fun occurrences(catalog: FestivalCatalog, from: LocalDate, to: LocalDate, rules: CalendarRules): List<Occurrence> =
        catalog.festivals.flatMap { f -> dates(f, from, to, rules).map { Occurrence(f, it) } }
}
