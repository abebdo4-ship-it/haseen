package com.haseen.guard.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AppBlocking
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.haseen.guard.monitor.BrowserRegistry
import com.haseen.guard.monitor.EssentialApps
import com.haseen.guard.monitor.IgnoredApps

fun LazyListScope.appsScreen(actions: PolicyActions) {
    item { LockStatusCard(actions) }

    item {
        val p = guardState().policy
        SectionCard("المتصفحات", icon = Icons.Filled.Public) {
            ToggleRow(
                "حظر المتصفحات غير المدعومة",
                "المتصفحات التي لا يستطيع حَصين قراءة عنوانها تُغلق. المدعومة: Chrome وFirefox وSamsung Internet وEdge وBrave وOpera وVivaldi وDuckDuckGo وMi Browser.",
                p.blockUnsupportedBrowsers,
            ) { on -> actions.change { it.copy(blockUnsupportedBrowsers = on) } }
            ToggleRow(
                "حظر التصفح الخفي",
                "علامات التبويب الخفية تمنع فحص الشاشة، لذلك تُغلق (أندرويد 11 فأحدث).",
                p.blockPrivateBrowsing,
            ) { on -> actions.change { it.copy(blockPrivateBrowsing = on) } }
            InstalledBrowsers(p.blockUnsupportedBrowsers)
        }
    }

    item {
        val ctx = LocalContext.current
        val never = remember { IgnoredApps.neverIgnorable(BrowserRegistry(ctx).installedBrowsers()) }
        val p = guardState().policy
        SectionCard(
            "تطبيقات لا يفحصها حَصين",
            "حَصين لا يفحص داخل التطبيقات المختارة إطلاقًا. اختر هنا قبل بدء الحماية فقط، فبعدها لا يمكن إضافة تطبيقات " +
                "لهذه القائمة أبدًا. المتصفحات والإعدادات تُفحص دائمًا، وDNS العائلي يعمل في كل مكان.",
            icon = Icons.Filled.DoNotDisturbOn,
        ) {
            AppPicker(p.ignoredApps, checkingLoosens = true, protectedPkgs = never, protectedLabel = "يُفحص دائمًا", permanent = true) { pkg, on ->
                actions.change { if (on) it.copy(ignoredApps = it.ignoredApps + pkg) else it.copy(ignoredApps = it.ignoredApps - pkg) }
            }
        }
    }

    item {
        val ctx = LocalContext.current
        val essential = remember { EssentialApps.protectedSet(ctx) }
        val p = guardState().policy
        SectionCard("تطبيقات محظورة", "التطبيقات المختارة تُغلق فور فتحها. الحظر متاح دائمًا، وإلغاؤه يحتاج انتظار التصحيح.",
            icon = Icons.Filled.AppBlocking) {
            AppPicker(p.blockedApps, protectedPkgs = essential + p.neverBlockApps) { pkg, on ->
                actions.change { if (on) it.copy(blockedApps = it.blockedApps + pkg) else it.copy(blockedApps = it.blockedApps - pkg) }
            }
        }
    }

    item {
        val ctx = LocalContext.current
        val essential = remember { EssentialApps.protectedSet(ctx) }
        val p = guardState().policy
        SectionCard(
            "لا تُحظر أبدًا",
            "تطبيقات لا يمكن حظرها حتى لا تُحرم منها: البنوك والمحافظ وكلمات السر والخرائط. الهاتف والرسائل والإعدادات " +
                "والشاشة الرئيسية ولوحة المفاتيح محمية دائمًا.",
            icon = Icons.Filled.VerifiedUser,
        ) {
            AppPicker(p.neverBlockApps, checkingLoosens = true, protectedPkgs = essential) { pkg, on ->
                actions.change {
                    if (on) it.copy(neverBlockApps = it.neverBlockApps + pkg)
                    else it.copy(neverBlockApps = it.neverBlockApps - pkg)
                }
            }
        }
    }

    item {
        val p = guardState().policy
        SectionCard(
            "تطبيقات مسموح لها بإخفاء الشاشة",
            "البنوك والمحافظ (إنستاباي، فودافون كاش، فوري…) وأي تطبيق مثبّت من المتجر مسموح لها تلقائيًا. " +
                "يُحظر فقط تطبيق مجهول مثبّت من ملف ويُخفي شاشته. إن حُظر تطبيق موثوق بالخطأ أضفه هنا.",
            icon = Icons.Filled.VerifiedUser,
        ) {
            AppPicker(p.secureScreenAllowedApps, checkingLoosens = true) { pkg, on ->
                actions.change {
                    if (on) it.copy(secureScreenAllowedApps = it.secureScreenAllowedApps + pkg)
                    else it.copy(secureScreenAllowedApps = it.secureScreenAllowedApps - pkg)
                }
            }
        }
    }
}

@Composable
private fun InstalledBrowsers(blockUnsupported: Boolean) {
    val ctx = LocalContext.current
    val registry = remember { BrowserRegistry(ctx) }
    val apps = rememberInstalledApps()
    val browsers = registry.installedBrowsers()
    if (browsers.isEmpty()) return
    Text("المتصفحات المثبتة", style = MaterialTheme.typography.titleSmall)
    browsers.sortedBy { pkg -> apps.firstOrNull { it.pkg == pkg }?.label ?: pkg }.forEach { pkg ->
        val name = apps.firstOrNull { it.pkg == pkg }?.label ?: pkg
        val supported = registry.isSupported(pkg)
        StatusLine(
            supported || !blockUnsupported,
            name + when {
                supported -> " (مراقَب)"
                blockUnsupported -> " (سيُحظر)"
                else -> " (غير مراقَب)"
            },
        )
    }
}
