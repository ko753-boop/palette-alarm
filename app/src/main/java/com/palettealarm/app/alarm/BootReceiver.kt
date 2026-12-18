package com.palettealarm.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.palettealarm.app.PaletteAlarmApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 端末再起動・時刻変更・正確なアラーム権限変更時のみ単発で動作し、
 * 有効なアラームと実行中タイマーを AlarmManager へ再登録します。
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val app = context.applicationContext as PaletteAlarmApp
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val snapshot = app.repository.getSnapshot()
                snapshot.alarms.filter { it.enabled }.forEach { alarm ->
                    app.scheduler.scheduleAlarm(alarm)
                }
                val now = System.currentTimeMillis()
                snapshot.timers.forEach { timer ->
                    val target = timer.targetTriggerEpochMillis
                    if (target != null && target > now) {
                        app.scheduler.scheduleTimer(timer, target)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
