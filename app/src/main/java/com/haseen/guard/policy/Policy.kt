package com.haseen.guard.policy

import kotlinx.serialization.Serializable

/** How sure the detector must be before an image counts as nudity (blocks the whole screen). */
@Serializable
enum class Sensitivity { RELAXED, BALANCED, STRICT }

/**
 * Gaze protection (غض البصر): images that aren't nudity but are still not for looking at are covered
 * where they are on screen, without closing the app.
 */
@Serializable
enum class GazeLevel {
    /** Nothing beyond the nudity block. */
    OFF,

    /** Underwear, swimwear and the like: covered intimate areas. */
    MODEST,

    /** Also revealing clothes: bare stomach, bare armpits or tight clothes on a woman. */
    STRICT,

    /** Any picture of a woman, however dressed. */
    ALL_WOMEN,
}

/**
 * Family-filter DNS-over-TLS hostnames for Android's Private DNS. This is the only list Haseen accepts:
 * there is deliberately no "custom DNS" option, so a normal resolver can't be typed in during an urge.
 */
object PrivateDnsProviders {
    val all = linkedMapOf(
        "family.cloudflare-dns.com" to "Cloudflare للعائلات: يحجب المواقع الإباحية والضارة (مُوصى به)",
        "family-filter-dns.cleanbrowsing.org" to
            "CleanBrowsing للعائلة: يحجب الإباحية ويفرض البحث الآمن، لكن قد يمنع فتح بعض المواقع العادية",
        "adult-filter-dns.cleanbrowsing.org" to "CleanBrowsing للبالغين: يحجب الإباحية فقط",
        "family.adguard-dns.com" to "AdGuard للعائلة: يحجب الإباحية والإعلانات ويفرض البحث الآمن",
    )
    const val DEFAULT = "family.cloudflare-dns.com"

    fun isApproved(host: String?) = host != null && host.lowercase().trimEnd('.') in all
}

/**
 * Words that are never allowed back once protection has started, whatever the wait: allowing any of them
 * would only ever serve searching for porn. Ambiguous words can still be allowed (after the wait) to fix
 * false alarms. Compared after [com.haseen.guard.web.KeywordMatcher.tokens] normalization.
 */
object CoreTerms {
    val TERMS = setOf(
        "porn", "porno", "pornhub", "xxx", "sex", "sexy", "nude", "nudes", "naked", "nsfw", "hentai", "xnxx", "xvideos",
        "onlyfans", "milf", "boobs", "pussy", "dick", "cock", "fuck", "blowjob", "anal", "erotic", "camgirl",
        "سكس", "سكسي", "نيك", "نياكه", "اباحي", "اباحيه", "اباحيات", "بورن", "بورنو", "عاري", "عاريه", "عاريات",
        "شرموطه", "متناكه", "منيوكه", "زب", "كس", "طيز", "بزاز", "افلام سكس", "سحاق", "لواط",
        "sks", "seks", "neek", "nek", "nik", "sharmota", "metnaka",
    )

    fun isCore(word: String): Boolean {
        val t = com.haseen.guard.web.KeywordMatcher.tokens(word).joinToString(" ")
        return t in NORMALIZED || com.haseen.guard.web.KeywordMatcher.tokens(word).any { it in NORMALIZED }
    }

    private val NORMALIZED by lazy { TERMS.map { com.haseen.guard.web.KeywordMatcher.tokens(it).joinToString(" ") }.toSet() }
}

/**
 * Everything the user can configure. Changes that make protection stronger always apply at once.
 * Once protection has started it is permanent: the core layers ([lockedForeverWeakeningsFrom]) can never
 * be switched off or weakened again, by any wait. Only small fixes for false alarms
 * ([adjustableWeakeningsFrom]) can be made, after the cool-off.
 */
@Serializable
data class Policy(
    val urlFilter: Boolean = true,
    val requirePrivateDns: Boolean = true,
    val privateDnsHost: String = PrivateDnsProviders.DEFAULT,
    val customBlockedDomains: Set<String> = emptySet(),
    /** Sites the address-bar word check skips. Never overrides the built-in adult list or the DNS filter. */
    val allowedDomains: Set<String> = emptySet(),
    val customKeywords: Set<String> = emptySet(),
    /** Use the bundled list of blocked words (whole-word matching, Arabic and English). */
    val builtInKeywords: Boolean = true,
    /** Words never treated as blocked, for false alarms. [CoreTerms] can't be allowed once protection starts. */
    val allowedWords: Set<String> = emptySet(),
    /** Also check search boxes in apps other than browsers. */
    val checkSearchBoxes: Boolean = true,
    val blockedApps: Set<String> = emptySet(),
    /** Apps that can never be app-blocked (banking, password managers, maps, etc.). */
    val neverBlockApps: Set<String> = emptySet(),
    val blockUnsupportedBrowsers: Boolean = true,
    val blockPrivateBrowsing: Boolean = true,
    val imageScan: Boolean = true,
    val sensitivity: Sensitivity = Sensitivity.BALANCED,
    val gaze: GazeLevel = GazeLevel.STRICT,
    val imageScanExemptApps: Set<String> = emptySet(),
    /**
     * Apps Haseen doesn't look inside at all: no image detection, secure-screen, search-box or address checks.
     * Browsers and system settings are always checked.
     */
    val ignoredApps: Set<String> = emptySet(),
    /** Apps whose anti-screenshot (secure) screens are allowed. Never applies to browsers. */
    val secureScreenAllowedApps: Set<String> = emptySet(),
    /** Also run image detection in messaging and video-call apps (off by default; they false-alarm on your own camera). */
    val scanMessagingApps: Boolean = false,
    val tamperProtection: Boolean = true,
    /** Fortress mode (device owner): stop VPN apps from being set up, since a VPN can route around the DNS filter. */
    val fortressBlockVpn: Boolean = true,
    /** Fortress mode (device owner): turn off USB debugging, so adb can't be used to remove Haseen. */
    val fortressBlockDebugging: Boolean = true,
    val coolOffMinutes: Int = 24 * 60,
) {
    fun isAtLeastAsStrictAs(old: Policy): Boolean = weakeningsFrom(old).isEmpty()

    /** Weakenings that are impossible once protection has started: they could open the door again. */
    fun lockedForeverWeakeningsFrom(old: Policy): List<String> = buildList {
        fun flag(now: Boolean, before: Boolean, label: String) {
            if (before && !now) add("إيقاف $label")
        }
        flag(urlFilter, old.urlFilter, "حجب المواقع")
        flag(requirePrivateDns, old.requirePrivateDns, "إلزام DNS العائلي")
        flag(imageScan, old.imageScan, "فحص الصور")
        flag(builtInKeywords, old.builtInKeywords, "قائمة الكلمات المحظورة")
        flag(checkSearchBoxes, old.checkSearchBoxes, "فحص خانات البحث")
        flag(tamperProtection, old.tamperProtection, "الحماية من الإيقاف والحذف")
        flag(blockPrivateBrowsing, old.blockPrivateBrowsing, "حظر التصفح الخفي")
        flag(blockUnsupportedBrowsers, old.blockUnsupportedBrowsers, "حظر المتصفحات غير المدعومة")
        flag(scanMessagingApps, old.scanMessagingApps, "فحص الصور في تطبيقات المراسلة")
        flag(fortressBlockVpn, old.fortressBlockVpn, "منع تطبيقات VPN")
        flag(fortressBlockDebugging, old.fortressBlockDebugging, "منع وضع المطوّر (adb)")
        if (old.requirePrivateDns && privateDnsHost != old.privateDnsHost && !PrivateDnsProviders.isApproved(privateDnsHost)) {
            add("استخدام DNS غير معتمد")
        }
        if (sensitivity < old.sensitivity) add("تخفيف حساسية كشف العُري")
        if (gaze < old.gaze) add(if (gaze == GazeLevel.OFF) "إيقاف غض البصر" else "تخفيف مستوى غض البصر")
        (ignoredApps - old.ignoredApps).takeIf { it.isNotEmpty() }
            ?.let { add("إيقاف فحص ${it.size} تطبيق بالكامل") }
        (imageScanExemptApps - old.imageScanExemptApps).takeIf { it.isNotEmpty() }
            ?.let { add("إيقاف فحص الصور في ${it.size} تطبيق") }
        (allowedWords - old.allowedWords).filter(CoreTerms::isCore).takeIf { it.isNotEmpty() }
            ?.let { add("السماح بكلمات إباحية أساسية") }
    }

    /** Small fixes for false alarms, allowed after the cool-off. None of them reopens explicit content. */
    fun adjustableWeakeningsFrom(old: Policy): List<String> = buildList {
        (old.customBlockedDomains - customBlockedDomains).takeIf { it.isNotEmpty() }
            ?.let { add("إلغاء حظر ${it.size} موقع أضفته بنفسك: ${it.joinToString()}") }
        (allowedDomains - old.allowedDomains).takeIf { it.isNotEmpty() }
            ?.let { add("استثناء ${it.size} موقع من فحص الكلمات: ${it.joinToString()}") }
        (old.customKeywords - customKeywords).takeIf { it.isNotEmpty() }
            ?.let { add("حذف ${it.size} كلمة أضفتها بنفسك") }
        (allowedWords - old.allowedWords).filterNot(CoreTerms::isCore).takeIf { it.isNotEmpty() }
            ?.let { add("السماح بـ ${it.size} كلمة عادية") }
        (old.blockedApps - blockedApps).takeIf { it.isNotEmpty() }
            ?.let { add("إلغاء حظر ${it.size} تطبيق") }
        (neverBlockApps - old.neverBlockApps).takeIf { it.isNotEmpty() }
            ?.let { add("إضافة ${it.size} تطبيق لقائمة «لا يُحظر أبدًا»") }
        (secureScreenAllowedApps - old.secureScreenAllowedApps).takeIf { it.isNotEmpty() }
            ?.let { add("السماح بالشاشات المؤمّنة في ${it.size} تطبيق") }
        if (coolOffMinutes < old.coolOffMinutes) add("تقصير مدة الانتظار إلى ${formatMinutes(coolOffMinutes)}")
    }

    /** Every way this policy is weaker than [old]. Empty means not weaker. */
    fun weakeningsFrom(old: Policy): List<String> = lockedForeverWeakeningsFrom(old) + adjustableWeakeningsFrom(old)
}

/**
 * A request to unlock settings. It waits out the cool-off, then stays ready for [READY_MS] until the
 * user opens it; once opened, settings stay editable for [WINDOW_MS] and then lock again.
 * All times are counted by [ClockState] (monotonic), not the wall clock.
 */
@Serializable
data class UnlockRequest(
    val requiredMs: Long,
    val elapsedMs: Long = 0,
    /** Value of [elapsedMs] when the edit window was opened, or null while waiting/ready. */
    val openedAtMs: Long? = null,
) {
    val remainingWaitMs get() = (requiredMs - elapsedMs).coerceAtLeast(0)
    val isWaiting get() = openedAtMs == null && elapsedMs < requiredMs
    val isReady get() = openedAtMs == null && elapsedMs >= requiredMs
    val isOpen get() = openedAtMs != null && elapsedMs < openedAtMs + WINDOW_MS
    val windowRemainingMs get() = openedAtMs?.let { (it + WINDOW_MS - elapsedMs).coerceAtLeast(0) } ?: 0
    val readyRemainingMs get() = (requiredMs + READY_MS - elapsedMs).coerceAtLeast(0)
    val isExpired
        get() = if (openedAtMs != null) elapsedMs >= openedAtMs + WINDOW_MS else elapsedMs >= requiredMs + READY_MS

    companion object {
        /** How long settings stay editable once an unlock is opened. */
        const val WINDOW_MS = 15 * 60_000L
        /** How long a finished cool-off waits for the user to open it. */
        const val READY_MS = 15 * 60_000L
    }
}

/**
 * A request to leave fortress mode (device owner) after protection has started. It waits [WAIT_MS] of verified
 * real time, then stays ready for [READY_MS]; if it isn't used by then it lapses and has to start over. Long on
 * purpose: it is the way out if the phone ever needs it, not something a weak moment can use.
 */
@Serializable
data class FortressExitRequest(val elapsedMs: Long = 0) {
    val remainingWaitMs get() = (WAIT_MS - elapsedMs).coerceAtLeast(0)
    val isReady get() = elapsedMs in WAIT_MS until WAIT_MS + READY_MS
    val isExpired get() = elapsedMs >= WAIT_MS + READY_MS
    val readyRemainingMs get() = (WAIT_MS + READY_MS - elapsedMs).coerceAtLeast(0)

    companion object {
        const val WAIT_MS = 7 * 24 * 60 * 60_000L
        const val READY_MS = 24 * 60 * 60_000L
    }
}

@Serializable
data class TamperEvent(val timeMs: Long, val reason: String)

@Serializable
data class GuardState(
    /** False during first-time setup: every change applies at once and nothing is locked. True is permanent. */
    val committed: Boolean = false,
    /** True once the first-run setup guide has been completed or skipped. */
    val onboardingDone: Boolean = false,
    val policy: Policy = Policy(),
    /** Unlock for small false-alarm fixes only (see [Policy.adjustableWeakeningsFrom]). */
    val unlock: UnlockRequest? = null,
    /** A pending request to leave fortress mode, or null. */
    val fortressExit: FortressExitRequest? = null,
    val lockdownRemainingMs: Long = 0,
    val pinHash: String? = null,
    val streakStartWallMs: Long = 0,
    val bestStreakMs: Long = 0,
    val clock: ClockState = ClockState(),
    /** Recent tamper/disabling events, newest first. Persists across sessions. */
    val tamperEvents: List<TamperEvent> = emptyList(),
    val tamperCount: Int = 0,
) {
    /** Small fixes can be made only during setup or inside an open unlock window. */
    val settingsEditable get() = !committed || unlock?.isOpen == true
    /** Core layers can be changed only during setup. Once protection starts, never again. */
    val criticalEditable get() = !committed
    /** TamperShield is off only during setup. */
    val tamperShieldOff get() = !committed
}

/** Arabic count with the right noun form: 1 يوم، 2 يومان، 3-10 أيام، 11+ يومًا. */
fun arabicCount(n: Long, one: String, two: String, few: String, many: String): String = when {
    n == 1L -> one
    n == 2L -> two
    n % 100 in 3..10 -> "$n $few"
    else -> "$n $many"
}

fun formatMinutes(minutes: Int): String = when {
    minutes % (24 * 60) == 0 -> arabicCount((minutes / (24 * 60)).toLong(), "يوم واحد", "يومان", "أيام", "يومًا")
    minutes % 60 == 0 -> arabicCount((minutes / 60).toLong(), "ساعة واحدة", "ساعتان", "ساعات", "ساعة")
    else -> arabicCount(minutes.toLong(), "دقيقة واحدة", "دقيقتان", "دقائق", "دقيقة")
}

/** Compact remaining time, like "1 ي 2 س 15 د" (days, hours, minutes). */
fun formatDuration(ms: Long): String {
    val totalMin = (ms + 59_999) / 60_000
    val d = totalMin / (24 * 60)
    val h = (totalMin % (24 * 60)) / 60
    val m = totalMin % 60
    return when {
        d > 0 -> "$d ي $h س $m د"
        h > 0 -> "$h س $m د"
        else -> "$m د"
    }
}

/** A live countdown with labelled units, like "14 د 32 ث", so it can't be misread as a clock time. */
fun formatCountdown(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return when {
        h > 0 -> "$h س $m د $s ث"
        m > 0 -> "$m د $s ث"
        else -> "$s ث"
    }
}
