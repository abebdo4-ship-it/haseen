package com.haseen.guard.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicTextTest {
    @Test fun spellingVariantsNormalizeTheSame() {
        assertEquals(ArabicText.normalize("الإباحية"), ArabicText.normalize("الاباحيه"))
        assertEquals(ArabicText.normalize("أفلام"), ArabicText.normalize("افلام"))
        assertEquals("مستشفي", ArabicText.normalize("مستشفى"))
        assertEquals("سكس", ArabicText.normalize("سَكْـــس"))
        assertEquals("abc ١٢", ArabicText.normalize("ABC ١٢").replace("12", "١٢"))
    }

    @Test fun appNameIsMatchedAsAWholeWord() {
        assertTrue(ArabicText.containsWord("إيقاف حَصين؟", "حصين"))
        assertTrue(ArabicText.containsWord("السماح لحصين بالوصول", "حَصين"))
        assertTrue(ArabicText.containsWord("Use حصين", "حصين"))
        assertFalse("a different word", ArabicText.containsWord("تحصين الجهاز", "حصين"))
        assertFalse(ArabicText.containsWord("حصن المسلم", "حصين"))
        assertTrue(ArabicText.containsWord("Stop NoXXX?", "NoXXX"))
        assertFalse(ArabicText.containsWord("NoXXXy", "NoXXX"))
    }
}
