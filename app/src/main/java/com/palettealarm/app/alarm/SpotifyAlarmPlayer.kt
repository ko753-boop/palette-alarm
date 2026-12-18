package com.palettealarm.app.alarm

import android.content.Context
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import com.palettealarm.app.BuildConfig
import com.palettealarm.app.data.model.SpotifyAuthConfig
import com.palettealarm.app.util.ExternalAppLauncher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.reflect.Proxy
import kotlin.coroutines.resume

/**
 * BuildConfig (local.properties) とアプリ内設定 (DataStore) から Spotify 認証情報を解決します。
 * アプリ内設定に値がある場合はそちらを優先します。
 */
object SpotifyCredentialsResolver {

    const val DEFAULT_REDIRECT_URI = "palettealarm://callback"

    fun resolve(savedConfig: SpotifyAuthConfig): SpotifyAuthConfig {
        val clientId = savedConfig.clientId.trim().ifBlank {
            BuildConfig.SPOTIFY_CLIENT_ID.trim()
        }
        val redirectUri = savedConfig.redirectUri.trim().ifBlank {
            BuildConfig.SPOTIFY_REDIRECT_URI.trim().ifBlank { DEFAULT_REDIRECT_URI }
        }
        return SpotifyAuthConfig(clientId = clientId, redirectUri = redirectUri)
    }
}

sealed interface SpotifyPlayResult {
    data class Playing(val statusMessage: String) : SpotifyPlayResult
    data class FallbackRequired(val reason: String, val launchedIntent: Boolean = false) : SpotifyPlayResult
}

/**
 * Spotify App Remote SDK (AAR) への依存を分離するためのブリッジインターフェース。
 * AAR 未配置でもコンパイルエラーを起こさず、安全に Intent 起動 + フォールバックへ切り替えられます。
 */
interface SpotifyRemoteBridge {
    val isSdkAvailable: Boolean

    suspend fun connectAndPlay(
        context: Context,
        clientId: String,
        redirectUri: String,
        spotifyUri: String,
        timeoutMs: Long
    ): SpotifyPlayResult

    fun pauseAndDisconnect(context: Context)
}

/**
 * app/libs/ に Spotify App Remote SDK の AAR が配置されている場合に使用される実装。
 * リフレクションで公式 SDK クラスを呼び出すため、AAR 未配置時でもコンパイル可能です。
 */
class ReflectiveSpotifyAppRemoteBridge : SpotifyRemoteBridge {

    private var activeAppRemote: Any? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override val isSdkAvailable: Boolean
        get() = runCatching {
            Class.forName(CLASS_SPOTIFY_APP_REMOTE)
            Class.forName(CLASS_CONNECTION_PARAMS_BUILDER)
            Class.forName(CLASS_CONNECTION_LISTENER)
            true
        }.getOrDefault(false)

    override suspend fun connectAndPlay(
        context: Context,
        clientId: String,
        redirectUri: String,
        spotifyUri: String,
        timeoutMs: Long
    ): SpotifyPlayResult {
        if (!isSdkAvailable) {
            return SpotifyPlayResult.FallbackRequired("Spotify App Remote SDK (AAR) 未配置")
        }
        if (clientId.isBlank()) {
            return SpotifyPlayResult.FallbackRequired("Spotify Client ID 未設定")
        }

        val outcome = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<SpotifyPlayResult> { cont ->
                mainHandler.post {
                    try {
                        val appRemoteClass = Class.forName(CLASS_SPOTIFY_APP_REMOTE)
                        val builderClass = Class.forName(CLASS_CONNECTION_PARAMS_BUILDER)
                        val paramsClass = Class.forName(CLASS_CONNECTION_PARAMS)
                        val listenerClass = Class.forName(CLASS_CONNECTION_LISTENER)

                        val builder = builderClass.getConstructor(String::class.java).newInstance(clientId)
                        builderClass.getMethod("setRedirectUri", String::class.java).invoke(builder, redirectUri)
                        builderClass.getMethod("showAuthView", Boolean::class.javaPrimitiveType).invoke(builder, true)
                        val connectionParams = builderClass.getMethod("build").invoke(builder)

                        val listenerProxy = Proxy.newProxyInstance(
                            listenerClass.classLoader,
                            arrayOf(listenerClass)
                        ) { _, method, args ->
                            when (method.name) {
                                "onConnected" -> {
                                    val remote = args?.firstOrNull()
                                    activeAppRemote = remote
                                    if (remote == null) {
                                        if (cont.isActive) {
                                            cont.resume(SpotifyPlayResult.FallbackRequired("Spotify接続オブジェクトが空"))
                                        }
                                    } else {
                                        try {
                                            val playerApi = remote.javaClass.getMethod("getPlayerApi").invoke(remote)
                                            val callResult = playerApi?.javaClass
                                                ?.getMethod("play", String::class.java)
                                                ?.invoke(playerApi, spotifyUri)

                                            // 再生リクエストエラー時のコールバックもフック
                                            attachErrorCallbackIfAvailable(callResult) { errMsg ->
                                                if (cont.isActive) {
                                                    cont.resume(
                                                        SpotifyPlayResult.FallbackRequired("Spotify再生エラー: $errMsg")
                                                    )
                                                }
                                            }
                                            if (cont.isActive) {
                                                cont.resume(SpotifyPlayResult.Playing("Spotify App Remote で再生中"))
                                            }
                                        } catch (t: Throwable) {
                                            if (cont.isActive) {
                                                cont.resume(
                                                    SpotifyPlayResult.FallbackRequired(
                                                        "Spotify再生呼び出し失敗: ${t.message ?: t.javaClass.simpleName}"
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                                "onFailure" -> {
                                    val throwable = args?.firstOrNull() as? Throwable
                                    val msg = throwable?.message ?: throwable?.javaClass?.simpleName ?: "認証または接続失敗"
                                    if (cont.isActive) {
                                        cont.resume(SpotifyPlayResult.FallbackRequired("Spotify接続失敗: $msg"))
                                    }
                                }
                            }
                            null
                        }

                        val connectMethod = appRemoteClass.getMethod(
                            "connect",
                            Context::class.java,
                            paramsClass,
                            listenerClass
                        )
                        connectMethod.invoke(null, context.applicationContext, connectionParams, listenerProxy)
                    } catch (t: Throwable) {
                        if (cont.isActive) {
                            cont.resume(
                                SpotifyPlayResult.FallbackRequired(
                                    "Spotify SDK初期化失敗: ${t.message ?: t.javaClass.simpleName}"
                                )
                            )
                        }
                    }
                }
            }
        }

        return outcome ?: run {
            pauseAndDisconnect(context)
            SpotifyPlayResult.FallbackRequired("Spotify接続タイムアウト (${timeoutMs / 1000}秒)")
        }
    }

    override fun pauseAndDisconnect(context: Context) {
        val remote = activeAppRemote ?: return
        activeAppRemote = null
        mainHandler.post {
            runCatching {
                val playerApi = remote.javaClass.getMethod("getPlayerApi").invoke(remote)
                playerApi?.javaClass?.getMethod("pause")?.invoke(playerApi)
            }
            runCatching {
                val appRemoteClass = Class.forName(CLASS_SPOTIFY_APP_REMOTE)
                appRemoteClass.getMethod("disconnect", appRemoteClass).invoke(null, remote)
            }
        }
    }

    private fun attachErrorCallbackIfAvailable(callResult: Any?, onError: (String) -> Unit) {
        if (callResult == null) return
        runCatching {
            val errorCallbackClass = Class.forName(CLASS_ERROR_CALLBACK)
            val proxy = Proxy.newProxyInstance(
                errorCallbackClass.classLoader,
                arrayOf(errorCallbackClass)
            ) { _, method, args ->
                if (method.name == "onError") {
                    val err = args?.firstOrNull() as? Throwable
                    onError(err?.message ?: err?.javaClass?.simpleName ?: "再生不可")
                }
                null
            }
            callResult.javaClass.getMethod("setErrorCallback", errorCallbackClass).invoke(callResult, proxy)
        }
    }

    companion object {
        private const val CLASS_SPOTIFY_APP_REMOTE = "com.spotify.android.appremote.api.SpotifyAppRemote"
        private const val CLASS_CONNECTION_PARAMS = "com.spotify.android.appremote.api.ConnectionParams"
        private const val CLASS_CONNECTION_PARAMS_BUILDER = "com.spotify.android.appremote.api.ConnectionParams\$Builder"
        private const val CLASS_CONNECTION_LISTENER = "com.spotify.android.appremote.api.Connector\$ConnectionListener"
        private const val CLASS_ERROR_CALLBACK = "com.spotify.protocol.client.CallResult\$ErrorCallback"
    }
}

/**
 * Spotify App Remote SDK (AAR) が未配置の場合に使用される安全フォールバック実装。
 * Spotify がインストール済みなら URI 指定で外部アプリ起動を試行しつつ、
 * 確実にアラームを鳴らすためフォールバックローカル音声への切り替えを指示します。
 */
class IntentFallbackSpotifyBridge : SpotifyRemoteBridge {

    override val isSdkAvailable: Boolean = false

    override suspend fun connectAndPlay(
        context: Context,
        clientId: String,
        redirectUri: String,
        spotifyUri: String,
        timeoutMs: Long
    ): SpotifyPlayResult {
        val launched = ExternalAppLauncher.openSpotify(context, spotifyUri)
        val reason = if (launched) {
            "Spotify SDK (AAR) 未配置のため Spotify を Intent 起動し、フォールバック音声を併用再生します"
        } else {
            "Spotify SDK (AAR) 未配置・起動不可のためフォールバック音声へ切替"
        }
        return SpotifyPlayResult.FallbackRequired(reason = reason, launchedIntent = launched)
    }

    override fun pauseAndDisconnect(context: Context) {
        // 外部起動された Spotify へ一時停止メディアキーを安全に送信
        sendMediaPauseKey(context)
    }
}

/**
 * Spotify アラーム再生を統括するプレイヤー。
 * - ネットワーク・インストール・Client ID・5秒タイムアウトを検証
 * - いずれかで失敗した場合は即座にフォールバック音声コールバックを実行
 * - 停止時は SDK pause/disconnect とメディア一時停止指示を送出
 */
object SpotifyAlarmPlayer {

    const val DEFAULT_TIMEOUT_MS = 5_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeJob: Job? = null

    private val sdkBridge: SpotifyRemoteBridge = ReflectiveSpotifyAppRemoteBridge()
    private val intentFallbackBridge: SpotifyRemoteBridge = IntentFallbackSpotifyBridge()
    private var lastUsedBridge: SpotifyRemoteBridge? = null
    private var spotifyPlaybackAttempted: Boolean = false

    fun isAppRemoteSdkInstalled(): Boolean = sdkBridge.isSdkAvailable

    fun startSpotifyOrFallback(
        context: Context,
        rawSpotifyUri: String,
        savedAuthConfig: SpotifyAuthConfig,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        onStatusChanged: (String) -> Unit = {},
        onFallbackToLocal: (String) -> Unit
    ) {
        stopPlayback(context)

        val parsed = SpotifyUriParser.parse(rawSpotifyUri)
        if (parsed == null) {
            val msg = "Spotify URIが未設定または不正のためフォールバック音声で再生"
            onStatusChanged(msg)
            onFallbackToLocal(msg)
            return
        }

        if (!ExternalAppLauncher.isAppInstalled(context, ExternalAppLauncher.SPOTIFY_PACKAGE)) {
            val msg = "Spotifyアプリ未インストールのためフォールバック音声で再生"
            onStatusChanged(msg)
            onFallbackToLocal(msg)
            return
        }

        if (!isNetworkConnected(context)) {
            val msg = "ネットワーク未接続のためフォールバック音声で再生"
            onStatusChanged(msg)
            onFallbackToLocal(msg)
            return
        }

        val creds = SpotifyCredentialsResolver.resolve(savedAuthConfig)
        val bridge = if (sdkBridge.isSdkAvailable && creds.clientId.isNotBlank()) {
            sdkBridge
        } else {
            intentFallbackBridge
        }
        lastUsedBridge = bridge
        spotifyPlaybackAttempted = true

        onStatusChanged(
            if (bridge.isSdkAvailable) {
                "Spotify App Remote へ接続中 (${timeoutMs / 1000}秒タイムアウト)..."
            } else {
                "Spotify SDK未配置のため Intent連携 + フォールバック音声で起動中..."
            }
        )

        activeJob = scope.launch {
            val result = bridge.connectAndPlay(
                context = context,
                clientId = creds.clientId,
                redirectUri = creds.redirectUri,
                spotifyUri = parsed.canonicalUri,
                timeoutMs = timeoutMs
            )
            when (result) {
                is SpotifyPlayResult.Playing -> {
                    onStatusChanged(result.statusMessage)
                }
                is SpotifyPlayResult.FallbackRequired -> {
                    onStatusChanged(result.reason)
                    onFallbackToLocal(result.reason)
                }
            }
        }
    }

    fun stopPlayback(context: Context? = null) {
        activeJob?.cancel()
        activeJob = null
        val ctx = context?.applicationContext
        if (ctx != null && spotifyPlaybackAttempted) {
            runCatching { lastUsedBridge?.pauseAndDisconnect(ctx) }
            // SDK未接続時やIntent起動時にも確実に止まるようメディア一時停止キーを補助送信
            sendMediaPauseKey(ctx)
        }
        spotifyPlaybackAttempted = false
        lastUsedBridge = null
    }

    fun isNetworkConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

private fun sendMediaPauseKey(context: Context) {
    runCatching {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val now = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
    }
}
