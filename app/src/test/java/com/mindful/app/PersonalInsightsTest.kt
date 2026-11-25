package com.mindful.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PersonalInsightsTest {
    @Test fun digitalDebtNeverGoesBelowZero() {
        assertEquals(45L, digitalDebtMinutes(225L, 180))
        assertEquals(0L, digitalDebtMinutes(90L, 180))
    }
    @Test fun weeklyProjectionUsesSevenDays() {
        assertEquals(1260L, projectedWeeklyMinutes(180L))
        assertEquals(0L, projectedWeeklyMinutes(-10L))
    }
    @Test fun whatIfProjectionCalculatesWeeklyTimeReclaimed() {
        assertEquals(210L, weeklyTimeSaved(120L, 90L))
        assertEquals(0L, weeklyTimeSaved(60L, 90L))
    }
    @Test fun focusWindowCoversAllHours() {
        assertEquals("Late night", focusWindow(2))
        assertEquals("Morning", focusWindow(9))
        assertEquals("Afternoon", focusWindow(14))
        assertEquals("Evening", focusWindow(20))
    }
    @Test fun guardianAlertsUseApproachAndGoalStages() {
        assertEquals(0, guardianAlertStage(100L, 180))
        assertEquals(1, guardianAlertStage(144L, 180))
        assertEquals(2, guardianAlertStage(180L, 180))
        assertEquals(0, guardianAlertStage(20L, 0))
        assertEquals(144L, guardianWarningThreshold(180))
    }
    @Test fun realityCheckIsBounded() {
        assertEquals(50, realityCheckPercent(90L, 180))
        assertEquals(0, realityCheckPercent(360L, 180))
        assertEquals(0, realityCheckPercent(10L, 0))
    }
}
