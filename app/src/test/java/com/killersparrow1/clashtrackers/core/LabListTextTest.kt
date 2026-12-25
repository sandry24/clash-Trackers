package com.killersparrow1.clashtrackers.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lab priority list as text, for editing and for AI assistants. */
class LabListTextTest {
    private val names = linkedMapOf(
        1 to "Dragon", 2 to "Baby Dragon", 3 to "Dragon Rider", 4 to "Golem", 5 to "Ice Golem", 6 to "P.E.K.K.A", 7 to "Healer", 8 to "Healing Spell",
        9 to "Clone Spell", 10 to "Bat Spell", 11 to "Battle Blimp", 12 to "Electro Dragon", 13 to "Witch", 14 to "Skeleton Spell", 15 to "Wall Breaker",
        16 to "Apprentice Warden", 17 to "Poison Spell", 18 to "Giant",
    )
    private fun parse(text: String) = LabListText.parse(text, names.keys) { names.getValue(it) }

    @Test fun theListComesBackAsItWasWritten() {
        val order = listOf(9, 7, 6, 3, 1, 2, 5, 4, 12, 11, 10)
        assertEquals(LabListText.Parsed(order, emptyList()), parse(LabListText.format(order) { names.getValue(it) }))
    }

    @Test fun numbersBulletsLevelsAndNotesAreIgnored() {
        val text = """
            1. Clone Spell
            2) **Healer** (5 → 6), 4 days
            - Ice Golem: great with Yetis
            * P.E.K.K.A - slow
            • Dragon Rider level 3
            07. Electro Dragon | level 2 of 4, 11.5 days left
            [ ] Golem to 10
        """.trimIndent()
        assertEquals(LabListText.Parsed(listOf(9, 7, 5, 6, 3, 12, 4), emptyList()), parse(text))
    }

    @Test fun shortNamesPluralsAndCaseWork() {
        assertEquals(listOf(9, 6, 12, 15, 14, 18, 13, 10), parse("clone\npekka\nedrag\nWALL BREAKERS\nskeleton spells\ngiants\nwitches\nbat").ids)
    }

    @Test fun oneNameIsNeverTakenForAnother() {
        assertEquals(listOf(2, 1, 3, 5, 4, 11, 10, 7, 8), parse("Baby Dragon\nDragon\nDragon Rider\nIce Golem\nGolem\nBattle Blimp\nBat Spell\nHealer\nHealing Spell").ids)
        // Not a troop here: reported, not read as a Bat Spell or a Dragon.
        val odd = parse("Battle Ram\nDragon Duke")
        assertTrue(odd.ids.isEmpty())
        assertEquals(listOf("Battle Ram", "Dragon Duke"), odd.unknown)
    }

    @Test fun severalNamesOnOneLine() {
        assertEquals(listOf(9, 7, 17), parse("Clone, Healer, Poison").ids)
        assertEquals(listOf(9, 7, 17), parse("Clone > Healer > Poison Spell").ids)
        assertEquals(listOf(9, 7), parse("Clone \u2192 Healer").ids)
        assertEquals(LabListText.Parsed(listOf(9, 7), listOf("Barrel")), parse("Clone, Barrel, Healer"))
    }

    @Test fun onlyTheCodeBlockOfAnAnswerIsRead() {
        val answer = "Dragon Rider should wait. Here is your list:\n\n```text\nClone Spell\nHealer\n```\n\nGolem\nis last because it is slow."
        assertEquals(LabListText.Parsed(listOf(9, 7), emptyList()), parse(answer))
    }

    @Test fun aSentenceStartingWithANameIsNotAnEntry() {
        val p = parse("My order:\nHealer is good so it goes up\nClone Spell")
        assertEquals(listOf(9), p.ids)
        assertEquals(listOf("Healer is good so it goes up"), p.unknown)
    }

    @Test fun aNameTwiceCountsOnce() = assertEquals(listOf(9, 7), parse("Clone\nHealer\nClone").ids)

    @Test fun theTextForAnAssistantCanBePastedBack() {
        val items = listOf(LabListText.Item("Clone Spell", "level 5 of 6, 4.0 days left"), LabListText.Item("Dragon Rider", "not unlocked yet, 6.0 days to max"))
        val text = LabListText.forAssistant(13, 41, items)
        assertTrue("Town Hall 14 in about 41 days" in text)
        assertEquals(listOf(9, 3), parse(text).ids)
        assertFalse("41 days" in LabListText.forAssistant(13, 0, items))
    }

    @Test fun everyRealNameIsReadAsItself() {
        val file = java.io.File("src/main/assets/max_data.json")
        org.junit.Assume.assumeTrue(file.isFile)
        val names = NameMap.fromJson(java.io.File("src/main/assets/names.json").readText())
        val ids = MaxData.fromJson(file.readText()).items.filter { it.value.kind == 'l' && names.has(it.key) }.keys.sorted()
        assertTrue(ids.size > 40)
        for (id in ids) assertEquals(names.name(id), names.name(id), names.name(LabListText.parse(names.name(id), ids, names::name).ids.single()))
        assertEquals(ids.map(names::name).distinct().size, LabListText.parse(LabListText.format(ids, names::name), ids, names::name).ids.size)
    }
}
