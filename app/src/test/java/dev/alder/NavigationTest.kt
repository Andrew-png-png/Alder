package dev.alder

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationTest {
    @Test
    fun aPressMovesAtOnce() = assertTrue(rowHoldAllows(repeatCount = 0, sinceLastMs = 0))

    @Test
    fun aHeldRemoteStepsEveryTwoHundredMilliseconds() {
        assertFalse(rowHoldAllows(repeatCount = 1, sinceLastMs = 199))
        assertTrue(rowHoldAllows(repeatCount = 1, sinceLastMs = 200))
        assertTrue(rowHoldAllows(repeatCount = 7, sinceLastMs = 900))
    }
}
