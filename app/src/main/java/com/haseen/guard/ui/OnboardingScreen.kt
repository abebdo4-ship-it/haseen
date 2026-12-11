package com.haseen.guard.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.haseen.guard.HaseenApp
import com.haseen.guard.policy.Sensitivity
import com.haseen.guard.policy.formatMinutes
import com.haseen.guard.recovery.Interview
import androidx.compose.material.icons.filled.Castle
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.filled.DoNotDisturbOn
import com.haseen.guard.monitor.IgnoredApps
import com.haseen.guard.monitor.BrowserRegistry
import androidx.compose.ui.platform.LocalContext

private enum class Page {
    WELCOME, Q_DURATION, Q_FREQUENCY, Q_ATTEMPTS, Q_LAST_SLIP, Q_HARD_TIMES, Q_SOURCES, Q_SUPPORT, Q_FAITH, Q_STRICTNESS, Q_PHONE,
    GOALS, LEVEL, PROTECTIONS, ACCESSIBILITY, PRIVATE_DNS, UNINSTALL, BATTERY, FORTRESS, APPS, IGNORED, COOL_OFF, FINISH,
}

/** The interview: leaving it forward fills in the suggestions. */
private val INTERVIEW = setOf(
    Page.Q_DURATION, Page.Q_FREQUENCY, Page.Q_ATTEMPTS, Page.Q_LAST_SLIP, Page.Q_HARD_TIMES, Page.Q_SOURCES,
    Page.Q_SUPPORT, Page.Q_FAITH, Page.Q_STRICTNESS, Page.Q_PHONE,
)

private val COOL_OFF_CHOICES = listOf(24 * 60, 48 * 60, 72 * 60, 7 * 24 * 60, 14 * 24 * 60)

/**
 * First-run setup guide: walks through every permission and choice one page at a time.
 * Only shown in setup mode; once protection starts it can't be opened again.
 */
@Composable
fun Onboarding(actions: PolicyActions, snackbar: SnackbarHostState, refresh: Int, onDone: () -> Unit) {
    val state = guardState()
    val answers = recoveryState().answers
    val pages = Page.entries.filter {
        when (it) {
            Page.PRIVATE_DNS -> state.policy.requirePrivateDns
            else -> true
        }
    }
    var current by rememberSaveable { mutableStateOf(Page.WELCOME) }
    val index = pages.indexOf(current).coerceAtLeast(0)
    val status = rememberSetupStatus(refresh)

    val installed = rememberInstalledApps().map { it.pkg }.toSet()
    fun go(delta: Int) {
        val next = pages[(index + delta).coerceIn(0, pages.lastIndex)]
        // Leaving the interview forward: fill in goals, lockdown and protection from the answers.
        if (delta > 0 && current in INTERVIEW && next !in INTERVIEW) applyInterview(actions, installed)
        current = next
    }
    BackHandler(enabled = index > 0) { go(-1) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column(Modifier.statusBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "الخطوة ${index + 1} من ${pages.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (current != Page.FINISH) {
                        TextButton(onClick = {
                            // Anything answered still counts; with no answers the stock settings stand.
                            if (answers != null) applyInterview(actions, installed)
                            current = Page.FINISH
                        }) { Text("تخطَّ للنهاية") }
                    }
                }
                LinearProgressIndicator(
                    progress = { (index + 1f) / pages.size },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        },
        bottomBar = {
            if (current != Page.FINISH) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (index > 0) TextButton(onClick = { go(-1) }) { Text("رجوع") }
                    Spacer(Modifier.weight(1f))
                    val required = when (current) {
                        Page.ACCESSIBILITY -> status.accessibility
                        Page.PRIVATE_DNS -> status.dns.filtering
                        Page.UNINSTALL -> status.admin
                        Page.BATTERY -> status.battery
                        else -> true
                    }
                    Button(onClick = { go(1) }) {
                        Text(
                            when {
                                current == Page.WELCOME -> "ابدأ"
                                !required -> "تخطَّ الآن"
                                else -> "التالي"
                            }
                        )
                    }
                }
            }
        },
    ) { padding ->
        AnimatedContent(
            targetState = current,
            transitionSpec = {
                val forward = pages.indexOf(targetState) > pages.indexOf(initialState)
                (slideInHorizontally { w -> if (forward) w / 3 else -w / 3 } + fadeIn()) togetherWith
                    (slideOutHorizontally { w -> if (forward) -w / 3 else w / 3 } + fadeOut())
            },
            label = "onboarding",
            modifier = Modifier.padding(padding),
        ) { page ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (page) {
                    Page.WELCOME -> WelcomePage()
                    Page.Q_DURATION -> DurationQuestion { go(1) }
                    Page.Q_FREQUENCY -> FrequencyQuestion { go(1) }
                    Page.Q_ATTEMPTS -> AttemptsQuestion { go(1) }
                    Page.Q_LAST_SLIP -> LastSlipQuestion { go(1) }
                    Page.Q_HARD_TIMES -> HardTimesQuestion()
                    Page.Q_SOURCES -> SourcesQuestion()
                    Page.Q_SUPPORT -> SupportQuestion()
                    Page.Q_FAITH -> FaithQuestion()
                    Page.Q_STRICTNESS -> StrictnessQuestion { go(1) }
                    Page.Q_PHONE -> PhoneQuestion()
                    Page.GOALS -> GoalsPage()
                    Page.LEVEL -> LevelPage(actions, installed)
                    Page.PROTECTIONS -> ProtectionsPage(actions, status)
                    Page.ACCESSIBILITY -> PageHeader(Icons.Filled.Accessibility, "شغّل خدمة الحماية",
                        "يستخدم حَصين خدمة «إمكانية الوصول» لقراءة عناوين المتصفح، وإغلاق التطبيقات المحظورة، وفحص الشاشة، " +
                            "ومنع إيقاف نفسه. لا يقرأ كلمات السر ولا يرسل أي شيء خارج هاتفك.") { AccessibilitySetup(status) }
                    Page.PRIVATE_DNS -> PageHeader(Icons.Filled.Dns, "فلترة كل التطبيقات",
                        "«DNS الخاص» ميزة في أندرويد. توجيهه لفلتر عائلي يحجب المواقع الإباحية في كل التطبيقات والمتصفحات دون VPN.") {
                        PrivateDnsSetup(status, actions, showProviders = true)
                        HorizontalDivider()
                        Text("اختياري: الإصلاح التلقائي", style = MaterialTheme.typography.titleSmall)
                        AutoRepairSetup(status, actions)
                    }
                    Page.UNINSTALL -> PageHeader(Icons.Filled.AdminPanelSettings, "منع الحذف",
                        "كمشرف للجهاز لا يمكن حذف حَصين إلا بإلغاء هذا، وشاشة الإلغاء محمية دائمًا: مجرد محاولة فتحها تقفل الشاشة.") { AdminSetup(status) }
                    Page.FORTRESS -> PageHeader(Icons.Filled.Castle, "وضع الحصن المنيع (موصى به بشدة)",
                        "حتى تكون الحماية بلا أي ثغرة. يحتاج كمبيوتر مرة واحدة فقط، ويمكن عمله لاحقًا من تبويب الحماية ← القفل قبل بدء الحماية.") {
                        FortressCard(actions)
                    }
                    Page.BATTERY -> PageHeader(Icons.Filled.BatteryChargingFull, "إبقاء الحماية تعمل",
                        "بعض الهواتف توقف التطبيقات في الخلفية لتوفير البطارية. استثناء حَصين يبقي الحماية طوال اليوم. " +
                            "وحَصين نفسه موفّر: يفحص أكثر وأنت تتصفح وأقل والشاشة ثابتة.") {
                        BatterySetup(status, committed = false)
                    }
                    Page.APPS -> PageHeader(Icons.Filled.Apps, "حظر تطبيقات",
                        "اختياري. اختر التطبيقات التي تمثّل مشكلة لك، فتُغلق فور فتحها. يمكنك الإضافة لاحقًا من الحماية ← التطبيقات.") {
                        val p = guardState().policy
                        AppPicker(p.blockedApps) { pkg, on ->
                            actions.change { if (on) it.copy(blockedApps = it.blockedApps + pkg) else it.copy(blockedApps = it.blockedApps - pkg) }
                        }
                    }
                    Page.IGNORED -> PageHeader(Icons.Filled.DoNotDisturbOn, "تطبيقات لا يتدخل فيها حَصين",
                        "اختياري. تطبيقات عمل أو دراسة يحدث فيها إنذار خاطئ. لا تُحظر ولا تُفحص أبدًا. المتصفحات والإعدادات تُفحص دائمًا، " +
                            "وDNS العائلي يعمل في كل مكان. تنبيه: بعد بدء الحماية لا يمكن إضافة تطبيقات لهذه القائمة أبدًا.") {
                        val ctx = LocalContext.current
                        val never = remember { IgnoredApps.neverIgnorable(BrowserRegistry(ctx).installedBrowsers()) }
                        val p = guardState().policy
                        AppPicker(p.ignoredApps, checkingLoosens = true, protectedPkgs = never, protectedLabel = "يُفحص دائمًا", permanent = true) { pkg, on ->
                            // One choice in setup: an app left alone is also never blocked.
                            actions.change {
                                if (on) it.copy(ignoredApps = it.ignoredApps + pkg, neverBlockApps = it.neverBlockApps + pkg, blockedApps = it.blockedApps - pkg)
                                else it.copy(ignoredApps = it.ignoredApps - pkg, neverBlockApps = it.neverBlockApps - pkg)
                            }
                        }
                    }
                    Page.COOL_OFF -> CoolOffPage(actions)
                    Page.FINISH -> FinishPage(status, onDone)
                }
                Spacer(Modifier.padding(bottom = 24.dp))
            }
        }
    }
}

@Composable
internal fun PageHeader(icon: ImageVector, title: String, body: String, content: @Composable ColumnScope.() -> Unit) {
    IconBadge(icon, size = 72.dp)
    Text(title, style = MaterialTheme.typography.headlineMedium)
    Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun WelcomePage() {
    PageHeader(Icons.Filled.Shield, "أهلًا بك في حَصين",
        "«وَالَّذِينَ جَاهَدُوا فِينَا لَنَهْدِيَنَّهُمْ سُبُلَنَا». بعض الأسئلة الخاصة أولًا، ثم يقترح حَصين أهدافًا وإعدادات تناسبك. " +
            "يستغرق خمس دقائق تقريبًا، وكل شيء يبقى على هاتفك.") {
        Feature(Icons.Filled.Language, "المواقع", "DNS عائلي وقائمة بنحو 77 ألف موقع إباحي")
        Feature(Icons.Filled.TextFields, "البحث", "حظر الكلمات بالعربي والإنجليزي والفرانكو")
        Feature(Icons.Filled.Image, "الصور", "كشف العُري على جهازك، وتغطية الصور المثيرة (غض البصر)")
        Feature(Icons.Filled.Apps, "التطبيقات", "احظر التطبيقات التي تختارها")
        Feature(Icons.Filled.Castle, "حماية دائمة", "بعد البدء لا إيقاف ولا حذف ولا تخفيف")
        TipCard("لا شيء مقفل الآن", "أثناء الإعداد كل تغيير يُطبَّق فورًا. الحماية تصبح دائمة فقط عندما تختار أن تبدأها.")
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(body) },
        leadingContent = { IconBadge(icon, size = 40.dp, container = MaterialTheme.colorScheme.secondaryContainer,
            tint = MaterialTheme.colorScheme.onSecondaryContainer) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProtectionsPage(actions: PolicyActions, status: SetupStatus) {
    val p = guardState().policy
    PageHeader(Icons.Filled.Tune, "اختر حمايتك",
        "الإعدادات الموصى بها مفعّلة. بعد بدء الحماية لا يمكن إيقاف أي منها.") {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                ToggleRow("حجب المواقع المدرجة", "يفحص شريط العنوان في المتصفحات المدعومة.", p.urlFilter) { on ->
                    actions.change { it.copy(urlFilter = on) }
                }
                ToggleRow("حظر البحث الإباحي", "يمنع البحث بكلمات جنسية بالعربية والعامية والإنجليزية والفرانكو. تُقارَن الكلمات كاملة فلا تُحظر كلمات عادية تشبهها.",
                    p.builtInKeywords) { on -> actions.change { it.copy(builtInKeywords = on) } }
                ToggleRow("فحص خانات البحث في التطبيقات", "خانات البحث فقط، لا الرسائل ولا كلمات السر.",
                    p.checkSearchBoxes) { on -> actions.change { it.copy(checkSearchBoxes = on) } }
                ToggleRow("إلزام DNS العائلي", "يغلق المتصفحات إذا أُوقف الفلتر العائلي في إعدادات الهاتف.",
                    p.requirePrivateDns) { on -> actions.change { it.copy(requirePrivateDns = on) } }
                ToggleRow(
                    "كشف الصور العارية وغض البصر",
                    if (status.imageSupported) "يفحص الشاشة على جهازك فقط." else "يحتاج أندرويد 11 أو أحدث.",
                    p.imageScan && status.imageSupported,
                    enabled = status.imageSupported,
                ) { on -> actions.change { it.copy(imageScan = on) } }
                ToggleRow("حظر التصفح الخفي", "يغلق علامات التبويب الخفية في المتصفحات، لأن حَصين لا يستطيع رؤية ما فيها.", p.blockPrivateBrowsing) { on ->
                    actions.change { it.copy(blockPrivateBrowsing = on) }
                }
                ToggleRow("حظر المتصفحات غير المدعومة", "يغلق المتصفحات التي لا يستطيع حَصين مراقبتها.", p.blockUnsupportedBrowsers) { on ->
                    actions.change { it.copy(blockUnsupportedBrowsers = on) }
                }
                ToggleRow("الحماية من الإيقاف والحذف", "يغلق شاشات النظام التي قد توقف حَصين.", p.tamperProtection) { on ->
                    actions.change { it.copy(tamperProtection = on) }
                }
            }
        }
        if (p.imageScan && status.imageSupported) {
            Text("حساسية كشف العُري", style = MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val editable = LocalCriticalEditable.current
                Sensitivity.entries.forEachIndexed { i, s ->
                    SegmentedButton(
                        selected = p.sensitivity == s,
                        enabled = editable || s >= p.sensitivity,
                        onClick = { actions.change { it.copy(sensitivity = s) } },
                        shape = SegmentedButtonDefaults.itemShape(i, Sensitivity.entries.size),
                    ) { Text(sensitivityName(s)) }
                }
            }
            Text("غض البصر", style = MaterialTheme.typography.titleSmall)
            com.haseen.guard.policy.GazeLevel.entries.forEach { g ->
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().selectable(selected = p.gaze == g, role = androidx.compose.ui.semantics.Role.RadioButton) {
                        actions.change { it.copy(gaze = g) }
                    }.padding(vertical = 4.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.RadioButton(selected = p.gaze == g, onClick = null)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(gazeName(g), style = MaterialTheme.typography.bodyLarge)
                        Text(gazeHint(g), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun CoolOffPage(actions: PolicyActions) {
    val state = guardState()
    val p = state.policy
    PageHeader(Icons.Filled.Timer, "مدة الانتظار للتصحيحات",
        "بعد بدء الحماية لا يمكن إيقاف أي حماية أبدًا. الشيء الوحيد المسموح هو تصحيح أخطاء الحظر (مثل كلمة عادية حُظرت)، " +
            "وذلك بعد انتظار هذه المدة، ثم ١٥ دقيقة للتعديل.") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val editable = LocalSettingsEditable.current
            COOL_OFF_CHOICES.forEach { m ->
                FilterChip(selected = p.coolOffMinutes == m, onClick = { actions.change { it.copy(coolOffMinutes = m) } },
                    enabled = editable || m >= p.coolOffMinutes, label = { Text(formatMinutes(m)) })
            }
        }
        Hint("يوم واحد بداية جيدة. الأطول أقوى.")
    }
}

@Composable
private fun FinishPage(status: SetupStatus, onDone: () -> Unit) {
    val state = guardState()
    val store = HaseenApp.instance.store
    val p = state.policy
    val dnsReady = !p.requirePrivateDns || status.dns.filtering
    val ready = status.accessibility && dnsReady
    var confirm by remember { mutableStateOf(false) }

    PageHeader(Icons.Filled.VerifiedUser, if (ready) "كل شيء جاهز" else "اقتربت",
        if (ready) "ابدأ الحماية الآن، أو تجوّل أولًا. لا شيء يُقفل حتى تبدأ."
        else "بعض الخطوات المطلوبة لم تكتمل. يمكنك إكمالها لاحقًا من الحماية ← نظرة عامة.") {
        StatusLine(status.accessibility, "خدمة الحماية")
        if (p.requirePrivateDns) StatusLine(status.dns.filtering, "فلتر DNS العائلي")
        StatusLine(status.admin, "حماية الحذف")
        StatusLine(com.haseen.guard.admin.Fortress.isActive(androidx.compose.ui.platform.LocalContext.current), "وضع الحصن المنيع")
        StatusLine(status.battery, "استثناء البطارية")
        StatusLine(true, "انتظار التصحيحات: ${formatMinutes(p.coolOffMinutes)}")
        val lockdown = recoveryState().plannedLockdownDays
        if (lockdown > 0) StatusLine(true, "إغلاق تام: ${formatMinutes(lockdown * 24 * 60)} من وقت البدء")

        Spacer(Modifier.padding(top = 8.dp))
        Button(onClick = { confirm = true }, enabled = ready, modifier = Modifier.fillMaxWidth()) { Text("ابدأ الحماية الدائمة") }
        OutlinedButton(onClick = { store.finishOnboarding(); onDone() }, modifier = Modifier.fillMaxWidth()) {
            Text("تجوّل أولًا")
        }
    }

    if (confirm) {
        StartProtectionDialog(onDismiss = { confirm = false }) {
            startProtection()
            store.finishOnboarding()
            confirm = false
            onDone()
        }
    }
}
