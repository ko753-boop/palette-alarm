package com.palettealarm.app

import com.palettealarm.app.alarm.ActiveAudioChannel
import com.palettealarm.app.alarm.AlarmActionReceiver
import com.palettealarm.app.alarm.AlarmNotificationHelper
import com.palettealarm.app.alarm.AudioExclusionStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioExclusionStateMachineTest {

    @Test
    fun spotifyPlayingBlocksLocalFallback() {
        val sm = AudioExclusionStateMachine()
        val token = sm.beginSpotifyConnectingSession()
        assertEquals(ActiveAudioChannel.SPOTIFY_CONNECTING, sm.channel)

        assertTrue(sm.confirmSpotifyPlaying(token))
        assertEquals(ActiveAudioChannel.SPOTIFY_PLAYING, sm.channel)

        // Spotify再生確定後はローカルフォールバックへ遷移できないこと（同時再生防止）
        assertFalse(sm.transitionSpotifyToLocalFallback(token))
        assertEquals(ActiveAudioChannel.SPOTIFY_PLAYING, sm.channel)
    }

    @Test
    fun spotifyExternalHandoffBlocksLocalFallback() {
        val sm = AudioExclusionStateMachine()
        val token = sm.beginSpotifyConnectingSession()

        // Intent 起動成功で外部 Spotify へ引き渡した後はローカル音声を鳴らさない
        assertTrue(sm.confirmSpotifyExternalHandoff(token))
        assertEquals(ActiveAudioChannel.SPOTIFY_EXTERNAL_HANDOFF, sm.channel)
        assertFalse(sm.transitionSpotifyToLocalFallback(token))
    }

    @Test
    fun fallbackToLocalRejectsLateSpotifyCallback() {
        val sm = AudioExclusionStateMachine()
        val token = sm.beginSpotifyConnectingSession()

        // 5秒タイムアウトやエラーでローカル音声へ排他切替
        assertTrue(sm.transitionSpotifyToLocalFallback(token))
        assertEquals(ActiveAudioChannel.LOCAL_AUDIO, sm.channel)

        // その後に遅延到着した Spotify 接続成功コールバックは拒否されること
        assertFalse(sm.confirmSpotifyPlaying(token))
        assertFalse(sm.confirmSpotifyExternalHandoff(token))
        assertEquals(ActiveAudioChannel.LOCAL_AUDIO, sm.channel)
    }

    @Test
    fun stopInvalidatesAllInFlightCallbacks() {
        val sm = AudioExclusionStateMachine()
        val token = sm.beginSpotifyConnectingSession()

        sm.stop()
        assertEquals(ActiveAudioChannel.NONE, sm.channel)
        assertFalse(sm.isActive)

        // 停止後は遅延 Spotify コールバックもフォールバック遷移もすべて拒否
        assertFalse(sm.confirmSpotifyPlaying(token))
        assertFalse(sm.confirmSpotifyExternalHandoff(token))
        assertFalse(sm.transitionSpotifyToLocalFallback(token))
        assertFalse(sm.forceSwitchToLocal(token))
    }

    @Test
    fun manualSwitchFromSpotifyToLocalTransitionsCleanly() {
        val sm = AudioExclusionStateMachine()
        val token = sm.beginSpotifyConnectingSession()
        assertTrue(sm.confirmSpotifyExternalHandoff(token))

        assertTrue(sm.forceSwitchToLocal(token))
        assertEquals(ActiveAudioChannel.LOCAL_AUDIO, sm.channel)
    }

    @Test
    fun notificationChannelV2AndDistinctActionConstantsAreConfigured() {
        assertEquals("palette_alarm_ringing_v2", AlarmNotificationHelper.CHANNEL_RINGING)
        assertNotEquals(AlarmActionReceiver.ACTION_DISMISS, AlarmActionReceiver.ACTION_SNOOZE)
    }
}
