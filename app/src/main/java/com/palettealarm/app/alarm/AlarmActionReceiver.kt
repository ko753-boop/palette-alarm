package com.palettealarm.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.palettealarm.app.PaletteAlarmApp
import com.palettealarm.app.util.ExternalAppLauncher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 通知センターの「停止」「スヌーズ」アクションボタンを処理するレシーバー。
 * 全画面 UI が開かなかった場合でも、通知から 1 タップで確実に音声・バイブ・Spotify を停止できます。
 */
class AlarmActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val alarmId = intent.getStringExtra(EXTRA_ALARM_ID).orEmpty()
        val snoozeCount = intent.getIntExtra(EXTRA_SNOOZE_COUNT, 0)
        val isTimer = intent.getBooleanExtra(EXTRA_IS_TIMER, false)
        val openRadikoAfterDismiss = intent.getBooleanExtra(EXTRA_OPEN_RADIKO_AFTER_DISMISS, false)

        Log.i(TAG, "Received notification action=$action alarmId=$alarmId isTimer=$isTimer")

        // 1. まずローカル音声・バイブ・Spotify を即座に全停止し、鳴動通知も消去
        AlarmMediaController.stopAll(context)
        AlarmNotificationHelper.cancelRingingNotification(context)

        when (action) {
            ACTION_DISMISS -> {
                if (openRadikoAfterDismiss) {
                    ExternalAppLauncher.openRadiko(context)
                }
            }
            ACTION_SNOOZE -> {
                if (!isTimer && alarmId.isNotBlank()) {
                    val pendingResult = goAsync()
                    val app = context.applicationContext as PaletteAlarmApp
                    CoroutineScope(Dispatchers.Default).launch {
                        try {
                            val alarm = app.repository.getSnapshot().alarms.firstOrNull { it.id == alarmId }
                            if (alarm != null && alarm.snoozeEnabled) {
                                app.scheduler.scheduleSnooze(alarm, snoozeCount + 1)
                            }
                        } catch (t: Throwable) {
                            Log.e(TAG, "Failed to schedule snooze from notification action", t)
                        } finally {
                            pendingResult.finish()
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "AlarmActionReceiver"
        const val ACTION_DISMISS = "com.palettealarm.app.ACTION_NOTIFICATION_DISMISS"
        const val ACTION_SNOOZE = "com.palettealarm.app.ACTION_NOTIFICATION_SNOOZE"
        const val EXTRA_ALARM_ID = "action_alarm_id"
        const val EXTRA_SNOOZE_COUNT = "action_snooze_count"
        const val EXTRA_IS_TIMER = "action_is_timer"
        const val EXTRA_OPEN_RADIKO_AFTER_DISMISS = "action_open_radiko_after_dismiss"
    }
}
