package com.haseen.guard.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.haseen.guard.HaseenApp
import com.haseen.guard.recovery.Answers
import com.haseen.guard.recovery.Attempts
import com.haseen.guard.recovery.Duration
import com.haseen.guard.recovery.Frequency
import com.haseen.guard.recovery.GoalLibrary
import com.haseen.guard.recovery.GoalSection
import com.haseen.guard.recovery.Interview
import com.haseen.guard.recovery.LastSlip
import com.haseen.guard.recovery.LevelSettings
import com.haseen.guard.recovery.ProtectionLevel
import com.haseen.guard.recovery.Strictness

/*
 * Setup interview: a few private questions, then a suggested protection level, lockdown and goals.
 * Answers stay on the phone.
 */

private fun setAnswers(block: (Answers) -> Answers) =
    HaseenApp.instance.recovery.update { it.copy(answers = block(it.answers ?: Answers())) }

/**
 * Fills in goals, the planned lockdown and protection settings from the answers. Safe to run again after
 * answers change: anything picked by hand on the goal and level pages is kept. Setup mode only.
 */
fun applyInterview(actions: PolicyActions, installed: Set<String>) {
    val recovery = HaseenApp.instance.recovery
    val s = recovery.state.value
    val a = s.answers ?: Answers()
    val rec = Interview.recommend(a, installed)
    applyLevel(actions, Interview.bundle(s.setup.level ?: rec.level, a, installed).settings)
    recovery.update { Interview.recompute(it, rec) }
}

/**
 * Writes a level's settings into the policy. Unless [force]d, skips it when they match what was last written,
 * so fine-tuning on the protection page survives going back through the interview.
 */
private fun applyLevel(actions: PolicyActions, settings: LevelSettings, force: Boolean = false) {
    val recovery = HaseenApp.instance.recovery
    val previous = recovery.state.value.setup.applied
    if (!force && settings == previous) return
    actions.change { Interview.applyTo(it, settings, previous) }
    recovery.update { it.copy(setup = it.setup.copy(applied = settings)) }
}

/** Starts protection, then any lockdown chosen during setup. */
fun startProtection() {
    val app = HaseenApp.instance
    app.store.commit()
    val days = app.recovery.state.value.plannedLockdownDays
    if (days > 0) app.store.startLockdown(days * 24L * 60 * 60_000)
    app.recovery.update { it.copy(plannedLockdownDays = 0) }
}

/** One full-screen question: a large animated icon, the question, a hint, then big answer cards. */
@Composable
private fun Question(icon: ImageVector, question: String, hint: String?, content: @Composable ColumnScope.() -> Unit) {
    val pop = remember { Animatable(0.5f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            Modifier.size(84.dp).scale(pop.value).clip(CircleShape)
                .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.secondaryContainer))),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary) }
        Text(question, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

/** A large tappable answer that lights up when chosen. */
@Composable
private fun OptionCard(text: String, selected: Boolean, onClick: () -> Unit) {
    SelectableCard(selected, onClick) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            SelectedMark(selected)
        }
    }
}

/** The animated surface behind answer and level cards. */
@Composable
private fun SelectableCard(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) colors.primaryContainer else colors.surfaceContainerHigh, label = "option")
    val border by animateDpAsState(if (selected) 2.dp else 0.dp, label = "border")
    val scale by animateFloatAsState(if (selected) 1.02f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "scale")
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().scale(scale),
        shape = MaterialTheme.shapes.large,
        color = container,
        border = if (selected) BorderStroke(border, colors.primary) else null,
        content = content,
    )
}

@Composable
private fun SelectedMark(selected: Boolean) {
    AnimatedVisibility(selected, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
        Icon(Icons.Filled.CheckCircle, contentDescription = "محدد", tint = MaterialTheme.colorScheme.primary)
    }
}

/** Single choice: picking an answer moves on to the next question after a beat. */
@Composable
private fun <T> SingleChoice(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit, next: () -> Unit) {
    val scope = rememberCoroutineScope()
    options.forEach { o ->
        OptionCard(label(o), o == selected) {
            onSelect(o)
            scope.launch { delay(350); next() }
        }
    }
}

@Composable
private fun MultiChoice(options: List<String>, selected: Set<String>, onChange: (Set<String>) -> Unit) {
    options.forEach { o -> OptionCard(o, o in selected) { onChange(if (o in selected) selected - o else selected + o) } }
}

@Composable
fun DurationQuestion(next: () -> Unit) {
    val a = recoveryState().answers ?: Answers()
    Question(Icons.Filled.HourglassTop, "منذ متى وأنت تعاني من هذا؟",
        "سري: الإجابات لا تخرج من هاتفك أبدًا. تساعد حَصين على اقتراح ما يناسبك.") {
        SingleChoice(Duration.entries, a.duration, { it.label }, { v -> setAnswers { it.copy(duration = v) } }, next)
    }
}

@Composable
fun FrequencyQuestion(next: () -> Unit) {
    val a = recoveryState().answers ?: Answers()
    Question(Icons.Filled.CalendarMonth, "في الشهر الماضي، كم مرة؟", "الإجابة الصادقة تعطيك المساعدة المناسبة.") {
        SingleChoice(Frequency.entries, a.frequency, { it.label }, { v -> setAnswers { it.copy(frequency = v) } }, next)
    }
}

@Composable
fun AttemptsQuestion(next: () -> Unit) {
    val a = recoveryState().answers ?: Answers()
    Question(Icons.Filled.Replay, "كيف كانت محاولاتك السابقة؟", null) {
        SingleChoice(Attempts.entries, a.attempts, { it.label }, { v -> setAnswers { it.copy(attempts = v) } }, next)
    }
}

@Composable
fun LastSlipQuestion(next: () -> Unit) {
    val a = recoveryState().answers ?: Answers()
    Question(Icons.Filled.History, "متى كانت آخر مرة؟", "لا لوم هنا. فقط لنختار نقطة البداية. «إِنَّ اللَّهَ يُحِبُّ التَّوَّابِينَ»") {
        SingleChoice(LastSlip.entries, a.lastSlip, { it.label }, { v -> setAnswers { it.copy(lastSlip = v) } }, next)
    }
}

@Composable
fun HardTimesQuestion() {
    val a = recoveryState().answers ?: Answers()
    Question(Icons.Filled.Bedtime, "متى يكون الأمر أصعب؟", "اختر كل ما ينطبق.") {
        MultiChoice(Interview.HARD_TIMES, a.hardTimes) { v -> setAnswers { it.copy(hardTimes = v) } }
    }
}

@Composable
fun SourcesQuestion() {
    val a = recoveryState().answers ?: Answers()
    Question(Icons.Filled.Psychology, "من أين يبدأ الأمر عادة؟", "اختر كل ما ينطبق.") {
        MultiChoice(Interview.SOURCES, a.sources) { v -> setAnswers { it.copy(sources = v) } }
    }
}

@Composable
fun SupportQuestion() {
    val a = recoveryState().answers ?: Answers()
    // Older answers only said yes or no; show what that was read as until it's answered again.
    val shown = a.support.ifEmpty { a.supporters }
    Question(Icons.Filled.Groups, "من يعرف ويدعمك؟",
        "اختر كل ما ينطبق. «الْمُؤْمِنُ لِلْمُؤْمِنِ كَالْبُنْيَانِ يَشُدُّ بَعْضُهُ بَعْضًا»") {
        Interview.SUPPORT.forEach { o ->
            OptionCard(o, o in shown) {
                setAnswers { it.copy(support = Interview.toggleSupport(shown, o), legacyHasSupport = false) }
            }
        }
    }
}

@Composable
fun FaithQuestion() {
    val a = recoveryState().answers ?: Answers()
    Question(Icons.Filled.Favorite, "ما العبادات والعادات التي تريد بناءها؟",
        "«وَاسْتَعِينُوا بِالصَّبْرِ وَالصَّلَاةِ». هذه تحدد أهدافك اليومية.") {
        MultiChoice(Interview.FAITH, a.faith) { v -> setAnswers { it.copy(faith = v) } }
    }
}

@Composable
fun StrictnessQuestion(next: () -> Unit) {
    val a = recoveryState().answers ?: Answers()
    Question(Icons.Filled.Lock, "ما مدى الصرامة التي تريدها؟", "هذا أهم سؤال. يمكنك تغيير أي إعداد قبل البدء.") {
        SingleChoice(Strictness.entries, a.strictness, { it.label }, { v -> setAnswers { it.copy(strictness = v) } }, next)
    }
}

@Composable
fun PhoneQuestion() {
    val a = recoveryState().answers ?: Answers()
    Question(Icons.Filled.PhoneAndroid, "شيء عن طريقة استخدامك للهاتف؟",
        "حتى لا تعيقك الإعدادات المقترحة. اختر ما ينطبق، أو لا شيء.") {
        MultiChoice(Interview.PHONE, a.phone) { v -> setAnswers { it.copy(phone = v) } }
    }
}

@Composable
fun GoalsPage() {
    val store = HaseenApp.instance.recovery
    val state = recoveryState()
    val reasons = remember(state.answers) {
        Interview.suggestGoals(state.answers ?: Answers()).associate { it.goal.id to it.reason }
    }
    val checked = state.goals.map { it.id }.toSet()
    var newGoal by remember { mutableStateOf("") }
    PageHeader(Icons.Filled.TaskAlt, "أهدافك اليومية",
        "اخترنا بعضها حسب إجاباتك. علّم على ما تنجزه كل يوم في تبويب «اليوم». غيّر ما شئت أو أضف أهدافك. «أَحَبُّ الْأَعْمَالِ إِلَى اللَّهِ أَدْوَمُهَا وَإِنْ قَلَّ»") {
        Hint("اخترت ${checked.size}. القليل الدائم يكفي للبداية، ويمكنك الإضافة لاحقًا.")
        GoalSection.entries.forEach { section ->
            Eyebrow(section.label)
            GoalLibrary.all.filter { it.section == section }.forEach { e ->
                GoalRow(e.goal.title, reasons[e.goal.id], e.goal.id in checked) { on ->
                    store.update { Interview.checkGoal(it, e.goal, on) }
                }
            }
        }
        val own = state.goals.filter { !GoalLibrary.isBuiltIn(it.id) }
        Eyebrow("أهدافك الخاصة")
        own.forEach { g ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(g.title, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                IconButton(onClick = { store.update { it.removeGoal(g.id) } }) {
                    Icon(Icons.Filled.Delete, contentDescription = "حذف ${g.title}")
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(newGoal, { newGoal = it }, Modifier.weight(1f), singleLine = true,
                placeholder = { Text("أضف هدفك، مثل: الاتصال بأمي") })
            IconButton(onClick = {
                store.update { it.addGoal(newGoal, "goal-${System.currentTimeMillis()}") }
                newGoal = ""
            }) { Icon(Icons.Filled.Add, contentDescription = "إضافة هدف") }
        }
    }
}

@Composable
private fun GoalRow(title: String, reason: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (reason != null) Hint(reason)
        }
    }
}

private val LOCKDOWN_OPTIONS = listOf(0, 7, 14, 30, 90)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LevelPage(actions: PolicyActions, installed: Set<String>) {
    val store = HaseenApp.instance.recovery
    val state = recoveryState()
    val a = state.answers ?: Answers()
    val rec = remember(a, installed) { Interview.recommend(a, installed) }
    val chosen = state.setup.level ?: rec.level
    val notes = remember(chosen, a, installed) { Interview.bundle(chosen, a, installed).notes }
    PageHeader(Icons.Filled.Security, "مستوى حمايتك",
        "مقترح من إجاباتك. اختر ما تراه مناسبًا، ويمكنك ضبط كل إعداد في الخطوة التالية.") {
        ProtectionLevel.entries.forEach { level ->
            LevelCard(level, selected = level == chosen, suggested = level == rec.level, why = rec.why) {
                store.update { it.copy(setup = it.setup.copy(level = level, lockdownDays = null), plannedLockdownDays = level.lockdownDays) }
                applyLevel(actions, Interview.bundle(level, a, installed).settings, force = true)
            }
        }
        if (notes.isNotEmpty()) {
            Text("مضبوط على هاتفك", style = MaterialTheme.typography.titleSmall)
            notes.forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium) }
        }
        HorizontalDivider()
        Text("إغلاق تام", style = MaterialTheme.typography.titleSmall)
        Hint("الإغلاق التام يجمّد حتى التصحيحات الصغيرة لمدة محددة بعد بدء الحماية. يمكن تمديده ولا يمكن تقصيره.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LOCKDOWN_OPTIONS.forEach { d ->
                FilterChip(
                    selected = state.plannedLockdownDays == d,
                    onClick = { store.update { it.copy(setup = it.setup.copy(lockdownDays = d), plannedLockdownDays = d) } },
                    label = { Text((if (d == 0) "بدون" else com.haseen.guard.policy.formatMinutes(d * 24 * 60)) + if (d == chosen.lockdownDays) " · مقترح" else "") },
                )
            }
        }
    }
}

@Composable
private fun LevelCard(level: ProtectionLevel, selected: Boolean, suggested: Boolean, why: List<String>, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    SelectableCard(selected, onClick) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (suggested) {
                Text("مقترح لك", style = MaterialTheme.typography.labelMedium, color = colors.primary)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(level.label, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                SelectedMark(selected)
            }
            Text(level.description, style = MaterialTheme.typography.bodyMedium)
            Text(level.summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (suggested && why.isNotEmpty()) {
                Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    why.forEach { Text("•  $it", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
                }
            }
        }
    }
}
