package com.haseen.guard.monitor

import com.haseen.guard.monitor.GuardAlarms.RepairCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardAlarmsTest {
    @Test fun aNewGrantIsRemembered() {
        assertEquals(RepairCheck.REMEMBER, GuardAlarms.repairCheck(seenBefore = false, heldNow = true, locked = true))
    }

    @Test fun aRevokedGrantAlarmsWhileLocked() {
        assertEquals(RepairCheck.ALARM, GuardAlarms.repairCheck(seenBefore = true, heldNow = false, locked = true))
    }

    @Test fun aGrantThatWasNeverGivenIsNoAlarm() {
        assertEquals(RepairCheck.NOTHING, GuardAlarms.repairCheck(seenBefore = false, heldNow = false, locked = true))
    }

    @Test fun duringSetupARevokeIsNoAlarm() {
        assertEquals(RepairCheck.NOTHING, GuardAlarms.repairCheck(seenBefore = true, heldNow = false, locked = false))
    }

    @Test fun removedGuardAlarmsOnlyWhenLockedWithTamperProtection() {
        assertTrue(GuardAlarms.guardRemoved(enabled = false, locked = true, tamperProtection = true))
        assertFalse(GuardAlarms.guardRemoved(enabled = true, locked = true, tamperProtection = true))
        assertFalse(GuardAlarms.guardRemoved(enabled = false, locked = false, tamperProtection = true))
        assertFalse(GuardAlarms.guardRemoved(enabled = false, locked = true, tamperProtection = false))
    }
}
