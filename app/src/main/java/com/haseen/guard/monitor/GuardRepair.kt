package com.haseen.guard.monitor

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import com.haseen.guard.HaseenApp
import com.haseen.guard.admin.Fortress
import com.haseen.guard.web.PrivateDns

/**
 * Puts protection back by itself when it gets switched off. Needs the one-time adb grant of
 * WRITE_SECURE_SETTINGS (see [Fortress.grantCommand]); without it the guard can only notify.
 */
object GuardRepair {
    fun canRepair(context: Context) = PrivateDns.hasSecureSettings(context)

    /** Switches Haseen's accessibility service back on if it is off. Returns true if it is on afterwards. */
    fun ensureAccessibility(context: Context): Boolean {
        if (GuardAccessibilityService.isEnabled(context)) return true
        if (!canRepair(context)) return false
        val cr = context.contentResolver
        val me = ComponentName(context, GuardAccessibilityService::class.java).flattenToString()
        return runCatching {
            val current = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val services = current.split(':').filter { it.isNotBlank() && it != me }
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (services + me).joinToString(":"))
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        }.getOrDefault(false)
    }

    /** Everything a locked guard keeps in place: the service, Private DNS and fortress restrictions. */
    fun enforceAll(context: Context) {
        val app = context.applicationContext as? HaseenApp ?: return
        app.store.tick()
        val s = app.store.state.value
        Fortress.sync(context, s)
        if (!s.committed || s.tamperShieldOff) return
        if (s.policy.requirePrivateDns) PrivateDns.enforce(context, s.policy.privateDnsHost)
        if (s.policy.tamperProtection) ensureAccessibility(context)
        DevOptionsGuard.enforce(context)
    }

    /** A periodic wake-up, so the checks also run if the process was killed. */
    fun schedule(context: Context) {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (js.getPendingJob(JOB_ID) != null) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, GuardJob::class.java))
            .setPeriodic(15 * 60_000L)
            .setPersisted(true)
            .build()
        runCatching { js.schedule(job) }
    }

    private const val JOB_ID = 4711
}

/** Runs [GuardRepair.enforceAll] every 15 minutes, and after reboots. */
class GuardJob : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        runCatching { GuardRepair.enforceAll(this) }
        runCatching { GuardAlarms.check(this) }
        return false
    }

    override fun onStopJob(params: JobParameters?) = true
}
