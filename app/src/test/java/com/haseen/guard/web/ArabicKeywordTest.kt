package com.haseen.guard.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class ArabicKeywordTest {
    private val all = listOf("src/main/assets/keywords.txt", "src/main/assets/keywords_extra.txt")
        .flatMap { File(it).readLines() }.filter { it.isNotBlank() && !it.startsWith("#") }
    private val m = KeywordMatcher(all)

    @Test fun arabicSearchesAreBlockedInAnySpelling() {
        for (q in listOf("سكس", "افلام سكس عربي", "سَكْس", "سكسسسس", "والسكس", "بالسكس", "أفلام إباحية", "الاباحيه",
            "مواقع اباحيات", "نيك", "ونيك", "بنات عريانة", "صور مثيرة", "افلام ساخنة", "سكسي", "google.com/search?q=%D8%B3%D9%83%D8%B3")) {
            assertNotNull(q, m.firstMatch(q))
        }
    }

    @Test fun francoAndEnglishAreBlocked() {
        for (q in listOf("sks masry", "a7ba", "sex", "SEXY girls", "xxx", "onlyfans leaks", "s3x")) assertNotNull(q, m.firstMatch(q))
    }

    @Test fun normalArabicIsLeftAlone() {
        for (q in listOf("تحصين الأطفال", "كسر الخاطر", "الجنسية المصرية", "سعر الذهب اليوم", "علاج الإدمان", "مكسرات",
            "نيكولا تسلا", "طريقة عمل الكشري", "صور العائلة", "nofap", "essex university", "Sussex")) {
            assertNull(q, m.firstMatch(q))
        }
    }

    @Test fun allowedWordsWinOverStems() {
        val allowed = KeywordMatcher(listOf("نيك"), allowed = listOf("نيكي"))
        assertNull(allowed.firstMatch("نيكي ميناج"))
        assertEquals("نيك", allowed.firstMatch("ونيك"))
    }
}
