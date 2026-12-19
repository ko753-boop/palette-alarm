package com.palettealarm.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.palettealarm.app.PaletteAlarmApp
import com.palettealarm.app.data.holiday.JapaneseHolidayCalendar
import com.palettealarm.app.data.model.AlarmConditionConfig
import com.palettealarm.app.data.model.AlarmHistoryEntry
import com.palettealarm.app.data.model.AlarmItem
import com.palettealarm.app.data.model.AppSnapshot
import com.palettealarm.app.data.model.AudioFileItem
import com.palettealarm.app.data.model.AudioPlayMode
import com.palettealarm.app.data.model.BluetoothAudioBehavior
import com.palettealarm.app.data.model.MismatchAction
import com.palettealarm.app.data.model.SnoozeStageSlot
import com.palettealarm.app.data.model.SoundSourceType
import com.palettealarm.app.data.model.TimerItem
import com.palettealarm.app.data.model.TriggerOutcome
import com.palettealarm.app.data.model.VibrationPattern
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * AlarmManager から設定時刻に1回だけ呼び出される非・常駐レシーバー。
 * その瞬間の端末状態を評価し、条件不一致時はスキップまたはバイブのみを実行して履歴に記録します。
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID) ?: return
        val snoozeCount = intent.getIntExtra(AlarmScheduler.EXTRA_SNOOZE_COUNT, 0)
        val isTimer = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_TIMER, false)

        val pendingResult = goAsync()
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "PaletteAlarm:TriggerEvaluation"
        ).apply {
            acquire(15_000L)
        }

        val app = context.applicationContext as PaletteAlarmApp
        val repo = app.repository
        val scheduler = app.scheduler

        CoroutineScope(Dispatchers.Default).launch {
            try {
                val snapshot = repo.getSnapshot()
                if (isTimer) {
                    handleTimerTrigger(context, snapshot, alarmId, repo)
                } else {
                    handleAlarmTrigger(context, snapshot, alarmId, snoozeCount, repo, scheduler)
                }
            } finally {
                if (wakeLock.isHeld) wakeLock.release()
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleAlarmTrigger(
        context: Context,
        snapshot: AppSnapshot,
        alarmId: String,
        snoozeCount: Int,
        repo: com.palettealarm.app.data.repository.AppDataRepository,
        scheduler: AlarmScheduler
    ) {
        val alarm = snapshot.alarms.firstOrNull { it.id == alarmId } ?: return
        if (!alarm.enabled && snoozeCount == 0) return

        // 次回スケジュール更新（繰り返しなら次回を再予約、1回のみなら初回鳴動後にOFF）
        if (snoozeCount == 0) {
            if (alarm.repeatDays.isNotEmpty()) {
                scheduler.scheduleAlarm(alarm)
            } else {
                repo.setAlarmEnabled(alarm.id, false)
            }
        }

        // 念のため祝日除外の二重チェック
        if (snoozeCount == 0 && alarm.excludeJapaneseHolidays && JapaneseHolidayCalendar.isJapaneseHoliday(LocalDate.now())) {
            val theme = snapshot.resolveTheme(alarm.themeId)
            val holidayName = JapaneseHolidayCalendar.getHolidayName(LocalDate.now()) ?: "祝日"
            repo.appendHistory(
                AlarmHistoryEntry(
                    alarmId = alarm.id,
                    alarmName = alarm.name.ifBlank { "アラーム" },
                    scheduledTimeLabel = alarm.formattedTime(),
                    outcome = TriggerOutcome.SKIPPED_HOLIDAY,
                    failedConditions = listOf("日本の祝日 ($holidayName) のため除外"),
                    themeId = theme.id,
                    themeMessage = theme.skipMessage
                )
            )
            return
        }

        val eval = ConditionEvaluator.evaluate(context, alarm.conditions)
        val snoozeSlot = resolveSnoozeSlot(alarm, snoozeCount)
        val resolvedThemeId = snoozeSlot?.overrideThemeId ?: alarm.themeId
        val theme = snapshot.resolveTheme(resolvedThemeId)
        val displayName = alarm.name.ifBlank { "アラーム" }

        if (!eval.matched) {
            handleConditionMismatch(
                context = context,
                repo = repo,
                id = alarm.id,
                name = displayName,
                timeLabel = alarm.formattedTime(),
                isTimer = false,
                conditions = alarm.conditions,
                vibrationPattern = alarm.vibrationPattern,
                eval = eval,
                themeId = theme.id,
                themeMessage = theme.skipMessage
            )
            return
        }

        val audioUri = snoozeSlot?.overrideAudioUri ?: pickAudioUri(
            files = alarm.audioFiles,
            playMode = alarm.audioPlayMode,
            selectedAudioId = alarm.selectedAudioId
        )

        val effectiveSoundSource = if (snoozeSlot?.overrideAudioUri != null) {
            SoundSourceType.LOCAL_OR_DEFAULT
        } else {
            alarm.soundSource
        }

        dispatchRinging(
            context = context,
            repo = repo,
            id = alarm.id,
            name = displayName,
            timeLabel = alarm.formattedTime(),
            isTimer = false,
            snoozeCount = snoozeCount,
            snoozeAllowed = alarm.snoozeEnabled && (alarm.snoozeMaxCount <= 0 || snoozeCount < alarm.snoozeMaxCount),
            soundEnabled = alarm.soundEnabled,
            soundSource = effectiveSoundSource,
            spotifyUri = alarm.spotifyUri,
            openRadikoAfterDismiss = alarm.openRadikoAfterDismiss,
            audioUri = audioUri,
            volumePercent = alarm.volumePercent,
            vibrationEnabled = alarm.vibrationEnabled,
            vibrationPattern = alarm.vibrationPattern,
            conditions = alarm.conditions,
            eval = eval,
            themeId = theme.id,
            overrideImageUri = snoozeSlot?.overrideImageUri,
            themeMessage = theme.skipMessage
        )
    }

    private suspend fun handleTimerTrigger(
        context: Context,
        snapshot: AppSnapshot,
        timerId: String,
        repo: com.palettealarm.app.data.repository.AppDataRepository
    ) {
        val timer: TimerItem = snapshot.timers.firstOrNull { it.id == timerId } ?: return
        // 終了したので実行中フラグをクリア
        repo.upsertTimer(timer.copy(targetTriggerEpochMillis = null, remainingMillisWhenPaused = null))

        val eval = ConditionEvaluator.evaluate(context, timer.conditions)
        val theme = snapshot.resolveTheme(timer.themeId)
        val timeLabel = "%02d:%02d:%02d".format(timer.hours, timer.minutes, timer.seconds)

        if (!eval.matched) {
            handleConditionMismatch(
                context = context,
                repo = repo,
                id = timer.id,
                name = timer.label.ifBlank { "タイマー" },
                timeLabel = timeLabel,
                isTimer = true,
                conditions = timer.conditions,
                vibrationPattern = timer.vibrationPattern,
                eval = eval,
                themeId = theme.id,
                themeMessage = theme.skipMessage
            )
            return
        }

        val audioUri = pickAudioUri(
            files = timer.audioFiles,
            playMode = timer.audioPlayMode,
            selectedAudioId = timer.selectedAudioId
        )

        dispatchRinging(
            context = context,
            repo = repo,
            id = timer.id,
            name = timer.label.ifBlank { "タイマー" },
            timeLabel = timeLabel,
            isTimer = true,
            snoozeCount = 0,
            snoozeAllowed = false,
            soundEnabled = timer.soundEnabled,
            audioUri = audioUri,
            volumePercent = timer.volumePercent,
            vibrationEnabled = timer.vibrationEnabled,
            vibrationPattern = timer.vibrationPattern,
            conditions = timer.conditions,
            eval = eval,
            themeId = theme.id,
            overrideImageUri = null,
            themeMessage = theme.skipMessage
        )
    }

    private suspend fun handleConditionMismatch(
        context: Context,
        repo: com.palettealarm.app.data.repository.AppDataRepository,
        id: String,
        name: String,
        timeLabel: String,
        isTimer: Boolean,
        conditions: AlarmConditionConfig,
        vibrationPattern: VibrationPattern,
        eval: ConditionEvaluationResult,
        themeId: String,
        themeMessage: String
    ) {
        val outcome = when (conditions.mismatchAction) {
            MismatchAction.SKIP_SILENTLY -> TriggerOutcome.SKIPPED_SILENT
            MismatchAction.VIBRATE_ONLY -> TriggerOutcome.VIBRATE_ONLY_MISMATCH
        }

        if (conditions.mismatchAction == MismatchAction.VIBRATE_ONLY) {
            AlarmMediaController.playVibrateOnlyPulse(context, vibrationPattern)
        }

        repo.appendHistory(
            AlarmHistoryEntry(
                alarmId = id,
                alarmName = name,
                scheduledTimeLabel = timeLabel,
                isTimer = isTimer,
                outcome = outcome,
                failedConditions = eval.failedLabels,
                allChecks = eval.checks,
                themeId = themeId,
                themeMessage = themeMessage
            )
        )

        AlarmNotificationHelper.showSilentSkipNotification(
            context = context,
            title = if (outcome == TriggerOutcome.SKIPPED_SILENT) {
                "スキップしました: $name ($timeLabel)"
            } else {
                "バイブのみで通知: $name ($timeLabel)"
            },
            message = buildString {
                if (themeMessage.isNotBlank()) append("$themeMessage\n")
                if (eval.failedLabels.isNotEmpty()) {
                    append("不一致条件: ${eval.failedLabels.joinToString(" / ")}")
                }
            }
        )
    }

    private suspend fun dispatchRinging(
        context: Context,
        repo: com.palettealarm.app.data.repository.AppDataRepository,
        id: String,
        name: String,
        timeLabel: String,
        isTimer: Boolean,
        snoozeCount: Int,
        snoozeAllowed: Boolean,
        soundEnabled: Boolean,
        soundSource: SoundSourceType = SoundSourceType.LOCAL_OR_DEFAULT,
        spotifyUri: String = "",
        openRadikoAfterDismiss: Boolean = false,
        audioUri: String?,
        volumePercent: Int,
        vibrationEnabled: Boolean,
        vibrationPattern: VibrationPattern,
        conditions: AlarmConditionConfig,
        eval: ConditionEvaluationResult,
        themeId: String,
        overrideImageUri: String?,
        themeMessage: String
    ) {
        var playAudio = soundEnabled
        var effectiveVolume = volumePercent
        var effectiveVibrate = vibrationEnabled
        var outcome = TriggerOutcome.PLAYED_NORMAL
        var btBanner: String? = null

        if (eval.isBluetoothAudioConnected) {
            when (conditions.bluetoothBehavior) {
                BluetoothAudioBehavior.NORMAL -> Unit
                BluetoothAudioBehavior.VIBRATE_ONLY -> {
                    playAudio = false
                    effectiveVibrate = true
                    outcome = TriggerOutcome.PLAYED_BLUETOOTH_VIBRATE_ONLY
                    btBanner = "Bluetooth接続中 (${eval.bluetoothDeviceName ?: "イヤホン"}) のためバイブのみ"
                }
                BluetoothAudioBehavior.LIMITED_VOLUME -> {
                    effectiveVolume = minOf(volumePercent, conditions.bluetoothVolumeLimitPercent)
                    outcome = TriggerOutcome.PLAYED_BLUETOOTH_LIMITED
                    btBanner = "Bluetooth接続中のため音量制限 (${effectiveVolume}%)"
                }
            }
        }

        repo.appendHistory(
            AlarmHistoryEntry(
                alarmId = id,
                alarmName = name,
                scheduledTimeLabel = timeLabel,
                isTimer = isTimer,
                outcome = outcome,
                failedConditions = emptyList(),
                allChecks = eval.checks,
                themeId = themeId,
                themeMessage = themeMessage
            )
        )

        val ringingIntent = Intent(context, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(AlarmRingingActivity.EXTRA_ALARM_ID, id)
            putExtra(AlarmRingingActivity.EXTRA_ALARM_NAME, name)
            putExtra(AlarmRingingActivity.EXTRA_TIME_LABEL, timeLabel)
            putExtra(AlarmRingingActivity.EXTRA_IS_TIMER, isTimer)
            putExtra(AlarmRingingActivity.EXTRA_SNOOZE_COUNT, snoozeCount)
            putExtra(AlarmRingingActivity.EXTRA_SNOOZE_ALLOWED, snoozeAllowed)
            putExtra(AlarmRingingActivity.EXTRA_THEME_ID, themeId)
            putExtra(AlarmRingingActivity.EXTRA_OVERRIDE_IMAGE_URI, overrideImageUri)
            putExtra(AlarmRingingActivity.EXTRA_PLAY_AUDIO, playAudio)
            putExtra(AlarmRingingActivity.EXTRA_SOUND_SOURCE, soundSource.name)
            putExtra(AlarmRingingActivity.EXTRA_SPOTIFY_URI, spotifyUri)
            putExtra(AlarmRingingActivity.EXTRA_OPEN_RADIKO_AFTER_DISMISS, openRadikoAfterDismiss)
            putExtra(AlarmRingingActivity.EXTRA_AUDIO_URI, audioUri)
            putExtra(AlarmRingingActivity.EXTRA_VOLUME_PERCENT, effectiveVolume)
            putExtra(AlarmRingingActivity.EXTRA_VIBRATE, effectiveVibrate)
            putExtra(AlarmRingingActivity.EXTRA_VIBRATION_PATTERN, vibrationPattern.name)
            putExtra(AlarmRingingActivity.EXTRA_BT_BANNER, btBanner)
            putExtra(AlarmRingingActivity.EXTRA_IS_PREVIEW, false)
        }

        // 1. 最優先: 音声再生開始よりも先に、停止/スヌーズアクション付き最大優先度通知を発行する
        AlarmNotificationHelper.showRingingFullScreenNotification(
            context = context,
            fullScreenIntent = ringingIntent,
            title = if (isTimer) "タイマー終了: $name" else "$timeLabel $name",
            subtitle = btBanner ?: if (snoozeCount > 0) "スヌーズ ${snoozeCount}回目 — タップまたは下のボタンで停止" else "タップして全画面表示 / 下のボタンから即停止",
            alarmId = id,
            snoozeCount = snoozeCount,
            isTimer = isTimer,
            snoozeAllowed = snoozeAllowed,
            openRadikoAfterDismiss = openRadikoAfterDismiss
        )

        // 2. 排他制御付きで鳴動セッションを開始（全画面ActivityがOSに制限されても音・停止導線が維持される）
        val snapshotForAuth = repo.getSnapshot()
        AlarmMediaController.startSession(
            context = context.applicationContext,
            session = ActiveRingingSession(
                alarmId = id,
                alarmName = name,
                timeLabel = timeLabel,
                isTimer = isTimer,
                snoozeCount = snoozeCount,
                snoozeAllowed = snoozeAllowed,
                openRadikoAfterDismiss = openRadikoAfterDismiss,
                soundSource = soundSource,
                spotifyUri = spotifyUri,
                fallbackAudioUri = audioUri,
                volumePercent = effectiveVolume,
                isPreview = false,
                ringingIntent = ringingIntent
            ),
            playAudio = playAudio,
            spotifyAuthConfig = snapshotForAuth.spotifyConfig,
            vibrate = effectiveVibrate,
            vibrationPattern = vibrationPattern
        )

        // 3. FullScreenIntent に加えて直接起動も試行（ロック画面・フォアグラウンド許可環境向け）
        runCatching { context.startActivity(ringingIntent) }
    }

    private fun resolveSnoozeSlot(alarm: AlarmItem, snoozeCount: Int): SnoozeStageSlot? {
        if (snoozeCount <= 0) return null
        val targetIndex = if (snoozeCount == 1) 1 else 2
        return alarm.snoozeSlots.firstOrNull { it.snoozeIndex == targetIndex }
    }

    private fun pickAudioUri(
        files: List<AudioFileItem>,
        playMode: AudioPlayMode,
        selectedAudioId: String?
    ): String? {
        if (files.isEmpty()) return null
        return when (playMode) {
            AudioPlayMode.RANDOM -> files.random().uri
            AudioPlayMode.FIXED -> (files.firstOrNull { it.id == selectedAudioId } ?: files.first()).uri
        }
    }
}
