package com.palettealarm.app.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class SoundSourceType(val label: String) {
    LOCAL_OR_DEFAULT("ローカル音声 / 標準音"),
    SPOTIFY("Spotify")
}

@Serializable
enum class AudioPlayMode(val label: String) {
    FIXED("固定再生"),
    RANDOM("ランダム再生")
}

@Serializable
enum class VibrationPattern(
    val label: String,
    val description: String,
    val timings: LongArray,
    val amplitudes: IntArray
) {
    BASIC_CALL(
        label = "ベーシックコール",
        description = "標準的な一定リズム",
        timings = longArrayOf(0, 500, 350, 500, 350),
        amplitudes = intArrayOf(0, 220, 0, 220, 0)
    ),
    HEARTBEAT(
        label = "ハートビート",
        description = "ドクン・ドクンと脈打つリズム",
        timings = longArrayOf(0, 150, 100, 220, 550),
        amplitudes = intArrayOf(0, 200, 0, 255, 0)
    ),
    TICKTOCK(
        label = "ティックトック",
        description = "軽快な短音パルス",
        timings = longArrayOf(0, 120, 160, 120, 160, 240, 300),
        amplitudes = intArrayOf(0, 180, 0, 180, 0, 240, 0)
    ),
    WALTZ(
        label = "ワルツ",
        description = "3拍子のやわらかな振動",
        timings = longArrayOf(0, 300, 180, 140, 160, 140, 420),
        amplitudes = intArrayOf(0, 230, 0, 140, 0, 140, 0)
    ),
    ZIGZAG(
        label = "ジグザグ",
        description = "メリハリのある強弱パターン",
        timings = longArrayOf(0, 200, 100, 450, 120, 180, 280),
        amplitudes = intArrayOf(0, 255, 0, 180, 0, 255, 0)
    ),
    GENTLE_PULSE(
        label = "ジェントルパルス",
        description = "控えめな優しい振動",
        timings = longArrayOf(0, 380, 520, 380, 520),
        amplitudes = intArrayOf(0, 120, 0, 120, 0)
    )
}

@Serializable
data class AudioFileItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: String,
    val displayName: String
)

@Serializable
data class SnoozeStageSlot(
    val snoozeIndex: Int, // 1 = 1回目スヌーズ, 2 = 2回目以降
    val overrideThemeId: String? = null,
    val overrideImageUri: String? = null,
    val overrideAudioUri: String? = null,
    val overrideAudioName: String? = null
)

@Serializable
enum class ConditionLogic(val label: String) {
    AND("すべて一致 (AND)"),
    OR("いずれか一致 (OR)")
}

@Serializable
enum class ChargingTypeFilter(val label: String) {
    ANY("すべての充電方式 (AC/USB/ワイヤレス)"),
    AC_ONLY("AC充電器のみ"),
    AC_OR_WIRELESS("ACまたはワイヤレス充電"),
    USB_ONLY("USB充電のみ")
}

@Serializable
enum class MismatchAction(val label: String, val shortLabel: String) {
    SKIP_SILENTLY("完全に鳴らさない（スキップ＆履歴記録）", "スキップ"),
    VIBRATE_ONLY("音声なしでバイブレーションのみ", "バイブのみ")
}

@Serializable
enum class BluetoothAudioBehavior(val label: String, val shortLabel: String) {
    NORMAL("通常どおり再生", "通常再生"),
    VIBRATE_ONLY("Bluetooth接続時はバイブのみ", "BT時バイブ"),
    LIMITED_VOLUME("Bluetooth接続時は音量制限して再生", "BT時音量制限")
}

@Serializable
data class AlarmConditionConfig(
    val logic: ConditionLogic = ConditionLogic.AND,
    val requireCharging: Boolean = false,
    val chargingTypeFilter: ChargingTypeFilter = ChargingTypeFilter.ANY,
    val requireWifiConnected: Boolean = false,
    val requireHomeWifiSsid: Boolean = false,
    val homeWifiSsid: String = "",
    val requireScreenOff: Boolean = false,
    val requireDeviceStill: Boolean = false,
    val requireDarkEnvironment: Boolean = false,
    val darkLuxThreshold: Float = 15f,
    val mismatchAction: MismatchAction = MismatchAction.SKIP_SILENTLY,
    val bluetoothBehavior: BluetoothAudioBehavior = BluetoothAudioBehavior.LIMITED_VOLUME,
    val bluetoothVolumeLimitPercent: Int = 35
) {
    fun hasAnyActiveCondition(): Boolean =
        requireCharging ||
            requireWifiConnected ||
            requireHomeWifiSsid ||
            requireScreenOff ||
            requireDeviceStill ||
            requireDarkEnvironment

    fun summaryText(): String {
        val parts = buildList {
            if (requireCharging) add("充電中")
            if (requireHomeWifiSsid && homeWifiSsid.isNotBlank()) {
                add("Wi-Fi:$homeWifiSsid")
            } else if (requireWifiConnected) {
                add("Wi-Fi接続")
            }
            if (requireScreenOff) add("画面消灯")
            if (requireDeviceStill) add("静止")
            if (requireDarkEnvironment) add("暗所")
        }
        if (parts.isEmpty()) return "条件なし（常に鳴動）"
        val joiner = if (logic == ConditionLogic.AND) " かつ " else " または "
        return "${parts.joinToString(joiner)} / 不一致時: ${mismatchAction.shortLabel}"
    }
}

@Serializable
data class AlarmItem(
    val id: String = UUID.randomUUID().toString(),
    val hour: Int = 7,
    val minute: Int = 0,
    val enabled: Boolean = true,
    /** ISO-8601 day of week values: 1=Monday .. 7=Sunday */
    val repeatDays: Set<Int> = emptySet(),
    /** Optional specific date as LocalDate.toEpochDay() when repeatDays is empty */
    val specificDateEpochDay: Long? = null,
    val excludeJapaneseHolidays: Boolean = false,
    val name: String = "",
    val groupName: String = DEFAULT_GROUP_UNASSIGNED,
    val soundEnabled: Boolean = true,
    val soundSource: SoundSourceType = SoundSourceType.LOCAL_OR_DEFAULT,
    val spotifyUri: String = "",
    val spotifyLabel: String = "",
    val audioPlayMode: AudioPlayMode = AudioPlayMode.FIXED,
    val audioFiles: List<AudioFileItem> = emptyList(),
    val selectedAudioId: String? = null,
    val volumePercent: Int = 75,
    val vibrationEnabled: Boolean = true,
    val vibrationPattern: VibrationPattern = VibrationPattern.BASIC_CALL,
    val snoozeEnabled: Boolean = true,
    val snoozeIntervalMinutes: Int = 5,
    val snoozeMaxCount: Int = 3, // -1 means unlimited
    val snoozeSlots: List<SnoozeStageSlot> = listOf(
        SnoozeStageSlot(snoozeIndex = 1),
        SnoozeStageSlot(snoozeIndex = 2)
    ),
    val themeId: String? = null,
    val openRadikoAfterDismiss: Boolean = false,
    val conditions: AlarmConditionConfig = AlarmConditionConfig()
) {
    fun soundSummary(): String {
        if (!soundEnabled) return "サイレント"
        if (soundSource == SoundSourceType.SPOTIFY) {
            return when {
                spotifyLabel.isNotBlank() -> "Spotify: $spotifyLabel"
                spotifyUri.isNotBlank() -> "Spotify ($spotifyUri)"
                else -> "Spotify（URI未設定 → フォールバック）"
            }
        }
        return localFallbackSoundSummary()
    }

    fun localFallbackSoundSummary(): String {
        if (audioFiles.isEmpty()) return "端末の標準アラーム音"
        return when (audioPlayMode) {
            AudioPlayMode.RANDOM -> "ランダム (${audioFiles.size}曲)"
            AudioPlayMode.FIXED -> {
                val selected = audioFiles.firstOrNull { it.id == selectedAudioId } ?: audioFiles.first()
                selected.displayName
            }
        }
    }

    fun snoozeSummary(): String {
        if (!snoozeEnabled) return "OFF"
        val countLabel = if (snoozeMaxCount <= 0) "無制限" else "${snoozeMaxCount}回"
        return "${snoozeIntervalMinutes}分、$countLabel"
    }

    fun formattedTime(): String = "%02d:%02d".format(hour, minute)

    companion object {
        const val DEFAULT_GROUP_UNASSIGNED = "未割り当て"
        val DEFAULT_GROUPS = listOf("未割り当て", "自宅用", "平日用", "休日用")
    }
}

@Serializable
data class TimerItem(
    val id: String = UUID.randomUUID().toString(),
    val label: String = "カスタムタイマー",
    val hours: Int = 0,
    val minutes: Int = 5,
    val seconds: Int = 0,
    /** 非・常駐設計: AlarmManager に予約した終了時刻(Epoch ms)。null は停止中 */
    val targetTriggerEpochMillis: Long? = null,
    val remainingMillisWhenPaused: Long? = null,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val vibrationPattern: VibrationPattern = VibrationPattern.BASIC_CALL,
    val audioFiles: List<AudioFileItem> = emptyList(),
    val audioPlayMode: AudioPlayMode = AudioPlayMode.FIXED,
    val selectedAudioId: String? = null,
    val volumePercent: Int = 75,
    val themeId: String? = null,
    val conditions: AlarmConditionConfig = AlarmConditionConfig()
) {
    val totalDurationMillis: Long
        get() = ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L

    val isRunning: Boolean
        get() = targetTriggerEpochMillis != null

    val isPaused: Boolean
        get() = targetTriggerEpochMillis == null && remainingMillisWhenPaused != null

    fun currentRemainingMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return when {
            targetTriggerEpochMillis != null -> (targetTriggerEpochMillis - nowMillis).coerceAtLeast(0L)
            remainingMillisWhenPaused != null -> remainingMillisWhenPaused.coerceAtLeast(0L)
            else -> totalDurationMillis
        }
    }
}
