package com.palettealarm.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.palettealarm.app.data.model.AlarmHistoryEntry
import com.palettealarm.app.data.model.AlarmItem
import com.palettealarm.app.data.model.AppSnapshot
import com.palettealarm.app.data.model.ThemePreset
import com.palettealarm.app.data.model.TimerItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.paletteAlarmDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "palette_alarm_store"
)

/**
 * 完全オフラインの DataStore + Kotlinx Serialization リポジトリ。
 * アラーム・タイマー・着せ替えテーマ・SAF URI・スキップ履歴をすべてローカル永続化します。
 */
class AppDataRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val snapshotKey = stringPreferencesKey("app_snapshot_json")

    val snapshotFlow: Flow<AppSnapshot> = context.paletteAlarmDataStore.data.map { prefs ->
        decodeSnapshot(prefs[snapshotKey])
    }

    suspend fun getSnapshot(): AppSnapshot = snapshotFlow.first()

    suspend fun updateSnapshot(transform: (AppSnapshot) -> AppSnapshot): AppSnapshot {
        var updated = AppSnapshot()
        context.paletteAlarmDataStore.edit { prefs ->
            val current = decodeSnapshot(prefs[snapshotKey])
            updated = transform(current)
            prefs[snapshotKey] = json.encodeToString(updated)
        }
        return updated
    }

    suspend fun upsertAlarm(alarm: AlarmItem): AppSnapshot = updateSnapshot { current ->
        val exists = current.alarms.any { it.id == alarm.id }
        val nextAlarms = if (exists) {
            current.alarms.map { if (it.id == alarm.id) alarm else it }
        } else {
            current.alarms + alarm
        }.sortedWith(compareBy<AlarmItem> { it.hour }.thenBy { it.minute })
        val nextGroups = if (alarm.groupName.isNotBlank() && alarm.groupName !in current.alarmGroups) {
            current.alarmGroups + alarm.groupName
        } else {
            current.alarmGroups
        }
        current.copy(alarms = nextAlarms, alarmGroups = nextGroups)
    }

    suspend fun deleteAlarm(alarmId: String): AppSnapshot = updateSnapshot { current ->
        current.copy(alarms = current.alarms.filterNot { it.id == alarmId })
    }

    suspend fun setAlarmEnabled(alarmId: String, enabled: Boolean): AppSnapshot = updateSnapshot { current ->
        current.copy(
            alarms = current.alarms.map {
                if (it.id == alarmId) it.copy(enabled = enabled) else it
            }
        )
    }

    suspend fun upsertTimer(timer: TimerItem): AppSnapshot = updateSnapshot { current ->
        val exists = current.timers.any { it.id == timer.id }
        val nextTimers = if (exists) {
            current.timers.map { if (it.id == timer.id) timer else it }
        } else {
            listOf(timer) + current.timers
        }
        current.copy(timers = nextTimers)
    }

    suspend fun deleteTimer(timerId: String): AppSnapshot = updateSnapshot { current ->
        current.copy(timers = current.timers.filterNot { it.id == timerId })
    }

    suspend fun upsertTheme(theme: ThemePreset, activate: Boolean = false): AppSnapshot = updateSnapshot { current ->
        val exists = current.themes.any { it.id == theme.id }
        val nextThemes = if (exists) {
            current.themes.map { if (it.id == theme.id) theme else it }
        } else {
            current.themes + theme
        }
        current.copy(
            themes = nextThemes,
            activeThemeId = if (activate) theme.id else current.activeThemeId
        )
    }

    suspend fun deleteTheme(themeId: String): AppSnapshot = updateSnapshot { current ->
        val target = current.themes.firstOrNull { it.id == themeId }
        if (target == null || target.isBuiltIn) return@updateSnapshot current
        val nextThemes = current.themes.filterNot { it.id == themeId }
        val nextActive = if (current.activeThemeId == themeId) {
            ThemePreset.DEFAULT_GALAXY_DARK_ID
        } else {
            current.activeThemeId
        }
        current.copy(themes = nextThemes, activeThemeId = nextActive)
    }

    suspend fun setActiveTheme(themeId: String): AppSnapshot = updateSnapshot { current ->
        if (current.themes.none { it.id == themeId }) current
        else current.copy(activeThemeId = themeId)
    }

    suspend fun addAlarmGroup(groupName: String): AppSnapshot = updateSnapshot { current ->
        val trimmed = groupName.trim()
        if (trimmed.isEmpty() || trimmed in current.alarmGroups) current
        else current.copy(alarmGroups = current.alarmGroups + trimmed)
    }

    suspend fun deleteAlarmGroup(groupName: String): AppSnapshot = updateSnapshot { current ->
        if (groupName == AlarmItem.DEFAULT_GROUP_UNASSIGNED) return@updateSnapshot current
        current.copy(
            alarmGroups = current.alarmGroups.filterNot { it == groupName },
            alarms = current.alarms.map {
                if (it.groupName == groupName) it.copy(groupName = AlarmItem.DEFAULT_GROUP_UNASSIGNED) else it
            }
        )
    }

    suspend fun appendHistory(entry: AlarmHistoryEntry): AppSnapshot = updateSnapshot { current ->
        val next = (listOf(entry) + current.history).take(200)
        current.copy(history = next)
    }

    suspend fun clearHistory(): AppSnapshot = updateSnapshot { current ->
        current.copy(history = emptyList())
    }

    suspend fun rememberHomeWifiSsid(ssid: String): AppSnapshot = updateSnapshot { current ->
        val clean = ssid.trim()
        if (clean.isEmpty() || clean in current.savedHomeWifiSsids) current
        else current.copy(savedHomeWifiSsids = listOf(clean) + current.savedHomeWifiSsids)
    }

    suspend fun updateSpotifyConfig(
        config: com.palettealarm.app.data.model.SpotifyAuthConfig
    ): AppSnapshot = updateSnapshot { current ->
        current.copy(
            spotifyConfig = config.copy(
                clientId = config.clientId.trim(),
                redirectUri = config.redirectUri.trim()
            )
        )
    }

    private fun decodeSnapshot(raw: String?): AppSnapshot {
        if (raw.isNullOrBlank()) return AppSnapshot()
        return runCatching { json.decodeFromString<AppSnapshot>(raw) }
            .getOrElse { AppSnapshot() }
    }
}
