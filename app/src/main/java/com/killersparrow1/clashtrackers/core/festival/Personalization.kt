package com.killersparrow1.clashtrackers.core.festival

import java.time.LocalDate
import kotlin.random.Random
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

/** The tone of a wish. [RAGEBAIT] is never picked unless the caller lists it as allowed. */
enum class WishStyle(val key: String) {
    MEME("meme"), ROAST("roast"), FUNNY("funny"), HYPE("hype"), NERD("nerd"), COZY("cozy"), RAGEBAIT("ragebait");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key }
        /** Every style but ragebait. */
        val EVERYDAY = listOf(MEME, ROAST, FUNNY, HYPE, NERD, COZY)
    }
}

/** How far the village is from the end of the game, as far as the data shows. UNKNOWN is never treated as maxed. */
enum class Progression { PROGRESSING, NEARLY_MAXED, PARTIALLY_MAXED, FULLY_MAXED, UNKNOWN }

enum class Operator(val key: String) {
    EQUALS("equals"), GREATER_THAN("greater_than"), LESS_THAN("less_than");

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } }
}

/** One condition on one village fact. [value] is a Boolean, a Double or a String. */
data class Condition(val field: String, val operator: Operator, val value: Any)

data class WishRule(val id: String, val priority: Int, val condition: Condition, val messages: Map<WishStyle, String>)

data class Personalization(val enabled: Boolean, val rules: List<WishRule>)

object PersonalizationParser {
    /** A festival without the block, or with a block that is switched off or unreadable, gets null and keeps its plain templates. */
    fun parse(o: JsonObject?): Personalization? {
        o ?: return null
        val enabled = (o["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true
        val rules = (o["rules"] as? JsonArray)?.mapNotNull { rule(it) } ?: emptyList()
        return Personalization(enabled, rules)
    }

    // A rule that cannot be read is dropped on its own; the rest of the festival still works.
    private fun rule(e: kotlinx.serialization.json.JsonElement): WishRule? = runCatching {
        val o = e.jsonObject
        val id = (o["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        val priority = (o["priority"] as? JsonPrimitive)?.doubleOrNull?.toInt() ?: 0
        val w = o["when"]?.jsonObject ?: return null
        val field = (w["field"] as? JsonPrimitive)?.content ?: return null
        val op = Operator.of((w["operator"] as? JsonPrimitive)?.content) ?: return null
        val v = w["value"] as? JsonPrimitive ?: return null
        val value: Any = if (v.isString) v.content else v.booleanOrNull ?: v.doubleOrNull ?: return null
        val messages = LinkedHashMap<WishStyle, String>()
        (o["messages"]?.jsonObject ?: return null).forEach { (k, m) ->
            val style = WishStyle.of(k) ?: return@forEach
            (m as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.let { messages[style] = it.content }
        }
        if (messages.isEmpty()) return null
        WishRule(id, priority, Condition(field, op, value), messages)
    }.getOrNull()
}

/** A plain description of a village, built from the import. Anything the import does not carry stays null or missing. */
data class VillageSnapshot(
    val townHall: Int?,
    val builderTotal: Int? = null,
    val builderBusy: Int? = null,
    val labBusy: Boolean? = null,
    /** Per group (walls, heroes, pets, equipment, troops, spells, siege, traps, buildings, defences, crafted). */
    val groups: Map<String, GroupLevels> = emptyMap(),
    val capitalHallLevel: Int? = null,
    val builderHallLevel: Int? = null,
    val warStars: Int? = null,
    /** Running upgrades per category (builders, lab, pets): where the player keeps their builders busy. */
    val activeByCategory: Map<String, Int> = emptyMap(),
)

/** Levels owned against the levels possible at this Town Hall; [items] says per item (by camelCase name) whether it is maxed. */
data class GroupLevels(val have: Long, val max: Long, val items: Map<String, Boolean> = emptyMap()) {
    val maxed: Boolean get() = max > 0 && have >= max
}

object VillageFacts {
    /** The groups that decide how far along the village is. */
    private val COUNTED = listOf("buildings", "defences", "crafted", "traps", "heroes", "pets", "walls", "equipment", "troops", "spells", "siege")

    fun progression(s: VillageSnapshot): Progression {
        val g = COUNTED.mapNotNull { s.groups[it] }.filter { it.max > 0 }
        if (g.isEmpty()) return Progression.UNKNOWN
        if (g.all { it.maxed }) return Progression.FULLY_MAXED
        val share = g.sumOf { it.have }.toDouble() / g.sumOf { it.max }
        return when {
            share >= 0.95 -> Progression.NEARLY_MAXED
            g.any { it.maxed } -> Progression.PARTIALLY_MAXED
            else -> Progression.PROGRESSING
        }
    }

    /** Every fact the village really has, by the names the festival rules use. Facts it does not have are simply absent. */
    fun facts(s: VillageSnapshot): Map<String, Any> {
        val f = LinkedHashMap<String, Any>()
        s.townHall?.let { f["th"] = it.toDouble() }
        val state = progression(s)
        if (state != Progression.UNKNOWN) f["progressionState"] = state.name
        if (s.builderTotal != null && s.builderBusy != null) {
            val busy = s.builderBusy.coerceIn(0, s.builderTotal)
            f["builders.busy"] = busy.toDouble()
            f["builders.free"] = (s.builderTotal - busy).toDouble()
        }
        s.labBusy?.let { f["lab.isBusy"] = it }
        for ((name, g) in s.groups) {
            if (g.max <= 0) continue
            f["$name.isMaxed"] = g.maxed
            for ((item, maxed) in g.items) f["$name.$item.isMaxed"] = maxed
        }
        s.capitalHallLevel?.let { f["capitalHall.level"] = it.toDouble() }
        s.builderHallLevel?.let { f["builderHall.level"] = it.toDouble() }
        s.warStars?.let { f["warStars"] = it.toDouble() }
        return f
    }

    /** "Electro Dragon" -> electroDragon; "Hog Rider" also answers to hog (the key the catalogue uses). */
    fun itemKey(name: String): String {
        val words = name.replace(".", "").split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return ""
        return words.first().lowercase() + words.drop(1).joinToString("") { it.lowercase().replaceFirstChar { c -> c.uppercase() } }
    }

    /** Extra names for one item: the first word of two-word troops the catalogue shortens. */
    fun aliases(key: String): List<String> = if (key == "hogRider") listOf("hog") else emptyList()
}

/** The result of choosing a wish text. [ruleId] and [style] are null when the plain template was used. */
data class Composed(val text: String, val ruleId: String?, val style: WishStyle?)

object FestivalPersonalizer {
    private val placeholder = Regex("\\{(\\w+)\\}")

    /** True when [c] holds for [facts]. A fact that is not there never matches; PROGRESSING also covers the unfinished states. */
    fun matches(c: Condition, facts: Map<String, Any>): Boolean {
        val actual = facts[c.field] ?: return false
        return when (c.operator) {
            Operator.EQUALS -> when {
                c.field == "progressionState" && c.value == "PROGRESSING" ->
                    actual in setOf("PROGRESSING", "NEARLY_MAXED", "PARTIALLY_MAXED")
                actual is Double && c.value is Double -> actual == c.value
                else -> actual == c.value
            }
            Operator.GREATER_THAN -> actual is Double && c.value is Double && actual > c.value
            Operator.LESS_THAN -> actual is Double && c.value is Double && actual < c.value
        }
    }

    /** In a fully maxed village only rules that celebrate it may speak: nothing that asks for an upgrade. */
    fun maxedSafe(r: WishRule): Boolean {
        val c = r.condition
        if (c.field == "progressionState") return c.value == "FULLY_MAXED"
        return c.field.endsWith(".isMaxed") && c.operator == Operator.EQUALS && c.value == true
    }

    private fun values(username: String?, f: Festival, date: LocalDate, facts: Map<String, Any>): Map<String, String> {
        val m = HashMap<String, String>()
        m["username"] = FestivalPlanner.displayName(username)
        m["name"] = f.name
        m["year"] = date.year.toString()
        (facts["th"] as? Double)?.let { m["th"] = "TH${it.toInt()}" }
        (facts["builders.free"] as? Double)?.let { m["idleBuilders"] = it.toInt().toString() }
        (facts["capitalHall.level"] as? Double)?.let { m["capitalHall"] = it.toInt().toString() }
        (facts["builderHall.level"] as? Double)?.let { m["builderHall"] = it.toInt().toString() }
        (facts["warStars"] as? Double)?.let { m["warStars"] = it.toInt().toString() }
        return m
    }

    private fun fill(template: String, values: Map<String, String>): String? {
        var ok = true
        val out = placeholder.replace(template) { m -> values[m.groupValues[1]] ?: run { ok = false; "" } }
        return out.takeIf { ok }
    }

    /** A rusher hears about the gap between buildings and heroes; a maxer about milestones. Small enough not to jump bands. */
    fun playstyleBonus(r: WishRule, b: UserBehaviorProfile?): Int = when (b?.playstyle) {
        Playstyle.RUSHER -> if (r.condition.field.startsWith("heroes.")) 15 else 0
        Playstyle.MAXER -> if (maxedSafe(r)) 15 else 0
        else -> 0
    }

    /** The plain template for [date], rotating through the festival's bodyTemplates. */
    fun plain(f: Festival, date: LocalDate, username: String?): String {
        val list = f.bodyTemplates.ifEmpty { listOf(f.bodyTemplate) }
        val t = list[Math.floorMod(date.toEpochDay().toInt() + f.id.hashCode(), list.size)]
        return FestivalPlanner.render(t, username, f.name, date.year)
    }

    /**
     * The wish for [f] on [date]. Rules are tried best first (priority, then ones not used lately); the first rule that holds,
     * has every placeholder it needs and has a message in an allowed style wins. Nothing fits (no village, no rule, no
     * data): the plain template. The style is random among the allowed ones and avoids [lastStyle] when it can.
     */
    fun compose(
        f: Festival, date: LocalDate, snapshot: VillageSnapshot?, username: String?,
        allowed: List<WishStyle> = WishStyle.EVERYDAY, recentRules: List<String> = emptyList(), lastStyle: WishStyle? = null,
        random: Random = Random(date.toEpochDay() * 31 + f.id.hashCode()),
        /** Chooses among the usable styles; when null a random one that is not [lastStyle] is taken. */
        choose: ((List<WishStyle>) -> WishStyle)? = null,
        /** What the app has learned about the player; it only reorders rules, it is never put in the text. */
        behavior: UserBehaviorProfile? = null,
    ): Composed {
        val p = f.personalization
        if (p == null || !p.enabled || snapshot == null) return Composed(plain(f, date, username), null, null)
        val facts = VillageFacts.facts(snapshot)
        val maxed = facts["progressionState"] == Progression.FULLY_MAXED.name
        val vals = values(username, f, date, facts)
        val candidates = p.rules
            .filter { matches(it.condition, facts) && (!maxed || maxedSafe(it)) }
            .sortedWith(compareByDescending<WishRule> { it.priority + playstyleBonus(it, behavior) }
                .thenByDescending { behavior?.categoryBias?.get(BehaviorModel.categoryOf(it.condition.field)) ?: 0f })
        for (pass in 0..1) {
            for (r in candidates) {
                if (pass == 0 && r.id in recentRules) continue
                val usable = allowed.filter { s -> r.messages[s]?.let { fill(it, vals) } != null }
                if (usable.isEmpty()) continue
                val pool = usable.filter { it != lastStyle }.ifEmpty { usable }
                val style = choose?.invoke(pool) ?: pool[random.nextInt(pool.size)]
                return Composed(fill(r.messages.getValue(style), vals)!!, r.id, style)
            }
        }
        return Composed(plain(f, date, username), null, null)
    }
}
