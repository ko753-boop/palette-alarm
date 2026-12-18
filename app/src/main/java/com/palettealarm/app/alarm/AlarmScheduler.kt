package com.palettealarm.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.palettealarm.app.MainActivity
import com.palettealarm.app.data.holiday.JapaneseHolidayCalendar
import com.palettealarm.app.data.model.AlarmItem
import com.palettealarm.app.data.model.TimerItem
import com.palettealarm.app.util.PermissionHelper
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 次回鳴動日時の純粋計算ロジック（日本の祝日除外・特定日指定・繰り返し曜日に対応）。
 */
object AlarmScheduleCalculator {

    fun computeNextTriggerDateTime(
        alarm: AlarmItem,
        now: ZonedDateTime = ZonedDateTime.now()
    ): ZonedDateTime? {
        val targetTime = LocalTime.of(alarm.hour.coerceIn(0, 23), alarm.minute.coerceIn(0, 59))
        val today = now.toLocalDate()

        // 特定日付指定（繰り返し曜日なし）
        if (alarm.repeatDays.isEmpty() && alarm.specificDateEpochDay != null) {
            val specifiedDate = LocalDate.ofEpochDay(alarm.specificDateEpochDay)
            val candidate = ZonedDateTime.of(specifiedDate, targetTime, now.zone)
            if (candidate.isAfter(now)) {
                return candidate
            }
        }

        // 繰り返し曜日あり
        if (alarm.repeatDays.isNotEmpty()) {
            for (offset in 0L..370L) {
                val date = today.plusDays(offset)
                if (date.dayOfWeek.value !in alarm.repeatDays) continue
                if (alarm.excludeJapaneseHolidays && JapaneseHolidayCalendar.isJapaneseHoliday(date)) continue
                val candidate = ZonedDateTime.of(date, targetTime, now.zone)
                if (candidate.isAfter(now)) {
                    return candidate
                }
            }
            return null
        }

        // 1回のみ（今日または明日。祝日除外ONの場合は祝日をスキップ）
        for (offset in 0L..30L) {
            val date = today.plusDays(offset)
            val candidate = ZonedDateTime.of(date, targetTime, now.zone)
            if (!candidate.isAfter(now)) continue
            if (alarm.excludeJapaneseHolidays && JapaneseHolidayCalendar.isJapaneseHoliday(date)) continue
            return candidate
        }
        return null
    }

    fun formatNextOccurrenceHeader(
        alarm: AlarmItem,
        now: ZonedDateTime = ZonedDateTime.now()
    ): String {
        val next = computeNextTriggerDateTime(alarm, now) ?: return "鳴動予定なし"
        val today = now.toLocalDate()
        val nextDate = next.toLocalDate()
        val dayOfWeekJa = dayOfWeekJapanese(nextDate.dayOfWeek)
        val dateText = "${nextDate.monthValue}月${nextDate.dayOfMonth}日($dayOfWeekJa)"

        val prefix = when (nextDate) {
            today -> "今日 - "
            today.plusDays(1) -> "明日 - "
            else -> ""
        }
        val holidaySuffix = if (alarm.excludeJapaneseHolidays && nextDate != today && nextDate != today.plusDays(1)) {
            val skippedHoliday = JapaneseHolidayCalendar.getHolidayName(today.plusDays(1))
            if (skippedHoliday != null) " (${skippedHoliday}除外)" else ""
        } else {
            ""
        }
        return "$prefix$dateText$holidaySuffix"
    }

    fun formatRepeatDaysSummary(alarm: AlarmItem): String {
        if (alarm.repeatDays.isEmpty()) {
            val date = alarm.specificDateEpochDay?.let { LocalDate.ofEpochDay(it) }
            return if (date != null) {
                "${date.monthValue}/${date.dayOfMonth}(${dayOfWeekJapanese(date.dayOfWeek)})"
            } else {
                "1回のみ"
            }
        }
        if (alarm.repeatDays.size == 7) return "毎日"
        if (alarm.repeatDays == setOf(1, 2, 3, 4, 5)) return "平日"
        if (alarm.repeatDays == setOf(6, 7)) return "週末"
        // Galaxy標準の「日 月 火 水 木 金 土」順
        val order = listOf(7, 1, 2, 3, 4, 5, 6)
        return order.filter { it in alarm.repeatDays }
            .joinToString(" ") { dayOfWeekJapanese(DayOfWeek.of(it)) }
    }

    fun dayOfWeekJapanese(dow: DayOfWeek): String = when (dow) {
        DayOfWeek.SUNDAY -> "日"
        DayOfWeek.MONDAY -> "月"
        DayOfWeek.TUESDAY -> "火"
        DayOfWeek.WEDNESDAY -> "水"
        DayOfWeek.THURSDAY -> "木"
        DayOfWeek.FRIDAY -> "金"
        DayOfWeek.SATURDAY -> "土"
    }

    fun formatFullDateTime(epochMillis: Long): String {
        val dt = ZonedDateTime.ofInstant(
            java.time.Instant.ofEpochMilli(epochMillis),
            java.time.ZoneId.systemDefault()
        )
        val formatter = DateTimeFormatter.ofPattern("M/d(E) HH:mm", Locale.JAPANESE)
        return dt.format(formatter)
    }
}

/**
 * 24時間常駐サービスを使わず、AlarmManager の単発発火だけで
 * アラーム・スヌーズ・タイマーをスケジュールするスケジューラー。
 */
class AlarmScheduler(private val context: Context) {

    private val alarmManager: AlarmManager
        get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun scheduleAlarm(alarm: AlarmItem): Long? {
        if (!alarm.enabled) {
            cancelAlarm(alarm.id)
            return null
        }
        val next = AlarmScheduleCalculator.computeNextTriggerDateTime(alarm) ?: return null
        val triggerMillis = next.toInstant().toEpochMilli()
        val pendingIntent = buildAlarmPendingIntent(
            alarmId = alarm.id,
            snoozeCount = 0,
            isTimer = false
        )
        scheduleExactSingleShot(triggerMillis, pendingIntent, useAlarmClock = true)
        return triggerMillis
    }

    fun scheduleSnooze(alarm: AlarmItem, nextSnoozeCount: Int): Long {
        val triggerMillis = System.currentTimeMillis() + alarm.snoozeIntervalMinutes.coerceAtLeast(1) * 60_000L
        val pendingIntent = buildAlarmPendingIntent(
            alarmId = alarm.id,
            snoozeCount = nextSnoozeCount,
            isTimer = false,
            requestCodeSalt = 100_000
        )
        scheduleExactSingleShot(triggerMillis, pendingIntent, useAlarmClock = true)
        return triggerMillis
    }

    fun cancelAlarm(alarmId: String) {
        alarmManager.cancel(buildAlarmPendingIntent(alarmId, 0, isTimer = false))
        alarmManager.cancel(buildAlarmPendingIntent(alarmId, 1, isTimer = false, requestCodeSalt = 100_000))
    }

    fun scheduleTimer(timer: TimerItem, triggerEpochMillis: Long) {
        val pendingIntent = buildAlarmPendingIntent(
            alarmId = timer.id,
            snoozeCount = 0,
            isTimer = true,
            requestCodeSalt = 200_000
        )
        scheduleExactSingleShot(triggerEpochMillis, pendingIntent, useAlarmClock = true)
    }

    fun cancelTimer(timerId: String) {
        alarmManager.cancel(
            buildAlarmPendingIntent(
                alarmId = timerId,
                snoozeCount = 0,
                isTimer = true,
                requestCodeSalt = 200_000
            )
        )
    }

    private fun scheduleExactSingleShot(
        triggerMillis: Long,
        operation: PendingIntent,
        useAlarmClock: Boolean
    ) {
        val canExact = PermissionHelper.canScheduleExactAlarms(context)
        if (canExact && useAlarmClock) {
            // Galaxy / One UI の Doze 対策として最も確実な setAlarmClock を優先使用
            val showIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val info = AlarmManager.AlarmClockInfo(triggerMillis, showIntent)
            alarmManager.setAlarmClock(info, operation)
        } else if (canExact) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerMillis,
                operation
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerMillis,
                operation
            )
        }
    }

    private fun buildAlarmPendingIntent(
        alarmId: String,
        snoozeCount: Int,
        isTimer: Boolean,
        requestCodeSalt: Int = 0
    ): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = if (isTimer) ACTION_TIMER_TRIGGER else ACTION_ALARM_TRIGGER
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_SNOOZE_COUNT, snoozeCount)
            putExtra(EXTRA_IS_TIMER, isTimer)
        }
        val requestCode = (alarmId.hashCode() and 0x0FFFFFFF) + requestCodeSalt
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, requestCode, intent, flags)
    }

    companion object {
        const val ACTION_ALARM_TRIGGER = "com.palettealarm.app.ACTION_ALARM_TRIGGER"
        const val ACTION_TIMER_TRIGGER = "com.palettealarm.app.ACTION_TIMER_TRIGGER"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_SNOOZE_COUNT = "extra_snooze_count"
        const val EXTRA_IS_TIMER = "extra_is_timer"
    }
}
