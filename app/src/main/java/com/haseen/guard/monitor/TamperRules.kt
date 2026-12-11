package com.haseen.guard.monitor

import com.haseen.guard.text.ArabicText

/** What TamperGuard looks at for each on-screen element. */
data class NodeFacts(
    val text: String?,
    val description: String?,
    val checkable: Boolean = false,
    val editable: Boolean = false,
)

/**
 * Decides whether a system screen can switch Haseen off. Pure logic so it can be unit-tested.
 * Works on Arabic and English phones: text is normalized with [ArabicText] and the app's name must
 * appear as a whole word.
 *
 * Just showing the app's name (a row in the Accessibility list, an app list, a battery list) is
 * fine. A screen is blocked only when it is *about* Haseen and can disable it:
 *  1. its title names the app (Haseen's own Accessibility page, "Stop Haseen?" dialogs),
 *  2. a toggle is labelled with the app's name ("Use Haseen"),
 *  3. the name appears together with an exact action button that stops, clears or removes an app
 *     (App info, its Storage page, device-admin deactivation, Digital Wellbeing's pause),
 *  4. it is the package installer showing the name (the uninstall prompt),
 *  5. an editable field holds the Private DNS hostname (the Private DNS dialog),
 *  6. it is the device-admin apps list and Haseen is on it,
 *  7. it adds or switches to a guest or another user (Haseen doesn't run there),
 *  8. it is the dual apps / app cloner page (a cloned browser runs outside Haseen's view).
 */
object TamperRules {
    /** Exact button labels that stop, clear, pause or remove an app, in English and Arabic (normalized). */
    val DANGEROUS_ACTIONS: Set<String> = setOf(
        "force stop", "uninstall", "uninstall updates", "disable", "clear storage", "clear data", "clear cache",
        "deactivate", "deactivate this device admin app", "deactivate & uninstall", "deactivate and uninstall",
        "stop", "turn off", "pause app", "remove",
        "فرض الإيقاف", "فرض إيقاف", "إيقاف إجباري", "الإيقاف الإجباري", "إيقاف قسري", "فرض الإغلاق", "فرض التوقف",
        "إيقاف بالقوة", "إيقاف التطبيق", "إنهاء", "إغلاق إجباري",
        "إلغاء التثبيت", "إلغاء تثبيت", "إزالة التثبيت", "إزالة", "حذف", "حذف التطبيق",
        "إلغاء تثبيت التحديثات", "إزالة التحديثات", "إلغاء تثبيت التحديثات",
        "تعطيل", "إيقاف", "إيقاف التشغيل", "إيقاف تشغيل", "إيقاف مؤقت", "إيقاف التطبيق مؤقتًا", "إيقاف مؤقت للتطبيق",
        "إلغاء التنشيط", "إلغاء تنشيط", "إلغاء التفعيل", "إلغاء تفعيل", "إيقاف التفعيل", "إيقاف تفعيل",
        "إلغاء تنشيط تطبيق مشرف الجهاز هذا", "إلغاء تفعيل تطبيق مشرف الجهاز هذا", "إلغاء التنشيط وإلغاء التثبيت",
        "مسح التخزين", "مسح البيانات", "محو البيانات", "مسح مساحة التخزين", "محو مساحة التخزين",
        "مسح كل البيانات", "مسح جميع البيانات", "مسح السعة التخزينية", "محو السعة التخزينية", "مسح الذاكرة المؤقتة",
    ).map { ArabicText.normalize(it) }.toSet()

    /**
     * Text (normalized) that marks a package-installer screen as removing an app. Install and update prompts
     * for Haseen don't have it and are let through, so signed updates keep working after protection starts.
     */
    val UNINSTALL_MARKS: List<String> = listOf(
        "uninstall", "deactivat", "الغاء التثبيت", "الغاء تثبيت", "ازاله التثبيت", "ازاله تثبيت", "الغاء التنشيط", "الغاء تنشيط",
    )

    /** Titles (normalized) of the list of device-admin apps, where an admin is switched off. */
    val ADMIN_LIST_TITLES = listOf(
        "device admin", "device administrator", "phone administrator",
        "مشرف الجهاز", "مشرفي الجهاز", "مشرفو الجهاز", "تطبيقات المشرف", "مسؤول الجهاز", "مسؤولي الجهاز",
    ).map { ArabicText.normalize(it) }

    /** Names (normalized) of Android's Private DNS setting, in English and Arabic. */
    val PRIVATE_DNS_NAMES: List<String> = listOf(
        "private dns", "dns الخاص", "dns خاص", "نظام اسماء النطاقات الخاص", "نظام أسماء النطاقات الخاص", "نظام اسم النطاق الخاص",
    ).map { ArabicText.normalize(it) }

    /**
     * The Private DNS choice that takes a hostname (normalized). AOSP, Samsung and MIUI say "Private DNS
     * provider hostname"; ColorOS / realme / OnePlus say "Specified DNS".
     */
    val PRIVATE_DNS_HOSTNAME_OPTIONS: Set<String> = setOf(
        "private dns provider hostname", "private dns hostname", "specified dns", "specify dns", "designated dns",
        "custom dns", "hostname", "provider hostname",
        "اسم مضيف مزود dns الخاص", "اسم مضيف مقدم dns الخاص", "اسم مضيف موفر dns الخاص", "اسم المضيف",
        "dns محدد", "dns المحدد", "dns معين", "تحديد dns", "dns مخصص", "dns المخصص",
    ).map { ArabicText.normalize(it) }.toSet()

    /** The choices (normalized) on the Private DNS page: picking any of them can switch the filter off. */
    val PRIVATE_DNS_MODES: Set<String> = setOf(
        "off", "automatic", "auto", "إيقاف", "إيقاف التشغيل", "متوقف", "غير مفعل", "تلقائي", "تلقائيا",
    ).map { ArabicText.normalize(it) }.toSet() + PRIVATE_DNS_HOSTNAME_OPTIONS

    /**
     * Exact labels (normalized) of the buttons and rows that add or switch to another user or a guest.
     * Haseen only runs for the phone's owner, so a guest or new user is a phone without protection,
     * and Private DNS changed there applies to the whole phone.
     */
    val USER_SWITCH_ACTIONS: Set<String> = setOf(
        "add guest", "add a guest", "switch to guest", "guest mode", "add user", "add new user", "add user or profile",
        "add users from lock screen", "multiple users", "allow multiple users", "add user or guest",
        "إضافة ضيف", "اضافة ضيف", "التبديل إلى ضيف", "التبديل الى ضيف", "تبديل إلى ضيف", "وضع الضيف", "حساب ضيف",
        "إضافة مستخدم", "اضافة مستخدم", "إضافة مستخدم جديد", "إضافة مستخدم أو ملف شخصي", "تعدد المستخدمين",
        "السماح بتعدد المستخدمين", "مستخدمون متعددون", "عدة مستخدمين",
    ).map { ArabicText.normalize(it) }.toSet()

    /**
     * Names (normalized) of the features that run a second copy of an app (dual apps / app cloner /
     * second space). A cloned browser runs as another user, outside Haseen's view.
     */
    val CLONE_FEATURE_NAMES: Set<String> = setOf(
        "app cloner", "clone apps", "cloned apps", "app clone", "dual apps", "dual app", "dual messenger",
        "parallel apps", "app twin", "twin apps", "second space", "clone phone apps",
        "استنساخ التطبيقات", "استنساخ التطبيق", "نسخ التطبيقات", "تطبيقات مزدوجة", "التطبيقات المزدوجة",
        "تطبيق مزدوج", "التطبيقات المتوازية", "المساحة الثانية", "مساحة ثانية", "التطبيقات المستنسخة",
    ).map { ArabicText.normalize(it) }.toSet()

    /** How many texts, from the top of a screen, count as its header. */
    private const val HEADER_TEXTS = 3

    fun namesPrivateDns(text: CharSequence?): Boolean {
        val t = text?.let(ArabicText::normalize) ?: return false
        return PRIVATE_DNS_NAMES.any { it in t }
    }

    val INSTALLER_PACKAGES = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.oplus.appdetail",
        "com.vivo.packageinstaller",
        "com.transsion.packageinstaller",
    )

    /** Which rule above marked a screen as able to switch Haseen off. Logged to explain each block. */
    enum class Reason(val description: String, val arabic: String) {
        TITLE("Screen title names Haseen", "عنوان الشاشة باسم حَصين"),
        TOGGLE("A switch is labelled with Haseen's name", "مفتاح تشغيل/إيقاف حَصين"),
        DNS_FIELD("Private DNS hostname field", "إعداد DNS الخاص"),
        DNS_SCREEN("Private DNS setting (title or its Off / Automatic choices)", "صفحة DNS الخاص"),
        USERS("Add / switch to a guest or another user", "إضافة ضيف أو مستخدم آخر"),
        CLONE("Dual apps / app cloner page", "صفحة استنساخ التطبيقات"),
        ACTION_BUTTON("Stop / uninstall / clear button on a page about Haseen", "زر إيقاف أو حذف أو مسح بيانات حَصين"),
        INSTALLER("Uninstall prompt for Haseen (install and update prompts are allowed)", "طلب إلغاء تثبيت حَصين"),
        ADMIN_LIST("Device admin apps list showing Haseen", "قائمة تطبيقات مشرف الجهاز"),
    }

    fun isSensitive(nodes: List<NodeFacts>, windowTitle: String?, appLabel: String, dnsHost: String?, pkg: String) =
        reason(nodes, windowTitle, appLabel, dnsHost, pkg) != null

    fun reason(nodes: List<NodeFacts>, windowTitle: String?, appLabel: String, dnsHost: String?, pkg: String): Reason? {
        val scan = Scan(windowTitle, appLabel, dnsHost, pkg)
        if (!scan.sensitive) nodes.any(scan::offer)
        return scan.reason
    }

    /**
     * Whether a screen opened from Haseen's own setup buttons is the one that grace allows. Matched by
     * window class, or for device admin by its text, because some phones (Samsung, Android 16) show
     * activation as a plain dialog. Deactivation ("Deactivating this admin app…") never matches.
     */
    fun graceAllows(hint: String?, adminGrace: Boolean, windowClass: String?, title: String?): Boolean {
        if (hint != null && windowClass?.contains(hint) == true) return true
        if (!adminGrace) return false
        val t = title?.let(ArabicText::normalize) ?: return false
        if (isDeactivationText(t)) return false
        return "activating this admin app" in t || ARABIC_ACTIVATION.any { it in t }
    }

    /** Window class of AOSP's device-admin screen (activation and deactivation both use it). */
    const val ADMIN_WINDOW_HINT = "DeviceAdminAdd"

    /** Text (normalized) only shown on the screen that *adds* a device admin. */
    val ADMIN_ACTIVATION_PHRASES = listOf(
        "activating this admin app", "activate this device admin app", "activate device admin app",
    ) + listOf(
        "تفعيل تطبيق مشرف الجهاز", "تنشيط تطبيق مشرف الجهاز", "تفعيل تطبيق المشرف", "تنشيط تطبيق المشرف",
        "سيسمح تفعيل", "سيسمح تنشيط", "سيؤدي تفعيل", "سيؤدي تنشيط",
    ).map { ArabicText.normalize(it) }

    private val ARABIC_ACTIVATION = ADMIN_ACTIVATION_PHRASES.filter { it.any(ArabicText::isArabicLetter) }

    /** Text (normalized) that only appears where an admin is switched off. */
    private val DEACTIVATION_MARKS = listOf("deactivat") +
        listOf("الغاء التنشيط", "الغاء تنشيط", "الغاء التفعيل", "الغاء تفعيل", "ايقاف تفعيل", "ايقاف التفعيل", "ايقاف تنشيط")

    private fun isDeactivationText(t: String) = DEACTIVATION_MARKS.any { it in t }

    /**
     * Whether the screen is the device-admin *activation* screen, which only ever adds protection.
     * Judged by what is on screen, not only by the window class or event title, because those can be
     * stale or missing (Samsung, Android 16, shows activation as a plain androidx AlertDialog).
     *  - any sign of deactivation or a stop/uninstall button: never,
     *  - activation text on screen: yes,
     *  - another page that names Haseen: no,
     *  - nothing on screen yet (tree still loading): fall back to the window class / title.
     */
    fun isAdminActivation(nodes: List<NodeFacts>, windowTitle: String?, windowClass: String?, appLabel: String): Boolean {
        val texts = nodes.flatMap { listOfNotNull(it.text, it.description) }.map(ArabicText::normalize)
        if (texts.any { isDeactivationText(it) || it.trim() in DANGEROUS_ACTIONS }) return false
        if (texts.any { t -> ADMIN_ACTIVATION_PHRASES.any { it in t } }) return true
        if (texts.any { ArabicText.containsWord(it, appLabel) }) return false
        return graceAllows(ADMIN_WINDOW_HINT, adminGrace = true, windowClass, windowTitle)
    }

    /** What [reasonDuringAdminGrace] decided: the rule that still blocks (if any) and whether it is the activation screen. */
    data class AdminGraceVerdict(val reason: Reason?, val activation: Boolean)

    /**
     * Judges a screen while Haseen's own "Turn on uninstall protection" grace is active. On the
     * activation screen only the title rule is waived (its title names Haseen); every rule that looks
     * at the screen's controls (toggles, stop/uninstall buttons, the DNS field, the installer) still
     * applies, so the grace can't be used to reach anything that switches Haseen off.
     */
    fun reasonDuringAdminGrace(
        nodes: List<NodeFacts>, windowTitle: String?, windowClass: String?, appLabel: String, dnsHost: String?, pkg: String,
    ): AdminGraceVerdict {
        val activation = isAdminActivation(nodes, windowTitle, windowClass, appLabel)
        return AdminGraceVerdict(reason(nodes, windowTitle.takeUnless { activation }, appLabel, dnsHost, pkg), activation)
    }

    fun mentions(text: CharSequence?, appLabel: String) = ArabicText.containsWord(text, appLabel)

    /** Takes nodes one at a time so a screen walk can stop at the first node that settles it. */
    class Scan(windowTitle: String?, private val appLabel: String, dnsHost: String?, private val pkg: String) {
        private val host = dnsHost?.lowercase()
        private var labelSeen = false
        private var dangerousAction = false
        private var uninstallText = false
        private val adminList = windowTitle?.let(ArabicText::normalize)?.let { t -> ADMIN_LIST_TITLES.any { it in t } } == true

        private var dnsNamed = false
        /** Distinct Private DNS choices seen; two are needed, so a lone On/Off switch elsewhere never counts. */
        private val dnsModes = HashSet<String>()
        /** Private DNS choices seen as plain text. ColorOS draws its radio buttons without text, beside text rows. */
        private val dnsLabels = HashSet<String>()
        private var dnsHostnameOption = false

        private var cloneNamed = windowTitle?.let(ArabicText::normalize)?.trim() in CLONE_FEATURE_NAMES
        private var checkables = 0
        private var textsSeen = 0

        var reason: Reason? = Reason.TITLE.takeIf { mentions(windowTitle, appLabel) }
            ?: Reason.DNS_SCREEN.takeIf { host != null && namesPrivateDns(windowTitle) }
            private set
        val sensitive get() = reason != null

        fun offer(n: NodeFacts): Boolean {
            if (sensitive) return true
            if (mentions(n.text, appLabel) || mentions(n.description, appLabel)) {
                labelSeen = true
                if (n.checkable) reason = Reason.TOGGLE
            }
            if (reason == null && host != null && n.editable && n.text?.lowercase()?.contains(host) == true) reason = Reason.DNS_FIELD
            val text = n.text?.let(ArabicText::normalize)?.trim()
            val desc = n.description?.let(ArabicText::normalize)?.trim()
            if (host != null) {
                // The Private DNS page or dialog: its name plus its Off / Automatic / hostname choices. Phones
                // that show the hostname field only after "hostname" is picked are caught here too.
                if (namesPrivateDns(n.text) || namesPrivateDns(n.description)) dnsNamed = true
                val modes = listOfNotNull(text, desc).filter { it in PRIVATE_DNS_MODES }
                if (n.checkable) modes.forEach(dnsModes::add)
                modes.forEach(dnsLabels::add)
                if (modes.any { it in PRIVATE_DNS_HOSTNAME_OPTIONS }) dnsHostnameOption = true
                // Either two choices on checkable rows (AOSP, Samsung), or the hostname choice plus another
                // choice as text (ColorOS "Off / Auto / Specified DNS"). A settings list summary shows only one.
                if (reason == null && dnsNamed && (dnsModes.size >= 2 || (dnsHostnameOption && dnsLabels.size >= 2))) {
                    reason = Reason.DNS_SCREEN
                }
            }
            if (reason == null && (text in USER_SWITCH_ACTIONS || desc in USER_SWITCH_ACTIONS)) reason = Reason.USERS
            // Only as the page's header (one of its first texts): Samsung's "Advanced features" page lists
            // "Dual Messenger" among its own switches and must stay usable.
            if (!text.isNullOrEmpty() && textsSeen++ < HEADER_TEXTS && text in CLONE_FEATURE_NAMES) cloneNamed = true
            if (n.checkable) checkables++
            // The cloner page: its name as the header plus the per-app switches.
            if (reason == null && cloneNamed && checkables >= 2) reason = Reason.CLONE
            if (text in DANGEROUS_ACTIONS || desc in DANGEROUS_ACTIONS) dangerousAction = true
            if (listOfNotNull(text, desc).any { t -> UNINSTALL_MARKS.any { it in t } }) uninstallText = true
            if (reason == null && labelSeen) {
                when {
                    pkg in INSTALLER_PACKAGES && (uninstallText || dangerousAction) -> reason = Reason.INSTALLER
                    dangerousAction -> reason = Reason.ACTION_BUTTON
                    adminList -> reason = Reason.ADMIN_LIST
                }
            }
            return sensitive
        }
    }
}
