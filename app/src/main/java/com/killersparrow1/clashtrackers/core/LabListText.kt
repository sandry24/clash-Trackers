package com.killersparrow1.clashtrackers.core

/**
 * The lab priority list as plain text, one name per line and the most important first, so it can be written by an AI
 * assistant, edited anywhere and pasted back.
 *
 * Reading is forgiving, since assistants add numbers, bullets, notes and a few words around the list:
 * `1. Clone Spell`, `- Healer (5 to 6): great support`, `pekka` and `Clone, Healer, Poison` all work. When the text has a
 * code block, only the block is read. A line that starts with a name but goes on as a sentence is not taken as an entry.
 */
object LabListText {
    /** @param ids the troops and spells found, in order, each once. [unknown]: the lines that are none of them. */
    data class Parsed(val ids: List<Int>, val unknown: List<String>)

    /** Short names players use, next to the full name (and the name without "Spell"). */
    private val ALIASES = mapOf(
        "edrag" to "electro dragon", "e drag" to "electro dragon", "loon" to "balloon", "invis" to "invisibility spell", "eq" to "earthquake spell",
        "hog" to "hog rider", "valk" to "valkyrie", "wb" to "wall breaker", "barb" to "barbarian", "lava" to "lava hound",
        "drag" to "dragon", "baby drag" to "baby dragon", "drag rider" to "dragon rider", "zap" to "lightning spell", "blimp" to "battle blimp",
        "heal" to "healing spell", "skelly" to "skeleton spell",
    )

    /** After a name, these words still belong to an entry (`Healer level 6`, `Clone to 6`); others make it a sentence. */
    private val LEVEL_WORDS = setOf("level", "lvl", "lv", "to", "max", "maxed")

    fun format(ids: List<Int>, name: (Int) -> String): String = ids.joinToString("\n") { name(it) }

    /** One line of the list for an assistant: [note] says where it stands ("level 5 of 6, 4 days left"). */
    data class Item(val name: String, val note: String)

    /**
     * What to send to an AI assistant: the question, how to answer so the app can read it, and every name with its level
     * and research time. In English on purpose, like the names in the list. [daysToReady]: days to the TH-ready date.
     */
    fun forAssistant(townHall: Int, daysToReady: Long, items: List<Item>): String = buildString {
        appendLine("I play Clash of Clans, Town Hall $townHall. Put my Laboratory research in the best order for me.")
        appendLine()
        appendLine("The lab works from the top of the list, one thing at a time, and takes each to its max for this Town Hall before the next.")
        if (daysToReady > 0) appendLine("I go to Town Hall ${townHall + 1} in about $daysToReady days, so what I need most has to fit in that time.")
        appendLine("If you don't know which armies I use, ask me first.")
        appendLine()
        appendLine("Answer with the whole list in one code block: one name per line, the most important first, written exactly as below, and nothing else in the block.")
        appendLine("Keep every name in it, also the maxed ones and those I have not unlocked yet: their place counts later.")
        appendLine()
        appendLine("My current order:")
        items.forEach { appendLine("${it.name} | ${it.note}") }
    }.trimEnd()

    /** Reads a list written by a person or an AI assistant; [items] are the ids it may contain. */
    fun parse(text: String, items: Collection<Int>, name: (Int) -> String): Parsed {
        val keys = keys(items, name)
        val ids = LinkedHashSet<Int>()
        val unknown = mutableListOf<String>()
        for (raw in listLines(text)) {
            val line = raw.replace(Regex("\\([^)]*\\)|\\[[^\\]]*]"), " ").trim()
            val single = entry(line, keys)
            // "Clone, Healer, Poison": several names on one line (what is not one of them is reported).
            val parts = line.split(',', ';', '>', '\u2192').filter { it.isNotBlank() }.map { it.trim() to entry(it, keys) }
            when {
                parts.count { it.second != null } > 1 -> parts.forEach { (part, id) -> if (id != null) ids += id else unknown += part }
                single != null -> ids += single
                line.any(Char::isLetter) && !line.endsWith(':') && !line.startsWith('#') -> unknown += raw.trim()
            }
        }
        return Parsed(ids.toList(), unknown)
    }

    /** The lines to read: those of the code blocks when there are any, else all. */
    private fun listLines(text: String): List<String> {
        val lines = text.lines()
        if (lines.count { it.trim().startsWith("```") } < 2) return lines.filter { !it.trim().startsWith("```") }
        var inside = false
        return lines.filter { l -> if (l.trim().startsWith("```")) { inside = !inside; false } else inside }
    }

    /** Lower case words of letters and digits; "P.E.K.K.A" is one word, and every other sign separates. */
    private fun words(s: String): List<String> =
        s.lowercase().replace(Regex("[.'\u2019*_`]"), "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** Words to id, longest first so "Ice Golem" is not read as anything shorter. */
    private fun keys(items: Collection<Int>, name: (Int) -> String): List<Pair<List<String>, Int>> {
        val byName = items.associateBy { words(name(it)) }
        val all = LinkedHashMap<List<String>, Int>(byName)
        // Without "Spell", unless a troop has that very name.
        for ((w, id) in byName) if (w.size > 1 && w.last() == "spell") all.putIfAbsent(w.dropLast(1), id)
        for ((alias, full) in ALIASES) byName[words(full)]?.let { all.putIfAbsent(words(alias), it) }
        return all.toList().sortedByDescending { it.first.size }
    }

    /** The troop or spell a line stands for, or null. */
    private fun entry(line: String, keys: List<Pair<List<String>, Int>>): Int? {
        // The number or bullet in front ("12." or "3)" or "-"). A dot inside a name stays.
        val body = line.trim().replace(Regex("^[^\\p{L}\\p{N}]*(\\d+\\s*[.):\\-]?\\s*)?[^\\p{L}\\p{N}]*"), "")
        // Only the part before a dash, colon or comma is the name; what follows is a note.
        val cut = body.split(Regex("\\s[-\u2013\u2014|]+\\s|[:,;]")).first()
        val w = words(cut)
        for ((key, id) in keys) {
            if (w.size < key.size || !key.indices.all { same(w[it], key[it]) }) continue
            if (w.drop(key.size).all { it in LEVEL_WORDS || it.all(Char::isDigit) }) return id
        }
        return null
    }

    /** The same word, also in the plural ("Giants", "Witches"). */
    private fun same(typed: String, word: String) = typed == word || typed == word + "s" || typed == word + "es"
}
