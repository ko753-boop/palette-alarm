package com.palettealarm.app

import com.palettealarm.app.alarm.AlarmScheduleCalculator
import com.palettealarm.app.alarm.ConditionEvaluator
import com.palettealarm.app.data.model.AlarmItem
import com.palettealarm.app.data.model.ConditionCheckItem
import com.palettealarm.app.data.model.ConditionLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmScheduleAndConditionTest {

    @Test
    fun weekdayAlarmSkipsJapaneseHolidayWhenEnabled() {
        val zone = ZoneId.of("Asia/Tokyo")
        // 2026-02-22 (日) 22:00 時点で、翌 2026-02-23 (月) は天皇誕生日
        val now = ZonedDateTime.of(2026, 2, 22, 22, 0, 0, 0, zone)
        val alarm = AlarmItem(
            hour = 7,
            minute = 0,
            repeatDays = setOf(1, 2, 3, 4, 5),
            excludeJapaneseHolidays = true
        )
        val next = AlarmScheduleCalculator.computeNextTriggerDateTime(alarm, now)
        assertNotNull(next)
        // 2/23(天皇誕生日)をスキップし、2/24(火)になること
        assertEquals(LocalDate.of(2026, 2, 24), next!!.toLocalDate())
    }

    @Test
    fun conditionAndOrCombinationWorksProperly() {
        val mixed = listOf(
            ConditionCheckItem("充電中", required = true, passed = true, detail = "AC充電中"),
            ConditionCheckItem("Wi-Fi", required = true, passed = false, detail = "未接続")
        )
        assertFalse(ConditionEvaluator.combineResults(ConditionLogic.AND, mixed))
        assertTrue(ConditionEvaluator.combineResults(ConditionLogic.OR, mixed))
        assertTrue(ConditionEvaluator.combineResults(ConditionLogic.AND, emptyList()))
    }
}
