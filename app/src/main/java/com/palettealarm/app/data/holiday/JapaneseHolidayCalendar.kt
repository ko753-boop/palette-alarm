package com.palettealarm.app.data.holiday

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.floor

/**
 * 完全オフライン完結の日本の国民の祝日判定ユーティリティ。
 * 固定祝日・ハッピーマンデー・春分/秋分の日近似式・振替休日・国民の休日を計算します。
 */
object JapaneseHolidayCalendar {

    fun isJapaneseHoliday(date: LocalDate): Boolean = getHolidayName(date) != null

    fun getHolidayName(date: LocalDate): String? {
        baseHolidayName(date)?.let { return it }
        if (isSubstituteHoliday(date)) return "振替休日"
        if (isCitizensHoliday(date)) return "国民の休日"
        return null
    }

    private fun baseHolidayName(date: LocalDate): String? {
        val year = date.year
        val month = date.monthValue
        val day = date.dayOfMonth

        return when (month) {
            1 -> when {
                day == 1 -> "元日"
                date == nthMonday(year, 1, 2) -> "成人の日"
                else -> null
            }
            2 -> when (day) {
                11 -> "建国記念の日"
                23 -> if (year >= 2020) "天皇誕生日" else null
                else -> null
            }
            3 -> if (day == vernalEquinoxDay(year)) "春分の日" else null
            4 -> if (day == 29) "昭和の日" else null
            5 -> when (day) {
                3 -> "憲法記念日"
                4 -> "みどりの日"
                5 -> "こどもの日"
                else -> null
            }
            7 -> if (date == nthMonday(year, 7, 3)) "海の日" else null
            8 -> if (year >= 2016 && day == 11) "山の日" else null
            9 -> when {
                date == nthMonday(year, 9, 3) -> "敬老の日"
                day == autumnEquinoxDay(year) -> "秋分の日"
                else -> null
            }
            10 -> if (date == nthMonday(year, 10, 2)) "スポーツの日" else null
            11 -> when (day) {
                3 -> "文化の日"
                23 -> "勤労感謝の日"
                else -> null
            }
            else -> null
        }
    }

    /**
     * 振替休日: 国民の祝日が日曜日にあたるとき、その日後において最も近い国民の祝日でない日。
     */
    private fun isSubstituteHoliday(date: LocalDate): Boolean {
        if (baseHolidayName(date) != null) return false
        var cursor = date.minusDays(1)
        while (baseHolidayName(cursor) != null) {
            if (cursor.dayOfWeek == DayOfWeek.SUNDAY) {
                return true
            }
            cursor = cursor.minusDays(1)
        }
        return false
    }

    /**
     * 国民の休日: 前日と翌日がともに国民の祝日である平日。
     */
    private fun isCitizensHoliday(date: LocalDate): Boolean {
        if (date.dayOfWeek == DayOfWeek.SUNDAY) return false
        if (baseHolidayName(date) != null) return false
        return baseHolidayName(date.minusDays(1)) != null &&
            baseHolidayName(date.plusDays(1)) != null
    }

    private fun nthMonday(year: Int, month: Int, ordinal: Int): LocalDate =
        LocalDate.of(year, month, 1)
            .with(TemporalAdjusters.dayOfWeekInMonth(ordinal, DayOfWeek.MONDAY))

    private fun vernalEquinoxDay(year: Int): Int {
        return when {
            year in 1980..2099 -> floor(20.8431 + 0.242194 * (year - 1980) - floor((year - 1980) / 4.0)).toInt()
            else -> 20
        }
    }

    private fun autumnEquinoxDay(year: Int): Int {
        return when {
            year in 1980..2099 -> floor(23.2488 + 0.242194 * (year - 1980) - floor((year - 1980) / 4.0)).toInt()
            else -> 23
        }
    }
}
