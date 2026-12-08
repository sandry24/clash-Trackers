package com.killersparrow1.clashtrackers.core.festival

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

enum class FestivalCategory(val key: String) {
    CULTURAL("cultural"), FUN("fun"), APP("app");

    companion object {
        /** "celebrate" is the new catalogue's name for the cultural group. */
        fun of(key: String?) = if (key == "celebrate") CULTURAL else entries.firstOrNull { it.key == key }
    }
}

/** How a festival's date is found. The year is generated when expanding, never stored. */
sealed interface Recurrence {
    /** The same month and day every year. */
    data class Fixed(val month: Int, val day: Int) : Recurrence
    /** The [nth] (1..5) [weekday] of [month], e.g. the 4th Thursday of November. */
    data class NthWeekday(val month: Int, val weekday: DayOfWeek, val nth: Int) : Recurrence
    /** Fixed dates listed in the catalog (not used by the bundled festivals any more). */
    data class Table(val dates: List<LocalDate>) : Recurrence
    /** A date worked out on the phone for any year: see [CalendarRules]. For `hijri`, [month] and [day] are Islamic. */
    data class Rule(val name: String, val month: Int = 0, val day: Int = 0) : Recurrence
    /** Every month on [day] (1..28 so it exists in every month). */
    data class Monthly(val day: Int) : Recurrence
    /** Every week on [weekday]. */
    data class Weekly(val weekday: DayOfWeek) : Recurrence
}

data class Festival(
    val id: String,
    val name: String,
    val category: FestivalCategory,
    val recurrence: Recurrence,
    val notifyLocalTime: LocalTime,
    val titleTemplate: String,
    val bodyTemplate: String,
    /** Higher wins when two festivals share a day or when the pending list is capped. */
    val priority: Int,
    val enabled: Boolean,
    /** Every body text of the catalogue entry ([bodyTemplate] is the first); the plain wish rotates through them. */
    val bodyTemplates: List<String> = emptyList(),
    val durationDays: Int = 1,
    val personalization: Personalization? = null,
)

data class FestivalCatalog(val version: Long, val festivals: List<Festival>)

/**
 * Reads and merges festival catalogs. Parsing is strict: one bad field rejects the whole file (returns null), so a broken
 * remote override can never half-apply; the caller then keeps the bundled catalog.
 */
object FestivalCatalogParser {
    private val ids = Regex("^[a-z0-9_]{1,40}$")

    fun parse(text: String): FestivalCatalog? = runCatching { parseOrThrow(text) }.getOrNull()

    private fun parseOrThrow(text: String): FestivalCatalog {
        val root = Json.parseToJsonElement(text).jsonObject
        val version = (root["version"] as? JsonPrimitive)?.let { it.contentOrNull?.toLongOrNull() } ?: 0L
        val list = root["festivals"]?.jsonArray ?: error("no festivals")
        val out = list.map { festival(it.jsonObject) }
        require(out.map { it.id }.toSet().size == out.size) { "duplicate id" }
        return FestivalCatalog(version, out)
    }

    private fun str(o: JsonObject, k: String, max: Int = 200): String {
        val v = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("missing $k")
        require(v.isNotBlank() && v.length <= max) { "bad $k" }
        return v
    }

    private fun int(o: JsonObject, k: String): Int = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: error("missing $k")

    private val DEFAULT_TIME = LocalTime.of(10, 0)

    private fun festival(o: JsonObject): Festival {
        val id = str(o, "id").also { require(ids.matches(it)) { "bad id" } }
        val category = FestivalCategory.of(str(o, "category")) ?: error("bad category")
        val time = (o["notifyLocalTime"] as? JsonPrimitive)?.takeIf { it.isString }?.let { LocalTime.parse(it.content) } ?: DEFAULT_TIME
        val enabled = (o["enabled"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: true
        val bodies = (o["bodyTemplates"] as? JsonArray)?.map { e ->
            (e as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() && it.content.length <= 300 }?.content ?: error("bad bodyTemplates")
        } ?: listOf(str(o, "bodyTemplate", 300))
        require(bodies.isNotEmpty()) { "no body" }
        val rec = o["recurrence"]
        val recurrence = if (rec is JsonObject) recurrence(rec) else shortRecurrence(str(o, "recurrence", 20), o["dates"]?.jsonObject ?: error("no dates"))
        val duration = ((o["dates"] as? JsonObject)?.get("durationDays") as? JsonPrimitive)?.intOrNull?.coerceIn(1, 14) ?: 1
        return Festival(
            id, str(o, "name", 60), category, recurrence, time,
            str(o, "titleTemplate", 120), bodies.first(), int(o, "priority"), enabled,
            bodies, duration, PersonalizationParser.parse(o["personalization"] as? JsonObject),
        )
    }

    /** The newer catalogue: `"recurrence": "annual"` plus a `dates` object. Annual and periodic both mean once a year. */
    private fun shortRecurrence(kind: String, d: JsonObject): Recurrence = when (kind) {
        "annual", "periodic" -> {
            val m = int(d, "month"); val day = int(d, "day")
            require(m in 1..12 && day in 1..YearMonth.of(2024, m).lengthOfMonth()) { "bad date" }
            Recurrence.Fixed(m, day)
        }
        "monthly" -> int(d, "dayOfMonth").also { require(it in 1..28) { "bad dayOfMonth" } }.let { Recurrence.Monthly(it) }
        "weekly" -> {
            val n = int(d, "dayOfWeek")
            require(n in 0..7) { "bad dayOfWeek" }
            Recurrence.Weekly(DayOfWeek.of(if (n == 0) 7 else n)) // 0 and 7 are Sunday, 1 Monday ... 6 Saturday
        }
        "lunar" -> when (str(d, "lunarEvent")) {
            "spring_festival", "lunar_new_year" -> Recurrence.Rule("lunar_new_year")
            "holi" -> Recurrence.Rule("holi")
            "diwali" -> Recurrence.Rule("diwali")
            else -> error("unknown lunarEvent")
        }
        else -> error("unknown recurrence")
    }

    private fun recurrence(o: JsonObject): Recurrence = when (str(o, "type")) {
        "fixed" -> {
            val m = int(o, "month"); val d = int(o, "day")
            require(m in 1..12 && d in 1..YearMonth.of(2024, m).lengthOfMonth()) { "bad date" } // 2024: Feb 29 allowed
            Recurrence.Fixed(m, d)
        }
        "nth_weekday" -> {
            val m = int(o, "month"); val n = int(o, "nth")
            require(m in 1..12 && n in 1..5) { "bad nth_weekday" }
            Recurrence.NthWeekday(m, weekday(o["weekday"]), n)
        }
        "table" -> {
            val dates = (o["dates"] as? JsonArray ?: error("no dates")).map { e ->
                val s = (e as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("bad date")
                try { LocalDate.parse(s) } catch (_: DateTimeException) { error("bad date") }
            }
            require(dates.isNotEmpty()) { "empty table" }
            Recurrence.Table(dates.sorted())
        }
        "rule" -> {
            val name = str(o, "name")
            require(name in CalendarRules.KNOWN) { "unknown rule" }
            if (name == "hijri") {
                val m = int(o, "month"); val d = int(o, "day")
                require(m in 1..12 && d in 1..30) { "bad hijri date" }
                Recurrence.Rule(name, m, d)
            } else Recurrence.Rule(name)
        }
        else -> error("unknown recurrence")
    }

    /** "THU", "thursday" or an ISO number 1 (Monday) to 7 (Sunday). */
    private fun weekday(e: JsonElement?): DayOfWeek {
        val p = e as? JsonPrimitive ?: error("no weekday")
        p.intOrNull?.takeIf { !p.isString }?.let { return DayOfWeek.of(it) }
        val s = p.content.trim().uppercase()
        return DayOfWeek.entries.firstOrNull { it.name == s || it.name.take(3) == s } ?: error("bad weekday")
    }

    /**
     * Bundled festivals plus the remote ones: same id = the remote entry wins, new ids are added. The version is the
     * remote one when it is higher. A null [remote] (absent or invalid) returns [asset] unchanged.
     */
    fun merge(asset: FestivalCatalog, remote: FestivalCatalog?): FestivalCatalog {
        if (remote == null) return asset
        val byId = LinkedHashMap<String, Festival>()
        asset.festivals.forEach { byId[it.id] = it }
        remote.festivals.forEach { byId[it.id] = it }
        return FestivalCatalog(maxOf(asset.version, remote.version), byId.values.toList())
    }
}
