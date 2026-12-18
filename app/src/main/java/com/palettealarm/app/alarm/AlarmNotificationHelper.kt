package com.palettealarm.app.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.palettealarm.app.MainActivity
import com.palettealarm.app.R

object AlarmNotificationHelper {

    const val CHANNEL_RINGING = "palette_alarm_ringing"
    const val CHANNEL_HISTORY = "palette_alarm_history"
    const val RINGING_NOTIFICATION_ID = 41001

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val ringingChannel = NotificationChannel(
            CHANNEL_RINGING,
            "アラーム・タイマー鳴動",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "ロック画面上での全画面アラーム・タイマー表示に使用します"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
            // カスタム音声・音量制限を MediaPlayer で制御するためチャンネル標準音は無音
            setSound(null, null)
            enableVibration(false)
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

        nm.createNotificationChannel(ringingChannel)
        nm.createNotificationChannel(historyChannel)
    }

    fun showRingingFullScreenNotification(
        context: Context,
        fullScreenIntent: Intent,
        title: String,
        subtitle: String
    ) {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val fullScreenPending = PendingIntent.getActivity(
            context,
            RINGING_NOTIFICATION_ID,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_RINGING)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPending)
            .setFullScreenIntent(fullScreenPending, true)
            .build()

        nm.notify(RINGING_NOTIFICATION_ID, notification)
    }

    fun cancelRingingNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(RINGING_NOTIFICATION_ID)
    }

    fun showSilentSkipNotification(
        context: Context,
        title: String,
        message: String
    ) {
        ensureChannels(context)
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
    }
}
