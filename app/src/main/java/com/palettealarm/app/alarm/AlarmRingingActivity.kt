package com.palettealarm.app.alarm

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.palettealarm.app.PaletteAlarmApp
import com.palettealarm.app.data.model.ThemePreset
import com.palettealarm.app.data.model.VibrationPattern
import com.palettealarm.app.theme.LocalAppThemeTokens
import com.palettealarm.app.theme.PaletteAlarmTheme
import com.palettealarm.app.theme.RingingRippleOverlay
import com.palettealarm.app.theme.ThemeAmbientBackground
import com.palettealarm.app.ui.components.CroppedThemeImage
import com.palettealarm.app.ui.components.ThemeClockDisplay
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * ロック画面上にも表示可能な全画面アラーム・タイマー鳴動画面。
 * 着せ替えテーマ・抽出カラー・波紋Canvas演出・スヌーズ別画像/テーマ切り替えに対応し、
 * プレビューモードでも同じUIを実機で確認できます。
 */
class AlarmRingingActivity : ComponentActivity() {

    private var isPreview: Boolean = false
    private var alarmId: String = ""
    private var snoozeCount: Int = 0
    private var isTimer: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockScreenDisplay()

        isPreview = intent.getBooleanExtra(EXTRA_IS_PREVIEW, false)
        alarmId = intent.getStringExtra(EXTRA_ALARM_ID).orEmpty()
        snoozeCount = intent.getIntExtra(EXTRA_SNOOZE_COUNT, 0)
        isTimer = intent.getBooleanExtra(EXTRA_IS_TIMER, false)

        val alarmName = intent.getStringExtra(EXTRA_ALARM_NAME) ?: "アラーム"
        val timeLabel = intent.getStringExtra(EXTRA_TIME_LABEL) ?: "07:00"
        val snoozeAllowed = intent.getBooleanExtra(EXTRA_SNOOZE_ALLOWED, true)
        val themeId = intent.getStringExtra(EXTRA_THEME_ID)
        val overrideImageUri = intent.getStringExtra(EXTRA_OVERRIDE_IMAGE_URI)
        val playAudio = intent.getBooleanExtra(EXTRA_PLAY_AUDIO, !isPreview)
        val audioUri = intent.getStringExtra(EXTRA_AUDIO_URI)
        val volumePercent = intent.getIntExtra(EXTRA_VOLUME_PERCENT, 75)
        val vibrate = intent.getBooleanExtra(EXTRA_VIBRATE, !isPreview)
        val patternName = intent.getStringExtra(EXTRA_VIBRATION_PATTERN) ?: VibrationPattern.BASIC_CALL.name
        val vibrationPattern = runCatching { VibrationPattern.valueOf(patternName) }
            .getOrDefault(VibrationPattern.BASIC_CALL)
        val btBanner = intent.getStringExtra(EXTRA_BT_BANNER)

        if (!isPreview) {
            AlarmMediaController.startRinging(
                context = this,
                playAudio = playAudio,
                audioUriString = audioUri,
                volumePercent = volumePercent,
                vibrate = vibrate,
                vibrationPattern = vibrationPattern
            )
        }

        val app = application as PaletteAlarmApp
        setContent {
            var themePreset by remember { mutableStateOf(ThemePreset.builtInPresets().first()) }
            var previewAudioPlaying by remember { mutableStateOf(false) }

            LaunchedEffect(themeId) {
                val snapshot = app.repository.getSnapshot()
                themePreset = snapshot.resolveTheme(themeId)
            }

            PaletteAlarmTheme(themePreset = themePreset) {
                RingingScreenContent(
                    alarmName = alarmName,
                    timeLabel = timeLabel,
                    isTimer = isTimer,
                    snoozeCount = snoozeCount,
                    snoozeAllowed = snoozeAllowed,
                    isPreview = isPreview,
                    overrideImageUri = overrideImageUri,
                    btBanner = btBanner,
                    previewAudioPlaying = previewAudioPlaying,
                    onTogglePreviewAudio = {
                        if (previewAudioPlaying) {
                            AlarmMediaController.stopAll()
                            previewAudioPlaying = false
                        } else {
                            AlarmMediaController.startRinging(
                                context = this,
                                playAudio = true,
                                audioUriString = audioUri,
                                volumePercent = 45,
                                vibrate = true,
                                vibrationPattern = vibrationPattern
                            )
                            previewAudioPlaying = true
                        }
                    },
                    onSnooze = { handleSnooze() },
                    onDismiss = { handleDismiss() }
                )
            }
        }
    }

    private fun configureLockScreenDisplay() {
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            km?.requestDismissKeyguard(this, null)
        }
    }

    private fun handleSnooze() {
        AlarmMediaController.stopAll()
        if (!isPreview && !isTimer && alarmId.isNotBlank()) {
            AlarmNotificationHelper.cancelRingingNotification(this)
            val app = application as PaletteAlarmApp
            lifecycleScope.launch {
                val alarm = app.repository.getSnapshot().alarms.firstOrNull { it.id == alarmId }
                if (alarm != null && alarm.snoozeEnabled) {
                    app.scheduler.scheduleSnooze(alarm, snoozeCount + 1)
                }
                finish()
            }
        } else {
            finish()
        }
    }

    private fun handleDismiss() {
        AlarmMediaController.stopAll()
        if (!isPreview) {
            AlarmNotificationHelper.cancelRingingNotification(this)
        }
        finish()
    }

    override fun onDestroy() {
        AlarmMediaController.stopAll()
        if (!isPreview) {
            AlarmNotificationHelper.cancelRingingNotification(this)
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_ALARM_ID = "ring_alarm_id"
        const val EXTRA_ALARM_NAME = "ring_alarm_name"
        const val EXTRA_TIME_LABEL = "ring_time_label"
        const val EXTRA_IS_TIMER = "ring_is_timer"
        const val EXTRA_SNOOZE_COUNT = "ring_snooze_count"
        const val EXTRA_SNOOZE_ALLOWED = "ring_snooze_allowed"
        const val EXTRA_THEME_ID = "ring_theme_id"
        const val EXTRA_OVERRIDE_IMAGE_URI = "ring_override_image_uri"
        const val EXTRA_PLAY_AUDIO = "ring_play_audio"
        const val EXTRA_AUDIO_URI = "ring_audio_uri"
        const val EXTRA_VOLUME_PERCENT = "ring_volume_percent"
        const val EXTRA_VIBRATE = "ring_vibrate"
        const val EXTRA_VIBRATION_PATTERN = "ring_vibration_pattern"
        const val EXTRA_BT_BANNER = "ring_bt_banner"
        const val EXTRA_IS_PREVIEW = "ring_is_preview"

        fun createPreviewIntent(
            context: Context,
            themeId: String,
            timeLabel: String,
            alarmName: String,
            audioUri: String? = null
        ): Intent = Intent(context, AlarmRingingActivity::class.java).apply {
            putExtra(EXTRA_IS_PREVIEW, true)
            putExtra(EXTRA_THEME_ID, themeId)
            putExtra(EXTRA_TIME_LABEL, timeLabel)
            putExtra(EXTRA_ALARM_NAME, alarmName.ifBlank { "プレビューアラーム" })
            putExtra(EXTRA_SNOOZE_ALLOWED, true)
            putExtra(EXTRA_AUDIO_URI, audioUri)
        }
    }
}

@Composable
private fun RingingScreenContent(
    alarmName: String,
    timeLabel: String,
    isTimer: Boolean,
    snoozeCount: Int,
    snoozeAllowed: Boolean,
    isPreview: Boolean,
    overrideImageUri: String?,
    btBanner: String?,
    previewAudioPlaying: Boolean,
    onTogglePreviewAudio: () -> Unit,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    var liveTime by remember { mutableStateOf(timeLabel) }
    var dateText by remember { mutableStateOf("") }

    LaunchedEffect(isPreview, isTimer) {
        val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.JAPANESE)
        val dateFmt = DateTimeFormatter.ofPattern("M月d日 (E)", Locale.JAPANESE)
        while (true) {
            val now = ZonedDateTime.now()
            dateText = now.format(dateFmt)
            if (!isPreview && !isTimer) {
                liveTime = now.format(timeFmt)
            }
            delay(1000L)
        }
    }

    ThemeAmbientBackground(
        tokens = tokens,
        overrideBackgroundUri = overrideImageUri,
        watermarkAlphaOverride = 0.65f
    ) {
        RingingRippleOverlay(
            accentColor = tokens.primaryAccent,
            secondaryColor = tokens.secondaryAccent,
            enabled = tokens.preset.enableRingingRipple
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (isPreview) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = tokens.primaryAccent.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, tokens.primaryAccent.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = "アラーム鳴動画面プレビュー（テーマ: ${tokens.preset.name}）",
                            color = tokens.onBackground,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }

                Text(
                    text = dateText,
                    color = tokens.secondaryText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(12.dp))

                // テーマアイコンの丸抜きバッジ（設定されている場合）
                val iconSlot = tokens.preset.iconImage
                if (iconSlot != null) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(CircleShape)
                            .background(tokens.cardSurface)
                    ) {
                        CroppedThemeImage(
                            uriString = iconSlot.uri,
                            cropRect = iconSlot.cropRect,
                            contentDescription = "テーマアイコン",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                }

                ThemeClockDisplay(
                    timeText = liveTime,
                    tokens = tokens,
                    large = true
                )

                Spacer(Modifier.height(14.dp))
                Text(
                    text = alarmName,
                    color = tokens.onBackground,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                if (snoozeCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = tokens.elevatedSurface.copy(alpha = 0.85f)
                    ) {
                        Text(
                            text = "スヌーズ ${snoozeCount}回目",
                            color = tokens.primaryAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                        )
                    }
                }

                if (!btBanner.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = tokens.cardSurface.copy(alpha = 0.88f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BluetoothAudio,
                                contentDescription = null,
                                tint = tokens.primaryAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = btBanner,
                                color = tokens.onCard,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (isPreview) {
                    OutlinedButton(
                        onClick = onTogglePreviewAudio,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, tokens.primaryAccent.copy(alpha = 0.65f))
                    ) {
                        Icon(
                            imageVector = if (previewAudioPlaying) {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = null,
                            tint = tokens.primaryAccent
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = if (previewAudioPlaying) "テスト音声・バイブを停止" else "テスト音声・バイブを試す",
                            color = tokens.onBackground
                        )
                    }
                }

                if (snoozeAllowed && !isTimer) {
                    OutlinedButton(
                        onClick = onSnooze,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.5.dp, tokens.primaryAccent.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = tokens.cardSurface.copy(alpha = 0.75f),
                            contentColor = tokens.onCard
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Snooze,
                            contentDescription = null,
                            tint = tokens.primaryAccent
                        )
                        Spacer(Modifier.size(10.dp))
                        Text(
                            text = if (isPreview) "スヌーズ (プレビュー終了)" else "スヌーズ",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primaryAccent,
                        contentColor = tokens.onAccent
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AlarmOff,
                        contentDescription = null
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        text = if (isPreview) "プレビューを閉じる" else "ストップ",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
