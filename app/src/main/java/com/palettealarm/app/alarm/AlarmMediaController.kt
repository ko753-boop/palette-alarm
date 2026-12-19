package com.palettealarm.app.alarm

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.palettealarm.app.data.model.SoundSourceType
import com.palettealarm.app.data.model.SpotifyAuthConfig
import com.palettealarm.app.data.model.VibrationPattern
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveRingingSession(
    val alarmId: String,
    val alarmName: String,
    val timeLabel: String,
    val isTimer: Boolean,
    val snoozeCount: Int,
    val snoozeAllowed: Boolean,
    val openRadikoAfterDismiss: Boolean,
    val soundSource: SoundSourceType,
    val spotifyUri: String,
    val fallbackAudioUri: String?,
    val volumePercent: Int,
    val isPreview: Boolean,
    val ringingIntent: Intent?,
    val activeChannel: ActiveAudioChannel = ActiveAudioChannel.NONE,
    val statusMessage: String? = null
)

/**
 * 鳴動中のみ音声（ローカル / 標準 / Spotify）とバイブレーションを排他制御で再生し、
 * 停止・スヌーズ時に即座に解放・一時停止するコントローラ。
 *
 * - AudioExclusionStateMachine により Spotify とローカル音声の同時再生を絶対に防ぎます。
 * - activeSession StateFlow を公開し、通知アクション・鳴動画面・アプリ内停止バナーを完全同期します。
 */
object AlarmMediaController {

    private const val TAG = "AlarmMediaController"

    private val exclusion = AudioExclusionStateMachine()
    private var mediaPlayer: MediaPlayer? = null
    private var activeVibrator: Vibrator? = null

    private val _activeSession = MutableStateFlow<ActiveRingingSession?>(null)
    val activeSession: StateFlow<ActiveRingingSession?> = _activeSession.asStateFlow()

    val isRinging: Boolean
        get() = _activeSession.value != null

    /**
     * アラーム／タイマー（またはプレビュー）の鳴動セッションを開始します。
     * Spotify 指定時はまず Spotify 再生のみを試行し、試行中はローカル音声を開始しません。
     */
    fun startSession(
        context: Context,
        session: ActiveRingingSession,
        playAudio: Boolean,
        spotifyAuthConfig: SpotifyAuthConfig,
        vibrate: Boolean,
        vibrationPattern: VibrationPattern
    ) {
        val appContext = context.applicationContext
        stopAll(appContext)

        _activeSession.value = session

        if (vibrate) {
            startVibrationLoop(appContext, vibrationPattern)
        }

        if (!playAudio) {
            updateSessionState(
                channel = ActiveAudioChannel.NONE,
                statusMessage = session.statusMessage ?: "バイブレーションのみで鳴動中"
            )
            return
        }

        if (session.soundSource == SoundSourceType.SPOTIFY && session.spotifyUri.isNotBlank()) {
            val token = exclusion.beginSpotifyConnectingSession()
            updateSessionState(
                channel = ActiveAudioChannel.SPOTIFY_CONNECTING,
                statusMessage = "Spotify再生を準備中..."
            )
            SpotifyAlarmPlayer.startSpotifyOrFallback(
                context = appContext,
                rawSpotifyUri = session.spotifyUri,
                savedAuthConfig = spotifyAuthConfig,
                timeoutMs = SpotifyAlarmPlayer.DEFAULT_TIMEOUT_MS,
                onStatusChanged = { msg ->
                    if (exclusion.isCurrentToken(token)) {
                        updateSessionState(statusMessage = msg)
                    }
                },
                onSpotifyPlaying = { msg ->
                    if (exclusion.confirmSpotifyPlaying(token)) {
                        stopLocalPlayerOnly()
                        updateSessionState(
                            channel = ActiveAudioChannel.SPOTIFY_PLAYING,
                            statusMessage = msg
                        )
                    } else {
                        // すでに停止済みまたはローカルへ遷移済みなら即座に Spotify を停止
                        SpotifyAlarmPlayer.stopPlayback(appContext)
                    }
                },
                onSpotifyExternalHandoff = { msg ->
                    if (exclusion.confirmSpotifyExternalHandoff(token)) {
                        // 二重再生防止: 外部 Spotify へ引き渡し成功時はローカル音声を一切鳴らさない
                        stopLocalPlayerOnly()
                        updateSessionState(
                            channel = ActiveAudioChannel.SPOTIFY_EXTERNAL_HANDOFF,
                            statusMessage = msg
                        )
                    } else {
                        SpotifyAlarmPlayer.stopPlayback(appContext)
                    }
                },
                onFallbackToLocal = { reason ->
                    // 先に Spotify 側を停止・キャンセルしてから排他的にローカル音声へ遷移
                    SpotifyAlarmPlayer.stopPlayback(appContext)
                    if (exclusion.transitionSpotifyToLocalFallback(token)) {
                        updateSessionState(
                            channel = ActiveAudioChannel.LOCAL_AUDIO,
                            statusMessage = reason
                        )
                        startLocalAudio(appContext, session.fallbackAudioUri, session.volumePercent, token)
                    } else {
                        Log.i(TAG, "Ignored stale local fallback transition for token=$token")
                    }
                }
            )
        } else {
            val token = exclusion.beginLocalSession()
            updateSessionState(
                channel = ActiveAudioChannel.LOCAL_AUDIO,
                statusMessage = null
            )
            startLocalAudio(appContext, session.fallbackAudioUri, session.volumePercent, token)
        }
    }

    /**
     * Spotify 再生中／引き渡し中から、ユーザー操作で手動ローカル音声へ切り替えます。
     * 先に Spotify を停止してからローカル音声を開始するため二重再生は起きません。
     */
    fun switchActiveSessionToLocalManually(context: Context) {
        val current = _activeSession.value ?: return
        val appContext = context.applicationContext
        val token = exclusion.token
        SpotifyAlarmPlayer.stopPlayback(appContext)
        if (exclusion.forceSwitchToLocal(token)) {
            updateSessionState(
                channel = ActiveAudioChannel.LOCAL_AUDIO,
                statusMessage = "フォールバック用ローカル音声へ切り替えました"
            )
            startLocalAudio(appContext, current.fallbackAudioUri, current.volumePercent, token)
        }
    }

    fun playVibrateOnlyPulse(context: Context, pattern: VibrationPattern) {
        val vibrator = resolveVibrator(context.applicationContext) ?: return
        val effect = createEffect(pattern, repeat = -1)
        runCatching { vibrator.vibrate(effect) }
    }

    fun previewVibration(context: Context, pattern: VibrationPattern) {
        stopVibration()
        playVibrateOnlyPulse(context, pattern)
    }

    /**
     * ローカル音声・バイブレーション・Spotify再生・セッション状態をすべて即座に停止します。
     */
    fun stopAll(context: Context? = null) {
        exclusion.stop()
        SpotifyAlarmPlayer.stopPlayback(context)
        stopLocalPlayerOnly()
        stopVibration()
        _activeSession.value = null
    }

    private fun updateSessionState(
        channel: ActiveAudioChannel? = null,
        statusMessage: String? = null
    ) {
        val current = _activeSession.value ?: return
        _activeSession.value = current.copy(
            activeChannel = channel ?: current.activeChannel,
            statusMessage = statusMessage ?: current.statusMessage
        )
    }

    private fun startLocalAudio(
        context: Context,
        audioUriString: String?,
        volumePercent: Int,
        expectedToken: Long
    ) {
        if (!exclusion.isCurrentToken(expectedToken) || exclusion.channel != ActiveAudioChannel.LOCAL_AUDIO) {
            Log.w(TAG, "Refused to start local audio outside LOCAL_AUDIO state")
            return
        }
        val targetUri = audioUriString
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        if (targetUri != null) {
            startPlayer(context, targetUri, volumePercent)
        }
    }

    private fun stopLocalPlayerOnly() {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
    }

    private fun stopVibration() {
        runCatching { activeVibrator?.cancel() }
        activeVibrator = null
    }

    private fun startPlayer(context: Context, uri: Uri, volumePercent: Int) {
        stopLocalPlayerOnly()

        val gain = (volumePercent.coerceIn(5, 100) / 100f)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val created = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(context, uri)
                isLooping = true
                setVolume(gain, gain)
                prepare()
                start()
            }
        }.getOrElse {
            val fallback = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            if (fallback != null && fallback != uri) {
                runCatching {
                    MediaPlayer().apply {
                        setAudioAttributes(attrs)
                        setDataSource(context, fallback)
                        isLooping = true
                        setVolume(gain, gain)
                        prepare()
                        start()
                    }
                }.getOrNull()
            } else {
                null
            }
        }
        mediaPlayer = created
    }

    private fun startVibrationLoop(context: Context, pattern: VibrationPattern) {
        val vibrator = resolveVibrator(context) ?: return
        activeVibrator = vibrator
        val effect = createEffect(pattern, repeat = 0)
        runCatching { vibrator.vibrate(effect) }
    }

    private fun createEffect(pattern: VibrationPattern, repeat: Int): VibrationEffect {
        return VibrationEffect.createWaveform(pattern.timings, pattern.amplitudes, repeat)
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }
}
