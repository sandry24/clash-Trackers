package com.killersparrow1.clashtrackers.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HelperStatusTest {
    private fun export(extra: String) = (ExportParser.parse(
        """{"tag":"#T","timestamp":1000,"helpers":[
            {"data":93000000,"lvl":8,"helper_cooldown":600},
            {"data":93000001,"lvl":12,"helper_cooldown":600},
            {"data":93000002,"lvl":7}$extra],
          "buildings":[{"data":1000001,"lvl":19,"cnt":1}]}""",
    ) as ParseResult.Success).export

    @Test fun cooldownCountsDownFromTheExportTime() {
        val e = export("")
        val during = HelperStatuses.compute(e, 1100)
        assertEquals(HelperState.COOLDOWN, during[0].state)
        assertEquals(1600L, during[0].until)
        assertEquals(HelperState.READY, HelperStatuses.compute(e, 1600)[0].state)
    }

    @Test fun alchemistHasNoStateAndProspectorAppearsOnlyWhenListed() {
        assertEquals(listOf(93000000, 93000001, 93000002), HelperStatuses.compute(export(""), 1000).map { it.dataId })
        val withProspector = HelperStatuses.compute(export(""",{"data":93000003,"lvl":3}"""), 1000)
        assertEquals(listOf(93000000, 93000001, 93000002, 93000003), withProspector.map { it.dataId })
        assertEquals(HelperState.LEVEL_ONLY, withProspector[2].state)
        assertNull(withProspector[3].until)
    }
}
