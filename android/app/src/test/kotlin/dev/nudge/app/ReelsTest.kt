package dev.nudge.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ReelsTest {
    private fun seen(vararg pages: Int) = Reels().let { r -> pages.count(r::isNew) }

    @Test fun eachOneOnce() { assertEquals(0, seen()); assertEquals("many events for each swipe", 3, seen(0, 0, 0, 1, 1, 2, 2)) }
    @Test fun goingBackDoesntCount() = assertEquals(4, seen(0, 1, 2, 1, 0, 1, 2, 3))
    @Test fun openingThemAgain() = assertEquals(7, seen(0, 1, 2, 3, 4, 0, 1))
    @Test fun noPosition() = assertEquals(0, seen(-1, -1))
    @Test fun bubble() {
        assertEquals("12 min now · 1 h 5 min today", bubbleText(12 * 60_000L, 65 * 60_000L, null))
        assertEquals("0 min now · 0 min today\n1 reel today", bubbleText(0, 0, 1)); assertEquals("0 min now · 0 min today\n0 reels today", bubbleText(0, 0, 0))
    }
}
