package com.palettealarm.app.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class ConditionCheckItem(
    val label: String,
    val required: Boolean,
    val passed: Boolean,
    val detail: String,
    val usedFallback: Boolean = false
)

@Serializable
enum class TriggerOutcome(val label: String) {
    SKIPPED_SILENT("条件不一致のためスキップ"),
    VIBRATE_ONLY_MISMATCH("条件不一致のためバイブのみ"),
    PLAYED_NORMAL("通常鳴動"),
    PLAYED_BLUETOOTH_LIMITED("Bluetooth音量制限で鳴動"),
    PLAYED_BLUETOOTH_VIBRATE_ONLY("Bluetooth接続のためバイブのみ"),
    SKIPPED_HOLIDAY("祝日のためスキップ")
}

@Serializable
data class AlarmHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val alarmId: String,
    val alarmName: String,
    val scheduledTimeLabel: String,
    val isTimer: Boolean = false,
    val outcome: TriggerOutcome,
    val failedConditions: List<String> = emptyList(),
    val allChecks: List<ConditionCheckItem> = emptyList(),
    val themeId: String = ThemePreset.DEFAULT_GALAXY_DARK_ID,
    val themeMessage: String = ""
)

@Serializable
data class SpotifyAuthConfig(
    val clientId: String = "",
    val redirectUri: String = ""
)

@Serializable
data class AppSnapshot(
    val alarms: List<AlarmItem> = defaultInitialAlarms(),
    val timers: List<TimerItem> = defaultInitialTimers(),
    val themes: List<ThemePreset> = ThemePreset.builtInPresets(),
    val activeThemeId: String = ThemePreset.DEFAULT_GALAXY_DARK_ID,
    val alarmGroups: List<String> = AlarmItem.DEFAULT_GROUPS,
    val history: List<AlarmHistoryEntry> = emptyList(),
    val savedHomeWifiSsids: List<String> = emptyList(),
    val spotifyConfig: SpotifyAuthConfig = SpotifyAuthConfig()
) {
    fun resolveTheme(themeId: String?): ThemePreset {
        if (themeId != null) {
            themes.firstOrNull { it.id == themeId }?.let { return it }
        }
        return themes.firstOrNull { it.id == activeThemeId }
            ?: themes.firstOrNull()
            ?: ThemePreset.builtInPresets().first()
    }

    companion object {
        fun defaultInitialAlarms(): List<AlarmItem> = listOf(
            AlarmItem(
                id = "sample_morning_home",
                hour = 7,
                minute = 0,
                enabled = false,
                repeatDays = setOf(1, 2, 3, 4, 5),
                excludeJapaneseHolidays = true,
                name = "平日・自宅アラーム",
                groupName = "自宅用",
                conditions = AlarmConditionConfig(
                    logic = ConditionLogic.AND,
                    requireCharging = true,
                    requireWifiConnected = true,
                    mismatchAction = MismatchAction.SKIP_SILENTLY,
                    bluetoothBehavior = BluetoothAudioBehavior.LIMITED_VOLUME,
                    bluetoothVolumeLimitPercent = 30
                )
            ),
            AlarmItem(
                id = "sample_holiday",
                hour = 9,
                minute = 30,
                enabled = false,
                repeatDays = setOf(6, 7),
                excludeJapaneseHolidays = false,
                name = "休日のゆったりアラーム",
                groupName = "休日用",
                conditions = AlarmConditionConfig(
                    logic = ConditionLogic.OR,
                    requireCharging = true,
                    requireScreenOff = true,
                    mismatchAction = MismatchAction.VIBRATE_ONLY
                )
            )
        )

        fun defaultInitialTimers(): List<TimerItem> = listOf(
            TimerItem(
                id = "preset_timer_3m",
                label = "カップ麺・3分",
                hours = 0,
                minutes = 3,
                seconds = 0
            ),
            TimerItem(
                id = "preset_timer_15m",
                label = "仮眠タイマー（誤爆防止ON）",
                hours = 0,
                minutes = 15,
                seconds = 0,
                conditions = AlarmConditionConfig(
                    logic = ConditionLogic.AND,
                    requireWifiConnected = true,
                    mismatchAction = MismatchAction.VIBRATE_ONLY,
                    bluetoothBehavior = BluetoothAudioBehavior.VIBRATE_ONLY
                )
            )
        )
    }
}
