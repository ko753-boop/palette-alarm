package com.palettealarm.app

import com.palettealarm.app.data.holiday.JapaneseHolidayCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class JapaneseHolidayCalendarTest {

    @Test
    fun fixedAndHappyMondayHolidaysAreDetected() {
        assertEquals("元日", JapaneseHolidayCalendar.getHolidayName(LocalDate.of(2026, 1, 1)))
        assertEquals("成人の日", JapaneseHolidayCalendar.getHolidayName(LocalDate.of(2026, 1, 12)))
        assertEquals("天皇誕生日", JapaneseHolidayCalendar.getHolidayName(LocalDate.of(2026, 2, 23)))
        assertEquals("春分の日", JapaneseHolidayCalendar.getHolidayName(LocalDate.of(2026, 3, 20)))
        assertEquals("山の日", JapaneseHolidayCalendar.getHolidayName(LocalDate.of(2026, 8, 11)))
        assertEquals("秋分の日", JapaneseHolidayCalendar.getHolidayName(LocalDate.of(2026, 9, 23)))
    }

    @Test
    fun substituteAndCitizensHolidaysAreDetected() {
        // 2026-05-03 (憲法記念日) は日曜 -> 5/4 みどりの日, 5/5 こどもの日, 5/6 振替休日
        assertEquals("振替休日", JapaneseHolidayCalendar.getHolidayName(LocalDate.of(2026, 5, 6)))
        // 2026-09-21 (敬老の日) と 2026-09-23 (秋分の日) に挟まれた 2026-09-22 は国民の休日
        assertEquals("国民の休日", JapaneseHolidayCalendar.getHolidayName(LocalDate.of(2026, 9, 22)))
        // 通常の平日
        assertFalse(JapaneseHolidayCalendar.isJapaneseHoliday(LocalDate.of(2026, 12, 18)))
    }
}
