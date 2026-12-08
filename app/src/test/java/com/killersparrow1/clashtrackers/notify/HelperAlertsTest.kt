package com.killersparrow1.clashtrackers.notify

import com.killersparrow1.clashtrackers.core.ExportParser
import com.killersparrow1.clashtrackers.core.ParseResult
import org.junit.Assert.assertEquals
import org.junit.Test

class HelperAlertsTest {
    private val export = (ExportParser.parse(
        """{"tag":"#T","timestamp":1000,"helpers":[
            {"data":93000000,"lvl":8,"helper_cooldown":600},
            {"data":93000001,"lvl":12},
            {"data":93000002,"lvl":7,"helper_cooldown":900}],
          "buildings":[{"data":1000001,"lvl":19,"cnt":1}]}""",
    ) as ParseResult.Success).export

    @Test fun onlyApprenticeAndLabAssistantWithAFutureCooldownGetAnAlert() {
        val up = HelperAlerts.upcoming(export, "#T", "Me", now = 1100)
        assertEquals(listOf(93000000), up.map { it.helperId })
        assertEquals(1600L, up[0].readyAt)
        assertEquals(emptyList<HelperAlerts.Entry>(), HelperAlerts.upcoming(export, "#T", "Me", now = 1600))
    }

    @Test fun entriesSurviveStorage() {
        val e = HelperAlerts.Entry("#T", 93000000, 1600, "Me | Main")
        assertEquals(e, HelperAlerts.Entry.decode(e.encode()))
    }
}
