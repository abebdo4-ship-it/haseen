package com.haseen.guard.policy

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormatTest {
    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour

    @Test fun durationsAlwaysShowHoursAndMinutes() {
        assertEquals("45 د", formatDuration(45 * min))
        assertEquals("3 س 5 د", formatDuration(3 * hour + 5 * min))
        assertEquals("3 س 0 د", formatDuration(3 * hour))
        assertEquals("1 ي 2 س 15 د", formatDuration(day + 2 * hour + 15 * min))
        assertEquals("6 ي 0 س 0 د", formatDuration(6 * day))
    }

    @Test fun countdownsUseLabelledUnits() {
        assertEquals("14 د 32 ث", formatCountdown(14 * min + 32_000))
        assertEquals("45 ث", formatCountdown(45_000))
        assertEquals("1 س 2 د 3 ث", formatCountdown(hour + 2 * min + 3_000))
    }

    @Test fun arabicCountsUseTheRightNounForm() {
        assertEquals("يوم واحد", formatMinutes(24 * 60))
        assertEquals("يومان", formatMinutes(48 * 60))
        assertEquals("7 أيام", formatMinutes(7 * 24 * 60))
        assertEquals("14 يومًا", formatMinutes(14 * 24 * 60))
        assertEquals("ساعة واحدة", formatMinutes(60))
        assertEquals("6 ساعات", formatMinutes(6 * 60))
    }
}
