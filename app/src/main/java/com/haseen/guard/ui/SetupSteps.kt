package com.haseen.guard.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.haseen.guard.admin.GuardAdminReceiver
import com.haseen.guard.monitor.GuardAccessibilityService
import com.haseen.guard.monitor.GuardHealth
import com.haseen.guard.monitor.TamperGuard
import com.haseen.guard.policy.PrivateDnsProviders
import com.haseen.guard.web.PrivateDns

/** Live status of everything setup needs. Cheap enough to rebuild every second. */
class SetupStatus(context: Context) {
    val guard = GuardAccessibilityService.health(context)
    /** Switched on and actually running; on but stalled ("malfunctioning") doesn't count. */
    val accessibility = guard == GuardHealth.ON
    val dns = PrivateDns.status(context)
    val canEnforceDns = PrivateDns.canEnforce(context)
    val admin = GuardAdminReceiver.isActive(context)
    val battery = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    val imageSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    /** Android 13+ blocks Accessibility for apps installed from a file until "Allow restricted settings" is tapped. */
    val restricted = RestrictedSettings.isRestricted(context)
}

/**
 * Android 13+ "restricted settings": an app installed from an APK file can't have its Accessibility service
 * switched on until the person allows it from App info. Android does this to every app installed from a file;
 * no app can skip it by itself, but it can tell whether it applies and walk the person through it.
 */
object RestrictedSettings {
    private const val OP = "android:access_restricted_settings"

    fun isRestricted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val ops = context.getSystemService(android.app.AppOpsManager::class.java) ?: return false
        return runCatching {
            ops.unsafeCheckOpNoThrow(OP, android.os.Process.myUid(), context.packageName) == android.app.AppOpsManager.MODE_ERRORED
        }.getOrDefault(false)
    }

    /** Haseen's own page in Accessibility (Android 13+), falling back to the Accessibility list. */
    fun serviceDetails(context: Context): Intent {
        val component = android.content.ComponentName(context, GuardAccessibilityService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val details = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra(Intent.EXTRA_COMPONENT_NAME, component.flattenToString())
            if (details.resolveActivity(context.packageManager) != null) return details
        }
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    }
}

@Composable
fun rememberSetupStatus(refresh: Int): SetupStatus {
    val ctx = LocalContext.current
    return remember(refresh) { SetupStatus(ctx) }
}

@Composable
private fun activity() = LocalContext.current as MainActivity

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccessibilitySetup(status: SetupStatus) {
    val ctx = LocalContext.current
    val activity = activity()
    val xiaomi = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)
    StatusLine(status.accessibility, when (status.guard) {
        GuardHealth.ON -> "خدمة الحماية تعمل"
        GuardHealth.STALLED -> "خدمة الحماية مفعّلة لكنها متوقفة"
        GuardHealth.OFF -> "خدمة الحماية متوقفة"
    })
    if (status.accessibility) return
    val appInfo = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
    if (status.restricted) {
        // Installed from a file: Android blocks the switch. «مُثبِّت حَصين» (part of Haseen, haseen-installer.apk)
        // reinstalls it the way app stores do, which Android doesn't restrict. Some phones (ColorOS) also hide the
        // App info menu that would allow it by hand, so the installer is the main way.
        StatusLine(false, "أندرويد يقيّد حَصين لأنه مثبّت من ملف، فيمنع تشغيل الحماية")
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("الحل: «مُثبِّت حَصين»", style = MaterialTheme.typography.titleMedium)
                Text("ملف haseen-installer.apk هو جزء من حَصين، وليس تطبيقًا آخر. ثبّته وافتحه، وهو يتولى الباقي: " +
                    "يحذف هذه النسخة، ويعيد تثبيت حَصين بالطريقة الرسمية للمتاجر، فيزول القيد ويعمل مفتاح الحماية مباشرة. " +
                    "لا يحتاج كمبيوتر ولا يُضعف أي حماية. بعدها احذف المُثبِّت.",
                    style = MaterialTheme.typography.bodyMedium)
                Text("حمّله من صفحة حَصين على GitHub (زر «تحميل المُثبِّت»).", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                Text("أو يدويًا إن ظهرت عندك النقاط الثلاث: حاول تشغيل حَصين حتى تظهر رسالة «Restricted setting»، ثم " +
                    "معلومات التطبيق ← ⋮ ← «السماح بالإعدادات المقيّدة». بعض الهواتف (مثل أوبو وريلمي ووان بلس) تخفي هذا الخيار.",
                    style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { activity.openSetupScreen(RestrictedSettings.serviceDetails(ctx), TamperGuard.Grace.FULL) }) {
                        Text("جرّب التشغيل")
                    }
                    OutlinedButton(onClick = { activity.openSetupScreen(appInfo, TamperGuard.Grace.FULL) }) {
                        Text("معلومات التطبيق")
                    }
                }
            }
        }
        return
    }
    if (status.guard == GuardHealth.STALLED) {
        Hint("أوقفها أندرويد ولم يُعد تشغيلها، وقد تظهر رسالة «هذه الخدمة لا تعمل بشكل صحيح». " +
            "افتح إمكانية الوصول، واضغط حَصين، ثم أوقفها وشغّلها من جديد.")
    } else {
        Hint("افتح «إمكانية الوصول»، وابحث عن حَصين (غالبًا تحت «التطبيقات المُنزّلة» أو «الخدمات المثبتة»)، وفعّله.")
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { activity.openSetupScreen(RestrictedSettings.serviceDetails(ctx), TamperGuard.Grace.FULL) }) {
            Text("فتح إمكانية الوصول")
        }
        if (xiaomi) {
            OutlinedButton(onClick = { activity.openSetupScreen(appInfo, TamperGuard.Grace.FULL) }) { Text("معلومات التطبيق") }
        }
    }
    if (xiaomi) {
        TipCard(
            "هاتف شاومي أو ريدمي أو بوكو؟",
            "واجهة MIUI وHyperOS توقف التطبيقات في الخلفية. من «معلومات التطبيق» فعّل «التشغيل التلقائي» واجعل " +
                "توفير البطارية «بلا قيود»، ثم أوقف حَصين وشغّله في إمكانية الوصول.",
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrivateDnsSetup(status: SetupStatus, actions: PolicyActions, showProviders: Boolean) {
    val ctx = LocalContext.current
    val activity = activity()
    val p = guardState().policy

    if (showProviders) {
        Column {
            PrivateDnsProviders.all.forEach { (host, description) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(selected = p.privateDnsHost == host, role = Role.RadioButton) {
                            actions.change { it.copy(privateDnsHost = host) }
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = p.privateDnsHost == host, onClick = null)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(description.substringBefore(":"), style = MaterialTheme.typography.bodyLarge)
                        Text(description.substringAfter(": ", ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Hint("لا يوجد خيار «DNS مخصص» عن قصد، حتى لا يمكن وضع DNS عادي في لحظة ضعف.")
        }
    }

    StatusLine(
        status.dns.filtering,
        when {
            !status.dns.online -> "غير متصل: لا يمكن الفحص الآن"
            status.dns.filtering -> "الفلترة تعمل عبر ${status.dns.host}"
            status.dns.active -> "DNS الخاص هو ${status.dns.host} وهو ليس فلترًا عائليًا"
            else -> "DNS الخاص متوقف أو على الوضع التلقائي"
        },
    )
    if (status.dns.filtering) return

    Hint("الإعدادات ← الشبكة والإنترنت (أو الاتصالات ← المزيد) ← DNS الخاص ← «اسم مضيف مزوّد DNS الخاص»، ثم الصق:")
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                p.privateDnsHost,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
            )
            androidx.compose.material3.IconButton(onClick = { copy(ctx, p.privateDnsHost); actions.message("تم النسخ") }) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { activity.openSetupScreen(Intent(Settings.ACTION_WIRELESS_SETTINGS), TamperGuard.Grace.PRIVATE_DNS) }) {
            Text("فتح إعدادات الشبكة")
        }
        if (status.canEnforceDns) {
            FilledTonalButton(onClick = { PrivateDns.enforce(ctx, p.privateDnsHost) }) { Text("تطبيق تلقائي") }
        }
    }
    TipCard(
        "تستخدم VPN؟",
        "بعض تطبيقات VPN ترسل DNS عبر خوادمها فتتجاوز الفلتر، فيتوقف المتصفح حتى يُصلَح. اجعل DNS داخل تطبيق الـVPN " +
            "فلترًا عائليًا (Cloudflare ‏1.1.1.3 أو CleanBrowsing ‏185.228.168.168) أو أوقف الـVPN.",
    )
}

@Composable
fun AutoRepairSetup(status: SetupStatus, actions: PolicyActions) {
    val ctx = LocalContext.current
    StatusLine(status.canEnforceDns, if (status.canEnforceDns) "الإصلاح التلقائي مفعّل" else "الإصلاح التلقائي غير مفعّل (اختياري)")
    if (status.canEnforceDns) return
    Hint("من كمبيوتر مع تفعيل «تصحيح USB»، نفّذ هذا الأمر مرة واحدة. بعدها يعيد حَصين تشغيل DNS العائلي وخدمة الحماية بنفسه لو أوقفهما أحد.")
    val cmd = "adb shell pm grant ${ctx.packageName} android.permission.WRITE_SECURE_SETTINGS"
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium) {
        SelectionContainer {
            Text(cmd, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr), fontFamily = FontFamily.Monospace)
        }
    }
    OutlinedButton(onClick = { copy(ctx, cmd); actions.message("تم نسخ الأمر") }) { Text("نسخ الأمر") }
}

@Composable
fun AdminSetup(status: SetupStatus) {
    val ctx = LocalContext.current
    val activity = activity()
    StatusLine(status.admin, if (status.admin) "حماية الحذف مفعّلة" else "حماية الحذف غير مفعّلة")
    if (!status.admin) {
        Button(onClick = { activity.openSetupScreen(GuardAdminReceiver.activationIntent(ctx), TamperGuard.Grace.DEVICE_ADMIN) }) {
            Text("تفعيل")
        }
    }
}

@Composable
fun BatterySetup(status: SetupStatus, committed: Boolean) {
    val ctx = LocalContext.current
    val activity = activity()
    StatusLine(status.battery, if (status.battery) "تحسين البطارية متوقف لحَصين" else "تحسين البطارية قد يوقف الحماية")
    if (!status.battery) {
        Button(onClick = {
            activity.openSetupScreen(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")),
                TamperGuard.Grace.BATTERY,
            )
        }) { Text("السماح") }
    }
    if (!committed) {
        Hint("في هواتف سامسونج وشاومي وأوبو وإنفينكس وغيرها، اجعل استخدام البطارية لحَصين «غير مقيّد» من معلومات التطبيق.")
        OutlinedButton(onClick = {
            activity.openSetupScreen(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")),
                TamperGuard.Grace.FULL,
            )
        }) { Text("فتح معلومات التطبيق") }
    }
}

@Composable
fun TipCard(title: String, body: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    }
}

fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("حصين", text))
}
