package com.haseen.guard.monitor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DevOptionsGuardTest {
    private val min = 60_000L
    private val t0 = 1_700_000_000_000L

    @Test fun lockedPhoneTurnsDeveloperOptionsOff() {
        assertTrue(DevOptionsGuard.shouldTurnOff(locked = true, devOptionsOn = true, inSetupWindow = false))
    }

    @Test fun setupModeLeavesThemAlone() {
        assertFalse(DevOptionsGuard.shouldTurnOff(locked = false, devOptionsOn = true, inSetupWindow = false))
    }

    @Test fun fortressSetupWindowAllowsThemForThirtyMinutes() {
        assertFalse(DevOptionsGuard.shouldTurnOff(locked = true, devOptionsOn = true, inSetupWindow = true))
        assertTrue(DevOptionsGuard.setupWindowOpen(t0 + 29 * min, t0))
        assertFalse(DevOptionsGuard.setupWindowOpen(t0 + 30 * min, t0))
        assertFalse(DevOptionsGuard.setupWindowOpen(t0, 0))
    }

    @Test fun setupWindowOpensOnceADay() {
        assertTrue(DevOptionsGuard.canStartSetup(t0, 0))
        assertTrue(DevOptionsGuard.canStartSetup(t0 + 5 * min, t0)) // same window, pressing again
        assertFalse(DevOptionsGuard.canStartSetup(t0 + 60 * min, t0))
        assertTrue(DevOptionsGuard.canStartSetup(t0 + 24 * 60 * min, t0))
    }

    @Test fun aClockSetBackGivesNoNewWindow() {
        assertFalse(DevOptionsGuard.canStartSetup(t0, t0 + 60 * min))
    }
}
