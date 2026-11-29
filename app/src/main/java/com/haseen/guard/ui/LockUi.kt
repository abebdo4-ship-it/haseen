package com.haseen.guard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.haseen.guard.HaseenApp
import com.haseen.guard.policy.GuardState
import com.haseen.guard.policy.UnlockRequest
import com.haseen.guard.policy.formatCountdown
import com.haseen.guard.policy.formatDuration
import com.haseen.guard.policy.formatMinutes

/** False while protection is on and settings are locked. Controls use it to disable loosening. */
val LocalSettingsEditable = compositionLocalOf { true }

/** False once protection has started: core protections can never be weakened again. */
val LocalCriticalEditable = compositionLocalOf { true }

private enum class LockPhase { LOCKDOWN, LOCKED, WAITING, READY, OPEN }

private fun phaseOf(s: GuardState): LockPhase? {
    if (!s.committed) return null
    val u = s.unlock
    return when {
        s.lockdownRemainingMs > 0 -> LockPhase.LOCKDOWN
        u == null -> LockPhase.LOCKED
        u.isOpen -> LockPhase.OPEN
        u.isReady -> LockPhase.READY
        else -> LockPhase.WAITING
    }
}

/**
 * Shows that protection is permanent, and the small-fixes unlock. [full] adds the explanation (used in
 * Protection → Lock); the compact form sits in Protection → Overview.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LockStatusCard(actions: PolicyActions, full: Boolean = false) {
    val state = guardState()
    val store = HaseenApp.instance.store
    val phase = phaseOf(state) ?: return
    val u = state.unlock
    val coolOff = formatMinutes(state.policy.coolOffMinutes)
    val window = formatDuration(UnlockRequest.WINDOW_MS)

    val (icon: ImageVector, title: String, body: String) = when (phase) {
        LockPhase.LOCKDOWN -> Triple(Icons.Filled.LockClock, "إغلاق تام: باقي ${formatDuration(state.lockdownRemainingMs)}",
            "كل الإعدادات مجمّدة حتى ينتهي. يمكنك دائمًا زيادة الحماية.")
        LockPhase.LOCKED -> Triple(Icons.Filled.Lock, "الحماية دائمة",
            "الحماية الأساسية (DNS العائلي، فحص الصور، غض البصر، منع الحذف) لا يمكن إيقافها أو تخفيفها أبدًا. " +
                "يمكنك فقط عمل تصحيحات صغيرة لأخطاء الحظر (مثل السماح بكلمة عادية) بعد انتظار $coolOff، " +
                "ولمدة $window.")
        LockPhase.WAITING -> Triple(Icons.Filled.HourglassTop, "فتح التصحيحات بعد ${formatDuration(u!!.remainingWaitMs)}",
            "طلبك ينتظر مدة $coolOff. إذا زالت الرغبة، ألغِ الطلب. «وَالَّذِينَ جَاهَدُوا فِينَا لَنَهْدِيَنَّهُمْ سُبُلَنَا»")
        LockPhase.READY -> Triple(Icons.Filled.LockOpen, "التصحيحات جاهزة",
            "افتحها عندما تكون مستعدًا، وستكون متاحة لمدة $window. تنتهي صلاحيتها بعد ${formatDuration(u!!.readyRemainingMs)}.")
        LockPhase.OPEN -> Triple(Icons.Filled.LockOpen, "التصحيحات مفتوحة: باقي ${formatCountdown(u!!.windowRemainingMs)}",
            "يمكنك الآن السماح بكلمات أو مواقع عادية حُظرت بالخطأ. الحماية الأساسية تبقى كما هي.")
    }
    val open = phase == LockPhase.OPEN
    val container = if (open) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer
    val content = if (open) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onTertiaryContainer

    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBadge(icon, size = 40.dp, container = content.copy(alpha = 0.12f), tint = content)
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            if (full || phase != LockPhase.LOCKED) Text(body, style = MaterialTheme.typography.bodyMedium)

            if (phase == LockPhase.WAITING) {
                LinearProgressIndicator(
                    progress = { (u!!.elapsedMs.toFloat() / u.requiredMs.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = content,
                    trackColor = content.copy(alpha = 0.2f),
                )
            }
            if (phase == LockPhase.OPEN) {
                LinearProgressIndicator(
                    progress = { (u!!.windowRemainingMs.toFloat() / UnlockRequest.WINDOW_MS).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = content,
                    trackColor = content.copy(alpha = 0.2f),
                )
            }

            if (full || phase != LockPhase.LOCKED) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (phase) {
                        LockPhase.LOCKED -> OutlinedButton(onClick = {
                            if (store.requestUnlock()) actions.message("تم الطلب. سيكون جاهزًا بعد $coolOff.")
                        }) { Text("طلب تصحيح خطأ حظر", color = content) }
                        LockPhase.WAITING -> Button(onClick = { store.relock(); actions.message("أُلغي الطلب. أحسنت، بارك الله فيك.") }) {
                            Text("إلغاء الطلب")
                        }
                        LockPhase.READY -> {
                            Button(onClick = { store.openUnlock() }) { Text("فتح لمدة $window") }
                            TextButton(onClick = { store.relock() }) { Text("لا داعي", color = content) }
                        }
                        LockPhase.OPEN -> Button(onClick = { store.relock(); actions.message("تم القفل") }) { Text("اقفل الآن") }
                        LockPhase.LOCKDOWN -> Unit
                    }
                }
            }
        }
    }
}

/** Small lock glyph shown next to a control that's disabled because settings are locked. */
@Composable
fun LockedGlyph() {
    Icon(
        Icons.Filled.Lock,
        contentDescription = "مقفل",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(end = 8.dp).size(18.dp),
    )
}
