package com.haseen.guard.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FortressExitTest {
    private val day = 24 * 60 * 60_000L
    private val locked = GuardState(committed = true)

    @Test fun setupModeNeedsNoWait() {
        assertTrue(PolicyEngine.fortressExitAllowed(GuardState()))
        assertNull(PolicyEngine.requestFortressExit(GuardState()))
    }

    @Test fun lockedPhoneCantLeaveWithoutARequest() {
        assertFalse(PolicyEngine.fortressExitAllowed(locked))
    }

    @Test fun exitOpensOnlyAfterSevenDays() {
        val requested = PolicyEngine.requestFortressExit(locked)!!
        val almost = PolicyEngine.advance(requested, 7 * day - 1)
        assertFalse(PolicyEngine.fortressExitAllowed(almost))
        val ready = PolicyEngine.advance(almost, 1)
        assertTrue(PolicyEngine.fortressExitAllowed(ready))
    }

    @Test fun anUnusedExitLapsesAfterADay() {
        val requested = PolicyEngine.requestFortressExit(locked)!!
        val lapsed = PolicyEngine.advance(requested, 8 * day)
        assertNull(lapsed.fortressExit)
        assertFalse(PolicyEngine.fortressExitAllowed(lapsed))
    }

    @Test fun askingAgainDoesNotRestartOrShortenTheWait() {
        val half = PolicyEngine.advance(PolicyEngine.requestFortressExit(locked)!!, 3 * day)
        val again = PolicyEngine.requestFortressExit(half)!!
        assertEquals(half.fortressExit, again.fortressExit)
    }

    @Test fun lockdownRefusesAndCancelsAnExit() {
        val requested = PolicyEngine.requestFortressExit(locked)!!
        val inLockdown = PolicyEngine.startLockdown(requested, day)
        assertNull(inLockdown.fortressExit)
        assertNull(PolicyEngine.requestFortressExit(inLockdown))
    }

    @Test fun cancellingDropsTheRequest() {
        val requested = PolicyEngine.requestFortressExit(locked)!!
        assertNotNull(requested.fortressExit)
        assertNull(PolicyEngine.cancelFortressExit(requested).fortressExit)
    }
}
