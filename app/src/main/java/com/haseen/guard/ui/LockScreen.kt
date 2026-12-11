package com.haseen.guard.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haseen.guard.adb.FortressSetup
import com.haseen.guard.monitor.DevOptionsGuard
import com.haseen.guard.monitor.GuardAccessibilityService
import com.haseen.guard.monitor.TamperGuard
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Castle
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.haseen.guard.HaseenApp
import com.haseen.guard.admin.Fortress
import com.haseen.guard.policy.formatDuration
import com.haseen.guard.policy.formatMinutes
import com.haseen.guard.web.PrivateDns

private val COOL_OFF_OPTIONS = listOf(24 * 60, 48 * 60, 72 * 60, 7 * 24 * 60, 14 * 24 * 60)
private val LOCKDOWN_DAYS = listOf(1, 3, 7, 14, 30, 90)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
fun LazyListScope.lockScreen(actions: PolicyActions) {
    item {
        if (guardState().committed) {
            LockStatusCard(actions, full = true)
        } else {
            SectionCard(
                "وضع الإعداد",
                "كل شيء قابل للتغيير الآن. بعد «ابدأ الحماية» تصبح الحماية دائمة: لا يمكن إيقافها ولا حذف التطبيق من داخله أبدًا.",
                icon = Icons.Filled.LockOpen,
            ) {}
        }
    }

    item { FortressCard(actions) }

    item {
        val state = guardState()
        val p = state.policy
        SectionCard(
            "مدة الانتظار للتصحيحات",
            "قبل السماح بكلمة أو موقع حُظر بالخطأ، تنتظر هذه المدة. الأطول أقوى، وتقصيرها يحتاج انتظارًا هو الآخر.",
            icon = Icons.Filled.Timer,
        ) {
            val editable = LocalSettingsEditable.current
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                COOL_OFF_OPTIONS.forEach { m ->
                    FilterChip(
                        selected = p.coolOffMinutes == m,
                        enabled = editable || m >= p.coolOffMinutes,
                        onClick = { actions.change { it.copy(coolOffMinutes = m) } },
                        label = { Text(formatMinutes(m)) },
                    )
                }
            }
        }
    }

    item { LockdownCard(actions) }
    item { PinCard(actions) }

    item {
        val p = guardState().policy
        SectionCard("الحماية من الإيقاف والحذف", icon = Icons.Filled.VerifiedUser) {
            Text(
                "يغلق حَصين فورًا أي شاشة يمكن أن توقفه: صفحته في إمكانية الوصول، معلومات التطبيق (فرض الإيقاف، إلغاء التثبيت، " +
                    "مسح البيانات)، قائمة مشرفي الجهاز، طلب إلغاء التثبيت، إعداد DNS الخاص، وقائمة الضغط المطوّل على أيقونته. " +
                    "ومحاولة إلغاء حماية الحذف تقفل الشاشة في الحال، فلا ينفع الضغط السريع.",
                style = MaterialTheme.typography.bodyMedium,
            )
            ToggleRow("الحماية من الإيقاف والحذف", "تُغلق أي شاشة في الإعدادات يمكن أن توقف حَصين أو تحذفه. لا يمكن إيقافها بعد بدء الحماية.", p.tamperProtection) { on ->
                actions.change { it.copy(tamperProtection = on) }
            }
        }
    }
}

/**
 * Fortress mode: Haseen as device owner. Set once from a computer; after protection starts it can't be
 * undone from the phone at all.
 */
@Composable
fun FortressCard(actions: PolicyActions) {
    val ctx = LocalContext.current
    val state = guardState()
    val active = Fortress.isActive(ctx)
    val repair = PrivateDns.hasSecureSettings(ctx)
    SectionCard(
        "وضع الحصن المنيع",
        "أقوى حماية ممكنة على أندرويد. بعد تفعيله وبدء الحماية: لا يمكن حذف حَصين ولا فرض إيقافه ولا مسح بياناته، " +
            "ويُقفل إعداد DNS الخاص فلا يمكن تغييره، ويُمنع الوضع الآمن وإعادة الضبط من الإعدادات وإضافة مستخدمين أو " +
            "وضع الضيف أو المساحة الخاصة، وتُمنع تطبيقات VPN ووضع المطوّر. ولا يوجد أي زر لإلغائه بعد بدء الحماية.",
        icon = Icons.Filled.Castle,
    ) {
        StatusLine(active, if (active) "وضع الحصن مفعّل" else "وضع الحصن غير مفعّل")
        if (Fortress.developerOptionsOn(ctx) && (active || state.committed)) {
            // Developer options are only needed during setup; left on, a computer can switch protection off over adb.
            StatusLine(false, "خيارات المطوّر مفعّلة، ويمكن بها إيقاف الحماية من كمبيوتر. أطفئها من الزر بالأسفل.")
            OutlinedButton(onClick = {
                (ctx as? MainActivity)?.openSetupScreen(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), TamperGuard.Grace.FULL)
            }) { Text("فتح خيارات المطوّر لإطفائها") }
        }
        StatusLine(repair, if (repair) "الإصلاح التلقائي مفعّل (يعيد تشغيل الحماية وDNS بنفسه)" else "الإصلاح التلقائي غير مفعّل")
        if (!active || !repair) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) WirelessFortressSetup()
            Text(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "أو من كمبيوتر" else "من كمبيوتر", style = MaterialTheme.typography.titleSmall)
            Hint(
                "مرة واحدة من كمبيوتر عليه adb، والهاتف موصول بكابل USB و«تصحيح USB» مفعّل: احذف الحسابات مؤقتًا " +
                    "(أندرويد يرفض التفعيل مع وجود حسابات)، ونفّذ الأمرين، ثم أعد إضافة حساباتك. " +
                    "وأسهل وقت للتفعيل: بعد إعادة ضبط المصنع وقبل إضافة أي حساب."
            )
            if (!active) CommandLine(Fortress.setupCommand(ctx)) { copy(ctx, it); actions.message("تم نسخ الأمر") }
            if (!repair) CommandLine(Fortress.grantCommand(ctx)) { copy(ctx, it); actions.message("تم نسخ الأمر") }
        }
        if (active) {
            Hint("بعد بدء الحماية تُمنع دائمًا تطبيقات VPN وخيارات المطوّر (adb وتصحيح الأخطاء اللاسلكي وShizuku). " +
                "أطفئ خيارات المطوّر بنفسك قبل «ابدأ الحماية» لو لم يطفئها حَصين، حتى لا تبقى مفعّلة وتزعج تطبيقات البنوك.")
            if (!state.committed) {
                TextButton(onClick = {
                    actions.message(if (Fortress.remove(ctx, state)) "أُلغي وضع الحصن" else "تعذّر الإلغاء")
                }) { Text("إلغاء وضع الحصن (متاح فقط قبل بدء الحماية)") }
            }
        }
        Hint(
            "تنبيه بصدق: الشيء الوحيد الذي لا يستطيع أي تطبيق منعه هو إعادة ضبط المصنع من قائمة الريكفري (أزرار التشغيل والصوت)، " +
                "وهي تمسح الهاتف بالكامل. هذا من تصميم أندرويد نفسه."
        )
    }
}

@Composable
fun CommandLine(command: String, onCopy: (String) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            SelectionContainer(Modifier.weight(1f).padding(12.dp)) {
                Text(command, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr))
            }
            IconButton(onClick = { onCopy(command) }) { Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun LockdownCard(actions: PolicyActions) {
    val state = guardState()
    val store = HaseenApp.instance.store
    var confirmDays by remember { mutableStateOf<Int?>(null) }
    SectionCard(
        "إغلاق تام",
        "يجمّد كل الإعدادات، حتى التصحيحات الصغيرة، حتى تنتهي المدة. يمكن تمديده ولا يمكن تقصيره.",
        icon = Icons.Filled.LockClock,
    ) {
        if (state.lockdownRemainingMs > 0) {
            Text("مُغلق لمدة ${formatDuration(state.lockdownRemainingMs)}", style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LOCKDOWN_DAYS.forEach { d ->
                FilterChip(selected = false, onClick = { confirmDays = d }, label = { Text(formatMinutes(d * 24 * 60)) })
            }
        }
    }
    confirmDays?.let { d ->
        AlertDialog(
            onDismissRequest = { confirmDays = null },
            icon = { Icon(Icons.Filled.LockClock, contentDescription = null) },
            title = { Text("إغلاق تام لمدة ${formatMinutes(d * 24 * 60)}؟") },
            text = { Text("لن تستطيع تغيير أي إعداد حتى ينتهي. زيادة الحماية تبقى متاحة.") },
            confirmButton = {
                TextButton(onClick = {
                    store.startLockdown(d * 24L * 60 * 60_000)
                    confirmDays = null
                    actions.message("بدأ الإغلاق التام")
                }) { Text("أغلق") }
            },
            dismissButton = { TextButton(onClick = { confirmDays = null }) { Text("إلغاء") } },
        )
    }
}

@Composable
private fun PinCard(actions: PolicyActions) {
    val state = guardState()
    val store = HaseenApp.instance.store
    SectionCard("رمز قفل التطبيق", "يطلب رمزًا قبل فتح حَصين، حتى لا يراه غيرك.", icon = Icons.Filled.Pin) {
        if (state.pinHash == null) {
            PasswordAction("رمز جديد", "حفظ", numeric = true) { pin ->
                if (pin.length < 4) actions.message("استخدم ٤ أرقام على الأقل")
                else { store.setPin(null, pin); actions.message("تم حفظ الرمز") }
            }
        } else {
            StatusLine(true, "الرمز مفعّل")
            PasswordAction("الرمز الحالي", "إزالة", numeric = true) { pin ->
                actions.message(if (store.setPin(pin, null)) "أُزيل الرمز" else "رمز خاطئ")
            }
        }
    }
}

/**
 * Fortress mode from the phone itself (Android 11+): Haseen pairs with its own Wireless debugging and runs the
 * setup commands. The guard reads the pairing code off the screen, so nothing has to be typed.
 */
@Composable
private fun WirelessFortressSetup() {
    val ctx = LocalContext.current
    val activity = ctx as? MainActivity
    val status by FortressSetup.status.collectAsStateWithLifecycle()
    val guardOn = GuardAccessibilityService.isRunning
    val devOptions = remember(status) {
        Settings.Global.getInt(ctx.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
    }
    val wifi = remember(status) { onWifi(ctx) }
    val oplus = Build.MANUFACTURER.lowercase().let { it.contains("oppo") || it.contains("realme") || it.contains("oneplus") }
    fun open(intent: Intent) = activity?.openSetupScreen(intent, TamperGuard.Grace.FULL)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("بدون كمبيوتر (من الهاتف نفسه)", style = MaterialTheme.typography.titleMedium)
            Hint("حتى لو لم تحذف الحسابات، هذه الخطوات تفعّل «الإصلاح التلقائي» من الهاتف بدون كمبيوتر: " +
                "به يقفل حَصين DNS ويطفئ خيارات المطوّر بنفسه.")
            if (guardState().committed) {
                Hint("الحماية شغالة، فحَصين يطفئ خيارات المطوّر بنفسه أول ما تتفعّل. اضغط «ابدأ» بالأسفل أولًا: " +
                    "يسمح بها ٣٠ دقيقة فقط للإعداد، ومرة واحدة في اليوم.")
            }
            StatusLine(guardOn, if (guardOn) "خدمة الحماية تعمل (مطلوبة لقراءة رمز الإقران)" else "شغّل خدمة الحماية أولًا")
            StatusLine(devOptions, "١. «خيارات المطوّر»: الإعدادات ← حول الهاتف ← الإصدار ← اضغط «رقم الإصدار» ٧ مرات")
            if (!devOptions) {
                OutlinedButton(onClick = { open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }) { Text("فتح «حول الهاتف»") }
            }
            if (oplus) {
                Hint("٢. في أوبو وريلمي ووان بلس: من «خيارات المطوّر» فعّل «تعطيل مراقبة الأذونات» (Disable permission monitoring).")
            }
            StatusLine(wifi, "٣. اتصل بأي شبكة Wi-Fi (لا يلزم إنترنت). تصحيح الأخطاء اللاسلكي يحتاجها.")
            Hint("٤. احذف كل الحسابات مؤقتًا (جوجل، OPPO/HeyTap، واتساب، تيليجرام…) وأوقف «استنساخ التطبيقات». " +
                "أندرويد يرفض وضع الحصن مع وجودها. لا تُحذف بياناتك، وترجعها بعد دقيقة.")
            OutlinedButton(onClick = { open(Intent(Settings.ACTION_SYNC_SETTINGS)) }) { Text("فتح الحسابات") }
            Text("٥. اضغط «ابدأ»، ثم في «خيارات المطوّر» فعّل «تصحيح الأخطاء اللاسلكي»، وادخل عليه واضغط " +
                "«إقران الجهاز باستخدام رمز الإقران». حَصين سيقرأ الرمز وحده ويكمل كل شيء.",
                style = MaterialTheme.typography.bodyMedium)
            Button(enabled = guardOn && status.phase !in BUSY, onClick = {
                if (DevOptionsGuard.openSetupWindow(ctx)) {
                    FortressSetup.start()
                    open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                } else {
                    android.widget.Toast.makeText(ctx, "بعد بدء الحماية تقدر تبدأ الإعداد مرة واحدة في اليوم. جرّب بكرة.", android.widget.Toast.LENGTH_LONG).show()
                }
            }) { Text(if (status.phase == FortressSetup.Phase.IDLE) "ابدأ" else "ابدأ من جديد") }

            if (status.phase != FortressSetup.Phase.IDLE) {
                HorizontalDivider()
                Text(status.message, style = MaterialTheme.typography.bodyMedium,
                    color = if (status.phase == FortressSetup.Phase.DONE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer)
                status.items.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                if (status.detail.isNotBlank() && status.phase != FortressSetup.Phase.DONE) {
                    Text(status.detail.take(400), style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (status.phase in RETRYABLE) {
                    FilledTonalButton(onClick = {
                        if (DevOptionsGuard.openSetupWindow(ctx)) FortressSetup.retry(ctx)
                        else android.widget.Toast.makeText(ctx, "انتهت مهلة الإعداد لليوم. جرّب بكرة.", android.widget.Toast.LENGTH_LONG).show()
                    }) { Text("حاول مرة أخرى") }
                }
            }
        }
    }
}

private val BUSY = setOf(FortressSetup.Phase.PAIRING, FortressSetup.Phase.CONNECTING, FortressSetup.Phase.RUNNING)
private val RETRYABLE = setOf(
    FortressSetup.Phase.NEEDS_ACCOUNTS_REMOVED, FortressSetup.Phase.NEEDS_USERS_REMOVED, FortressSetup.Phase.FAILED,
)

/** Connected to any Wi-Fi network, even one without internet (mobile data may still be the default). */
@Suppress("DEPRECATION")
private fun onWifi(context: android.content.Context): Boolean {
    val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
    return cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true }
}
