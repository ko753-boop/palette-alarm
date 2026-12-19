package com.palettealarm.app.alarm

/**
 * Spotify とローカル音声（フォールバック）の二重再生を構造的に防ぐ排他制御ステートマシン。
 * すべての遷移は synchronized で保護され、古いセッションの遅延コールバックはトークン不一致で破棄されます。
 */
enum class ActiveAudioChannel {
    NONE,
    SPOTIFY_CONNECTING,
    SPOTIFY_PLAYING,
    SPOTIFY_EXTERNAL_HANDOFF,
    LOCAL_AUDIO
}

class AudioExclusionStateMachine {

    private val lock = Any()
    private var currentToken: Long = 0L
    private var currentChannel: ActiveAudioChannel = ActiveAudioChannel.NONE

    val token: Long
        get() = synchronized(lock) { currentToken }

    val channel: ActiveAudioChannel
        get() = synchronized(lock) { currentChannel }

    val isActive: Boolean
        get() = synchronized(lock) { currentChannel != ActiveAudioChannel.NONE }

    /**
     * 新しいローカル音声再生セッションを開始します。
     */
    fun beginLocalSession(): Long = synchronized(lock) {
        currentToken += 1L
        currentChannel = ActiveAudioChannel.LOCAL_AUDIO
        currentToken
    }

    /**
     * 新しい Spotify 再生試行セッションを開始します。
     * この状態ではローカル音声の自動開始を許可しません。
     */
    fun beginSpotifyConnectingSession(): Long = synchronized(lock) {
        currentToken += 1L
        currentChannel = ActiveAudioChannel.SPOTIFY_CONNECTING
        currentToken
    }

    /**
     * Spotify App Remote SDK での再生開始を確定します。
     * すでに停止済み、またはローカルフォールバックへ遷移済みなら false を返します。
     */
    fun confirmSpotifyPlaying(sessionToken: Long): Boolean = synchronized(lock) {
        if (sessionToken != currentToken || currentChannel != ActiveAudioChannel.SPOTIFY_CONNECTING) {
            return false
        }
        currentChannel = ActiveAudioChannel.SPOTIFY_PLAYING
        true
    }

    /**
     * Intent 起動による外部 Spotify アプリへの引き渡しを確定します。
     * 確定後はローカル音声フォールバックを一切許可しません（二重再生防止）。
     */
    fun confirmSpotifyExternalHandoff(sessionToken: Long): Boolean = synchronized(lock) {
        if (sessionToken != currentToken || currentChannel != ActiveAudioChannel.SPOTIFY_CONNECTING) {
            return false
        }
        currentChannel = ActiveAudioChannel.SPOTIFY_EXTERNAL_HANDOFF
        true
    }

    /**
     * Spotify 接続の失敗・タイムアウト時にローカルフォールバックへ排他遷移します。
     * すでに Spotify 再生確定済み・外部引き渡し済み・停止済みの場合は false を返します。
     */
    fun transitionSpotifyToLocalFallback(sessionToken: Long): Boolean = synchronized(lock) {
        if (sessionToken != currentToken || currentChannel != ActiveAudioChannel.SPOTIFY_CONNECTING) {
            return false
        }
        currentChannel = ActiveAudioChannel.LOCAL_AUDIO
        true
    }

    /**
     * ユーザー操作で手動ローカル音声へ切り替える際に、現在のセッションをローカルへ切り替えます。
     */
    fun forceSwitchToLocal(sessionToken: Long): Boolean = synchronized(lock) {
        if (sessionToken != currentToken || currentChannel == ActiveAudioChannel.NONE) {
            return false
        }
        currentChannel = ActiveAudioChannel.LOCAL_AUDIO
        true
    }

    /**
     * 現在のセッションを終了し、トークンを進めて遅延コールバックをすべて無効化します。
     */
    fun stop(): Long = synchronized(lock) {
        currentToken += 1L
        currentChannel = ActiveAudioChannel.NONE
        currentToken
    }

    fun isCurrentToken(sessionToken: Long): Boolean = synchronized(lock) {
        sessionToken == currentToken && currentChannel != ActiveAudioChannel.NONE
    }
}
