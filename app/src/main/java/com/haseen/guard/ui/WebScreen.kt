package com.haseen.guard.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.input.KeyboardType
import com.haseen.guard.HaseenApp
import com.haseen.guard.web.Domains

fun LazyListScope.webScreen(actions: PolicyActions, refresh: Int) {
    item { LockStatusCard(actions) }

    item {
        val p = guardState().policy
        SectionCard(
            "فحص شريط العنوان",
            "عناوين المتصفحات المدعومة تُقارَن بقائمة من %,d موقعًا إباحيًا، بالإضافة إلى قائمتك.".format(HaseenApp.instance.blocklist.domainCount),
            icon = Icons.Filled.Language,
        ) {
            ToggleRow("حجب المواقع المدرجة", "أي موقع من القائمة يُغلق فور فتحه.", p.urlFilter) { on -> actions.change { it.copy(urlFilter = on) } }
        }
    }

    item {
        val p = guardState().policy
        val status = rememberSetupStatus(refresh)
        SectionCard(
            "فلتر DNS العائلي",
            "«DNS الخاص» إعداد في أندرويد يجعل كل التطبيقات تمر على فلتر عائلي يحجب المواقع الإباحية، حتى خارج المتصفح. لا يحتاج تطبيق VPN.",
            icon = Icons.Filled.Dns,
        ) {
            ToggleRow(
                "إلزام DNS العائلي",
                "إذا أُوقف الفلتر أو غُيّر في إعدادات الهاتف، تُغلق المتصفحات حتى يعود.",
                p.requirePrivateDns,
            ) { on -> actions.change { it.copy(requirePrivateDns = on) } }
            PrivateDnsSetup(status, actions, showProviders = true)
            Hint("اختيار المزوّد هنا لا يغيّر إعداد الهاتف وحده. غيّره في الإعدادات أيضًا (أو فعّل الإصلاح التلقائي أو وضع الحصن).")
        }
    }

    item {
        val p = guardState().policy
        SectionCard("مواقع حظرتها بنفسك", "يحجب الموقع وكل نطاقاته الفرعية. الإضافة متاحة دائمًا، والحذف يحتاج انتظار التصحيح.", icon = Icons.Filled.Block) {
            EditableList(
                items = p.customBlockedDomains,
                placeholder = "example.com",
                normalize = Domains::normalize,
                onAdd = { d -> actions.change { it.copy(customBlockedDomains = it.customBlockedDomains + d) } },
                onRemove = { d -> actions.change { it.copy(customBlockedDomains = it.customBlockedDomains - d) } },
            )
        }
    }

    item {
        val p = guardState().policy
        SectionCard("مواقع مستثناة من فحص الكلمات", "لمواقع عادية حُظرت بسبب كلمة في عنوانها. لا تتجاوز أبدًا قائمة المواقع الإباحية ولا DNS العائلي. الإضافة تحتاج انتظار التصحيح.",
            icon = Icons.Filled.CheckCircleOutline) {
            EditableList(
                items = p.allowedDomains,
                placeholder = "example.com",
                addLoosens = true,
                normalize = Domains::normalize,
                onAdd = { d -> actions.change { it.copy(allowedDomains = it.allowedDomains + d) } },
                onRemove = { d -> actions.change { it.copy(allowedDomains = it.allowedDomains - d) } },
            )
        }
    }

    item {
        val p = guardState().policy
        SectionCard(
            "الكلمات المحظورة",
            "البحث والعناوين تُقسَّم إلى كلمات وتُقارَن كاملة، بالعربي والإنجليزي والفرانكو، مع أو بدون تشكيل، " +
                "ومع حروف مثل «و» و«بال» في أولها. الكلمة المحظورة داخل كلمة عادية أطول لا تُحظر.",
            icon = Icons.Filled.TextFields,
        ) {
            ToggleRow(
                "قائمة الكلمات المدمجة",
                "%,d كلمة وعبارة. القائمة لا تُعرض حتى لا تصبح هي نفسها مثيرًا.".format(HaseenApp.instance.keywords.bundledCount),
                p.builtInKeywords,
            ) { on -> actions.change { it.copy(builtInKeywords = on) } }
            ToggleRow(
                "فحص خانات البحث في التطبيقات الأخرى",
                "يفحص أيضًا البحث في تطبيقات مثل يوتيوب وتيك توك وX والمتجر. خانات الرسائل وكلمات السر لا تُفحص.",
                p.checkSearchBoxes,
            ) { on -> actions.change { it.copy(checkSearchBoxes = on) } }
            Text("كلماتك الخاصة", style = MaterialTheme.typography.titleSmall)
            EditableList(
                items = p.customKeywords,
                placeholder = "كلمة أو عبارة",
                keyboardType = KeyboardType.Text,
                normalize = { it.trim().lowercase().takeIf { w -> w.length >= 2 } },
                onAdd = { w -> actions.change { it.copy(customKeywords = it.customKeywords + w) } },
                onRemove = { w -> actions.change { it.copy(customKeywords = it.customKeywords - w) } },
            )
        }
    }

    item {
        val p = guardState().policy
        SectionCard(
            "كلمات مسموح بها",
            "إذا حُظرت كلمة عادية بالخطأ أضفها هنا بعد انتظار التصحيح. الكلمات الإباحية الأساسية لا يمكن السماح بها أبدًا.",
            icon = Icons.Filled.CheckCircleOutline,
        ) {
            EditableList(
                items = p.allowedWords,
                placeholder = "كلمة أو عبارة",
                keyboardType = KeyboardType.Text,
                addLoosens = true,
                normalize = { it.trim().lowercase().takeIf { w -> w.length >= 2 } },
                onAdd = { w -> actions.change { it.copy(allowedWords = it.allowedWords + w) } },
                onRemove = { w -> actions.change { it.copy(allowedWords = it.allowedWords - w) } },
            )
        }
    }
}
