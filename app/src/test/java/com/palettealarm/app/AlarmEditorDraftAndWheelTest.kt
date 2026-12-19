package com.palettealarm.app

import com.palettealarm.app.alarm.AlarmScheduleCalculator
import com.palettealarm.app.data.model.AlarmItem
import com.palettealarm.app.data.model.AudioFileItem
import com.palettealarm.app.data.model.AudioPlayMode
import com.palettealarm.app.data.model.ConditionLogic
import com.palettealarm.app.data.model.MismatchAction
import com.palettealarm.app.data.model.SoundSourceType
import com.palettealarm.app.ui.AlarmEditorDraftHolder
import com.palettealarm.app.ui.components.WheelIndexMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmEditorDraftAndWheelTest {

    @Test
    fun editTimeThenMusicThenConditionsPreservesTimeOnSaveAndSchedule() {
        val holder = AlarmEditorDraftHolder()

        // 1. 新規アラーム作成開始（初期値 7:00）
        val initial = holder.openNew()
        assertEquals(7, initial.hour)
        assertEquals(0, initial.minute)

        // 2. 時刻を設定（21:45）
        holder.updateTime(hour = 21, minute = 45)
        assertEquals(21, holder.draft.value?.hour)
        assertEquals(45, holder.draft.value?.minute)

        // 3. 音楽を設定（Spotify + フォールバックローカル音声）
        holder.update { current ->
            current.copy(
                soundEnabled = true,
                soundSource = SoundSourceType.SPOTIFY,
                spotifyUri = "spotify:track:4cOdK2wGLETKBW3PvgPWqT",
                spotifyLabel = "朝の曲",
                audioPlayMode = AudioPlayMode.FIXED,
                audioFiles = listOf(AudioFileItem(id = "a1", uri = "content://audio/1", displayName = "backup.mp3")),
                selectedAudioId = "a1",
                volumePercent = 80
            )
        }

        // 4. 条件を設定（充電中 + 自宅Wi-Fi + 画面消灯 + スキップ）
        holder.update { current ->
            current.copy(
                conditions = current.conditions.copy(
                    logic = ConditionLogic.AND,
                    requireCharging = true,
                    requireHomeWifiSsid = true,
                    homeWifiSsid = "MyHomeWifi",
                    requireScreenOff = true,
                    mismatchAction = MismatchAction.SKIP_SILENTLY
                )
            )
        }

        // 5. 再コンポーズや画面復帰で ensureDraft が呼ばれても 7:00 に巻き戻らないこと
        val afterRecompose = holder.ensureDraft { AlarmItem() }
        assertEquals(initial.id, afterRecompose.id)
        assertEquals(21, afterRecompose.hour)
        assertEquals(45, afterRecompose.minute)

        // 6. 保存処理: 21:45・音楽・条件がすべて保持され、スケジュール時刻も 21:45 で計算されること
        val saved = holder.prepareForSave(finalHour = 21, finalMinute = 45)
        assertNotNull(saved)
        assertEquals(21, saved!!.hour)
        assertEquals(45, saved.minute)
        assertEquals("21:45", saved.formattedTime())
        assertEquals(SoundSourceType.SPOTIFY, saved.soundSource)
        assertEquals("spotify:track:4cOdK2wGLETKBW3PvgPWqT", saved.spotifyUri)
        assertTrue(saved.conditions.requireCharging)
        assertEquals("MyHomeWifi", saved.conditions.homeWifiSsid)

        val now = ZonedDateTime.of(2026, 12, 19, 10, 0, 0, 0, ZoneId.of("Asia/Tokyo"))
        val nextTrigger = AlarmScheduleCalculator.computeNextTriggerDateTime(saved, now)
        assertNotNull(nextTrigger)
        assertEquals(21, nextTrigger!!.hour)
        assertEquals(45, nextTrigger.minute)
    }

    @Test
    fun wheelIndexMathMapsAllHoursAndMinutesWithoutOffsetDrift() {
        val hourRange = 0..23
        for (h in hourRange) {
            val idx = WheelIndexMath.initialVirtualIndex(hourRange, h)
            assertEquals(h, WheelIndexMath.valueAtIndex(hourRange, idx))
            // 1つ次・1つ前へのラップアラウンド確認
            assertEquals((h + 1) % 24, WheelIndexMath.valueAtIndex(hourRange, idx + 1))
            assertEquals((h + 23) % 24, WheelIndexMath.valueAtIndex(hourRange, idx - 1))
        }

        val minuteRange = 0..59
        for (m in minuteRange) {
            val idx = WheelIndexMath.initialVirtualIndex(minuteRange, m)
            assertEquals(m, WheelIndexMath.valueAtIndex(minuteRange, idx))
            assertEquals((m + 1) % 60, WheelIndexMath.valueAtIndex(minuteRange, idx + 1))
            assertEquals((m + 59) % 60, WheelIndexMath.valueAtIndex(minuteRange, idx - 1))
        }

        // 最短距離同期の確認（23 から 0 へは +1 で到達）
        val idx23 = WheelIndexMath.initialVirtualIndex(hourRange, 23)
        val nearest0 = WheelIndexMath.nearestVirtualIndexForValue(hourRange, idx23, 0)
        assertEquals(idx23 + 1, nearest0)
        assertEquals(0, WheelIndexMath.valueAtIndex(hourRange, nearest0))
    }
}
