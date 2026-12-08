package com.killersparrow1.clashtrackers.core

import com.killersparrow1.clashtrackers.core.festival.MoonCalendar
import java.time.LocalDate
import java.time.MonthDay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * When a header decoration is shown: a fixed day range of the year ([from]..[to], which may wrap over New Year), or
 * days around a moving festival ([moving], "diwali" or "lunar_new_year"). Pure Kotlin, so it can be tested.
 */
data class SeasonRule(
    val decor: Decor,
    val from: MonthDay? = null,
    val to: MonthDay? = null,
    val moving: String? = null,
    val before: Int = 0,
    val after: Int = 0,
    val enabled: Boolean = true,
) {
    fun matches(date: LocalDate): Boolean {
        if (!enabled) return false
        if (moving != null) {
            val day = when (moving) {
                "diwali" -> MoonCalendar.diwali(date.year)
                "lunar_new_year" -> MoonCalendar.lunarNewYear(date.year)
                else -> null
            } ?: return false
            return !date.isBefore(day.minusDays(before.toLong())) && !date.isAfter(day.plusDays(after.toLong()))
        }
        val a = from ?: return false
        val b = to ?: return false
        val md = MonthDay.from(date)
        return if (a <= b) md >= a && md <= b else md >= a || md <= b
    }
}

object SeasonRules {
    /** What the app does with no settings file, or an unreadable one. */
    val DEFAULT: List<SeasonRule> = listOf(
        SeasonRule(Decor.SANTA_HAT, MonthDay.of(12, 20), MonthDay.of(12, 26)),
        SeasonRule(Decor.DIYA, moving = "diwali", before = 1, after = 2),
        SeasonRule(Decor.LANTERN, moving = "lunar_new_year", before = 1, after = 4),
        SeasonRule(Decor.PARTY_HAT, MonthDay.of(12, 31), MonthDay.of(1, 2)),
        SeasonRule(Decor.WITCH_HAT, MonthDay.of(10, 24), MonthDay.of(11, 1)),
    )

    private const val MAX_WINDOW_DAYS = 14

    /** The first decoration whose rule matches [date], checked in the order of [Decor]. */
    fun pick(date: LocalDate, rules: List<SeasonRule>): Decor? =
        Decor.entries.firstNotNullOfOrNull { d -> if (rules.any { it.decor == d && it.matches(date) }) d else null }

    /** The defaults, with each decoration the file mentions replaced by the file's rule. */
    fun effective(remote: List<SeasonRule>?): List<SeasonRule> {
        if (remote.isNullOrEmpty()) return DEFAULT
        val ids = remote.map { it.decor }.toSet()
        return DEFAULT.filter { it.decor !in ids } + remote
    }

    /**
     * Reads the settings file. Null when it is not usable at all. An entry with an unknown decoration, a bad date or a
     * window longer than 14 days is skipped, so a mistake in the file can never show something for weeks.
     */
    fun parse(text: String): List<SeasonRule>? {
        val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        if ((root["version"] as? JsonPrimitive)?.intOrNull != 1) return null
        val list = (root["decor"] as? JsonArray) ?: return null
        val rules = list.mapNotNull { e -> (e as? JsonObject)?.let { entry(it) } }
        return rules.takeIf { it.isNotEmpty() }
    }

    private fun entry(o: JsonObject): SeasonRule? {
        fun str(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val decor = Decor.entries.firstOrNull { it.name == str("id") } ?: return null
        val enabled = (o["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true
        val moving = str("rule")
        if (moving != null) {
            if (moving != "diwali" && moving != "lunar_new_year") return null
            val before = (o["before"] as? JsonPrimitive)?.intOrNull ?: 0
            val after = (o["after"] as? JsonPrimitive)?.intOrNull ?: 0
            if (before !in 0..7 || after !in 0..7) return null
            return SeasonRule(decor, moving = moving, before = before, after = after, enabled = enabled)
        }
        val from = str("from")?.let { runCatching { MonthDay.parse("--$it") }.getOrNull() } ?: return null
        val to = str("to")?.let { runCatching { MonthDay.parse("--$it") }.getOrNull() } ?: return null
        val length = (to.atYear(2025).toEpochDay() - from.atYear(2025).toEpochDay()).let { if (it < 0) it + 365 else it } + 1
        if (length > MAX_WINDOW_DAYS) return null
        return SeasonRule(decor, from, to, enabled = enabled)
    }
}
