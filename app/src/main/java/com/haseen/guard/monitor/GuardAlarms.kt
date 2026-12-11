package com.haseen.guard.monitor

import android.content.Context
import com.haseen.guard.HaseenApp
import com.haseen.guard.admin.Fortress
import com.haseen.guard.web.PrivateDns

/**
 * Loud alarms for protection that was taken away from outside the app, as a computer or Shizuku can do when
 * fortress mode is off: the self-repair permission revoked, or the guard service removed from Accessibility.
 * Fortress mode blocks both, so these only matter without it.
 */
object GuardAlarms {
    private const val PREFS = "guard_alarms"
    private const val KEY_REPAIR_SEEN = "repair_seen"

    /** What to do about the self-repair permission, given whether it was seen before and whether it is held now. */
    enum class RepairCheck { NOTHING, REMEMBER, ALARM }

    fun repairCheck(seenBefore: Boolean, heldNow: Boolean, locked: Boolean): RepairCheck = when {
        heldNow -> if (seenBefore) RepairCheck.NOTHING else RepairCheck.REMEMBER
        seenBefore && locked -> RepairCheck.ALARM
        else -> RepairCheck.NOTHING
    }

    /** Whether the guard service is off while protection is locked and nothing could put it back. */
    fun guardRemoved(enabled: Boolean, locked: Boolean, tamperProtection: Boolean) = locked && tamperProtection && !enabled

    /** Runs both checks. Cheap; called every minute while the app runs and from the 15-minute job. */
    fun check(context: Context) {
        val app = context.applicationContext as? HaseenApp ?: return
        val s = app.store.state.value
        val locked = s.committed && !s.tamperShieldOff
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val held = PrivateDns.hasSecureSettings(context)
        when (repairCheck(prefs.getBoolean(KEY_REPAIR_SEEN, false), held, locked)) {
            RepairCheck.REMEMBER -> {
                prefs.edit().putBoolean(KEY_REPAIR_SEEN, true).apply()
                TamperNotifier.dismissRepairLost(context)
            }
            RepairCheck.ALARM -> {
                prefs.edit().putBoolean(KEY_REPAIR_SEEN, false).apply()
                app.store.recordTamper("سُحبت صلاحية الإصلاح التلقائي من خارج التطبيق (كمبيوتر أو Shizuku)")
                TamperNotifier.showRepairLost(context)
            }
            RepairCheck.NOTHING -> Unit
        }
        if (Fortress.isActive(context)) return
        val enabled = GuardAccessibilityService.isEnabled(context)
        if (guardRemoved(enabled, locked, s.policy.tamperProtection) && !GuardRepair.ensureAccessibility(context)) {
            TamperNotifier.showGuardDown(context)
        }
    }
}
