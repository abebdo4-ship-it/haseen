package com.haseen.guard.recovery

import com.haseen.guard.policy.Policy
import com.haseen.guard.policy.Sensitivity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class Duration(val label: String) {
    RECENT("أقل من سنة"), FEW_YEARS("من سنة إلى ٣ سنوات"), YEARS("من ٣ إلى ١٠ سنوات"), DECADE("أكثر من ١٠ سنوات")
}

enum class Frequency(val label: String) {
    RARELY("أقل من مرة أسبوعيًا"), WEEKLY("مرة أسبوعيًا تقريبًا"), OFTEN("عدة مرات أسبوعيًا"), DAILY("يوميًا أو أكثر")
}

enum class Attempts(val label: String) {
    FIRST("هذه أول محاولة جادة لي"), QUICK_SLIPS("حاولت، لكني أنتكس خلال أيام"),
    LONG_THEN_RELAPSE("ثبتُّ فترات طويلة ثم انتكست"),
}

enum class LastSlip(val label: String) {
    DAYS("خلال يوم أو يومين"), WEEK("خلال الأسبوع الماضي"), MONTH("خلال الشهر الماضي"),
    LONGER("منذ أكثر من شهر"), PRIVATE("أفضّل ألا أقول");

    val isRecent get() = this == DAYS || this == WEEK
}

enum class Strictness(val label: String) {
    GENTLE("خفيفة: احجب الأسوأ ولا تضيّق عليّ"),
    FIRM("حازمة: حماية قوية"),
    STRICT("صارمة: صعّب الالتفاف عليها"),
    MAXIMUM("أقصى إغلاق ممكن"),
}

/** Setup interview answers. Kept on the phone only. Unanswered questions are null. */
@Serializable
data class Answers(
    val duration: Duration = Duration.RECENT,
    val frequency: Frequency = Frequency.WEEKLY,
    val attempts: Attempts = Attempts.FIRST,
    val lastSlip: LastSlip? = null,
    /** From [Interview.HARD_TIMES]. */
    val hardTimes: Set<String> = emptySet(),
    /** From [Interview.SOURCES]. */
    val sources: Set<String> = emptySet(),
    /** Who knows and supports them, from [Interview.SUPPORT]. */
    val support: Set<String> = emptySet(),
    /** The old yes/no support question. Read only to migrate; cleared once [support] is answered. */
    @SerialName("hasSupport") val legacyHasSupport: Boolean = false,
    /** From [Interview.FAITH]. */
    val faith: Set<String> = setOf(Interview.PRAYER, Interview.SCRIPTURES),
    val strictness: Strictness? = null,
    /** From [Interview.PHONE]. */
    val phone: Set<String> = emptySet(),
) {
    /** The people who know, minus "No one yet". An old "yes, I have someone" counts as family or a friend. */
    val supporters: Set<String>
        get() = when {
            support.isNotEmpty() -> support - Interview.NO_ONE
            legacyHasSupport -> setOf(Interview.FAMILY)
            else -> emptySet()
        }
}

/** How a level treats social apps. */
enum class SocialBlock { NONE, NAMED, ALL }

/** A bundle of protection settings, from lightest to most locked down. Core checks stay on at every level. */
@Serializable
enum class ProtectionLevel(
    val label: String,
    val description: String,
    val sensitivity: Sensitivity,
    val coolOffDays: Int,
    val lockdownDays: Int,
    val social: SocialBlock,
    val blockUnsupportedBrowsers: Boolean,
    val checkSearchBoxes: Boolean,
    val scanMessagingApps: Boolean,
) {
    LIGHT("خفيفة", "تحجب الأسوأ ولا تضيّق عليك.",
        Sensitivity.RELAXED, 1, 0, SocialBlock.NONE, false, false, false),
    STANDARD("قياسية", "حماية قوية وغض بصر مشدّد.",
        Sensitivity.BALANCED, 2, 7, SocialBlock.NAMED, true, true, false),
    STRICT("صارمة", "يصعب الالتفاف عليها، مع إغلاق تام أسبوعين.",
        Sensitivity.BALANCED, 3, 14, SocialBlock.NAMED, true, true, false),
    MAXIMUM("قصوى", "كل شيء مفعّل، وانتظار طويل، وحظر تطبيقات التواصل.",
        Sensitivity.STRICT, 7, 30, SocialBlock.ALL, true, true, true);

    /** Plain summary, like "الصور: متوازنة · التصحيحات بعد 3 أيام · إغلاق تام 14 يومًا". */
    val summary: String
        get() = "الصور: ${sensitivityLabel(sensitivity)} · التصحيحات بعد ${com.haseen.guard.policy.formatMinutes(coolOffDays * 24 * 60)} · " +
            if (lockdownDays == 0) "بدون إغلاق تام" else "إغلاق تام ${com.haseen.guard.policy.formatMinutes(lockdownDays * 24 * 60)}"

    fun step(by: Int) = entries[(ordinal + by).coerceIn(0, entries.lastIndex)]
}

/** The settings a level writes into the policy, after phone-habit adjustments. */
@Serializable
data class LevelSettings(
    val sensitivity: Sensitivity,
    val coolOffMinutes: Int,
    val blockUnsupportedBrowsers: Boolean,
    val blockPrivateBrowsing: Boolean,
    val checkSearchBoxes: Boolean,
    val requirePrivateDns: Boolean,
    val tamperProtection: Boolean,
    val scanMessagingApps: Boolean,
    /** Installed social apps to add to the block list. */
    val blockApps: Set<String>,
)

/** A level's settings for this person, with a note for each answer that changed something. */
data class Bundle(val level: ProtectionLevel, val settings: LevelSettings, val notes: List<String>)

data class SuggestedGoal(val goal: Goal, val reason: String)

data class Recommendation(
    val level: ProtectionLevel,
    /** Points from everything but strictness; see [Interview.recommend]. */
    val points: Int,
    /** Why this level, naming the answers behind it. */
    val why: List<String>,
    val bundle: Bundle,
    /** Goals to pre-check, in library order. */
    val goals: List<SuggestedGoal>,
) {
    val lockdownDays get() = level.lockdownDays
}

/** What the user picked by hand during setup, so recomputing never undoes it. */
@Serializable
data class SetupChoices(
    /** Level picked on the level page, or null to follow the suggestion. */
    val level: ProtectionLevel? = null,
    /** Lockdown picked on the level page, or null to follow the level. */
    val lockdownDays: Int? = null,
    /** Built-in goals the user checked or unchecked; these keep their state. */
    val touchedGoals: Set<String> = emptySet(),
    /** Settings last written to the policy from a level, so they're only rewritten when the suggestion changes. */
    val applied: LevelSettings? = null,
)

object Interview {
    const val LATE = "آخر الليل"
    const val ALONE = "عندما أكون وحدي"
    const val BORED = "الملل والفراغ"
    const val STRESSED = "الضغط أو القلق"
    const val LONELY = "الوحدة"
    const val TIRED = "التعب"
    val HARD_TIMES = listOf(LATE, ALONE, BORED, STRESSED, LONELY, TIRED)

    const val SEARCH = "البحث في المتصفح"
    const val SOCIAL = "مواقع التواصل (تيك توك، إنستجرام، فيسبوك…)"
    const val SITES = "مواقع أو تطبيقات معينة"
    const val GAMES = "الألعاب أو الأنمي"
    val SOURCES = listOf(SEARCH, SOCIAL, SITES, GAMES)

    const val SPOUSE = "زوجتي"
    const val FAMILY = "أحد من أهلي أو صديق"
    const val SHEIKH = "شيخ أو إمام أثق به"
    const val GROUP = "مختص نفسي أو مجموعة دعم"
    const val NO_ONE = "لا أحد حتى الآن"
    val SUPPORT = listOf(SPOUSE, FAMILY, SHEIKH, GROUP, NO_ONE)

    const val PRAYER = "الصلاة في وقتها"
    const val SCRIPTURES = "ورد القرآن"
    const val ADHKAR = "أذكار الصباح والمساء"
    const val JOURNAL = "كتابة المذكرات"
    const val FASTING = "الصيام"
    val FAITH = listOf(PRAYER, SCRIPTURES, ADHKAR, JOURNAL, FASTING)

    const val VPN = "أستخدم VPN معظم الوقت"
    const val OTHER_BROWSER = "أستخدم متصفحًا غير Chrome وFirefox وSamsung Internet وEdge وBrave وOpera وVivaldi وDuckDuckGo"
    const val GAMING = "الألعاب جزء كبير من استخدامي للهاتف"
    val PHONE = listOf(VPN, OTHER_BROWSER, GAMING)

    /** Social apps that commonly lead to explicit content. */
    val SOCIAL_APPS = setOf(
        "com.reddit.frontpage", "com.instagram.android", "com.twitter.android", "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill", "com.snapchat.android", "com.tumblr", "com.pinterest",
    )

    const val MIN_GOALS = 4
    const val MAX_GOALS = 7

    /** "No one yet" can't be picked alongside a person. */
    fun toggleSupport(selected: Set<String>, option: String): Set<String> = when {
        option in selected -> selected - option
        option == NO_ONE -> setOf(NO_ONE)
        else -> selected - NO_ONE + option
    }

    /**
     * Suggests a level. Strictness sets the starting level (unanswered counts as firm). The other answers add
     * points: frequency 0–3, three or more years +1, quick slips +1 or relapse after long streaks +2, a slip in
     * the last day or two +2 or the last week +1, and +1 per place it starts (up to 2). 5–7 points move it up one
     * step, 8 or more two. Gentle stops at Standard, or Strict for daily use with a recent slip. Having someone
     * who knows eases it back one step, but never below the starting level, or Standard for frequent use.
     */
    fun recommend(a: Answers, installed: Set<String>): Recommendation {
        val why = mutableListOf<String>()
        val base = when (a.strictness) {
            Strictness.GENTLE -> ProtectionLevel.LIGHT
            Strictness.FIRM, null -> ProtectionLevel.STANDARD
            Strictness.STRICT -> ProtectionLevel.STRICT
            Strictness.MAXIMUM -> ProtectionLevel.MAXIMUM
        }
        when (a.strictness) {
            Strictness.GENTLE -> why += "طلبت حماية خفيفة، فبدأنا بها."
            Strictness.FIRM -> why += "طلبت حماية حازمة."
            Strictness.STRICT -> why += "طلبت أن يصعب الالتفاف عليها."
            Strictness.MAXIMUM -> why += "طلبت أقصى إغلاق ممكن."
            null -> Unit
        }

        var points = 0
        val pointWhy = mutableListOf<String>()
        fun add(n: Int, reason: String) {
            if (n > 0) { points += n; pointWhy += reason }
        }
        add(a.frequency.ordinal, when (a.frequency) {
            Frequency.DAILY -> "يحدث يوميًا مؤخرًا."
            Frequency.OFTEN -> "يحدث عدة مرات أسبوعيًا."
            else -> "يحدث مرة أسبوعيًا تقريبًا."
        })
        add(if (a.duration >= Duration.YEARS) 1 else 0, "المعاناة منذ سنوات، فالعادة متجذرة.")
        when (a.attempts) {
            Attempts.QUICK_SLIPS -> add(1, "المحاولات السابقة انتكست خلال أيام، فالمزيد من الحواجز يساعد.")
            Attempts.LONG_THEN_RELAPSE -> add(2, "الانتكاس بعد فترات طويلة يأتي غالبًا عند التهاون، فتبقى الحماية أقوى.")
            Attempts.FIRST -> Unit
        }
        when (a.lastSlip) {
            LastSlip.DAYS -> add(2, "آخر زلة كانت قبل يوم أو يومين، والأيام الأولى بعدها هي الأصعب غالبًا.")
            LastSlip.WEEK -> add(1, "آخر زلة كانت خلال الأسبوع الماضي.")
            else -> Unit
        }
        add(a.sources.size.coerceAtMost(2),
            if (a.sources.size == 1) "ذكرت مكانًا يبدأ منه الأمر عادة." else "ذكرت ${a.sources.size} أماكن يبدأ منها الأمر عادة.")

        val push = when {
            points >= 8 -> 2
            points >= 5 -> 1
            else -> 0
        }
        var level = base.step(push)
        if (base != ProtectionLevel.MAXIMUM) {
            if (push > 0) {
                why += pointWhy
                why += "مجتمعة، ترفع المستوى ${if (push == 1) "درجة واحدة" else "درجتين"}."
            } else if (a.strictness != null) {
                why += "إجاباتك الأخرى لا تستدعي أكثر من ذلك."
            }
        }

        if (a.strictness == Strictness.GENTLE) {
            val cap = if (a.frequency == Frequency.DAILY && a.lastSlip?.isRecent == true) ProtectionLevel.STRICT else ProtectionLevel.STANDARD
            if (level > cap) {
                level = cap
                why += "طلبت حماية خفيفة، فتوقفنا عند «${cap.label}»."
            }
        }

        val floor = maxOf(base, if (a.frequency >= Frequency.OFTEN) ProtectionLevel.STANDARD else ProtectionLevel.LIGHT)
        if (a.supporters.isNotEmpty() && level > floor) {
            level = level.step(-1)
            why += "هناك من يعرف ويدعمك، فخففنا درجة."
        }

        return Recommendation(level, points, why, bundle(level, a, installed), suggestGoals(a))
    }

    /** [level]'s settings, adjusted so they don't fight how this person uses their phone. */
    fun bundle(level: ProtectionLevel, a: Answers, installed: Set<String>): Bundle {
        val notes = mutableListOf<String>()
        val social = SOCIAL_APPS intersect installed
        val blockApps = when (level.social) {
            SocialBlock.ALL -> social
            SocialBlock.NAMED -> if (SOCIAL in a.sources) social else emptySet()
            SocialBlock.NONE -> emptySet()
        }
        when {
            blockApps.isEmpty() && SOCIAL in a.sources && social.isNotEmpty() ->
                notes += "ذكرت مواقع التواصل. يمكنك حظرها في خطوة «حظر تطبيقات»."
            blockApps.isEmpty() -> Unit
            SOCIAL in a.sources -> notes += "أُضيفت تطبيقات التواصل إلى قائمة الحظر لأنك ذكرتها."
            else -> notes += "المستوى «${level.label}» يحظر تطبيقات التواصل على هاتفك."
        }

        val searchBoxes = level.checkSearchBoxes || SEARCH in a.sources
        if (!level.checkSearchBoxes && searchBoxes) notes += "قلت إن الأمر يبدأ غالبًا بالبحث، فستُفحص خانات البحث في التطبيقات أيضًا."

        // The family filter is never optional here: a VPN that routes around it would be exactly the loophole to close.
        val privateDns = true
        if (VPN in a.phone) {
            notes += "تستخدم VPN: اجعل DNS داخل تطبيق الـVPN فلترًا عائليًا (مثل 1.1.1.3)، وإلا ستتوقف المتصفحات أثناء تشغيله. " +
                "وفي وضع الحصن يمكن منع الـVPN تمامًا."
        }

        var unsupported = level.blockUnsupportedBrowsers
        if (OTHER_BROWSER in a.phone) {
            if (level <= ProtectionLevel.STANDARD) {
                unsupported = false
                notes += "تستخدم متصفحًا آخر فتُرك مفتوحًا. حَصين لا يقرأ عناوينه، لكن الصور فيه تُفحص وDNS العائلي يعمل."
            } else {
                notes += "تنبيه: «حظر المتصفحات غير المدعومة» سيغلق متصفحك الآخر. استخدم متصفحًا مدعومًا."
            }
        }

        if (GAMING in a.phone) {
            notes += "إذا غطّى فحص الصور لعبة بالخطأ، استثنِها من الحماية ← الصور قبل بدء الحماية."
        }

        val settings = LevelSettings(
            sensitivity = level.sensitivity,
            coolOffMinutes = level.coolOffDays * 24 * 60,
            blockUnsupportedBrowsers = unsupported,
            blockPrivateBrowsing = true,
            checkSearchBoxes = searchBoxes,
            requirePrivateDns = privateDns,
            tamperProtection = true,
            scanMessagingApps = level.scanMessagingApps,
            blockApps = blockApps,
        )
        return Bundle(level, settings, notes)
    }

    /**
     * Goals to pre-check, most personal first, capped at [MAX_GOALS] and topped up to [MIN_GOALS] so the list is
     * never empty or overwhelming.
     */
    fun suggestGoals(a: Answers): List<SuggestedGoal> {
        val picks = linkedMapOf<String, String>()
        fun pick(id: String, reason: String, ok: Boolean) {
            if (ok && id !in picks) picks[id] = reason
        }
        val hard = a.hardTimes
        val people = a.supporters
        pick("pray-morning", "تريد المحافظة على الصلاة", PRAYER in a.faith)
        pick("scriptures", "اخترت ورد القرآن", SCRIPTURES in a.faith)
        pick("phone-away", "قلت إن آخر الليل صعب", LATE in hard)
        pick("phone-away", "قلت إن التعب صعب", TIRED in hard)
        pick("check-in", "هناك من يعرف ويدعمك", people.isNotEmpty())
        pick("sheikh", "ذكرت شيخًا أو إمامًا تثق به", SHEIKH in people)
        pick("arp", "ذكرت مختصًا أو مجموعة دعم", GROUP in people)
        pick("reach-out", "قلت إن الوحدة صعبة", LONELY in hard)
        pick("reach-out", "قلت إن الخلوة صعبة", ALONE in hard)
        pick("move", "قلت إن الضغط صعب", STRESSED in hard)
        pick("move", "قلت إن الفراغ صعب", BORED in hard)
        pick("pray-evening", "تريد المحافظة على الصلاة", PRAYER in a.faith)
        pick("adhkar", "اخترت الأذكار", ADHKAR in a.faith)
        pick("journal", "اخترت كتابة المذكرات", JOURNAL in a.faith)
        pick("fast", "اخترت الصيام: «فَإِنَّهُ لَهُ وِجَاءٌ»", FASTING in a.faith)
        pick("shared-spaces", "قلت إن الخلوة صعبة", ALONE in hard)
        pick("note-trigger", "الزلات السابقة كانت سريعة، وملاحظة المثيرات تساعد", a.attempts == Attempts.QUICK_SLIPS)
        pick("note-trigger", "آخر زلة كانت قريبة، وملاحظة المثيرات تساعد", a.lastSlip?.isRecent == true)
        pick("sleep", "قلت إن التعب صعب", TIRED in hard)
        pick("talk", "طلب العلم بانتظام يساعد على الثبات الطويل", a.attempts == Attempts.LONG_THEN_RELAPSE)

        val chosen = picks.entries.take(MAX_GOALS).associate { it.key to it.value }.toMutableMap()
        // Someone who turned off every faith habit gets practical goals to start, not prayer.
        val fillers = if (a.faith.isEmpty()) listOf("reach-out", "move", "journal", "note-trigger")
            else RecoveryState.DEFAULT_GOALS.map { it.id }
        for (id in fillers) {
            if (chosen.size >= MIN_GOALS) break
            if (id !in chosen) chosen[id] = "بداية بسيطة"
        }
        return GoalLibrary.all.mapNotNull { e -> chosen[e.goal.id]?.let { SuggestedGoal(e.goal, it) } }
    }

    /** Built-in goals in library order, then the user's own goals in the order they added them. */
    fun ordered(goals: List<Goal>): List<Goal> {
        val byId = goals.associateBy { it.id }
        return GoalLibrary.all.mapNotNull { byId[it.goal.id] } + goals.filter { !GoalLibrary.isBuiltIn(it.id) }
    }

    /** Checks or unchecks a goal on the setup checklist and remembers that the user chose it. */
    fun checkGoal(s: RecoveryState, goal: Goal, on: Boolean): RecoveryState {
        val goals = if (on) s.goals.filter { it.id != goal.id } + goal else s.goals.filter { it.id != goal.id }
        return s.copy(goals = ordered(goals), setup = s.setup.copy(touchedGoals = s.setup.touchedGoals + goal.id))
    }

    /**
     * Fills in goals and the planned lockdown from [rec]. Goals the user checked or unchecked by hand keep their
     * state and their own goals are always kept; every other built-in goal follows the suggestion. A level or
     * lockdown picked by hand wins over the suggested one.
     */
    fun recompute(s: RecoveryState, rec: Recommendation): RecoveryState {
        val suggested = rec.goals.map { it.goal.id }.toSet()
        val current = s.goals.associateBy { it.id }
        val builtIn = GoalLibrary.all.map { it.goal }.filter {
            if (it.id in s.setup.touchedGoals) it.id in current else it.id in suggested
        }.map { current[it.id] ?: it }
        val level = s.setup.level ?: rec.level
        return s.copy(
            goals = builtIn + s.goals.filter { !GoalLibrary.isBuiltIn(it.id) },
            plannedLockdownDays = s.setup.lockdownDays ?: level.lockdownDays,
        )
    }

    /**
     * Writes level settings into the policy. Website, word, image and tamper checks are always turned on. Social
     * apps the [previous] level added are swapped for the new ones, and never-block apps are never added.
     */
    fun applyTo(p: Policy, s: LevelSettings, previous: LevelSettings? = null) = p.copy(
        urlFilter = true, builtInKeywords = true, imageScan = true,
        sensitivity = s.sensitivity, coolOffMinutes = s.coolOffMinutes,
        blockUnsupportedBrowsers = s.blockUnsupportedBrowsers, blockPrivateBrowsing = s.blockPrivateBrowsing,
        checkSearchBoxes = s.checkSearchBoxes, requirePrivateDns = s.requirePrivateDns,
        tamperProtection = s.tamperProtection, scanMessagingApps = s.scanMessagingApps,
        blockedApps = p.blockedApps - previous?.blockApps.orEmpty() + (s.blockApps - p.neverBlockApps),
    )
}

internal fun sensitivityLabel(s: Sensitivity) = when (s) {
    Sensitivity.RELAXED -> "مخفّفة"
    Sensitivity.BALANCED -> "متوازنة"
    Sensitivity.STRICT -> "صارمة"
}
