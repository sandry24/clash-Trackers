package com.killersparrow1.clashtrackers.core.festival

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StyleBanditTest {
    private val all = WishStyle.EVERYDAY

    @Test fun untriedStylesAreExploredFirst() {
        val stats = all.drop(1).associateWith { StyleStat(pulls = 5, affinity = 0.5) }
        assertEquals(all.first(), StyleBandit.choose(all, stats, random = Random(1)))
    }

    @Test fun aLikedStyleWinsOnceEverythingHasBeenTried() {
        val stats = all.associateWith { StyleStat(10, 0.5) } + (WishStyle.NERD to StyleStat(10, 0.9))
        assertEquals(WishStyle.NERD, StyleBandit.choose(all, stats, random = Random(2)))
    }

    @Test fun lastStyleIsSkippedUnlessItIsTheOnlyOne() {
        val stats = all.associateWith { StyleStat(10, 0.5) } + (WishStyle.NERD to StyleStat(10, 0.9))
        assertNotEquals(WishStyle.NERD, StyleBandit.choose(all, stats, last = WishStyle.NERD, random = Random(3)))
        assertEquals(WishStyle.NERD, StyleBandit.choose(listOf(WishStyle.NERD), stats, last = WishStyle.NERD))
    }

    @Test fun moreLikeThisAddsTwoTenthsAndStaysInRange() {
        val s = StyleBandit.adjusted(StyleStat(1, 0.5), StyleBandit.MORE_LIKE_THIS)
        assertEquals(0.7, s.affinity, 1e-9)
        assertEquals(1.0, StyleBandit.adjusted(StyleStat(0, 0.95), 0.2).affinity, 1e-9)
        assertEquals(0.0, StyleBandit.adjusted(StyleStat(0, 0.05), -0.1).affinity, 1e-9)
    }

    @Test fun statsSurviveEncodingAndBadTextIsIgnored() {
        val m = mapOf(WishStyle.MEME to StyleStat(3, 0.7), WishStyle.COZY to StyleStat(0, 0.4))
        assertEquals(m, StyleBandit.decode(StyleBandit.encode(m)))
        assertTrue(StyleBandit.decode("junk;meme,x,y;;").isEmpty())
        assertTrue(StyleBandit.decode(null).isEmpty())
    }
}
