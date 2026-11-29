package com.haseen.guard.ui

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
            ToggleRow("الحماية من الإيقاف والحذف", "دائمة بعد بدء الحماية.", p.tamperProtection) { on ->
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
    val p = state.policy
    val active = Fortress.isActive(ctx)
    val repair = PrivateDns.hasSecureSettings(ctx)
    SectionCard(
        "وضع الحصن المنيع",
        "أقوى حماية ممكنة على أندرويد. بعد تفعيله وبدء الحماية: لا يمكن حذف حَصين ولا فرض إيقافه ولا مسح بياناته، " +
            "ويُقفل إعداد DNS الخاص فلا يمكن تغييره، ويُمنع الوضع الآمن وإعادة الضبط من الإعدادات وإضافة مستخدمين أو " +
            "وضع الضيف أو المساحة الخاصة، ويمكن منع تطبيقات VPN ووضع المطوّر. ولا يوجد أي زر لإلغائه بعد بدء الحماية.",
        icon = Icons.Filled.Castle,
    ) {
        StatusLine(active, if (active) "وضع الحصن مفعّل" else "وضع الحصن غير مفعّل")
        StatusLine(repair, if (repair) "الإصلاح التلقائي مفعّل (يعيد تشغيل الحماية وDNS بنفسه)" else "الإصلاح التلقائي غير مفعّل")
        if (!active || !repair) {
            Hint(
                "يُفعَّل مرة واحدة من كمبيوتر عليه adb، والهاتف موصول بكابل USB وخيار «تصحيح USB» مفعّل:\n" +
                    "١. احذف كل الحسابات من الهاتف مؤقتًا (الإعدادات ← الحسابات: Google وSamsung وواتساب…)، " +
                    "واحذف المجلد الآمن أو التطبيقات المزدوجة إن وُجدت. أندرويد يرفض التفعيل مع وجود حسابات.\n" +
                    "٢. نفّذ الأمرين التاليين على الكمبيوتر.\n" +
                    "٣. أعد إضافة حساباتك، ثم ارجع هنا."
            )
            if (!active) CommandLine(Fortress.setupCommand(ctx)) { copy(ctx, it); actions.message("تم نسخ الأمر") }
            if (!repair) CommandLine(Fortress.grantCommand(ctx)) { copy(ctx, it); actions.message("تم نسخ الأمر") }
        }
        if (active) {
            ToggleRow("منع تطبيقات VPN", "الـVPN يمكنه تجاوز DNS العائلي. أوقفه فقط إن كنت تحتاج VPN للعمل.", p.fortressBlockVpn) { on ->
                actions.change { it.copy(fortressBlockVpn = on) }
            }
            ToggleRow("منع وضع المطوّر (adb)", "يمنع إزالة الحماية من كمبيوتر.", p.fortressBlockDebugging) { on ->
                actions.change { it.copy(fortressBlockDebugging = on) }
            }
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
