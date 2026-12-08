package com.killersparrow1.clashtrackers.core.festival

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteCatalogTest {
    private fun file(vararg names: String) = names.map(::File).first { it.exists() }
    private val bundled get() = FestivalCatalogParser.parse(file("src/main/assets/festivals.json", "app/src/main/assets/festivals.json").readText())!!

    @Test fun theOverrideFileInTheRepoIsValid() {
        val remote = FestivalCatalogParser.parse(file("../config/festivals.json", "config/festivals.json").readText())
        assertNotNull(remote)
        assertEquals(bundled.festivals.size, FestivalCatalogParser.merge(bundled, remote).festivals.size - remote!!.festivals.count { r -> bundled.festivals.none { it.id == r.id } })
    }

    @Test fun anOverrideReplacesByIdAndAddsNewOnes() {
        val first = bundled.festivals.first()
        val text = """{"version":9,"festivals":[
            {"id":"${first.id}","name":"Changed","category":"celebrate","recurrence":"annual","dates":{"month":1,"day":1},"priority":50,
             "titleTemplate":"Hi {username}","bodyTemplates":["New wording"]},
            {"id":"brand_new_day","name":"Brand new","category":"celebrate","recurrence":"annual","dates":{"month":6,"day":6},"priority":40,
             "titleTemplate":"Hello","bodyTemplates":["A new festival"]}]}"""
        val merged = FestivalCatalogParser.merge(bundled, FestivalCatalogParser.parse(text))
        assertEquals("Changed", merged.festivals.first { it.id == first.id }.name)
        assertTrue(merged.festivals.any { it.id == "brand_new_day" })
        assertEquals(bundled.festivals.size + 1, merged.festivals.size)
    }

    @Test fun aBrokenFileLeavesTheBundledFestivals() {
        assertNull(FestivalCatalogParser.parse("""{"version":2,"festivals":[{"id":"x"}]}"""))
        assertEquals(bundled, FestivalCatalogParser.merge(bundled, FestivalCatalogParser.parse("nonsense")))
    }
}
