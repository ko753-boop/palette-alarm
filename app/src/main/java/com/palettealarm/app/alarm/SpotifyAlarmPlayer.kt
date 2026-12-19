package com.palettealarm.app.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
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
import java.util.concurrent.atomic.AtomicBoolean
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
    /** Spotify App Remote SDK 経由で直接再生開始に成功（ローカル音声は鳴らさない） */
    data class Playing(val statusMessage: String) : SpotifyPlayResult

    /** Intent 起動で外部 Spotify アプリへの引き渡しに成功（二重再生防止のためローカル音声は鳴らさない） */
    data class ExternalHandoff(val statusMessage: String) : SpotifyPlayResult

    /** 接続失敗・未インストール・オフライン・5秒タイムアウト等によりローカル音声フォールバックが必要 */
    data class FallbackRequired(val reason: String) : SpotifyPlayResult
}

/**
 * Spotify App Remote SDK (AAR) への依存を分離するためのブリッジインターフェース。
 * AAR 未配置でもコンパイルエラーを起こさず、安全に Intent 起動またはフォールバックへ切り替えられます。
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
 * タイムアウト・キャンセル後に遅延して到着した onConnected コールバックは即座に切断し、
 * フォールバック音声との二重再生を防ぎます。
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

        val cancelledOrTimedOut = AtomicBoolean(false)

        val outcome = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<SpotifyPlayResult> { cont ->
                cont.invokeOnCancellation {
                    cancelledOrTimedOut.set(true)
                    pauseAndDisconnect(context)
                }
                mainHandler.post {
                    if (cancelledOrTimedOut.get()) return@post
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
                                    if (cancelledOrTimedOut.get()) {
                                        // タイムアウト／停止後に遅延到着した接続は即切断（二重再生防止）
                                        if (remote != null) {
                                            disconnectRemoteImmediately(remote)
                                        }
                                        return@newProxyInstance null
                                    }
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

                                            val attached = attachPlayCallbacks(
                                                callResult = callResult,
                                                onSuccess = {
                                                    if (cancelledOrTimedOut.get()) {
                                                        pauseAndDisconnect(context)
                                                    } else if (cont.isActive) {
                                                        cont.resume(SpotifyPlayResult.Playing("Spotify App Remote で再生中"))
                                                    }
                                                },
                                                onError = { errMsg ->
                                                    pauseAndDisconnect(context)
                                                    if (cont.isActive) {
                                                        cont.resume(
                                                            SpotifyPlayResult.FallbackRequired("Spotify再生エラー: $errMsg")
                                                        )
                                                    }
                                                }
                                            )
                                            if (!attached && cont.isActive) {
                                                cont.resume(SpotifyPlayResult.Playing("Spotify App Remote で再生中"))
                                            }
                                        } catch (t: Throwable) {
                                            pauseAndDisconnect(context)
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
            cancelledOrTimedOut.set(true)
            pauseAndDisconnect(context)
            SpotifyPlayResult.FallbackRequired("Spotify接続タイムアウト (${timeoutMs / 1000}秒)")
        }
    }

    override fun pauseAndDisconnect(context: Context) {
        val remote = activeAppRemote ?: return
        activeAppRemote = null
        disconnectRemoteImmediately(remote)
    }

    private fun disconnectRemoteImmediately(remote: Any) {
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

    private fun attachPlayCallbacks(
        callResult: Any?,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        if (callResult == null) return false
        return runCatching {
            val resultCallbackClass = Class.forName(CLASS_RESULT_CALLBACK)
            val errorCallbackClass = Class.forName(CLASS_ERROR_CALLBACK)

            val resultProxy = Proxy.newProxyInstance(
                resultCallbackClass.classLoader,
                arrayOf(resultCallbackClass)
            ) { _, method, _ ->
                if (method.name == "onResult") {
                    onSuccess()
                }
                null
            }
            val errorProxy = Proxy.newProxyInstance(
                errorCallbackClass.classLoader,
                arrayOf(errorCallbackClass)
            ) { _, method, args ->
                if (method.name == "onError") {
                    val err = args?.firstOrNull() as? Throwable
                    onError(err?.message ?: err?.javaClass?.simpleName ?: "再生不可")
                }
                null
            }

            callResult.javaClass.getMethod("setResultCallback", resultCallbackClass).invoke(callResult, resultProxy)
            callResult.javaClass.getMethod("setErrorCallback", errorCallbackClass).invoke(callResult, errorProxy)
            true
        }.getOrDefault(false)
    }

    companion object {
        private const val CLASS_SPOTIFY_APP_REMOTE = "com.spotify.android.appremote.api.SpotifyAppRemote"
        private const val CLASS_CONNECTION_PARAMS = "com.spotify.android.appremote.api.ConnectionParams"
        private const val CLASS_CONNECTION_PARAMS_BUILDER = "com.spotify.android.appremote.api.ConnectionParams\$Builder"
        private const val CLASS_CONNECTION_LISTENER = "com.spotify.android.appremote.api.Connector\$ConnectionListener"
        private const val CLASS_RESULT_CALLBACK = "com.spotify.protocol.client.CallResult\$ResultCallback"
        private const val CLASS_ERROR_CALLBACK = "com.spotify.protocol.client.CallResult\$ErrorCallback"
    }
}

/**
 * Spotify App Remote SDK (AAR) 未配置 / Client ID 未設定時に使用される Intent 引き渡し実装。
 *
 * 二重再生防止仕様:
 * - Spotify 公式アプリの起動に成功した場合は ExternalHandoff を返し、ローカル音声は鳴らしません。
 * - 起動に失敗した場合のみ FallbackRequired を返し、ローカル音声へ切り替えます。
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
        return if (launched) {
            SpotifyPlayResult.ExternalHandoff(
                "Spotifyアプリへ引き継ぎました（二重再生防止のためローカル音声は停止中）"
            )
        } else {
            SpotifyPlayResult.FallbackRequired(
                "Spotifyアプリを起動できなかったためフォールバック音声で再生します"
            )
        }
    }

    override fun pauseAndDisconnect(context: Context) {
        requestPauseForExternalSpotify(context)
    }
}

/**
 * Spotify アラーム再生を統括するプレイヤー。
 * 排他制御は呼び出し元 (AlarmMediaController) の AudioExclusionStateMachine と連携し、
 * Spotify とローカル音声が同時に鳴ることを確実に防ぎます。
 */
object SpotifyAlarmPlayer {

    private const val TAG = "SpotifyAlarmPlayer"
    const val DEFAULT_TIMEOUT_MS = 5_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeJob: Job? = null

    private val sdkBridge: SpotifyRemoteBridge = ReflectiveSpotifyAppRemoteBridge()
    private val intentFallbackBridge: SpotifyRemoteBridge = IntentFallbackSpotifyBridge()
    private var lastUsedBridge: SpotifyRemoteBridge? = null
    private var spotifyAttemptActive: Boolean = false

    fun isAppRemoteSdkInstalled(): Boolean = sdkBridge.isSdkAvailable

    fun startSpotifyOrFallback(
        context: Context,
        rawSpotifyUri: String,
        savedAuthConfig: SpotifyAuthConfig,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        onStatusChanged: (String) -> Unit = {},
        onSpotifyPlaying: (String) -> Unit,
        onSpotifyExternalHandoff: (String) -> Unit,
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
        spotifyAttemptActive = true

        onStatusChanged(
            if (bridge.isSdkAvailable) {
                "Spotify App Remote へ接続中 (${timeoutMs / 1000}秒タイムアウト)..."
            } else {
                "Spotifyアプリを起動中..."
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
            Log.i(TAG, "Spotify playback attempt result=$result")
            when (result) {
                is SpotifyPlayResult.Playing -> {
                    onStatusChanged(result.statusMessage)
                    onSpotifyPlaying(result.statusMessage)
                }
                is SpotifyPlayResult.ExternalHandoff -> {
                    onStatusChanged(result.statusMessage)
                    onSpotifyExternalHandoff(result.statusMessage)
                }
                is SpotifyPlayResult.FallbackRequired -> {
                    // フォールバック開始前に必ず Spotify 側を停止・切断する
                    stopPlayback(context)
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
        if (ctx != null && spotifyAttemptActive) {
            runCatching { lastUsedBridge?.pauseAndDisconnect(ctx) }
            requestPauseForExternalSpotify(ctx)
        }
        spotifyAttemptActive = false
        lastUsedBridge = null
    }

    fun isNetworkConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

/**
 * 外部起動された Spotify に対して、AudioFocus の一時取得（相手に AUDIOFOCUS_LOSS を通知）と
 * MEDIA_PAUSE キー送信を組み合わせて可能な限り確実に再生を一時停止します。
 */
private fun requestPauseForExternalSpotify(context: Context) {
    runCatching {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val now = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))

        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setOnAudioFocusChangeListener { }
            .build()
        audioManager.requestAudioFocus(focusRequest)
        Handler(Looper.getMainLooper()).postDelayed(
            { runCatching { audioManager.abandonAudioFocusRequest(focusRequest) } },
            250L
        )
    }
}
