package com.haseen.guard.monitor

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import com.haseen.guard.BuildConfig
import com.haseen.guard.HaseenApp
import com.haseen.guard.R
import com.haseen.guard.data.BlockKind
import com.haseen.guard.data.DetectionArchive
import com.haseen.guard.data.DiagEntry
import com.haseen.guard.policy.Policy
import com.haseen.guard.policy.GazeLevel
import com.haseen.guard.policy.Sensitivity
import com.haseen.guard.text.ArabicText
import com.haseen.guard.vision.Gaze
import com.haseen.guard.vision.Scores
import com.haseen.guard.vision.ScanResult
import com.haseen.guard.vision.ScreenScanner
import com.haseen.guard.web.KeywordMatcher
import com.haseen.guard.web.PrivateDns
import com.haseen.guard.web.UrlChecker
import com.haseen.guard.web.Verdict
import com.haseen.guard.adb.FortressSetup
import androidx.core.content.ContextCompat
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The always-on guard. Watches which app is in front and what browsers show in their address bar,
 * classifies the screen on-device (more often while it changes, rarely while it doesn't, never twice
 * for the same picture), covers images not to be looked at, and protects Haseen's own settings.
 */
class GuardAccessibilityService : AccessibilityService() {
    private val app get() = HaseenApp.instance
    private val policy: Policy get() = app.store.policy

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var overlay: BlockOverlay
    private lateinit var gaze: GazeMasks
    private lateinit var banner: SetupBanner
    private val scope = MainScope()
    private var wirelessScanPosted = false
    private lateinit var shield: TamperShield
    private lateinit var browsers: BrowserRegistry
    private lateinit var power: PowerManager
    private var scanner: ScreenScanner? = null

    private var foreground: String? = null
    /** Class name of the last window that came to the front, used to scope setup grace. */
    private var lastWindowClass: String? = null
    /** Latest screen/pane title announced by each package (e.g. "Accessibility", "Haseen"). */
    private val titleByPackage = HashMap<String, String>()
    /**
     * Latest window class announced by each package. Grace is judged per package, so a keyboard or
     * system UI window popping up can't replace the class of the Settings screen underneath.
     */
    private val classByPackage = HashMap<String, String>()
    /** Windows that pop over the real foreground app (keyboard, system UI). */
    private var transient: Set<String> = emptySet()
    /** Apps never screen-scanned (launcher, keyboard, system UI, Haseen). */
    private var scanExempt: Set<String> = emptySet()
    /** Essential apps that can never be app-blocked (phone, texts, settings, launcher, keyboard…). */
    private var essential: Set<String> = emptySet()
    /** Home-screen apps, where a long press on Haseen's icon offers Uninstall. */
    private var homes: Set<String> = emptySet()
    /** Until when a long press on Haseen's icon keeps the launcher's Uninstall / App info taps covered. */
    private var launcherArmedUntil = 0L
    /** Last time the app in front changed what it shows (scrolling, new content). Drives the scan rate. */
    private var lastUiChangeAt = 0L
    private var lastScanAt = 0L
    private var gazeClearScans = 0

    private var flaggedFrames = 0
    private var blankFrames = 0
    private var lastWindowCheck = 0L
    private var windowCheckPosted = false
    private var watchdogTicks = 0
    /** Same-picture scans in a row: a still screen is looked at less often. */
    private var unchangedScans = 0
    /** Last event from Settings or another guarded app; screens behind others are only searched for a while after. */
    private var lastGuardedEventAt = 0L
    private var lastFullTamperSweep = 0L

    /** Screen on: look at once, instead of waiting out the slow screen-off interval. */
    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            unchangedScans = 0
            handler.removeCallbacks(scanLoop)
            handler.post(scanLoop)
        }
    }
    private val appLabel by lazy { getString(R.string.app_name) }

    private var tamperCheckPosted = false
    /** Undoes a Private DNS change or a new VPN the moment Android reports it. */
    private var dnsWatch: android.net.ConnectivityManager.NetworkCallback? = null
    /** The locked screen sits in a window that isn't in front (split screen, pop-up window, under a floating bubble). */
    private var lockedBehind = false
    private var shieldSince = 0L
    /** Raised by a tap on Haseen's name: hold the shield until the screen that tap opens can be judged. */
    private var awaitingNextScreen = false
    /** One clear check has passed; lower the shield if the next one passes too. */
    private var clearPending = false
    private var shieldBacks = 0
    private var shieldReset = false
    private var shieldLogged = false
    /** Identity (rule, window, title) of the last block written to the diagnostics log. */
    private var lastLoggedBlock: String? = null
    private var lastShieldActionAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        instance = this
        TamperNotifier.dismiss(this)
        overlay = BlockOverlay(this)
        gaze = GazeMasks(this)
        banner = SetupBanner(this)
        // Fortress setup without a computer: show its banner while it runs, and until its result is read.
        scope.launch {
            FortressSetup.status.collect { s -> if (s.phase == FortressSetup.Phase.IDLE) banner.hide() else banner.show(s) }
        }
        shield = TamperShield(this)
        browsers = BrowserRegistry(this)
        power = getSystemService(PowerManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) scanner = ScreenScanner(this)
        refreshPackageSets()
        app.startClock()
        handler.post(scanLoop)
        handler.post(watchdog)
        runCatching {
            ContextCompat.registerReceiver(this, screenOn, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        dnsWatch = PrivateDns.watch(this) { handler.post { runCatching { onDnsChanged() } } }
    }

    /** Private DNS, a VPN or the network changed: put the family filter back, and stop the browser in front if it can't be. */
    private fun onDnsChanged() {
        val s = app.store.state.value
        if (!s.committed || !s.policy.requirePrivateDns) return
        if (privateDnsOk(s.policy)) return
        val pkg = foreground ?: return
        if (overlay.isShowing || !browsers.isBrowser(pkg) || isMoneyApp(pkg)) return
        handler.postDelayed({
            if (foreground == pkg && !overlay.isShowing && !privateDnsOk(policy)) {
                val dns = PrivateDns.status(this)
                block(BlockKind.DNS_OFF, label(pkg), pkg, "تغيّر DNS أو بدأ VPN والمتصفح مفتوح",
                    mapOf("dnsActive" to "${dns.active}", "dnsHost" to "${dns.host}", "vpn" to "${dns.vpn}"))
            }
        }, DNS_RECHECK_MS)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (FortressSetup.watching && pkg != packageName &&
            (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        ) scheduleWirelessScan()
        if (pkg == packageName) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) foreground = pkg
            return
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            lastWindowClass = event.className?.toString()
            lastWindowClass?.let { classByPackage[pkg] = it } ?: classByPackage.remove(pkg)
            // Always replace, so a stale "Haseen" title can't outlive the screen it came from.
            val title = event.text?.joinToString(" ")?.takeIf { it.isNotBlank() }
            if (title != null) titleByPackage[pkg] = title else titleByPackage.remove(pkg)
            if (pkg !in transient) {
                if (pkg != foreground) {
                    foreground = pkg
                    flaggedFrames = 0
                    blankFrames = 0
                }
                onScreenMoved(quickScan = true)
            }
            onForegroundApp(pkg)
        }
        if (pkg == foreground) when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> onScreenMoved(quickScan = true)
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> lastUiChangeAt = SystemClock.uptimeMillis()
        }
        if (pkg in homes) runCatching { onLauncherEvent(event) }
        if (pkg in PENALTY_PACKAGES && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && tamperLocked() &&
            TamperPenalty.remaining(this) > 0
        ) return runCatching { enforcePenalty(pkg) }.let { }
        if (pkg in TamperGuard.GUARDED_PACKAGES) {
            lastGuardedEventAt = SystemClock.uptimeMillis()
            runCatching { onGuardedEvent(event, pkg) }
        }
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED && !isIgnored(pkg) && !isMoneyApp(pkg)) {
            runCatching { checkSearchField(event, pkg) }
        }
        scheduleWindowCheck()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        isRunning = false
        if (instance === this) instance = null
        scope.cancel()
        if (::banner.isInitialized) banner.hide()
        handler.removeCallbacksAndMessages(null)
        if (::overlay.isInitialized) overlay.dismiss()
        if (::gaze.isInitialized) gaze.clear()
        if (::shield.isInitialized) shield.hide()
        runCatching { unregisterReceiver(screenOn) }
        PrivateDns.unwatch(this, dnsWatch)
        dnsWatch = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) scanner?.close()
        super.onDestroy()
    }

    // --- App-level rules (no window content needed) ---

    private fun onForegroundApp(pkg: String) {
        if (overlay.isShowing || pkg in transient) return
        val state = app.store.state.value
        val p = state.policy
        if (pkg in p.blockedApps && pkg !in essential && pkg !in p.neverBlockApps) {
            return block(BlockKind.APP, label(pkg), pkg, "في قائمة التطبيقات المحظورة")
        }
        if (pkg in TamperGuard.TAMPER_TOOLS && tamperLocked()) {
            return block(BlockKind.APP, label(pkg), pkg, "أداة تستطيع إيقاف حَصين من خارج الإعدادات")
        }
        if (isMoneyApp(pkg)) return
        if (browsers.isBrowser(pkg)) {
            if (p.blockUnsupportedBrowsers && !browsers.isSupported(pkg)) {
                return block(BlockKind.BROWSER, label(pkg), pkg, "متصفح لا يستطيع حَصين فحصه (حظر المتصفحات غير المدعومة مفعّل)")
            }
            if (state.committed && p.requirePrivateDns && !privateDnsOk(p)) {
                // Re-check shortly: Private DNS briefly reads as inactive while switching networks.
                handler.postDelayed({
                    if (foreground == pkg && !overlay.isShowing && !privateDnsOk(policy)) {
                        val dns = PrivateDns.status(this)
                        block(BlockKind.DNS_OFF, label(pkg), pkg, "DNS العائلي لم يكن يعمل عند فتح المتصفح",
                            mapOf("dnsOnline" to "${dns.online}", "dnsActive" to "${dns.active}", "dnsHost" to "${dns.host}",
                                "expectedHost" to policy.privateDnsHost, "vpn" to "${dns.vpn}"))
                    }
                }, DNS_RECHECK_MS)
            }
        }
    }

    private fun privateDnsOk(p: Policy): Boolean {
        if (PrivateDns.isCompliant(this)) return true
        // With the optional adb grant, repair it silently and re-check.
        return PrivateDns.enforce(this, p.privateDnsHost) && PrivateDns.isCompliant(this)
    }

    // --- Window content rules (throttled) ---

    private fun scheduleWindowCheck() {
        if (windowCheckPosted) return
        windowCheckPosted = true
        val wait = (lastWindowCheck + WINDOW_CHECK_INTERVAL_MS - SystemClock.uptimeMillis()).coerceAtLeast(0)
        handler.postDelayed({
            windowCheckPosted = false
            lastWindowCheck = SystemClock.uptimeMillis()
            runCatching { checkActiveWindow() }
        }, wait)
    }

    private fun checkActiveWindow() {
        if (overlay.isShowing || shield.isShowing) return
        // Searching every window for Settings is the costly part of this check, so it runs only soon after
        // Settings (or another guarded app) was last active, and otherwise once in a while as a sweep.
        val now = SystemClock.uptimeMillis()
        if (now - lastGuardedEventAt < GUARDED_RECENT_MS || now - lastFullTamperSweep > TAMPER_SWEEP_MS) {
            lastFullTamperSweep = now
            findLockedScreen()?.let { return onLockedScreen(it) }
        }
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg == packageName || pkg in TamperGuard.GUARDED_PACKAGES) return
        if (isIgnored(pkg) || isMoneyApp(pkg)) return
        val p = policy

        if (p.urlFilter && browsers.isSupported(pkg)) {
            val keywords = app.keywords.matcherFor(p)
            for (id in browsers.addressBarIds(pkg)) {
                for (node in root.findAccessibilityNodeInfosByViewId(id)) {
                    val text = node.text?.toString() ?: continue
                    when (val v = UrlChecker.check(text, p, app.blocklist, keywords)) {
                        is Verdict.Domain -> return block(BlockKind.WEBSITE, v.host, pkg,
                            (if (v.custom) "في قائمة المواقع التي حظرتها" else "في قائمة المواقع الإباحية المدمجة") + " (${v.matched})",
                            mapOf("host" to v.host, "matched" to v.matched, "list" to if (v.custom) "custom" else "built-in"))
                        is Verdict.Keyword -> {
                            if (node.isEditable) clearText(node)
                            return block(BlockKind.SEARCH, label(pkg), pkg, "كلمة محظورة في شريط العنوان (${wordSource(v.term, p)})",
                                mapOf("term" to v.term, "list" to wordSource(v.term, p), "field" to id, "text" to text.take(200)))
                        }
                        null -> Unit
                    }
                }
            }
        }
    }

    // --- Search boxes in any app ---

    /** Checks text typed into search-like fields (not messages or passwords) against the word list. */
    private fun checkSearchField(event: AccessibilityEvent, pkg: String) {
        val p = policy
        if (!p.checkSearchBoxes || event.isPassword || overlay.isShowing || pkg in transient) return
        val node = event.source ?: return
        if (!node.isEditable || node.isPassword || node.isShowingHintText) return
        if (!looksLikeSearch(node)) return
        val text = node.text?.toString() ?: return
        val term = app.keywords.matcherFor(p).firstMatch(text) ?: return
        clearText(node)
        block(BlockKind.SEARCH, label(pkg), pkg, "كلمة محظورة في خانة بحث (${wordSource(term, p)})",
            mapOf("term" to term, "list" to wordSource(term, p), "field" to node.viewIdResourceName.orEmpty(),
                "hint" to node.hintText?.toString().orEmpty(), "text" to text.take(200)))
    }

    /**
     * True for search boxes and address bars only. Anything that looks like a place to write to people
     * (messages, replies, comments, captions, posts, notes) is skipped even if it also mentions search,
     * so normal conversation is never checked.
     */
    private fun looksLikeSearch(node: AccessibilityNodeInfo): Boolean {
        val id = node.viewIdResourceName?.lowercase().orEmpty()
        val hint = ArabicText.normalize(node.hintText?.toString().orEmpty())
        val desc = ArabicText.normalize(node.contentDescription?.toString().orEmpty())
        val cls = node.className?.toString().orEmpty()
        if (CONVERSATION_HINTS.any { it in id || it in hint || it in desc }) return false
        return SEARCH_ID_HINTS.any { it in id } || SEARCH_WORDS.any { it in hint || it in desc } || "SearchView" in cls
    }

    private fun clearText(node: AccessibilityNodeInfo) {
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "") }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    // --- Screen scanning ---

    /**
     * The scan rate follows the screen, to save battery: quickly while it changes, slowly while it
     * stays still (a still screen is also never run through the model twice, see [ScreenScanner]).
     */
    private val scanLoop = object : Runnable {
        override fun run() {
            runCatching { maybeScan() }
            handler.postDelayed(this, nextScanDelay())
        }
    }

    private fun nextScanDelay(): Long {
        // Screen off: nothing to see. The screen-on receiver restarts the loop at once.
        if (!power.isInteractive) return SCREEN_OFF_INTERVAL_MS
        val idle = SystemClock.uptimeMillis() - lastUiChangeAt > ACTIVE_WINDOW_MS
        // The same picture several times in a row (reading, a paused page): look less often. A playing
        // video changes every frame, so it keeps the normal rate.
        val still = unchangedScans >= STILL_SCANS
        return when {
            !idle -> if (policy.gaze != GazeLevel.OFF) ACTIVE_GAZE_INTERVAL_MS else ACTIVE_INTERVAL_MS
            power.isPowerSaveMode -> if (still) SAVER_STILL_INTERVAL_MS else SAVER_IDLE_INTERVAL_MS
            still -> STILL_INTERVAL_MS
            else -> IDLE_INTERVAL_MS
        }
    }

    private val quickScan = Runnable { runCatching { maybeScan() } }

    /** The picture under the covers moved: drop them and look again once scrolling settles. */
    private fun onScreenMoved(quickScan: Boolean) {
        lastUiChangeAt = SystemClock.uptimeMillis()
        unchangedScans = 0
        if (::gaze.isInitialized && gaze.isShowing) gaze.clear()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) scanner?.invalidate()
        if (quickScan) {
            handler.removeCallbacks(this.quickScan)
            handler.postDelayed(this.quickScan, SETTLE_MS)
        }
    }

    private fun maybeScan() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val sc = scanner ?: return
        val pkg = foreground ?: return
        if (overlay.isShowing || !power.isInteractive || pkg in scanExempt || isIgnored(pkg) || isMoneyApp(pkg)) return
        val now = SystemClock.uptimeMillis()
        // Android allows about three screenshots a second; stay under that.
        if (now - lastScanAt < MIN_SCAN_SPACING_MS) return
        val p = policy
        val wantImage = p.imageScan && pkg !in p.imageScanExemptApps &&
            (p.scanMessagingApps || !CommApps.isCommApp(pkg))
        // Secure (anti-screenshot) screens: private tabs in browsers, and unknown sideloaded apps that hide
        // their screen. Banks, wallets and anything from an official store are trusted.
        val wantPrivate = p.blockPrivateBrowsing && !SecureScreenExemptions.isExempt(
            pkg, isSystemApp(pkg), browsers.isBrowser(pkg), p.secureScreenAllowedApps, installer(pkg), label(pkg),
        )
        if (!wantImage && !wantPrivate) return
        lastScanAt = now
        val sensitivity = p.sensitivity
        sc.scan(sensitivity, pkg) { result ->
            handler.post { onScanResult(pkg, result, wantImage, wantPrivate, sensitivity) }
        }
    }

    private fun onScanResult(pkg: String, r: ScanResult, wantImage: Boolean, wantPrivate: Boolean, s: Sensitivity) {
        if (pkg != foreground || overlay.isShowing) return
        unchangedScans = if (r.unchanged) unchangedScans + 1 else 0
        if (wantImage && !r.blank) runCatching { applyGaze(r) }
        // A black picture is only a guess: count it only when the app itself says this is a private tab.
        val hidden = r.blank && (!r.blankGuessed || showsPrivateMode())
        if (hidden) {
            blankFrames++
            flaggedFrames = 0
        } else {
            blankFrames = 0
            flaggedFrames = if (r.flagged) flaggedFrames + 1 else 0
        }
        // Consecutive flagged scans (~1.5 s apart) before blocking, so one odd frame while scrolling can't.
        val needed = if (s == Sensitivity.RELAXED) 3 else 2
        val top = r.top
        val imageData = top?.toLog().orEmpty() + mapOf(
            "sensitivity" to s.name, "rule" to (top?.ruleText(s) ?: ""),
            "flaggedScansInARow" to "$flaggedFrames", "scansNeeded" to "$needed",
        )
        when {
            wantImage && flaggedFrames >= needed && top != null -> {
                val hit = top.trigger(s)
                block(BlockKind.IMAGE, label(pkg), pkg,
                    "صورة عارية (%s %.2f، %d فحص متتالي)".format(hit?.part?.name ?: "EXPLICIT", hit?.score ?: top.explicit,
                        flaggedFrames), imageData)
                saveDetection("BLOCK", pkg, s, top, r)
            }
            wantPrivate && blankFrames >= 3 -> block(BlockKind.PRIVATE_BROWSING, label(pkg), pkg,
                "شاشة مخفية لا يمكن فحصها", mapOf("method" to r.secureCheck.orEmpty(), "blankScansInARow" to "$blankFrames"))
            wantImage && top != null && (r.flagged || top.explicit >= NEAR_MISS_EXPLICIT) -> {
                logNearMiss(pkg, s, top, imageData)
                // Saved on every near miss, not just the logged one a minute, for more tuning examples.
                saveDetection("NEAR_MISS", pkg, s, top, r)
            }
        }
    }

    /**
     * Covers images that aren't nudity but still aren't for looking at. On Android 14+ the scan sees only
     * the app's window, so the covers can follow it exactly; before that the screenshot includes the
     * covers themselves, so they stay until the screen moves.
     */
    private fun applyGaze(r: ScanResult) {
        val top = r.top ?: return
        val level = policy.gaze
        if (level == GazeLevel.OFF) return gaze.clear()
        val regions = Gaze.regions(top, level, r.side).map { r.toScreen(it) }
        if (regions.isEmpty()) {
            // Two clear scans in a row before uncovering, so a borderline picture doesn't flicker.
            if (r.windowOnly && !r.unchanged && ++gazeClearScans >= 2) gaze.clear()
            return
        }
        gazeClearScans = 0
        if (!gaze.isShowing) app.blockLog.add(BlockKind.GAZE, label(foreground ?: ""), "صورة غير لائقة غُطّيت", foreground,
            top.toLog() + ("gaze" to level.name))
        gaze.show(regions, replace = r.windowOnly)
    }

    /** Dev builds: keeps the screen as the model saw it, with its detections in detections/index.jsonl. */
    private fun saveDetection(type: String, pkg: String, s: Sensitivity, top: Scores, r: ScanResult) {
        if (!BuildConfig.DEBUG || !DetectionArchive.worthKeeping(top, s)) return
        runCatching { DetectionArchive.save(this, type, pkg, top, s, r.topPixels, r.side) }
    }

    private val lastNearMiss = HashMap<String, Long>()

    /** Images that scored high but didn't block, at most one per app per minute: shows how close normal content gets. */
    private fun logNearMiss(pkg: String, s: Sensitivity, top: Scores, data: Map<String, String>) {
        val now = SystemClock.uptimeMillis()
        if (now - (lastNearMiss[pkg] ?: -NEAR_MISS_SPACING_MS) < NEAR_MISS_SPACING_MS) return
        lastNearMiss[pkg] = now
        val why = if (top.isFlagged(s)) "Flagged, but not on enough scans in a row" else "Below the ${s.name.lowercase()} threshold"
        app.diagnostics.write(DiagEntry(System.currentTimeMillis(), "NEAR_MISS", BlockKind.IMAGE.name, pkg, label(pkg),
            "$why (explicit %.2f)".format(top.explicit), data))
    }

    /** Which list a matched word came from, for logs. */
    private fun wordSource(term: String, p: Policy) =
        if (p.customKeywords.any { KeywordMatcher.tokens(it).joinToString(" ") == term }) "كلماتك" else "القائمة المدمجة"

    // --- Housekeeping ---

    private val watchdog = object : Runnable {
        override fun run() {
            runCatching {
                val s = app.store.state.value
                if (s.committed && s.policy.requirePrivateDns) PrivateDns.enforce(this@GuardAccessibilityService, s.policy.privateDnsHost)
                if (++watchdogTicks % 10 == 0) {
                    browsers.refresh()
                    refreshPackageSets()
                }
            }
            handler.postDelayed(this, 30_000)
        }
    }

    private val systemApps = HashMap<String, Boolean>()

    /** On the user's "ignore completely" list. Blocked-app rules still apply; browsers and settings are never ignored. */
    private fun isIgnored(pkg: String) = IgnoredApps.isIgnored(pkg, policy.ignoredApps, browsers.isBrowser(pkg))

    private fun isSystemApp(pkg: String) = systemApps.getOrPut(pkg) {
        runCatching { packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 }
            .getOrDefault(false)
    }

    private val installers = HashMap<String, String?>()

    /** The store (or app) that installed [pkg]; null if unknown, e.g. an APK opened from a file manager. */
    private fun installer(pkg: String): String? = installers.getOrPut(pkg) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                packageManager.getInstallSourceInfo(pkg).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstallerPackageName(pkg)
            }
        }.getOrNull()
    }

    private val labels = HashMap<String, String>()
    private val moneyApps = HashMap<String, Boolean>()

    /** Banks, wallets and the like: Haseen never blocks, scans or checks them (see [SecureScreenExemptions.isMoneyApp]). */
    private fun isMoneyApp(pkg: String) = moneyApps.getOrPut(pkg) { SecureScreenExemptions.isMoneyApp(pkg, label(pkg)) }

    private fun refreshPackageSets() {
        val imes = runCatching {
            getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }
        }.getOrDefault(emptyList())
        @Suppress("DEPRECATION")
        val homes = runCatching {
            packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                .map { it.activityInfo.packageName }
        }.getOrDefault(emptyList())
        transient = (imes + "com.android.systemui").toSet()
        this.homes = homes.toSet()
        scanExempt = transient + homes + packageName
        systemApps.clear()
        installers.clear()
        labels.clear()
        moneyApps.clear()
        essential = EssentialApps.protectedSet(this)
    }

    private fun block(kind: BlockKind, detail: String, pkg: String?, reason: String, data: Map<String, String> = emptyMap()) {
        if (overlay.isShowing) return
        gaze.clear()
        app.blockLog.add(kind, detail, reason, pkg, data)
        when (kind) {
            BlockKind.WEBSITE, BlockKind.SEARCH, BlockKind.IMAGE, BlockKind.PRIVATE_BROWSING -> performGlobalAction(GLOBAL_ACTION_BACK)
            else -> performGlobalAction(GLOBAL_ACTION_HOME)
        }
        flaggedFrames = 0
        blankFrames = 0
        overlay.show(kind, detail, streakDays()) { performGlobalAction(GLOBAL_ACTION_HOME) }
    }

    // --- Attempts: lock the screen, then lock Settings for longer each time ---

    /**
     * One attempt to switch Haseen off. The screen is locked at once (so the next fast tap lands on the lock
     * screen) and Settings stays closed for an escalating time.
     */
    private fun onTamperAttempt() {
        if (!tamperLocked()) return
        runCatching { getSystemService(android.app.admin.DevicePolicyManager::class.java).lockNow() }
        val length = TamperPenalty.onAttempt(this)
        app.store.recordTamper("محاولة إيقاف الحماية: الإعدادات مقفلة ${com.haseen.guard.policy.formatDuration(length)}")
    }

    /** While a lockout runs, Settings and the package installer are sent Home as soon as they open. */
    private fun enforcePenalty(pkg: String) {
        raiseShield(awaitNextScreen = false)
        performGlobalAction(GLOBAL_ACTION_HOME)
        handler.postDelayed({ if (shield.isShowing) lowerShield() }, 1_500)
        app.diagnostics.write(DiagEntry(System.currentTimeMillis(), "TAMPER", BlockKind.SETTINGS.name, pkg, label(pkg),
            "Settings locked after an attempt", mapOf("remainingMs" to "${TamperPenalty.remaining(this)}")))
    }

    /**
     * Called by the device-admin receiver the moment Android asks for a deactivation warning, which is before
     * the confirmation dialog is drawn. The shield is already up when the dialog appears, so there is no gap to
     * tap into; Back then dismisses the dialog underneath and Home leaves Settings.
     */
    fun onAdminDisableRequested() {
        if (!tamperLocked()) return
        raiseShield(awaitNextScreen = true)
        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 250)
        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 800)
        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 1_400)
        onTamperAttempt()
    }

    // --- Fortress setup without a computer: read the pairing dialog ---

    /** Reads every window's text (not Haseen's own) for the pairing code and address; at most every 400 ms. */
    private fun scheduleWirelessScan() {
        if (wirelessScanPosted) return
        wirelessScanPosted = true
        handler.postDelayed({
            wirelessScanPosted = false
            runCatching {
                val texts = windows.mapNotNull { it.root }
                    .filter { it.packageName?.toString() != packageName }
                    .map { root -> TamperGuard.collect(root).flatMap { listOfNotNull(it.text, it.description) } }
                FortressSetup.onScreen(this, texts)
            }
        }, 400)
    }

    // --- Launcher: long press on Haseen's icon ---

    /**
     * A long press on Haseen's icon opens the launcher's menu with Uninstall and App info, or starts a drag
     * to an Uninstall target. While protection is locked the menu is closed at once and the screen stays
     * covered for a moment, so fast tapping can't reach those options before the guard does.
     */
    private fun onLauncherEvent(event: AccessibilityEvent) {
        if (!tamperLocked()) return
        val now = SystemClock.uptimeMillis()
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> if (clickNamesApp(event)) {
                launcherArmedUntil = now + LAUNCHER_ARMED_MS
                raiseShield(awaitNextScreen = true)
                performGlobalAction(GLOBAL_ACTION_BACK)
                onTamperAttempt()
                app.blockLog.add(BlockKind.SETTINGS, label(event.packageName.toString()), "ضغطة مطوّلة على أيقونة حَصين أثناء القفل")
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED, AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if (now < launcherArmedUntil) {
                val texts = event.text.map { ArabicText.normalize(it) } + listOfNotNull(event.contentDescription?.let(ArabicText::normalize))
                if (texts.any { t -> LAUNCHER_DANGER.any { it in t } }) {
                    raiseShield(awaitNextScreen = true)
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
            }
        }
    }

    // --- Tamper protection ---
    // New screens in system settings are judged on the event itself, not behind the window-check
    // throttle. A locked screen is covered by the shield first, then backed out of underneath it.

    /** TamperShield is active during setup lock and regular unlock window; only off during full unlock. */
    private fun tamperLocked(): Boolean = app.store.state.value.let { !it.tamperShieldOff && it.policy.tamperProtection }

    private fun onGuardedEvent(event: AccessibilityEvent, pkg: String) {
        if (!tamperLocked()) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED ->
                if (clickNamesApp(event) && !graceCoversClick(pkg)) raiseShield(awaitNextScreen = true)
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                awaitingNextScreen = false
                // Check synchronously: show shield immediately on sensitive screen to close the tap gap.
                findLockedScreen()?.let { onLockedScreen(it) } ?: checkTamperNow()
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if (event.contentChangeTypes and PANE_CHANGES != 0) {
                awaitingNextScreen = false
                findLockedScreen()?.let { onLockedScreen(it) } ?: checkTamperNow()
            }
        }
    }

    private fun clickNamesApp(event: AccessibilityEvent): Boolean {
        if (event.text.any { TamperRules.mentions(it, appLabel) } || TamperRules.mentions(event.contentDescription, appLabel)) return true
        val src = event.source ?: return false
        return TamperRules.mentions(src.text, appLabel) || TamperRules.mentions(src.contentDescription, appLabel)
    }

    private val tamperCheck = Runnable {
        tamperCheckPosted = false
        runCatching { evaluateTamper() }
    }

    /** Runs on the next main-loop pass so a burst of events from one screen change is checked once. */
    private fun checkTamperNow() {
        if (tamperCheckPosted) return
        tamperCheckPosted = true
        handler.post(tamperCheck)
    }

    /**
     * A tap naming Haseen normally raises the shield before the screen it opens is drawn. Not while
     * a setup grace covers the screen in front: on the device-admin activation screen that would
     * swallow the tap on Activate.
     */
    private fun graceCoversClick(pkg: String): Boolean {
        if (TamperGuard.allowsWindow(classByPackage[pkg], titleByPackage[pkg])) return true
        val root = frontRoot() ?: return false
        val rootPkg = root.packageName?.toString() ?: return false
        return TamperGuard.isAdminActivationInFront(root, titleByPackage[rootPkg], classByPackage[rootPkg], appLabel)
    }

    private fun isLockedScreen(root: AccessibilityNodeInfo, pkg: String): Boolean {
        val title = titleByPackage[pkg]
        val windowClass = classByPackage[pkg]
        if (pkg !in TamperGuard.GUARDED_PACKAGES || !tamperLocked() || TamperGuard.allowsWindow(windowClass, title)) return false
        val p = policy
        val dnsGrace = TamperGuard.activeGrace() == TamperGuard.Grace.PRIVATE_DNS
        val host = p.privateDnsHost.takeIf { p.requirePrivateDns && !dnsGrace }
        lockReason = TamperGuard.sensitiveReason(root, title, appLabel, host, windowClass)
        if (lockReason != null) lockRootClass = root.className?.toString()
        return lockReason != null
    }

    /** Class of the root node of the last locked screen, for the diagnostics log. */
    private var lockRootClass: String? = null

    /** The tamper rule behind the last locked screen, for the block log. */
    private var lockReason: TamperRules.Reason? = null

    /** The app window in front. Touching the shield can make it the "active" window, so look past it. */
    /** Whether the app in front shows a private (incognito) tab marker anywhere on its screen. */
    private fun showsPrivateMode(): Boolean {
        val root = frontRoot() ?: return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < PRIVATE_MARK_NODES) {
            val n = queue.removeFirst()
            if (PrivateModeMarks.matches(n.text) || PrivateModeMarks.matches(n.contentDescription)) return true
            for (i in 0 until n.childCount) n.getChild(i)?.let(queue::add)
        }
        return false
    }

    private fun frontRoot(): AccessibilityNodeInfo? {
        val appWindows = runCatching { windows }.getOrDefault(emptyList())
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        // The active window only counts when it is an app window: a floating bubble or another app's overlay
        // can be "active" while Settings is open right under it.
        appWindows.firstOrNull { it.isActive }?.root?.takeIf { it.packageName?.toString() != packageName }?.let { return it }
        return appWindows.asSequence().mapNotNull { it.root }.firstOrNull { it.packageName?.toString() != packageName }
            ?: rootInActiveWindow?.takeIf { it.packageName?.toString() != packageName }
    }

    /**
     * Every window on screen from Settings, an installer or another guarded package. Split screen, pop-up
     * (floating) windows and apps that draw over others can leave a screen that stops Haseen open behind
     * something else, so all of them are judged, not just the one in front.
     */
    private fun guardedWindows(): List<AccessibilityWindowInfo> = runCatching { windows }.getOrDefault(emptyList())
        .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION || it.type == AccessibilityWindowInfo.TYPE_SYSTEM }
        .filter { w -> w.root?.packageName?.toString()?.let { it in TamperGuard.GUARDED_PACKAGES } == true }

    /** The package of an open screen that can switch Haseen off, in front or not; null if there is none. */
    private fun findLockedScreen(): String? {
        if (!tamperLocked()) return null
        val front = frontRoot()
        val frontPkg = front?.packageName?.toString()
        if (front != null && frontPkg != null && isLockedScreen(front, frontPkg)) {
            lockedBehind = false
            return frontPkg
        }
        for (w in guardedWindows()) {
            val root = w.root ?: continue
            if (root == front) continue
            val pkg = root.packageName?.toString() ?: continue
            if (isLockedScreen(root, pkg)) {
                // Back only reaches the focused window; anything else needs Settings reset or Home.
                lockedBehind = !(w.isActive || w.isFocused)
                return pkg
            }
        }
        return null
    }

    private fun evaluateTamper() {
        findLockedScreen()?.let { return onLockedScreen(it) }
        if (!shield.isShowing) {
            // The shield can fail to show; still start the next block afresh (Back count, logging).
            resetBlockState()
            return
        }
        val waiting = awaitingNextScreen && SystemClock.uptimeMillis() - shieldSince < PREARM_MS
        if (!waiting) {
            if (clearPending) return lowerShield()
            clearPending = true
        }
        scheduleShieldPoll()
    }

    /**
     * Covers the screen, then presses Back (so you land on the list you came from and Settings can't
     * reopen on this page). If Back doesn't get off it, Settings is reset to its main page, then Home.
     */
    private fun onLockedScreen(pkg: String) {
        raiseShield(awaitNextScreen = false)
        awaitingNextScreen = false
        clearPending = false
        val rule = lockReason
        val data = mapOf(
            "rule" to rule?.name.orEmpty(), "window" to classByPackage[pkg].orEmpty(), "title" to titleByPackage[pkg].orEmpty(),
            "lastWindow" to lastWindowClass.orEmpty(), "rootClass" to lockRootClass.orEmpty(),
            "grace" to TamperGuard.activeGrace()?.name.orEmpty(),
        )
        if (!shieldLogged) {
            shieldLogged = true
            app.blockLog.add(BlockKind.SETTINGS, label(pkg), "شاشة إعدادات محمية: ${rule?.arabic ?: "قد توقف الحماية"}", pkg, data)
            onTamperAttempt()
        }
        // Recent blocks collapses repeats; the diagnostics log gets every distinct screen closed.
        val identity = "$pkg|${data["rule"]}|${data["window"]}|${data["title"]}|${data["grace"]}"
        if (identity != lastLoggedBlock) {
            lastLoggedBlock = identity
            app.diagnostics.write(DiagEntry(System.currentTimeMillis(), "TAMPER", BlockKind.SETTINGS.name, pkg, label(pkg),
                rule?.description ?: "Protected settings screen", data + ("backsSoFar" to "$shieldBacks")))
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastShieldActionAt >= SHIELD_ACTION_SPACING_MS) {
            lastShieldActionAt = now
            when {
                shieldBacks < MAX_SETTINGS_BACKS && !lockedBehind -> {
                    shieldBacks++
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
                !shieldReset && pkg == SETTINGS_PACKAGE -> {
                    // Also the way out when the screen is behind another window: it moves Settings itself off the page.
                    shieldReset = true
                    val reset = Intent(Settings.ACTION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    runCatching { startActivity(reset) }.onFailure { performGlobalAction(GLOBAL_ACTION_HOME) }
                }
                else -> performGlobalAction(GLOBAL_ACTION_HOME)
            }
        }
        scheduleShieldPoll()
    }

    private fun raiseShield(awaitNextScreen: Boolean) {
        if (!shield.isShowing) {
            shield.show()
            shieldSince = SystemClock.uptimeMillis()
            awaitingNextScreen = awaitNextScreen
            clearPending = false
        }
        scheduleShieldPoll()
    }

    private fun lowerShield() {
        handler.removeCallbacks(shieldPoll)
        shield.hide()
        resetBlockState()
    }

    private fun resetBlockState() {
        awaitingNextScreen = false
        clearPending = false
        shieldBacks = 0
        shieldReset = false
        shieldLogged = false
        lastLoggedBlock = null
        lastShieldActionAt = 0
    }

    private val shieldPoll = Runnable {
        // Safety valve: never leave a cover stuck on screen if something unexpected keeps it up.
        if (shield.isShowing && SystemClock.uptimeMillis() - shieldSince > SHIELD_MAX_MS) {
            app.diagnostics.write(DiagEntry(System.currentTimeMillis(), "TAMPER", BlockKind.SETTINGS.name, foreground, null,
                "Shield up too long; going Home", mapOf("lastWindow" to lastWindowClass.orEmpty(), "rule" to lockReason?.name.orEmpty())))
            lowerShield()
            performGlobalAction(GLOBAL_ACTION_HOME)
        } else {
            runCatching { evaluateTamper() }.onFailure { if (shield.isShowing) scheduleShieldPoll() }
        }
    }

    private fun scheduleShieldPoll() {
        handler.removeCallbacks(shieldPoll)
        handler.postDelayed(shieldPoll, SHIELD_POLL_MS)
    }

    private fun streakDays(): Long =
        ((System.currentTimeMillis() - app.store.state.value.streakStartWallMs) / 86_400_000L).coerceAtLeast(0)

    private fun label(pkg: String): String = labels.getOrPut(pkg) {
        runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
    }

    companion object {
        /** While the screen is changing: with gaze covers on, without. */
        private const val ACTIVE_GAZE_INTERVAL_MS = 800L
        private const val ACTIVE_INTERVAL_MS = 1_200L
        /** While the screen has been still for [ACTIVE_WINDOW_MS] (videos still get checked). */
        private const val IDLE_INTERVAL_MS = 3_000L
        private const val SAVER_IDLE_INTERVAL_MS = 5_000L
        /** After [STILL_SCANS] same-picture scans in a row. */
        private const val STILL_SCANS = 3
        private const val STILL_INTERVAL_MS = 5_000L
        private const val SAVER_STILL_INTERVAL_MS = 8_000L
        private const val SCREEN_OFF_INTERVAL_MS = 30_000L
        private const val GUARDED_RECENT_MS = 15_000L
        private const val TAMPER_SWEEP_MS = 5_000L
        private const val PRIVATE_MARK_NODES = 400
        private const val ACTIVE_WINDOW_MS = 2_500L
        /** How long after the last scroll to look again. */
        private const val SETTLE_MS = 280L
        private const val MIN_SCAN_SPACING_MS = 340L
        private const val LAUNCHER_ARMED_MS = 5_000L
        /** Launcher menu items (normalized) that lead to removing or stopping an app. */
        private val LAUNCHER_DANGER = listOf(
            "uninstall", "app info", "remove", "إلغاء التثبيت", "إزالة التثبيت", "معلومات التطبيق", "إزالة", "حذف",
        ).map { ArabicText.normalize(it) }
        private const val WINDOW_CHECK_INTERVAL_MS = 400L
        private const val DNS_RECHECK_MS = 3_000L
        /** Scans with an exposed explicit part at least this confident are logged as near misses even when not flagged. */
        private const val NEAR_MISS_EXPLICIT = 0.30f
        private const val NEAR_MISS_SPACING_MS = 60_000L
        private const val SHIELD_POLL_MS = 120L
        /** Roughly one Back animation, so a second Back isn't sent before the first has landed. */
        private const val SHIELD_ACTION_SPACING_MS = 450L
        private const val PREARM_MS = 900L
        private const val SHIELD_MAX_MS = 8_000L
        private const val MAX_SETTINGS_BACKS = 3
        private const val SETTINGS_PACKAGE = "com.android.settings"
        private const val PANE_CHANGES =
            AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_APPEARED or AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_TITLE
        private val SEARCH_ID_HINTS = listOf("search", "query", "url_bar", "url_field", "omnibar", "location_bar", "address_bar")
        private val CONVERSATION_HINTS = listOf("message", "compose", "chat", "reply", "comment", "caption", "post", "note", "status", "tweet") +
            listOf("رسالة", "رساله", "اكتب", "تعليق", "دردشة", "منشور", "تغريدة", "ملاحظة", "حالة").map { ArabicText.normalize(it) }
        private val SEARCH_WORDS = listOf("search", "بحث", "ابحث", "البحث", "إبحث", "تصفح").map { ArabicText.normalize(it) }

        /** Settings and installers, closed entirely while a lockout after an attempt runs. */
        private val PENALTY_PACKAGES = TamperGuard.GUARDED_PACKAGES - setOf(
            "android", "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        )

        /** The running guard, for the device-admin receiver. */
        @Volatile
        var instance: GuardAccessibilityService? = null
            private set

        @Volatile
        var isRunning = false
            private set

        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, GuardAccessibilityService::class.java)
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        /** The service runs in the app's process, so [isRunning] tells whether Android actually started it. */
        fun health(context: Context): GuardHealth = GuardHealth.of(isEnabled(context), isRunning)
    }
}
