package com.palettealarm.app.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.palettealarm.app.data.model.SoundSourceType
import com.palettealarm.app.data.model.SpotifyAuthConfig
import com.palettealarm.app.data.model.VibrationPattern

/**
 * 鳴動中のみ音声（ローカル / 標準 / Spotify）とバイブレーションを再生し、
 * 停止・スヌーズ時に即座に解放・一時停止するコントローラ。
 * 常駐サービスは一切保持しません。
 */
object AlarmMediaController {

    private var mediaPlayer: MediaPlayer? = null
    private var activeVibrator: Vibrator? = null

    fun startRinging(
        context: Context,
        playAudio: Boolean,
        audioUriString: String?,
        volumePercent: Int,
        vibrate: Boolean,
        vibrationPattern: VibrationPattern
    ) {
        stopAll(context)

        if (playAudio) {
            startLocalAudio(context.applicationContext, audioUriString, volumePercent)
        }

        if (vibrate) {
            startVibrationLoop(context.applicationContext, vibrationPattern)
        }
    }

    /**
     * サウンドソース（ローカル または Spotify）に応じて鳴動を開始します。
     * Spotify 指定時は App Remote SDK (AAR配置時) で再生を試行し、
     * 未接続・未インストール・認証エラー・5秒タイムアウト時は自動的にローカル/標準音声へフォールバックします。
     */
    fun startRingingWithSource(
        context: Context,
        playAudio: Boolean,
        soundSource: SoundSourceType,
        spotifyUri: String?,
        spotifyAuthConfig: SpotifyAuthConfig,
        fallbackAudioUriString: String?,
        volumePercent: Int,
        vibrate: Boolean,
        vibrationPattern: VibrationPattern,
        onStatusChanged: (String) -> Unit = {}
    ) {
        stopAll(context)

        if (vibrate) {
            startVibrationLoop(context.applicationContext, vibrationPattern)
        }

        if (!playAudio) return

        if (soundSource == SoundSourceType.SPOTIFY && !spotifyUri.isNullOrBlank()) {
            SpotifyAlarmPlayer.startSpotifyOrFallback(
                context = context.applicationContext,
                rawSpotifyUri = spotifyUri,
                savedAuthConfig = spotifyAuthConfig,
                timeoutMs = SpotifyAlarmPlayer.DEFAULT_TIMEOUT_MS,
                onStatusChanged = onStatusChanged,
                onFallbackToLocal = {
                    startLocalAudio(context.applicationContext, fallbackAudioUriString, volumePercent)
                }
            )
        } else {
            startLocalAudio(context.applicationContext, fallbackAudioUriString, volumePercent)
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

    fun stopAll(context: Context? = null) {
        SpotifyAlarmPlayer.stopPlayback(context)
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
        stopVibration()
    }

    private fun startLocalAudio(context: Context, audioUriString: String?, volumePercent: Int) {
        val targetUri = audioUriString
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        if (targetUri != null) {
            startPlayer(context, targetUri, volumePercent)
        }
    }

    private fun stopVibration() {
        runCatching { activeVibrator?.cancel() }
        activeVibrator = null
    }

    private fun startPlayer(context: Context, uri: Uri, volumePercent: Int) {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null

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
            // SAF URIが削除されていた場合などは標準アラーム音へフォールバック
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
