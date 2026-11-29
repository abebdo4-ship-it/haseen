package com.haseen.guard.recovery

/**
 * Streak milestones. Wording adapted from Quitter's pornography journey
 * (https://github.com/brandonp2412/Quitter, MIT License, Copyright (c) 2025 Quitter).
 */
data class Milestone(val days: Int, val title: String, val description: String)

object Milestones {
    val ALL = listOf(
        Milestone(1, "يوم من المجاهدة", "اليوم الأول أغلبه مقاومة للرغبة وملاحظة ما يثيرها. وهذا علم نافع."),
        Milestone(3, "ثلاثة أيام", "قد تأتي رغبات وتقلبات مزاج وأرق. ثلاثة أيام كافية لتبدأ في معرفة مثيراتك."),
        Milestone(7, "أسبوع من الثبات", "تتعلم متى تأتي الرغبة وما وراءها: خريطة لمثيراتك الخاصة."),
        Milestone(14, "أسبوعان", "العادة تفقد قبضتها، والمواقف التي كانت تغذيها صارت أضعف."),
        Milestone(30, "شهر كامل", "الاستجابة القديمة تخفت، وقلبك يتوجه لما ينفعه. «وَالَّذِينَ جَاهَدُوا فِينَا لَنَهْدِيَنَّهُمْ سُبُلَنَا»"),
        Milestone(40, "أربعون يومًا", "أربعون يومًا من الثبات تصنع عادة جديدة بإذن الله."),
        Milestone(90, "ثلاثة أشهر", "التغيير صار راسخًا، والعادة التي كانت تعمل في الخلفية صارت أهدأ بكثير."),
        Milestone(180, "نصف عام", "عقلك أخذ وقتًا حقيقيًا ليتعافى ويستقر."),
        Milestone(365, "عام كامل", "السهر والفراغ لم يعودا يتحكمان فيك. الحمد لله الذي بنعمته تتم الصالحات."),
        Milestone(730, "عامان", "العادة زالت، والوقت الذي كانت تأخذه صار لك."),
        Milestone(1095, "ثلاثة أعوام", "انتباهك وجد طريقه لما ينفعك."),
        Milestone(1460, "أربعة أعوام", "النمط القديم خلفك بعيدًا، والجديد هو الأصل."),
        Milestone(1825, "خمسة أعوام", "«وَمَنْ يَتَّقِ اللَّهَ يَجْعَلْ لَهُ مَخْرَجًا»"),
    )

    /** The most recent milestone reached after [days] clean days, or null before the first. */
    fun reached(days: Long): Milestone? = ALL.lastOrNull { it.days <= days }

    /** The next milestone to aim for, or null after the last one. */
    fun next(days: Long): Milestone? = ALL.firstOrNull { it.days > days }

    /** Progress from the last milestone (or day 0) toward [next], from 0 to 1. */
    fun progress(days: Long): Float {
        val next = next(days) ?: return 1f
        val from = reached(days)?.days ?: 0
        return ((days - from).toFloat() / (next.days - from)).coerceIn(0f, 1f)
    }
}
