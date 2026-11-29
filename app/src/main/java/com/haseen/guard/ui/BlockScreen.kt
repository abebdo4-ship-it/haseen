package com.haseen.guard.ui

import com.haseen.guard.recovery.Scriptures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.haseen.guard.data.BlockKind
import kotlinx.coroutines.delay

private const val FALLBACK = "«وَمَنْ يَتَّقِ اللَّهَ يَجْعَلْ لَهُ مَخْرَجًا». الرغبة موجة، وستمرّ."

/** Full-screen cover shown by the guard service when something is blocked. */
@Composable
fun BlockScreen(
    kind: BlockKind,
    detail: String,
    streakDays: Long,
    onOpenApp: (() -> Unit)?,
    onOpenScripture: (String) -> Unit,
    onClose: () -> Unit,
) {
    var remaining by remember { mutableIntStateOf(if (kind == BlockKind.SETTINGS) 2 else 5) }
    LaunchedEffect(Unit) {
        while (remaining > 0) {
            delay(1_000)
            remaining--
        }
    }
    val passage = remember { Scriptures.forStruggle() }
    val (title, body) = blockCopy(kind, detail)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 32.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconBadge(kindIcon(kind), size = 96.dp)
            Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (streakDays > 0) {
                AssistChip(
                    onClick = {},
                    label = { Text("${com.haseen.guard.policy.arabicCount(streakDays, "يوم واحد", "يومان", "أيام", "يومًا")} من الثبات، واصل") },
                    leadingIcon = { Icon(Icons.Filled.LocalFireDepartment, contentDescription = null) },
                )
            }
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp).fillMaxWidth()) {
                    if (passage != null) PassageView(passage, onOpenScripture)
                    else Text(FALLBACK, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (onOpenApp != null) {
                FilledTonalButton(onClick = onOpenApp, modifier = Modifier.fillMaxWidth()) { Text("فتح حَصين") }
            }
            Button(onClick = onClose, enabled = remaining == 0, modifier = Modifier.fillMaxWidth()) {
                Text(if (remaining > 0) "خذ نفسًا واستعذ بالله… $remaining" else "إغلاق")
            }
        }
    }
}

private fun blockCopy(kind: BlockKind, detail: String): Pair<String, String> = when (kind) {
    BlockKind.WEBSITE -> "تم حجب الموقع" to "$detail محجوب."
    BlockKind.SEARCH -> "تم حجب البحث" to "البحث فيه كلمة محظورة، فمُسح."
    BlockKind.APP -> "تطبيق محظور" to "$detail محظور."
    BlockKind.IMAGE -> "تمت تغطية الشاشة" to "ظهرت صورة لا تحل في $detail."
    BlockKind.GAZE -> "غُضَّ بصرك" to "غُطّيت صورة غير لائقة."
    BlockKind.PRIVATE_BROWSING -> "الشاشات المخفية محظورة" to "التصفح الخفي والشاشات التي تمنع الفحص لا يمكن التحقق منها. استخدم تبويبًا عاديًا."
    BlockKind.BROWSER -> "استخدم متصفحًا مدعومًا" to
        "$detail لا يمكن مراقبته. استخدم Chrome أو Firefox أو Samsung Internet أو Edge أو Brave أو Opera أو Vivaldi أو DuckDuckGo."
    BlockKind.DNS_OFF -> "فلتر المواقع متوقف" to
        "DNS الخاص ليس على فلتر عائلي، لذلك أُوقفت المتصفحات. افتح حَصين لإصلاحه."
    BlockKind.SETTINGS -> "إعداد محمي" to
        "هذه الشاشة يمكن أن توقف حمايتك، والحماية دائمة. «إِنَّ الَّذِينَ اتَّقَوْا إِذَا مَسَّهُمْ طَائِفٌ مِنَ الشَّيْطَانِ تَذَكَّرُوا»"
    BlockKind.GUARD_DISABLED -> "توقفت خدمة الحماية" to
        "أُوقفت خدمة الحماية وسُجّل ذلك. أعد تشغيلها من حَصين."
}
