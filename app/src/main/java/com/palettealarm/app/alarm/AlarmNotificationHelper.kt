package com.palettealarm.app.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.palettealarm.app.MainActivity
import com.palettealarm.app.R

object AlarmNotificationHelper {

    private const val TAG = "AlarmNotificationHelper"

    private const val LEGACY_CHANNEL_RINGING = "palette_alarm_ringing"
    /**
     * 重要度やロック画面設定はチャンネル作成後にコードから変更できないため、
     * IMPORTANCE_HIGH・バイブ有効・ロック画面公開の v2 チャンネルを使用します。
     */
    const val CHANNEL_RINGING = "palette_alarm_ringing_v2"
    const val CHANNEL_HISTORY = "palette_alarm_history"
    const val RINGING_NOTIFICATION_ID = 41001
    private const val REQUEST_CODE_FULL_SCREEN = 41010
    private const val REQUEST_CODE_ACTION_DISMISS = 41011
    private const val REQUEST_CODE_ACTION_SNOOZE = 41012

    fun ensureChannels(context: Context) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            // 旧チャンネルが残っていれば削除して設定の混乱を防止
            runCatching { nm.deleteNotificationChannel(LEGACY_CHANNEL_RINGING) }

            val existingRinging = nm.getNotificationChannel(CHANNEL_RINGING)
            if (existingRinging == null) {
                val ringingChannel = NotificationChannel(
                    CHANNEL_RINGING,
                    "アラーム・タイマー鳴動",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "ロック画面上の全画面アラーム表示および通知からの即時停止に使用します"
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setBypassDnd(true)
                    enableLights(true)
                    enableVibration(true)
                    // 音声は MediaPlayer / Spotify で排他制御するためチャンネル既定音は無音
                    setSound(null, null)
                }
                nm.createNotificationChannel(ringingChannel)
            } else if (existingRinging.importance == NotificationManager.IMPORTANCE_NONE) {
                Log.w(TAG, "Ringing notification channel ($CHANNEL_RINGING) is disabled by user")
            }

            val historyChannel = NotificationChannel(
                CHANNEL_HISTORY,
                "スキップ・誤爆防止ログ",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "外出中などでアラームをスキップした際に静かに通知します"
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(historyChannel)
        }.onFailure { t ->
            Log.e(TAG, "Failed to create notification channels", t)
        }
    }

    fun isRingingNotificationDeliverable(context: Context): Boolean {
        return runCatching {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                return false
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = nm.getNotificationChannel(CHANNEL_RINGING)
            ch == null || ch.importance != NotificationManager.IMPORTANCE_NONE
        }.getOrDefault(false)
    }

    /**
     * 鳴動開始時に最優先（音声再生より先）で発行する全画面＆停止アクション付き通知。
     * 権限未許可やチャンネル無効時でもクラッシュさせずログ出力して安全に継続します。
     */
    fun showRingingFullScreenNotification(
        context: Context,
        fullScreenIntent: Intent,
        title: String,
        subtitle: String,
        alarmId: String,
        snoozeCount: Int,
        isTimer: Boolean,
        snoozeAllowed: Boolean,
        openRadikoAfterDismiss: Boolean
    ): Boolean {
        ensureChannels(context)
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                Log.w(TAG, "Notifications are disabled for this app; cannot show ringing notification")
            }
            val channel = nm.getNotificationChannel(CHANNEL_RINGING)
            if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
                Log.w(TAG, "Channel $CHANNEL_RINGING has IMPORTANCE_NONE")
            }

            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

            val fullScreenPending = PendingIntent.getActivity(
                context,
                REQUEST_CODE_FULL_SCREEN,
                fullScreenIntent,
                piFlags
            )

            val dismissIntent = Intent(context, AlarmActionReceiver::class.java).apply {
                action = AlarmActionReceiver.ACTION_DISMISS
                putExtra(AlarmActionReceiver.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmActionReceiver.EXTRA_SNOOZE_COUNT, snoozeCount)
                putExtra(AlarmActionReceiver.EXTRA_IS_TIMER, isTimer)
                putExtra(AlarmActionReceiver.EXTRA_OPEN_RADIKO_AFTER_DISMISS, openRadikoAfterDismiss)
            }
            val dismissPending = PendingIntent.getBroadcast(
                context,
                REQUEST_CODE_ACTION_DISMISS,
                dismissIntent,
                piFlags
            )

            val builder = NotificationCompat.Builder(context, CHANNEL_RINGING)
                .setSmallIcon(R.drawable.ic_stat_alarm)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setStyle(NotificationCompat.BigTextStyle().bigText(subtitle))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(fullScreenPending)
                .setFullScreenIntent(fullScreenPending, true)
                .addAction(
                    R.drawable.ic_stat_alarm,
                    "停止",
                    dismissPending
                )

            if (snoozeAllowed && !isTimer) {
                val snoozeIntent = Intent(context, AlarmActionReceiver::class.java).apply {
                    action = AlarmActionReceiver.ACTION_SNOOZE
                    putExtra(AlarmActionReceiver.EXTRA_ALARM_ID, alarmId)
                    putExtra(AlarmActionReceiver.EXTRA_SNOOZE_COUNT, snoozeCount)
                    putExtra(AlarmActionReceiver.EXTRA_IS_TIMER, false)
                }
                val snoozePending = PendingIntent.getBroadcast(
                    context,
                    REQUEST_CODE_ACTION_SNOOZE,
                    snoozeIntent,
                    piFlags
                )
                builder.addAction(
                    R.drawable.ic_stat_alarm,
                    "スヌーズ",
                    snoozePending
                )
            }

            nm.notify(RINGING_NOTIFICATION_ID, builder.build())
            Log.i(TAG, "Posted ringing full-screen notification id=$RINGING_NOTIFICATION_ID title=$title")
            true
        } catch (se: SecurityException) {
            Log.e(TAG, "SecurityException posting ringing notification (POST_NOTIFICATIONS missing?)", se)
            false
        } catch (t: Throwable) {
            Log.e(TAG, "Unexpected error posting ringing notification", t)
            false
        }
    }

    fun cancelRingingNotification(context: Context) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(RINGING_NOTIFICATION_ID)
        }.onFailure { t ->
            Log.e(TAG, "Failed to cancel ringing notification", t)
        }
    }

    fun showSilentSkipNotification(
        context: Context,
        title: String,
        message: String
    ) {
        ensureChannels(context)
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val openApp = PendingIntent.getActivity(
                context,
                42001,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_HISTORY)
                .setSmallIcon(R.drawable.ic_stat_alarm)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .setSilent(true)
                .setContentIntent(openApp)
                .build()

            nm.notify((System.currentTimeMillis() % 10000).toInt() + 42000, notification)
        }.onFailure { t ->
            Log.e(TAG, "Failed to post silent skip notification", t)
        }
    }
}
