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
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import com.palettealarm.app.data.model.SoundSourceType
import com.palettealarm.app.data.model.SpotifyAuthConfig
import com.palettealarm.app.data.model.ThemePreset
import com.palettealarm.app.data.model.VibrationPattern
import com.palettealarm.app.theme.LocalAppThemeTokens
import com.palettealarm.app.theme.PaletteAlarmTheme
import com.palettealarm.app.theme.RingingRippleOverlay
import com.palettealarm.app.theme.ThemeAmbientBackground
import com.palettealarm.app.ui.components.CroppedThemeImage
import com.palettealarm.app.ui.components.ThemeClockDisplay
import com.palettealarm.app.util.ExternalAppLauncher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * ロック画面上にも表示可能な全画面アラーム・タイマー鳴動画面。
 * - AlarmMediaController.activeSession と完全同期し、通知アクションやアプリ内停止バナーから停止されたら自動終了します。
 * - Spotify とローカル音声の二重再生を防ぎつつ、手動でローカル音声へ切り替える補助ボタンも提供します。
 */
class AlarmRingingActivity : ComponentActivity() {

    private var isPreview: Boolean = false
    private var alarmId: String = ""
    private var snoozeCount: Int = 0
    private var isTimer: Boolean = false
    private var openRadikoAfterDismiss: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockScreenDisplay()
        bindIntentAndRender(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        bindIntentAndRender(intent)
    }

    private fun bindIntentAndRender(sourceIntent: Intent) {
        isPreview = sourceIntent.getBooleanExtra(EXTRA_IS_PREVIEW, false)
        alarmId = sourceIntent.getStringExtra(EXTRA_ALARM_ID).orEmpty()
        snoozeCount = sourceIntent.getIntExtra(EXTRA_SNOOZE_COUNT, 0)
        isTimer = sourceIntent.getBooleanExtra(EXTRA_IS_TIMER, false)
        openRadikoAfterDismiss = sourceIntent.getBooleanExtra(EXTRA_OPEN_RADIKO_AFTER_DISMISS, false)

        val alarmName = sourceIntent.getStringExtra(EXTRA_ALARM_NAME) ?: "アラーム"
        val timeLabel = sourceIntent.getStringExtra(EXTRA_TIME_LABEL) ?: "07:00"
        val snoozeAllowed = sourceIntent.getBooleanExtra(EXTRA_SNOOZE_ALLOWED, true)
        val themeId = sourceIntent.getStringExtra(EXTRA_THEME_ID)
        val overrideImageUri = sourceIntent.getStringExtra(EXTRA_OVERRIDE_IMAGE_URI)
        val playAudio = sourceIntent.getBooleanExtra(EXTRA_PLAY_AUDIO, !isPreview)
        val soundSourceName = sourceIntent.getStringExtra(EXTRA_SOUND_SOURCE) ?: SoundSourceType.LOCAL_OR_DEFAULT.name
        val soundSource = runCatching { SoundSourceType.valueOf(soundSourceName) }
            .getOrDefault(SoundSourceType.LOCAL_OR_DEFAULT)
        val spotifyUri = sourceIntent.getStringExtra(EXTRA_SPOTIFY_URI).orEmpty()
        val audioUri = sourceIntent.getStringExtra(EXTRA_AUDIO_URI)
        val volumePercent = sourceIntent.getIntExtra(EXTRA_VOLUME_PERCENT, 75)
        val vibrate = sourceIntent.getBooleanExtra(EXTRA_VIBRATE, !isPreview)
        val patternName = sourceIntent.getStringExtra(EXTRA_VIBRATION_PATTERN) ?: VibrationPattern.BASIC_CALL.name
        val vibrationPattern = runCatching { VibrationPattern.valueOf(patternName) }
            .getOrDefault(VibrationPattern.BASIC_CALL)
        val btBanner = sourceIntent.getStringExtra(EXTRA_BT_BANNER)

        val app = application as PaletteAlarmApp

        // AlarmReceiver からすでに同一セッションが開始済みなら二重起動しない
        if (!isPreview) {
            val currentSession = AlarmMediaController.activeSession.value
            if (currentSession == null || currentSession.alarmId != alarmId || currentSession.isPreview) {
                lifecycleScope.launch {
                    val snapshot = app.repository.getSnapshot()
                    AlarmMediaController.startSession(
                        context = this@AlarmRingingActivity,
                        session = ActiveRingingSession(
                            alarmId = alarmId,
                            alarmName = alarmName,
                            timeLabel = timeLabel,
                            isTimer = isTimer,
                            snoozeCount = snoozeCount,
                            snoozeAllowed = snoozeAllowed,
                            openRadikoAfterDismiss = openRadikoAfterDismiss,
                            soundSource = soundSource,
                            spotifyUri = spotifyUri,
                            fallbackAudioUri = audioUri,
                            volumePercent = volumePercent,
                            isPreview = false,
                            ringingIntent = sourceIntent
                        ),
                        playAudio = playAudio,
                        spotifyAuthConfig = snapshot.spotifyConfig,
                        vibrate = vibrate,
                        vibrationPattern = vibrationPattern
                    )
                }
            }
        }

        setContent {
            var themePreset by remember { mutableStateOf(ThemePreset.builtInPresets().first()) }
            var spotifyConfig by remember { mutableStateOf(SpotifyAuthConfig()) }
            var previewAudioPlaying by remember { mutableStateOf(false) }
            val activeSession by AlarmMediaController.activeSession.collectAsState()
            var sawActiveSession by remember { mutableStateOf(false) }

            LaunchedEffect(themeId) {
                val snapshot = app.repository.getSnapshot()
                themePreset = snapshot.resolveTheme(themeId)
                spotifyConfig = snapshot.spotifyConfig
            }

            // 通知アクションやアプリ内バナーから停止されたら本画面も自動で閉じる
            LaunchedEffect(activeSession, isPreview) {
                if (!isPreview) {
                    if (activeSession != null && !activeSession!!.isPreview) {
                        sawActiveSession = true
                    } else if (sawActiveSession && activeSession == null) {
                        finish()
                    }
                }
            }

            val showManualLocalFallbackButton = !isPreview &&
                (activeSession?.activeChannel == ActiveAudioChannel.SPOTIFY_EXTERNAL_HANDOFF ||
                    activeSession?.activeChannel == ActiveAudioChannel.SPOTIFY_PLAYING)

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
                    playbackStatus = activeSession?.statusMessage,
                    showManualLocalFallbackButton = showManualLocalFallbackButton,
                    openRadikoAfterDismiss = openRadikoAfterDismiss,
                    previewAudioPlaying = previewAudioPlaying,
                    onSwitchToLocalFallback = {
                        AlarmMediaController.switchActiveSessionToLocalManually(this@AlarmRingingActivity)
                    },
                    onTogglePreviewAudio = {
                        if (previewAudioPlaying) {
                            AlarmMediaController.stopAll(this@AlarmRingingActivity)
                            previewAudioPlaying = false
                        } else {
                            AlarmMediaController.startSession(
                                context = this@AlarmRingingActivity,
                                session = ActiveRingingSession(
                                    alarmId = "preview",
                                    alarmName = alarmName,
                                    timeLabel = timeLabel,
                                    isTimer = false,
                                    snoozeCount = 0,
                                    snoozeAllowed = false,
                                    openRadikoAfterDismiss = false,
                                    soundSource = soundSource,
                                    spotifyUri = spotifyUri,
                                    fallbackAudioUri = audioUri,
                                    volumePercent = 45,
                                    isPreview = true,
                                    ringingIntent = sourceIntent
                                ),
                                playAudio = true,
                                spotifyAuthConfig = spotifyConfig,
                                vibrate = true,
                                vibrationPattern = vibrationPattern
                            )
                            previewAudioPlaying = true
                        }
                    },
                    onOpenSpotify = {
                        ExternalAppLauncher.openSpotify(
                            context = this@AlarmRingingActivity,
                            spotifyUri = spotifyUri.ifBlank { null }
                        )
                    },
                    onOpenRadiko = {
                        ExternalAppLauncher.openRadiko(this@AlarmRingingActivity)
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
        AlarmMediaController.stopAll(this)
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
        AlarmMediaController.stopAll(this)
        if (!isPreview) {
            AlarmNotificationHelper.cancelRingingNotification(this)
            if (openRadikoAfterDismiss) {
                ExternalAppLauncher.openRadiko(this)
            }
        }
        finish()
    }

    override fun onDestroy() {
        // プレビュー終了時のみ自動停止。実鳴動中は画面回転や外部アプリ一時遷移で止めず、
        // 停止ボタン・通知アクション・アプリ内バナーの明示操作で確実に停止する。
        if (isPreview) {
            AlarmMediaController.stopAll(this)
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
        const val EXTRA_SOUND_SOURCE = "ring_sound_source"
        const val EXTRA_SPOTIFY_URI = "ring_spotify_uri"
        const val EXTRA_OPEN_RADIKO_AFTER_DISMISS = "ring_open_radiko_after_dismiss"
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
            audioUri: String? = null,
            soundSource: SoundSourceType = SoundSourceType.LOCAL_OR_DEFAULT,
            spotifyUri: String = ""
        ): Intent = Intent(context, AlarmRingingActivity::class.java).apply {
            putExtra(EXTRA_IS_PREVIEW, true)
            putExtra(EXTRA_THEME_ID, themeId)
            putExtra(EXTRA_TIME_LABEL, timeLabel)
            putExtra(EXTRA_ALARM_NAME, alarmName.ifBlank { "プレビューアラーム" })
            putExtra(EXTRA_SNOOZE_ALLOWED, true)
            putExtra(EXTRA_AUDIO_URI, audioUri)
            putExtra(EXTRA_SOUND_SOURCE, soundSource.name)
            putExtra(EXTRA_SPOTIFY_URI, spotifyUri)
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
    playbackStatus: String?,
    showManualLocalFallbackButton: Boolean,
    openRadikoAfterDismiss: Boolean,
    previewAudioPlaying: Boolean,
    onSwitchToLocalFallback: () -> Unit,
    onTogglePreviewAudio: () -> Unit,
    onOpenSpotify: () -> Unit,
    onOpenRadiko: () -> Unit,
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
                .padding(horizontal = 24.dp, vertical = 24.dp),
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

                if (!playbackStatus.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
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
                                imageVector = Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                tint = tokens.primaryAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = playbackStatus,
                                color = tokens.onCard,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                if (!btBanner.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (showManualLocalFallbackButton) {
                    OutlinedButton(
                        onClick = onSwitchToLocalFallback,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, tokens.secondaryAccent.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = tokens.secondaryAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("Spotifyを止めてローカル音声へ切替", fontSize = 12.sp, color = tokens.onBackground)
                    }
                }

                // 外部アプリ補助ボタン: Spotifyを開く / radikoを開く
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenSpotify,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, tokens.primaryAccent.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = tokens.cardSurface.copy(alpha = 0.72f),
                            contentColor = tokens.onCard
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            tint = tokens.primaryAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("Spotifyを開く", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }

                    OutlinedButton(
                        onClick = onOpenRadiko,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, tokens.secondaryAccent.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = tokens.cardSurface.copy(alpha = 0.72f),
                            contentColor = tokens.onCard
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Radio,
                            contentDescription = null,
                            tint = tokens.secondaryAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("radikoを開く", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }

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
                            .height(54.dp),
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
                        .height(60.dp),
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
                        text = when {
                            isPreview -> "プレビューを閉じる"
                            openRadikoAfterDismiss -> "ストップしてradikoを起動"
                            else -> "ストップ"
                        },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
