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
import com.palettealarm.app.data.model.VibrationPattern

/**
 * 鳴動中のみ音声とバイブレーションを再生し、停止・スヌーズ時に即座に解放するコントローラ。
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
        stopAll()

        if (playAudio) {
            val targetUri = audioUriString
                ?.takeIf { it.isNotBlank() }
                ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

            if (targetUri != null) {
                startPlayer(context.applicationContext, targetUri, volumePercent)
            }
        }

        if (vibrate) {
            startVibrationLoop(context.applicationContext, vibrationPattern)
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

    fun stopAll() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
        stopVibration()
    }

    private fun stopVibration() {
        runCatching { activeVibrator?.cancel() }
        activeVibrator = null
    }

    private fun startPlayer(context: Context, uri: Uri, volumePercent: Int) {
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
