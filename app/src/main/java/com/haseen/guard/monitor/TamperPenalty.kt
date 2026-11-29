package com.haseen.guard.monitor

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/**
 * Escalating lockouts for repeated attempts to switch Haseen off. Each attempt (a guarded screen, a long
 * press on the icon, a device-admin deactivation) locks Settings and the package installer for a while,
 * longer each time within a day: 2 minutes, 10 minutes, 30 minutes, then 2 hours. Racing the guard with
 * fast taps stops being something you can retry.
 *
 * Measured with the monotonic clock of the current boot, so changing the time doesn't shorten it.
 */
object TamperPenalty {
    private const val PREFS = "tamper_penalty"
    private const val DAY_MS = 24 * 60 * 60_000L

    /** Lockout after the n-th attempt within a day (1-based). Pure, so it is tested. */
    fun durationFor(attempt: Int): Long = when {
        attempt <= 1 -> 2 * 60_000L
        attempt == 2 -> 10 * 60_000L
        attempt == 3 -> 30 * 60_000L
        else -> 2 * 60 * 60_000L
    }

    @Volatile
    private var boot = -1
    @Volatile
    private var untilElapsed = 0L
    private var attempts = mutableListOf<Long>()

    @Synchronized
    private fun load(context: Context) {
        val currentBoot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
        if (boot == currentBoot) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        boot = currentBoot
        if (prefs.getInt("boot", -1) == currentBoot) {
            untilElapsed = prefs.getLong("until", 0)
            attempts = prefs.getString("attempts", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.toMutableList()
        } else {
            untilElapsed = 0
            attempts = mutableListOf()
        }
    }

    /** Remaining lockout in ms, 0 when none. */
    fun remaining(context: Context): Long {
        load(context)
        return (untilElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0)
    }

    /** Records an attempt and returns how long Settings is now locked for. */
    @Synchronized
    fun onAttempt(context: Context): Long {
        load(context)
        val now = SystemClock.elapsedRealtime()
        attempts.removeAll { now - it > DAY_MS }
        attempts += now
        val length = durationFor(attempts.size)
        untilElapsed = maxOf(untilElapsed, now + length)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("boot", boot)
            .putLong("until", untilElapsed)
            .putString("attempts", attempts.joinToString(","))
            .apply()
        return length
    }
}
