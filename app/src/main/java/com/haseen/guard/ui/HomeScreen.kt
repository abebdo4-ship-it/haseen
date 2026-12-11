package com.haseen.guard.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AppBlocking
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ShieldMoon
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haseen.guard.admin.Fortress
import com.haseen.guard.HaseenApp
import com.haseen.guard.data.BlockKind
import com.haseen.guard.policy.GuardState
import com.haseen.guard.policy.formatMinutes
import java.text.DateFormat
import java.util.Date

@Composable
fun guardState(): GuardState = HaseenApp.instance.store.state.collectAsStateWithLifecycle().value

/** Today: the streak ring, today's verse, goals and help. Protection details live on their own tab. */
fun LazyListScope.todayScreen(refresh: Int, openProtection: () -> Unit) {
    item { AttentionBanner(refresh, openProtection) }
    item { DeveloperOptionsNote(refresh) }
    item { RingClock() }
    item { TodayScripture() }
    item { GoalsCard() }
    item { StruggleCard() }
}

/** Progress: the numbers, this week's blocks, milestones and the journal. */
fun LazyListScope.progressScreen() {
    item { ProgressSummary() }
    item { WeekBlocksCard() }
    item { MilestoneTimeline() }
    item { JournalLedger() }
}

enum class ProtectionSection(val label: String) {
    OVERVIEW("نظرة عامة"), WEB("المواقع والكلمات"), APPS("التطبيقات"), IMAGES("الصور وغض البصر"), LOCK("القفل ووضع الحصن")
}

/** Protection: a status list on the overview; each section opens from a row and has a way back. */
fun LazyListScope.protectionScreen(
    actions: PolicyActions,
    refresh: Int,
    openGuide: () -> Unit,
    section: ProtectionSection,
    onSection: (ProtectionSection) -> Unit,
) {
    if (section != ProtectionSection.OVERVIEW) item { BackRow { onSection(ProtectionSection.OVERVIEW) } }
    when (section) {
        ProtectionSection.OVERVIEW -> {
            item { OverviewStatus(refresh, openGuide) }
            item { TamperAlertCard() }
            item { LockStatusCard(actions) }
            item { SectionRows(onSection) }
            item { RecentBlocks() }
        }
        ProtectionSection.WEB -> webScreen(actions, refresh)
        ProtectionSection.APPS -> appsScreen(actions)
        ProtectionSection.IMAGES -> imagesScreen(actions)
        ProtectionSection.LOCK -> lockScreen(actions)
    }
}

/** The seal and status rows when all is well; otherwise what needs doing and how to fix it. */
@Composable
private fun OverviewStatus(refresh: Int, openGuide: () -> Unit) {
    val state = guardState()
    val status = rememberSetupStatus(refresh)
    val p = state.policy
    val healthy = status.accessibility && (!p.requirePrivateDns || status.dns.filtering || !status.dns.online)
    if (state.committed && healthy) {
        ProtectedSeal(refresh)
    } else {
        HeroCard(refresh, openGuide)
        SetupSummary(refresh, openGuide)
    }
}

/** Shown on Today only when something needs doing, so the tab stays calm otherwise. */
@Composable
private fun AttentionBanner(refresh: Int, openProtection: () -> Unit) {
    val state = guardState()
    val status = rememberSetupStatus(refresh)
    val p = state.policy
    val healthy = status.accessibility && (!p.requirePrivateDns || status.dns.filtering || !status.dns.online)
    val message = when {
        !state.committed -> "لم تبدأ الحماية بعد."
        !healthy -> "الحماية تحتاج انتباهك: هناك شيء متوقف."
        state.tamperEvents.isNotEmpty() -> "حدثت محاولة لإيقاف الحماية. اطّلع على التفاصيل."
        else -> return
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (!state.committed) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = openProtection) { Text("فتح") }
        }
    }
}

/**
 * Banking and wallet apps (InstaPay and others) refuse to open while developer options are on. Haseen
 * never blocks them itself, so this explains why they won't open and how to fix it.
 */
@Composable
private fun DeveloperOptionsNote(refresh: Int) {
    val ctx = LocalContext.current
    val on = remember(refresh) { Fortress.developerOptionsOn(ctx) }
    if (!on) return
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Text(
            "خيارات المطوّر مفعّلة في هاتفك، ولذلك ترفض تطبيقات البنوك والمحافظ مثل إنستاباي أن تفتح. " +
                "حَصين لا يحظرها. بعد انتهاء أي إعداد يحتاج الكمبيوتر، أوقفها من: الإعدادات ← خيارات المطوّر ← المفتاح في أعلى الصفحة.",
            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun TamperAlertCard() {
    val state = guardState()
    val events = state.tamperEvents
    if (events.isEmpty()) return
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Text(
                if (events.size == 1) "حدثت محاولة لإيقاف الحماية" else "حدثت ${events.size} محاولات لإيقاف الحماية",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                "آخرها: ${fmt.format(Date(events.first().timeMs))}",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (state.tamperCount > events.size) {
                Text(
                    "${state.tamperCount} إجمالًا منذ بدء الحماية",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (events.size > 1) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "إخفاء التفاصيل" else "عرض الكل (${events.size})")
                }
                if (expanded) {
                    events.forEach { e ->
                        Text(
                            "• ${fmt.format(Date(e.timeMs))} — ${e.reason}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            TextButton(onClick = { HaseenApp.instance.store.clearTamperEvents() }) { Text("إخفاء") }
        }
    }
}

@Composable
private fun HeroCard(refresh: Int, openGuide: () -> Unit) {
    val state = guardState()
    val status = rememberSetupStatus(refresh)
    var confirm by remember { mutableStateOf(false) }
    val p = state.policy
    val healthy = status.accessibility && (!p.requirePrivateDns || status.dns.filtering || !status.dns.online)

    val container = when {
        !state.committed -> MaterialTheme.colorScheme.secondaryContainer
        healthy -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val onContainer = when {
        !state.committed -> MaterialTheme.colorScheme.onSecondaryContainer
        healthy -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onErrorContainer
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = onContainer),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(
                if (state.committed) Icons.Filled.Shield else Icons.Filled.ShieldMoon,
                size = 64.dp,
                container = onContainer.copy(alpha = 0.12f),
                tint = onContainer,
            )
            Text(
                when {
                    !state.committed -> "وضع الإعداد"
                    healthy -> "الحماية تعمل"
                    else -> "الحماية تحتاج انتباهك"
                },
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                when {
                    !state.committed -> "التغييرات تُطبَّق فورًا. عند بدء الحماية تصبح دائمة: لا يمكن إيقافها ولا تخفيفها ولا حذف التطبيق."
                    healthy -> "كل شيء يعمل. «وَاللَّهُ خَيْرٌ حَافِظًا»"
                    else -> "شيء ضروري متوقف. أصلحه من «الإعداد» بالأسفل."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!state.committed) {
                val dnsReady = !p.requirePrivateDns || status.dns.filtering
                if (!status.accessibility) Text("• فعّل خدمة الحماية أولًا", style = MaterialTheme.typography.bodyMedium)
                if (!dnsReady) Text("• اجعل DNS الخاص فلترًا عائليًا", style = MaterialTheme.typography.bodyMedium)
                if (status.accessibility && dnsReady) {
                    Button(onClick = { confirm = true }) { Text("ابدأ الحماية") }
                } else {
                    Button(onClick = openGuide) { Text("أكمل الإعداد") }
                }
            }
        }
    }

    if (confirm) StartProtectionDialog(onDismiss = { confirm = false }) { startProtection(); confirm = false }
}

/**
 * Starting protection is permanent, so it is never one careless tap: a checkbox to tick and a short
 * countdown before the button works.
 */
@Composable
fun StartProtectionDialog(onDismiss: () -> Unit, onStart: () -> Unit) {
    var understood by remember { mutableStateOf(false) }
    var wait by remember { mutableIntStateOf(10) }
    LaunchedEffect(Unit) { while (wait > 0) { delay(1_000); wait-- } }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Shield, contentDescription = null) },
        title = { Text("ابدأ الحماية الدائمة؟") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "بعد البدء لا يوجد أي طريق للرجوع من داخل التطبيق: لا إيقاف ولا تخفيف ولا حذف، لا بعد يوم ولا بعد سنة. " +
                        "ستبقى الصفحة الرئيسية والأهداف والمذكرات متاحة، ويمكنك دائمًا زيادة الحماية. " +
                        "راجع اختياراتك (التطبيقات المستثناة، مستوى غض البصر) قبل البدء.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    Modifier.fillMaxWidth().toggleable(value = understood, role = Role.Checkbox) { understood = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = understood, onCheckedChange = null)
                    Text("أفهم أن الحماية دائمة، وأعاهد الله على تركه", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onStart, enabled = understood && wait == 0) { Text(if (wait > 0) "ابدأ ($wait)" else "ابدأ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ليس الآن") } },
    )
}

@Composable
private fun SetupSummary(refresh: Int, openGuide: () -> Unit) {
    val status = rememberSetupStatus(refresh)
    val state = guardState()
    val p = state.policy
    SectionCard("الإعداد", icon = Icons.Outlined.Checklist) {
        // Each of these shows a fix button only while it's off, since the guide is gone once protection starts.
        AccessibilitySetup(status)
        if (p.requirePrivateDns) {
            StatusLine(status.dns.filtering || !status.dns.online,
                if (status.dns.filtering) "DNS الخاص: ${status.dns.host}" else "فلتر DNS العائلي")
        }
        StatusLine(p.urlFilter, "قائمة المواقع: %,d موقع".format(HaseenApp.instance.blocklist.domainCount))
        StatusLine(p.builtInKeywords, "الكلمات المحظورة: %,d مدمجة + %d من إضافتك".format(HaseenApp.instance.keywords.bundledCount, p.customKeywords.size))
        StatusLine(p.imageScan && status.imageSupported,
            "كشف الصور وغض البصر" + if (!status.imageSupported) " (يحتاج أندرويد 11+)" else "")
        StatusLine(com.haseen.guard.admin.Fortress.isActive(LocalContext.current), "وضع الحصن المنيع (من تبويب القفل)")
        AdminSetup(status)
        BatterySetup(status, state.committed)
        if (!state.committed) FilledTonalButton(onClick = openGuide) { Text("فتح دليل الإعداد") }
    }
}

@Composable
private fun RecentBlocks() {
    val log = HaseenApp.instance.blockLog
    val events = log.events.collectAsStateWithLifecycle().value
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val ctx = LocalContext.current
    SectionCard("آخر ما تم حجبه", if (events.isEmpty()) "لم يُحجب شيء بعد." else null, icon = Icons.Filled.History) {
        events.take(25).forEach { e ->
            ListItem(
                headlineContent = { Text(kindLabel(e.kind)) },
                supportingContent = {
                    Column {
                        Text("${e.detail} · ${fmt.format(Date(e.timeMs))}")
                        if (e.reason.isNotEmpty()) {
                            Text(e.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                leadingContent = { Icon(kindIcon(e.kind), contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
        Hint("حُجب شيء بالخطأ؟ صدّر سجل التشخيص. فيه تفاصيل كل حجب، ومنها الكلمات والعناوين المحجوبة، فلا ترسله إلا لمن تثق به.")
        Row {
            TextButton(onClick = { exportDiagnostics(ctx) }) { Text("تصدير سجل التشخيص") }
            if (events.isNotEmpty()) TextButton(onClick = { log.clear() }) { Text("مسح السجل") }
        }
    }
}

fun kindLabel(k: BlockKind) = when (k) {
    BlockKind.WEBSITE -> "موقع"
    BlockKind.SEARCH -> "بحث"
    BlockKind.APP -> "تطبيق"
    BlockKind.IMAGE -> "صورة عارية"
    BlockKind.GAZE -> "غض البصر"
    BlockKind.PRIVATE_BROWSING -> "شاشة مخفية"
    BlockKind.BROWSER -> "متصفح غير مدعوم"
    BlockKind.DNS_OFF -> "الفلتر كان متوقفًا"
    BlockKind.SETTINGS -> "إعداد محمي"
    BlockKind.GUARD_DISABLED -> "توقف الحماية"
}

fun kindIcon(k: BlockKind): ImageVector = when (k) {
    BlockKind.WEBSITE -> Icons.Filled.Language
    BlockKind.SEARCH -> Icons.Filled.SearchOff
    BlockKind.APP -> Icons.Filled.AppBlocking
    BlockKind.IMAGE -> Icons.Filled.VisibilityOff
    BlockKind.GAZE -> Icons.Filled.VisibilityOff
    BlockKind.PRIVATE_BROWSING -> Icons.Filled.PrivacyTip
    BlockKind.BROWSER -> Icons.Filled.Block
    BlockKind.DNS_OFF -> Icons.Filled.WifiOff
    BlockKind.SETTINGS -> Icons.Filled.Settings
    BlockKind.GUARD_DISABLED -> Icons.Filled.Warning
}

/** Copies the diagnostics log to a shareable file and opens the share sheet. */
private fun exportDiagnostics(context: Context) {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val file = HaseenApp.instance.diagnostics.export(File(dir, "haseen-diagnostics.txt"))
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "سجل تشخيص حصين")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "مشاركة سجل التشخيص"))
}
