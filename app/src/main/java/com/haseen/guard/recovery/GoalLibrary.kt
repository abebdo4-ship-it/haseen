package com.haseen.guard.recovery

enum class GoalSection(val label: String) {
    SPIRITUAL("عبادات"), NIGHT("في الليل والخلوة"), CONNECTION("التواصل"), HEALTH("الصحة"), RECOVERY("التعافي"),
}

/**
 * Built-in goals offered during setup. Ids are stored with each day's check-offs, so they must never change.
 */
object GoalLibrary {
    data class Entry(val goal: Goal, val section: GoalSection)

    private fun e(id: String, title: String, section: GoalSection) = Entry(Goal(id, title), section)

    val all = listOf(
        e("pray-morning", "صلاة الفجر في وقتها", GoalSection.SPIRITUAL),
        e("pray-evening", "الصلوات الخمس في وقتها", GoalSection.SPIRITUAL),
        e("scriptures", "ورد القرآن اليومي", GoalSection.SPIRITUAL),
        e("adhkar", "أذكار الصباح والمساء", GoalSection.SPIRITUAL),
        e("istighfar", "الاستغفار مئة مرة", GoalSection.SPIRITUAL),
        e("qiyam", "قيام الليل أو الوتر", GoalSection.SPIRITUAL),
        e("fast", "صيام الاثنين والخميس", GoalSection.SPIRITUAL),
        e("jumuah", "صلاة الجمعة في المسجد مبكرًا (أسبوعيًا)", GoalSection.SPIRITUAL),
        e("sleep-adhkar", "أذكار النوم والنوم على وضوء", GoalSection.NIGHT),
        e("phone-away", "الهاتف خارج غرفة النوم ليلًا", GoalSection.NIGHT),
        e("phone-off", "إغلاق الهاتف في وقت محدد", GoalSection.NIGHT),
        e("shared-spaces", "استخدام الهاتف أمام الناس فقط، لا في الخلوة", GoalSection.NIGHT),
        e("reach-out", "التواصل مع صديق صالح", GoalSection.CONNECTION),
        e("check-in", "متابعة أسبوعية مع من يدعمني", GoalSection.CONNECTION),
        e("arp", "جلسة مع مختص أو مجموعة دعم", GoalSection.CONNECTION),
        e("sheikh", "الحديث مع شيخ أو إمام أثق به", GoalSection.CONNECTION),
        e("family", "برّ الوالدين أو صلة رحم", GoalSection.CONNECTION),
        e("move", "رياضة أو مشي", GoalSection.HEALTH),
        e("sleep", "النوم في وقت محدد", GoalSection.HEALTH),
        e("outside", "وقت خارج البيت", GoalSection.HEALTH),
        e("journal", "كتابة المذكرات", GoalSection.RECOVERY),
        e("note-trigger", "ملاحظة ما أثار الرغبة", GoalSection.RECOVERY),
        e("talk", "سماع درس أو محاضرة نافعة", GoalSection.RECOVERY),
    )

    val ids = all.map { it.goal.id }.toSet()

    fun goal(id: String) = all.first { it.goal.id == id }.goal

    fun isBuiltIn(id: String) = id in ids
}
