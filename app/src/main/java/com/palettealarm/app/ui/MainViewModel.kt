package com.palettealarm.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.palettealarm.app.PaletteAlarmApp
import com.palettealarm.app.alarm.ConditionEvaluationResult
import com.palettealarm.app.alarm.ConditionEvaluator
import com.palettealarm.app.alarm.WifiSsidProbe
import com.palettealarm.app.data.model.AlarmConditionConfig
import com.palettealarm.app.data.model.AlarmItem
import com.palettealarm.app.data.model.AppSnapshot
import com.palettealarm.app.data.model.AudioFileItem
import com.palettealarm.app.data.model.ThemeImageSlot
import com.palettealarm.app.data.model.ThemePreset
import com.palettealarm.app.data.model.TimerItem
import com.palettealarm.app.theme.ImagePaletteAnalyzer
import com.palettealarm.app.util.AppPermissionStatus
import com.palettealarm.app.util.PermissionHelper
import com.palettealarm.app.util.UriMediaHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PaletteAlarmApp
    private val repo = app.repository
    private val scheduler = app.scheduler

    val snapshot: StateFlow<AppSnapshot> = repo.snapshotFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSnapshot()
    )

    private val _permissionStatus = MutableStateFlow(PermissionHelper.getStatus(application))
    val permissionStatus: StateFlow<AppPermissionStatus> = _permissionStatus.asStateFlow()

    private val _conditionTestResult = MutableStateFlow<ConditionEvaluationResult?>(null)
    val conditionTestResult: StateFlow<ConditionEvaluationResult?> = _conditionTestResult.asStateFlow()

    private val _isTestingConditions = MutableStateFlow(false)
    val isTestingConditions: StateFlow<Boolean> = _isTestingConditions.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val editorDraftHolder = AlarmEditorDraftHolder()
    val editingAlarm: StateFlow<AlarmItem?> = editorDraftHolder.draft

    fun refreshPermissions() {
        _permissionStatus.value = PermissionHelper.getStatus(app)
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun showToast(message: String) {
        _toastMessage.value = message
    }

    // --- アラーム編集ドラフト操作 (Single Source of Truth) ---

    fun openNewAlarmEditor() {
        editorDraftHolder.openNew()
    }

    fun openExistingAlarmEditor(alarmId: String) {
        val existing = snapshot.value.alarms.firstOrNull { it.id == alarmId }
        if (existing != null) {
            editorDraftHolder.openExisting(existing)
        } else {
            editorDraftHolder.openNew()
        }
    }

    fun ensureEditingAlarm(alarmId: String?): AlarmItem {
        val current = editorDraftHolder.draft.value
        if (current != null) return current
        val existing = alarmId?.let { id -> snapshot.value.alarms.firstOrNull { it.id == id } }
        return if (existing != null) {
            editorDraftHolder.openExisting(existing)
        } else {
            editorDraftHolder.openNew()
        }
    }

    fun updateEditingAlarmTime(hour: Int? = null, minute: Int? = null) {
        editorDraftHolder.updateTime(hour = hour, minute = minute)
    }

    fun updateEditingAlarm(transform: (AlarmItem) -> AlarmItem) {
        editorDraftHolder.update(transform)
    }

    fun saveEditingAlarm(finalHour: Int? = null, finalMinute: Int? = null) {
        val finalized = editorDraftHolder.prepareForSave(finalHour = finalHour, finalMinute = finalMinute)
            ?: return
        saveAlarm(finalized)
        editorDraftHolder.clear()
    }

    fun discardEditingAlarm() {
        editorDraftHolder.clear()
    }

    // --- アラーム操作 ---

    fun saveAlarm(alarm: AlarmItem) {
        viewModelScope.launch {
            val saved = alarm.copy(
                hour = alarm.hour.coerceIn(0, 23),
                minute = alarm.minute.coerceIn(0, 59),
                enabled = true
            )
            repo.upsertAlarm(saved)
            val triggerMillis = scheduler.scheduleAlarm(saved)
            if (saved.conditions.homeWifiSsid.isNotBlank()) {
                repo.rememberHomeWifiSsid(saved.conditions.homeWifiSsid)
            }
            _toastMessage.value = if (triggerMillis != null) {
                "アラームを保存しました (${saved.formattedTime()}・次回予約済み)"
            } else {
                "アラームを保存しました (${saved.formattedTime()})"
            }
        }
    }

    fun toggleAlarm(alarm: AlarmItem, enabled: Boolean) {
        viewModelScope.launch {
            val updated = alarm.copy(enabled = enabled)
            repo.setAlarmEnabled(alarm.id, enabled)
            if (enabled) {
                scheduler.scheduleAlarm(updated)
            } else {
                scheduler.cancelAlarm(alarm.id)
            }
        }
    }

    fun deleteAlarm(alarmId: String) {
        viewModelScope.launch {
            scheduler.cancelAlarm(alarmId)
            repo.deleteAlarm(alarmId)
            _toastMessage.value = "アラームを削除しました"
        }
    }

    fun addAlarmGroup(name: String) {
        viewModelScope.launch {
            repo.addAlarmGroup(name)
        }
    }

    fun deleteAlarmGroup(name: String) {
        viewModelScope.launch {
            repo.deleteAlarmGroup(name)
        }
    }

    // --- タイマー操作（非・常駐: AlarmManager 単発予約） ---

    fun saveTimerPreset(timer: TimerItem) {
        viewModelScope.launch {
            repo.upsertTimer(timer)
            _toastMessage.value = "タイマーを保存しました"
        }
    }

    fun startTimer(timer: TimerItem) {
        viewModelScope.launch {
            val duration = timer.remainingMillisWhenPaused ?: timer.totalDurationMillis
            if (duration <= 0L) {
                _toastMessage.value = "1秒以上に設定してください"
                return@launch
            }
            val targetEpoch = System.currentTimeMillis() + duration
            val running = timer.copy(
                targetTriggerEpochMillis = targetEpoch,
                remainingMillisWhenPaused = null
            )
            repo.upsertTimer(running)
            scheduler.scheduleTimer(running, targetEpoch)
        }
    }

    fun pauseTimer(timer: TimerItem) {
        viewModelScope.launch {
            val remaining = timer.currentRemainingMillis()
            scheduler.cancelTimer(timer.id)
            repo.upsertTimer(
                timer.copy(
                    targetTriggerEpochMillis = null,
                    remainingMillisWhenPaused = remaining.coerceAtLeast(1000L)
                )
            )
        }
    }

    fun resetTimer(timer: TimerItem) {
        viewModelScope.launch {
            scheduler.cancelTimer(timer.id)
            repo.upsertTimer(
                timer.copy(
                    targetTriggerEpochMillis = null,
                    remainingMillisWhenPaused = null
                )
            )
        }
    }

    fun deleteTimer(timerId: String) {
        viewModelScope.launch {
            scheduler.cancelTimer(timerId)
            repo.deleteTimer(timerId)
        }
    }

    // --- 着せ替えテーマ操作 ---

    fun activateTheme(themeId: String) {
        viewModelScope.launch {
            repo.setActiveTheme(themeId)
            _toastMessage.value = "着せ替えテーマを適用しました"
        }
    }

    fun saveTheme(theme: ThemePreset, activate: Boolean = true) {
        viewModelScope.launch {
            repo.upsertTheme(theme, activate = activate)
            _toastMessage.value = "テーマ「${theme.name}」を保存しました"
        }
    }

    fun deleteTheme(themeId: String) {
        viewModelScope.launch {
            repo.deleteTheme(themeId)
            _toastMessage.value = "テーマを削除しました"
        }
    }

    fun importThemeImages(
        uris: List<Uri>,
        currentTheme: ThemePreset,
        onAnalyzed: (ThemePreset) -> Unit
    ) {
        viewModelScope.launch {
            val importedSlots = uris.map { uri ->
                UriMediaHelper.takePersistableReadPermission(app, uri)
                val name = UriMediaHelper.queryDisplayName(app, uri, "画像")
                ThemeImageSlot(uri = uri.toString(), displayName = name)
            }
            if (importedSlots.isEmpty()) return@launch

            val mergedSources = (currentTheme.sourceImages + importedSlots).distinctBy { it.uri }.take(8)
            val palette = ImagePaletteAnalyzer.analyzeImages(app, mergedSources)
            val firstNew = importedSlots.first()
            val updated = currentTheme.copy(
                sourceImages = mergedSources,
                backgroundImage = currentTheme.backgroundImage ?: firstNew,
                headerImage = currentTheme.headerImage ?: mergedSources.getOrNull(1) ?: firstNew,
                iconImage = currentTheme.iconImage ?: mergedSources.last(),
                palette = palette
            )
            onAnalyzed(updated)
            _toastMessage.value = "${importedSlots.size}枚の画像からカラーパレットを自動生成しました"
        }
    }

    fun reanalyzeThemePalette(theme: ThemePreset, onAnalyzed: (ThemePreset) -> Unit) {
        viewModelScope.launch {
            val targets = listOfNotNull(theme.backgroundImage, theme.headerImage, theme.iconImage)
                .ifEmpty { theme.sourceImages }
            if (targets.isEmpty()) return@launch
            val palette = ImagePaletteAnalyzer.analyzeImages(app, targets)
            onAnalyzed(theme.copy(palette = palette))
            _toastMessage.value = "切り抜き範囲からパレットを再抽出しました"
        }
    }

    fun importAudioFile(uri: Uri): AudioFileItem {
        UriMediaHelper.takePersistableReadPermission(app, uri)
        val displayName = UriMediaHelper.queryDisplayName(app, uri, "カスタム音声")
        return AudioFileItem(uri = uri.toString(), displayName = displayName)
    }

    // --- 端末状態判定テスト & Wi-Fi SSID 取得 ---

    fun probeCurrentWifi(): WifiSsidProbe = ConditionEvaluator.probeWifiSsid(app)

    fun runConditionTest(config: AlarmConditionConfig) {
        viewModelScope.launch {
            _isTestingConditions.value = true
            try {
                _conditionTestResult.value = ConditionEvaluator.evaluate(
                    context = app,
                    config = config,
                    includeDiagnosticsWhenUnchecked = true
                )
            } finally {
                _isTestingConditions.value = false
            }
        }
    }

    fun clearConditionTestResult() {
        _conditionTestResult.value = null
    }

    fun clearHistory() {
        viewModelScope.launch {
            repo.clearHistory()
            _toastMessage.value = "履歴をすべて削除しました"
        }
    }

    fun saveSpotifyConfig(config: com.palettealarm.app.data.model.SpotifyAuthConfig) {
        viewModelScope.launch {
            repo.updateSpotifyConfig(config)
            _toastMessage.value = "Spotify連携設定を保存しました"
        }
    }
}
