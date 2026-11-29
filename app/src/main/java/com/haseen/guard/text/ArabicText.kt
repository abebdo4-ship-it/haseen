package com.haseen.guard.text

/**
 * Normalizes Arabic (and mixed Arabic/English) text so that spelling variants compare equal:
 * diacritics (تشكيل), tatweel (ـ) and invisible formatting characters are dropped; the forms of alef,
 * ya, ta marbuta, waw/ya hamza and Persian look-alike letters are unified; Arabic-Indic digits become
 * 0-9; everything is lowercased. Pure Kotlin, so it is unit-tested.
 */
object ArabicText {
    private val REPLACE = mapOf(
        'أ' to 'ا', 'إ' to 'ا', 'آ' to 'ا', 'ٱ' to 'ا', 'ٲ' to 'ا', 'ٳ' to 'ا',
        'ى' to 'ي', 'ی' to 'ي', 'ې' to 'ي', 'ئ' to 'ي',
        'ة' to 'ه', 'ۀ' to 'ه', 'ہ' to 'ه', 'ھ' to 'ه',
        'ؤ' to 'و',
        'ک' to 'ك', 'گ' to 'ك',
        '٠' to '0', '١' to '1', '٢' to '2', '٣' to '3', '٤' to '4',
        '٥' to '5', '٦' to '6', '٧' to '7', '٨' to '8', '٩' to '9',
        '۰' to '0', '۱' to '1', '۲' to '2', '۳' to '3', '۴' to '4',
        '۵' to '5', '۶' to '6', '۷' to '7', '۸' to '8', '۹' to '9',
    )

    /** Harakat, Quranic marks, tatweel and zero-width / direction formatting characters. */
    fun isIgnorable(c: Char): Boolean = c in '\u064B'..'\u065F' || c == '\u0670' || c in '\u06D6'..'\u06ED' ||
        c == 'ـ' || c in '\u200B'..'\u200F' || c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069' ||
        c == '\uFEFF' || c == '\u00AD'

    fun isArabicLetter(c: Char) = c in 'ء'..'ي' || c in 'ٱ'..'ۓ'

    fun normalize(text: CharSequence): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (isIgnorable(ch)) continue
            sb.append(REPLACE[ch] ?: ch.lowercaseChar())
        }
        return sb.toString()
    }

    /** One-letter words Arabic writes joined to the next word: و ف ب ل ك (and pairs like "ول"، "فب"). */
    private val JOINED_PREFIXES = setOf("و", "ف", "ب", "ل", "ك", "وب", "ول", "فب", "فل", "وك", "فك")

    /**
     * True when [name] appears in [text] as a whole word (after normalizing both), also when written
     * with a joined preposition like "لحصين" or "وحصين". "تحصين" is a different word, so it doesn't count.
     */
    fun containsWord(text: CharSequence?, name: String): Boolean {
        if (text == null) return false
        val t = normalize(text)
        val n = normalize(name).trim()
        if (n.isEmpty()) return false
        var from = 0
        while (true) {
            val i = t.indexOf(n, from)
            if (i < 0) return false
            val end = i + n.length
            val afterOk = end >= t.length || !t[end].isLetterOrDigit()
            var start = i
            while (start > 0 && t[start - 1].isLetterOrDigit()) start--
            val beforeOk = start == i || t.substring(start, i) in JOINED_PREFIXES
            if (afterOk && beforeOk) return true
            from = i + 1
        }
    }
}
