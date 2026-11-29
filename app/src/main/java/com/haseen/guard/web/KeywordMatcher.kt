package com.haseen.guard.web

import com.haseen.guard.text.ArabicText
import java.net.URLDecoder

/**
 * Matches blocked words and phrases against search text or addresses, in Arabic, English and Franco
 * (Arabic written in Latin letters and digits, like "a7ba").
 *
 * Matching is by whole word: the text is split into words and each word (or run of words, for a
 * phrase) is compared exactly, so a blocked word inside a longer, innocent word never matches. Arabic
 * gets extra help, because Arabic joins little words to the next one and spelling varies a lot:
 *  - diacritics, tatweel and invisible characters are dropped, and أ/إ/آ, ى/ي, ة/ه are unified,
 *  - repeated letters ("سكسسسس") are collapsed,
 *  - joined prefixes (و، ف، ب، ل، ك، ال، وال، بال…) and common suffixes (ات، ين، ها، ه، ي…) are tried
 *    off, as long as at least three letters remain.
 */
class KeywordMatcher(terms: Collection<String>, allowed: Collection<String> = emptyList()) {
    private val words: Set<String>
    private val phrasesByFirst: Map<String, List<List<String>>>
    private val allowedWords: Set<String>

    init {
        val allowedForms = allowed.flatMap { listOf(tokens(it), rawTokens(it)) }.map { it.joinToString(" ") }.toSet()
        allowedWords = allowedForms.filter { ' ' !in it }.toSet()
        val forms = terms.flatMap { listOf(tokens(it), rawTokens(it)) }.distinct()
            .filter { it.isNotEmpty() && it.joinToString(" ") !in allowedForms }
        words = forms.filter { it.size == 1 }.map { it[0] }.toSet()
        phrasesByFirst = forms.filter { it.size > 1 }.groupBy { it[0] }
    }

    val isEmpty get() = words.isEmpty() && phrasesByFirst.isEmpty()

    fun matches(text: String) = firstMatch(text) != null

    /** The blocked word or phrase (normalized, space-separated) found in [text], or null if none. */
    fun firstMatch(text: String): String? {
        if (isEmpty || text.isBlank()) return null
        firstMatchIn(tokens(text))?.let { return it }
        // Franco spellings keep their digits ("a7ba"), which the number-for-letter pass would change.
        return firstMatchIn(rawTokens(text))
    }

    private fun firstMatchIn(toks: List<String>): String? {
        for (i in toks.indices) {
            val t = toks[i]
            if (t in allowedWords) continue
            for (c in candidates(t)) {
                if (c in words) return c
            }
            for (first in candidates(t)) {
                phrasesByFirst[first]?.forEach { p ->
                    if (i + p.size <= toks.size && (1 until p.size).all { k -> p[k] in candidates(toks[i + k]) }) {
                        return p.joinToString(" ")
                    }
                }
            }
        }
        return null
    }

    companion object {
        private val SPLIT = Regex("[^\\p{L}\\p{N}]+")
        private val LEET = mapOf('0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't')

        /** Longest first, so "وال" is tried before "و". */
        private val AR_PREFIXES = listOf("وبال", "وكال", "ولل", "فال", "وال", "بال", "كال", "لل", "ال", "و", "ف", "ب", "ل", "ك")
        private val AR_SUFFIXES = listOf("هما", "كم", "هم", "ها", "ات", "ين", "ون", "يه", "يات", "ه", "ي", "ك")

        /** The word itself, then its Arabic stem forms, then an English plural without its "s". */
        fun candidates(t: String): List<String> {
            if (t.isEmpty()) return emptyList()
            val out = ArrayList<String>(4)
            out += t
            if (t.any(ArabicText::isArabicLetter)) {
                val stems = ArrayList<String>()
                for (p in AR_PREFIXES) if (t.startsWith(p) && t.length - p.length >= 3) { stems += t.substring(p.length); break }
                for (base in listOf(t) + stems) {
                    for (s in AR_SUFFIXES) if (base.endsWith(s) && base.length - s.length >= 3) stems += base.dropLast(s.length)
                }
                out += stems.distinct()
            } else if (t.length >= 5 && t.endsWith('s')) {
                // Simple plural, only for longer words so short terms can't pick up stray matches.
                out += t.dropLast(1)
            }
            return out
        }

        /**
         * Normalizes (see [ArabicText]), decodes URL escapes ("%20", "+"), splits into words, collapses
         * repeated Arabic letters, and undoes number-for-letter spellings in Latin words that mix
         * letters and digits, so plain numbers are untouched.
         */
        fun tokens(text: String): List<String> = split(text).map { tok ->
            if (tok.any { it.isDigit() } && tok.any { it in 'a'..'z' }) tok.map { c -> LEET[c] ?: c }.joinToString("") else tok
        }

        /** Like [tokens] but digits stay as they are, for Franco words. */
        fun rawTokens(text: String): List<String> = split(text)

        private fun split(text: String): List<String> {
            val decoded = runCatching { URLDecoder.decode(text, "UTF-8") }.getOrElse { text.replace('+', ' ') }
            val prepared = ArabicText.normalize(decoded).replace('@', 'a').replace('$', 's')
            return prepared.split(SPLIT).filter { it.isNotEmpty() }.flatMap(::splitScripts).map(::collapseArabic)
        }

        /** "سكسxxx" is two words: split where Arabic letters meet Latin ones. */
        private fun splitScripts(tok: String): List<String> {
            if (tok.none(ArabicText::isArabicLetter) || tok.all { ArabicText.isArabicLetter(it) || it.isDigit() }) return listOf(tok)
            val parts = ArrayList<String>()
            val cur = StringBuilder()
            var arabic: Boolean? = null
            for (c in tok) {
                val a = if (c.isDigit()) arabic ?: false else ArabicText.isArabicLetter(c)
                if (arabic != null && a != arabic && cur.isNotEmpty()) { parts += cur.toString(); cur.clear() }
                cur.append(c)
                arabic = a
            }
            if (cur.isNotEmpty()) parts += cur.toString()
            return parts
        }

        /** Arabic never writes the same letter twice in a row on purpose (that's a shadda), so "سكسسسس" → "سكس". */
        private fun collapseArabic(tok: String): String {
            if (tok.none(ArabicText::isArabicLetter)) return tok
            val sb = StringBuilder(tok.length)
            for (c in tok) if (sb.isEmpty() || sb.last() != c || !ArabicText.isArabicLetter(c)) sb.append(c)
            return sb.toString()
        }
    }
}
