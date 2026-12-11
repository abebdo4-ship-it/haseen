package com.haseen.guard.monitor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateModeMarksTest {
    @Test fun browserPrivateTabsAreRecognised() {
        assertTrue(PrivateModeMarks.matches("New Incognito tab"))
        assertTrue(PrivateModeMarks.matches("You've gone incognito"))
        assertTrue(PrivateModeMarks.matches("InPrivate"))
        assertTrue(PrivateModeMarks.matches("Secret mode"))
        assertTrue(PrivateModeMarks.matches("علامة تبويب جديدة للتصفح المتخفي"))
        assertTrue(PrivateModeMarks.matches("أنت الآن في وضع التخفي"))
    }

    @Test fun ordinaryDarkScreensAreNot() {
        assertFalse(PrivateModeMarks.matches(null))
        assertFalse(PrivateModeMarks.matches("Search or type web address"))
        assertFalse(PrivateModeMarks.matches("YouTube"))
        assertFalse(PrivateModeMarks.matches("Privacy policy"))
        assertFalse(PrivateModeMarks.matches("الخصوصية والأمان"))
    }
}
