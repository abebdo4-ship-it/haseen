package com.haseen.guard.monitor

import com.haseen.guard.text.ArabicText

/**
 * Text that a browser shows on its private (incognito) tabs, in English and Arabic. An almost all-black
 * screenshot is only treated as a hidden private tab when the app's own screen says it is one, so a
 * dark page, a black video frame or a page still loading is never blocked as "private browsing".
 */
object PrivateModeMarks {
    val MARKS: List<String> = listOf(
        "incognito", "inprivate", "private tab", "private tabs", "private browsing", "private mode", "private window",
        "secret mode", "secret tab", "new private tab", "new incognito tab",
        "التصفح المتخفي", "تصفح متخف", "متخفي", "علامة تبويب خاصة", "علامات تبويب خاصة", "علامة تبويب متخفية",
        "تصفح خاص", "التصفح الخاص", "الوضع الخاص", "وضع التخفي", "الوضع السري", "وضع سري", "نافذة خاصة",
    ).map { ArabicText.normalize(it) }

    fun matches(text: CharSequence?): Boolean {
        val t = text?.let(ArabicText::normalize) ?: return false
        return MARKS.any { it in t }
    }
}
