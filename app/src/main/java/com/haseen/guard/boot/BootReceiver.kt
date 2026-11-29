package com.haseen.guard.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.haseen.guard.monitor.GuardRepair

/** Re-applies Private DNS, fortress mode and the guard after a reboot or update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED
        ) return
        runCatching { GuardRepair.enforceAll(context) }
        GuardRepair.schedule(context)
    }
}
