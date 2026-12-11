package com.haseen.guard.monitor

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.haseen.guard.HaseenApp
import com.haseen.guard.admin.Fortress
import com.haseen.guard.web.PrivateDns

/**
 * Keeps developer options off once protection is locked. With them on, a computer or Shizuku (over wireless
 * debugging) can switch protection off from outside the app, so Haseen switches them off again the moment they
 * come on. Needs the self-repair permission (WRITE_SECURE_SETTINGS); fortress mode blocks them outright.
 *
 * The one exception is fortress setup from the phone itself, which needs wireless debugging: pressing its start
 * button opens a 30-minute window (enough to remove accounts and retry), at most once a day, so the button can't be used to keep debugging on.
 */
object DevOptionsGuard {
    private const val PREFS = "dev_options_guard"
    private const val KEY_SETUP_STARTED = "setup_started_ms"
    const val SETUP_WINDOW_MS = 30 * 60_000L
    const val SETUP_EVERY_MS = 24 * 60 * 60_000L
    private const val ADB_WIFI_ENABLED = "adb_wifi_enabled"

    /** Whether a fortress setup started at [startedMs] still allows developer options at [nowMs]. */
    fun setupWindowOpen(nowMs: Long, startedMs: Long) = startedMs in 1..nowMs && nowMs - startedMs < SETUP_WINDOW_MS

    /** Whether a new fortress setup window may start at [nowMs], given the last one started at [startedMs]. */
    fun canStartSetup(nowMs: Long, startedMs: Long) =
        // A clock set back before the last start gets no new window: that would be a way around the daily limit.
        startedMs <= 0 || (startedMs <= nowMs && (nowMs - startedMs >= SETUP_EVERY_MS || setupWindowOpen(nowMs, startedMs)))

    fun shouldTurnOff(locked: Boolean, devOptionsOn: Boolean, inSetupWindow: Boolean) =
        locked && devOptionsOn && !inSetupWindow

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Called by the fortress setup's start button. Returns false if a window was already used in the last day
     * (protection locked only; during first setup there is no limit).
     */
    fun openSetupWindow(context: Context): Boolean {
        val app = context.applicationContext as? HaseenApp ?: return true
        val s = app.store.state.value
        if (!s.committed || s.tamperShieldOff) return true
        val now = System.currentTimeMillis()
        val last = prefs(context).getLong(KEY_SETUP_STARTED, 0)
        if (!canStartSetup(now, last)) return false
        if (!setupWindowOpen(now, last)) prefs(context).edit().putLong(KEY_SETUP_STARTED, now).apply()
        return true
    }

    private fun anyOn(context: Context): Boolean {
        val cr = context.contentResolver
        fun on(key: String) = runCatching { Settings.Global.getInt(cr, key, 0) == 1 }.getOrDefault(false)
        return on(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) || on(Settings.Global.ADB_ENABLED) || on(ADB_WIFI_ENABLED)
    }

    /** Switches developer options, USB and wireless debugging off when protection is locked. */
    fun enforce(context: Context) {
        val app = context.applicationContext as? HaseenApp ?: return
        val s = app.store.state.value
        val locked = s.committed && !s.tamperShieldOff
        val now = System.currentTimeMillis()
        val window = setupWindowOpen(now, prefs(context).getLong(KEY_SETUP_STARTED, 0)) && !Fortress.isActive(context)
        // Never in the middle of the setup's own adb commands, which run over wireless debugging.
        val setupRunning = com.haseen.guard.adb.FortressSetup.isBusy
        if (!shouldTurnOff(locked, anyOn(context), window || setupRunning)) return
        // Without the self-repair permission nothing is touched, so the first setup over wireless debugging
        // (which is what grants it) always works.
        if (!PrivateDns.hasSecureSettings(context)) return
        val cr = context.contentResolver
        runCatching { Settings.Global.putInt(cr, ADB_WIFI_ENABLED, 0) }
        Fortress.turnOffDeveloperOptions(context)
    }

    /** Reacts within moments when developer options or debugging are switched on. */
    fun watch(context: Context) {
        val handler = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                runCatching { enforce(context) }
                handler.postDelayed({ runCatching { enforce(context) } }, 200)
            }
        }
        val cr = context.contentResolver
        for (key in listOf(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, Settings.Global.ADB_ENABLED, ADB_WIFI_ENABLED)) {
            runCatching { cr.registerContentObserver(Settings.Global.getUriFor(key), false, observer) }
        }
    }
}
