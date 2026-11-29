package com.haseen.guard.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyEngineTest {
    private val hour = 60 * 60_000L
    private val locked = GuardState(committed = true, policy = Policy(coolOffMinutes = 60, gaze = GazeLevel.STRICT))

    private fun unlocked(): GuardState {
        val requested = PolicyEngine.requestUnlock(locked)!!
        return PolicyEngine.openUnlock(PolicyEngine.advance(requested, hour))!!
    }

    @Test fun setupModeAppliesEverythingImmediately() {
        val (s, r) = PolicyEngine.request(GuardState()) { it.copy(imageScan = false) }
        assertEquals(ChangeResult.Applied, r)
        assertEquals(false, s.policy.imageScan)
    }

    @Test fun stricterChangesApplyWhileLocked() {
        val (s, r) = PolicyEngine.request(locked) { it.copy(blockedApps = it.blockedApps + "a.b") }
        assertEquals(ChangeResult.Applied, r)
        assertTrue("a.b" in s.policy.blockedApps)
    }

    @Test fun looseningNeedsAnUnlock() {
        val (s, r) = PolicyEngine.request(locked) { it.copy(allowedDomains = setOf("example.com")) }
        assertEquals(ChangeResult.NeedsUnlock, r)
        assertTrue(s.policy.allowedDomains.isEmpty())
    }

    @Test fun scanningMessagingAppsIsStricterAndAppliesWhileLocked() {
        val (s, r) = PolicyEngine.request(locked) { it.copy(scanMessagingApps = true) }
        assertEquals(ChangeResult.Applied, r)
        assertTrue(s.policy.scanMessagingApps)
    }

    @Test fun unScanningMessagingAppsIsNeverAllowed() {
        val on = locked.copy(policy = locked.policy.copy(scanMessagingApps = true))
        val (s, r) = PolicyEngine.request(on) { it.copy(scanMessagingApps = false) }
        assertEquals(ChangeResult.Permanent, r)
        assertTrue(s.policy.scanMessagingApps)
    }

    @Test fun addingToNeverBlockIsLooseningAndNeedsUnlock() {
        val (s, r) = PolicyEngine.request(locked) { it.copy(neverBlockApps = it.neverBlockApps + "com.bank.app") }
        assertEquals(ChangeResult.NeedsUnlock, r)
        assertTrue(s.policy.neverBlockApps.isEmpty())
    }

    @Test fun removingFromNeverBlockIsStricterAndApplies() {
        val on = locked.copy(policy = locked.policy.copy(neverBlockApps = setOf("com.bank.app")))
        val (s, r) = PolicyEngine.request(on) { it.copy(neverBlockApps = emptySet()) }
        assertEquals(ChangeResult.Applied, r)
        assertTrue(s.policy.neverBlockApps.isEmpty())
    }

    @Test fun unlockWaitsOutTheCoolOffThenOpensAWindow() {
        val requested = PolicyEngine.requestUnlock(locked)!!
        assertTrue(requested.unlock!!.isWaiting)
        assertFalse(requested.settingsEditable)
        assertNull(PolicyEngine.openUnlock(PolicyEngine.advance(requested, hour - 1)))

        val ready = PolicyEngine.advance(requested, hour)
        assertTrue(ready.unlock!!.isReady)
        assertFalse("ready isn't open yet", ready.settingsEditable)

        val open = PolicyEngine.openUnlock(ready)!!
        assertTrue(open.settingsEditable)
        val (changed, r) = PolicyEngine.request(open) { it.copy(allowedWords = setOf("nick")) }
        assertEquals(ChangeResult.Applied, r)
        assertEquals(setOf("nick"), changed.policy.allowedWords)
    }

    @Test fun windowClosesAfterFifteenMinutes() {
        val open = unlocked()
        val almost = PolicyEngine.advance(open, UnlockRequest.WINDOW_MS - 1)
        assertTrue(almost.settingsEditable)
        val closed = PolicyEngine.advance(open, UnlockRequest.WINDOW_MS)
        assertNull(closed.unlock)
        assertFalse(closed.settingsEditable)
    }

    @Test fun readyUnlockLapsesIfNeverOpened() {
        val requested = PolicyEngine.requestUnlock(locked)!!
        val lapsed = PolicyEngine.advance(requested, hour + UnlockRequest.READY_MS)
        assertNull(lapsed.unlock)
    }

    @Test fun relockClosesTheWindowEarly() {
        assertFalse(PolicyEngine.relock(unlocked()).settingsEditable)
    }

    @Test fun lockdownRefusesUnlockAndLooseningButAllowsStricter() {
        val ld = PolicyEngine.startLockdown(locked, 24 * hour)
        assertNull(PolicyEngine.requestUnlock(ld))
        assertTrue(PolicyEngine.request(ld) { it.copy(allowedWords = setOf("nick")) }.second is ChangeResult.Locked)
        assertEquals(ChangeResult.Applied, PolicyEngine.request(ld) { it.copy(sensitivity = Sensitivity.STRICT) }.second)
    }

    @Test fun startingLockdownCancelsAnUnlock() {
        val ld = PolicyEngine.startLockdown(unlocked(), hour)
        assertNull(ld.unlock)
        assertFalse(ld.settingsEditable)
    }

    @Test fun lockdownCannotBeShortened() {
        val ld = PolicyEngine.startLockdown(locked, 24 * hour)
        assertEquals(24 * hour, PolicyEngine.startLockdown(ld, hour).lockdownRemainingMs)
    }

    @Test fun unlockWaitUsesTheCoolOffAtRequestTime() {
        val long = locked.copy(policy = locked.policy.copy(coolOffMinutes = 48 * 60))
        assertEquals(48 * hour, PolicyEngine.requestUnlock(long)!!.unlock!!.requiredMs)
    }

    @Test fun coreProtectionsCanNeverBeWeakenedOnceStarted() {
        val open = unlocked()
        for (weaker in listOf<(Policy) -> Policy>(
            { it.copy(imageScan = false) }, { it.copy(requirePrivateDns = false) }, { it.copy(urlFilter = false) },
            { it.copy(tamperProtection = false) }, { it.copy(gaze = GazeLevel.OFF) }, { it.copy(gaze = GazeLevel.MODEST) },
            { it.copy(sensitivity = Sensitivity.RELAXED) }, { it.copy(ignoredApps = setOf("org.telegram.messenger")) },
            { it.copy(imageScanExemptApps = setOf("com.twitter.android")) }, { it.copy(allowedWords = setOf("سكس")) },
            { it.copy(allowedWords = setOf("porn")) }, { it.copy(privateDnsHost = "dns.google") },
        )) {
            assertEquals("locked", ChangeResult.Permanent, PolicyEngine.request(locked, weaker).second)
            assertEquals("not even inside an unlock window", ChangeResult.Permanent, PolicyEngine.request(open, weaker).second)
        }
    }

    @Test fun smallFixesWaitForTheCoolOff() {
        val (s, r) = PolicyEngine.request(locked) { it.copy(allowedWords = setOf("nick")) }
        assertEquals(ChangeResult.NeedsUnlock, r)
        assertTrue(s.policy.allowedWords.isEmpty())
        val (fixed, r2) = PolicyEngine.request(unlocked()) { it.copy(allowedWords = setOf("nick"), allowedDomains = setOf("school.edu")) }
        assertEquals(ChangeResult.Applied, r2)
        assertEquals(setOf("nick"), fixed.policy.allowedWords)
    }

    @Test fun protectionIsPermanent() {
        assertFalse(locked.tamperShieldOff)
        assertFalse(locked.criticalEditable)
        assertFalse("an unlock window never lifts the tamper shield", unlocked().tamperShieldOff)
        assertTrue(GuardState().criticalEditable)
    }

    @Test fun resetStreakKeepsTheBest() {
        val s = locked.copy(streakStartWallMs = 0)
        val reset = PolicyEngine.resetStreak(s, nowWallMs = 10 * 86_400_000L)
        assertEquals(10 * 86_400_000L, reset.bestStreakMs)
        val again = PolicyEngine.resetStreak(reset, nowWallMs = 12 * 86_400_000L)
        assertEquals("a shorter streak doesn't replace the best", 10 * 86_400_000L, again.bestStreakMs)
    }

    @Test fun switchingBetweenApprovedDnsProvidersIsNotWeaker() {
        assertTrue(Policy().copy(privateDnsHost = "family-filter-dns.cleanbrowsing.org").isAtLeastAsStrictAs(Policy()))
        assertNotNull(Policy().copy(privateDnsHost = "dns.example").weakeningsFrom(Policy()).firstOrNull())
    }
}
