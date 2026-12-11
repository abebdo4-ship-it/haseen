package com.haseen.guard

import android.app.Application
import android.os.SystemClock
import com.haseen.guard.data.BlockKind
import com.haseen.guard.data.BlockLog
import com.haseen.guard.data.DiagnosticsLog
import com.haseen.guard.recovery.RecoveryStore
import com.haseen.guard.ui.Appearance
import com.haseen.guard.recovery.Scriptures
import com.haseen.guard.data.GuardStore
import com.haseen.guard.data.NetworkTime
import com.haseen.guard.monitor.GuardAccessibilityService
import com.haseen.guard.monitor.TamperNotifier
import com.haseen.guard.monitor.GuardRepair
import com.haseen.guard.admin.Fortress
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.haseen.guard.web.DomainBlocklist
import com.haseen.guard.web.KeywordIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class HaseenApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var store: GuardStore
        private set
    lateinit var blockLog: BlockLog
    lateinit var diagnostics: DiagnosticsLog
    lateinit var recovery: RecoveryStore
        private set
    val blocklist = DomainBlocklist()
    val keywords = KeywordIndex()

    private var clockJob: Job? = null
    private var serviceWasRunning = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        store = GuardStore(this)
        diagnostics = DiagnosticsLog(this)
        blockLog = BlockLog(this, diagnostics)
        recovery = RecoveryStore(this)
        Appearance.load(this)
        TamperNotifier.ensureChannel(this)
        appScope.launch(Dispatchers.IO) {
            blocklist.loadBundled(this@HaseenApp)
            keywords.loadBundled(this@HaseenApp)
            Scriptures.load(this@HaseenApp)
        }
        startClock()
        watchAccessibility()
        watchPrivateDns()
        com.haseen.guard.monitor.DevOptionsGuard.watch(this)
        GuardRepair.schedule(this)
        // Fortress restrictions follow the lock: on once protection starts, off inside a full unlock.
        appScope.launch {
            store.state.map { Triple(it.committed, it.tamperShieldOff, it.policy) }.distinctUntilChanged().collect {
                runCatching { Fortress.sync(this@HaseenApp, store.state.value) }
            }
        }
    }

    /**
     * Turning Haseen's accessibility service off is noticed at once (the process is still alive at that
     * moment) and, with the adb grant, undone straight away while protection is locked.
     */
    private fun watchAccessibility() {
        val handler = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                val s = store.state.value
                if (!s.committed || s.tamperShieldOff || !s.policy.tamperProtection) return
                if (GuardAccessibilityService.isEnabled(this@HaseenApp)) return
                // Put back at once, before Android can stop the process; once more shortly after, in case Settings
                // wrote its own value over ours.
                if (GuardRepair.ensureAccessibility(this@HaseenApp)) {
                    store.recordTamper("محاولة إيقاف خدمة الحماية (تمت إعادتها تلقائيًا)")
                }
                handler.postDelayed({ GuardRepair.ensureAccessibility(this@HaseenApp) }, 200)
            }
        }
        runCatching {
            for (key in listOf(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, Settings.Secure.ACCESSIBILITY_ENABLED)) {
                contentResolver.registerContentObserver(Settings.Secure.getUriFor(key), false, observer)
            }
        }
    }

    /** A change to Private DNS is put back the moment it happens, not at the next minute's check. */
    private fun watchPrivateDns() {
        val handler = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                val s = store.state.value
                if (!s.committed || s.tamperShieldOff || !s.policy.requirePrivateDns) return
                com.haseen.guard.web.PrivateDns.enforce(this@HaseenApp, s.policy.privateDnsHost)
                handler.postDelayed({ com.haseen.guard.web.PrivateDns.enforce(this@HaseenApp, s.policy.privateDnsHost) }, 200)
            }
        }
        runCatching {
            for (key in listOf("private_dns_mode", "private_dns_specifier")) {
                contentResolver.registerContentObserver(Settings.Global.getUriFor(key), false, observer)
            }
        }
    }

    /** Keeps the cool-off timers ticking while the process is alive (the accessibility service keeps it alive). */
    fun startClock() {
        if (clockJob?.isActive == true) return
        clockJob = appScope.launch(Dispatchers.IO) {
            var lastNetworkFix = 0L
            while (isActive) {
                store.tick()
                checkServiceHealth()
                runCatching { com.haseen.guard.monitor.GuardAlarms.check(this@HaseenApp) }
                val now = SystemClock.elapsedRealtime()
                val clock = store.state.value.clock
                val due = if (clock.needsNetworkTime) 5 * 60_000L else 6 * 60 * 60_000L
                if (lastNetworkFix == 0L || now - lastNetworkFix > due) {
                    NetworkTime.fetch()?.let { (net, at) ->
                        store.onNetworkTime(net, at)
                        lastNetworkFix = now
                    }
                }
                if (store.state.value.let { it.committed && !it.tamperShieldOff }) runCatching { GuardRepair.enforceAll(this@HaseenApp) }
                // Tick faster while an unlock is pending/open so the edit window closes on time.
                delay(if (store.state.value.unlock != null) 15_000 else 60_000)
            }
        }
    }

    private fun checkServiceHealth() {
        val running = GuardAccessibilityService.isRunning
        val state = store.state.value
        if (serviceWasRunning && !running && state.committed) {
            store.recordTamper("تم إيقاف خدمة الحماية")
            blockLog.add(BlockKind.GUARD_DISABLED, "خدمة إمكانية الوصول متوقفة",
                reason = "توقفت خدمة الحماية أثناء تفعيل الحماية")
            TamperNotifier.showGuardDown(this)
        }
        if (running && !serviceWasRunning && state.tamperEvents.isNotEmpty()) {
            TamperNotifier.dismiss(this)
        }
        serviceWasRunning = running
    }

    companion object {
        lateinit var instance: HaseenApp
            private set
    }
}
