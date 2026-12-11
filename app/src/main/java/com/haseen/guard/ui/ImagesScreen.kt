package com.haseen.guard.ui

import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import com.haseen.guard.BuildConfig
import com.haseen.guard.policy.GazeLevel
import com.haseen.guard.policy.Sensitivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.RadioButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
fun LazyListScope.imagesScreen(actions: PolicyActions) {
    item { LockStatusCard(actions) }

    item {
        val p = guardState().policy
        val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        SectionCard(
            "كشف الصور العارية",
            "يفحص حَصين صورة مصغّرة من الشاشة على جهازك فقط (لا يُرسل شيء لأي مكان) بنموذج ذكاء اصطناعي يكشف العورات. " +
                "إذا ظهر عُري تُغطّى الشاشة ويُغلق التطبيق. الفحص أسرع أثناء التمرير وأبطأ والشاشة ثابتة، ولا تُفحص نفس الصورة مرتين، توفيرًا للبطارية." +
                if (BuildConfig.DEBUG) " نسخة تجريبية: الصور المكتشفة تُحفظ على الهاتف لتحسين الدقة." else "",
            icon = Icons.Filled.ImageSearch,
        ) {
            if (!supported) StatusLine(false, "يحتاج أندرويد 11 أو أحدث")
            ToggleRow("كشف الصور العارية", "يفحص ما يظهر على الشاشة داخل الهاتف نفسه، ويغلق الصفحة إذا ظهرت صورة عارية. لا يُرسَل شيء إلى الإنترنت.", p.imageScan && supported, enabled = supported) { on ->
                actions.change { it.copy(imageScan = on) }
            }
            Text("الحساسية", style = MaterialTheme.typography.titleSmall)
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
            Hint(
                when (p.sensitivity) {
                    Sensitivity.RELAXED -> "العورات الواضحة فقط. أقل إنذارات خاطئة."
                    Sensitivity.BALANCED -> "العورات المكشوفة والصدر والأرداف. مُوصى به."
                    Sensitivity.STRICT -> "يلتقط حتى العري غير المؤكد والملابس الداخلية. قد تحدث إنذارات خاطئة أحيانًا."
                }
            )
            ToggleRow(
                "فحص تطبيقات المراسلة أيضًا",
                "واتساب وتيليجرام ومكالمات الفيديو لا تُفحص افتراضيًا، لأن كاميرتك أثناء المكالمة قد تسبب إنذارات خاطئة.",
                p.scanMessagingApps,
            ) { on -> actions.change { it.copy(scanMessagingApps = on) } }
        }
    }

    item {
        val p = guardState().policy
        SectionCard(
            "غضّ البصر",
            "«قُلْ لِلْمُؤْمِنِينَ يَغُضُّوا مِنْ أَبْصَارِهِمْ». الصور المثيرة غير العارية تُغطّى في مكانها بمربع «غُضَّ بصرك» " +
                "دون إغلاق التطبيق، وعند التمرير يُعاد الفحص.",
            icon = Icons.Filled.VisibilityOff,
        ) {
            val editable = LocalCriticalEditable.current
            GazeLevel.entries.forEach { g ->
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = p.gaze == g, enabled = editable || g >= p.gaze, role = Role.RadioButton) {
                            actions.change { it.copy(gaze = g) }
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = p.gaze == g, onClick = null, enabled = editable || g >= p.gaze)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(gazeName(g), style = MaterialTheme.typography.bodyLarge)
                        Text(gazeHint(g), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Hint("الكشف بالذكاء الاصطناعي ليس مثاليًا: قد يفوته شيء أحيانًا أو يغطي صورة عادية.")
        }
    }

    item {
        val p = guardState().policy
        SectionCard(
            "تطبيقات بدون فحص صور",
            "للألعاب والخرائط توفيرًا للبطارية. اخترها قبل بدء الحماية فقط: بعدها لا يمكن إضافة تطبيق لهذه القائمة أبدًا.",
            icon = Icons.Filled.SportsEsports,
        ) {
            AppPicker(p.imageScanExemptApps, checkingLoosens = true, permanent = true) { pkg, on ->
                actions.change {
                    if (on) it.copy(imageScanExemptApps = it.imageScanExemptApps + pkg)
                    else it.copy(imageScanExemptApps = it.imageScanExemptApps - pkg)
                }
            }
        }
    }
}

fun sensitivityName(s: Sensitivity) = when (s) {
    Sensitivity.RELAXED -> "مخفّفة"
    Sensitivity.BALANCED -> "متوازنة"
    Sensitivity.STRICT -> "صارمة"
}

fun gazeName(g: GazeLevel) = when (g) {
    GazeLevel.OFF -> "متوقف"
    GazeLevel.MODEST -> "أساسي"
    GazeLevel.STRICT -> "مشدّد (مُوصى به)"
    GazeLevel.ALL_WOMEN -> "كل صور النساء"
}

fun gazeHint(g: GazeLevel) = when (g) {
    GazeLevel.OFF -> "يُغلق التطبيق عند العُري فقط."
    GazeLevel.MODEST -> "يغطي الملابس الداخلية وملابس البحر وما يقارب العُري."
    GazeLevel.STRICT -> "ويغطي أيضًا الملابس الكاشفة: البطن أو الإبط المكشوف أو الملابس الضيقة."
    GazeLevel.ALL_WOMEN -> "يغطي أي صورة لامرأة مهما كانت ملابسها. قد يغطي صور العائلة أيضًا."
}
