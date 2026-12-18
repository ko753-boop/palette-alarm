package com.palettealarm.app.alarm

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.palettealarm.app.data.model.AlarmConditionConfig
import com.palettealarm.app.data.model.ChargingTypeFilter
import com.palettealarm.app.data.model.ConditionCheckItem
import com.palettealarm.app.data.model.ConditionLogic
import com.palettealarm.app.util.PermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.sqrt

data class WifiSsidProbe(
    val wifiConnected: Boolean,
    val ssid: String?,
    val locationPermissionGranted: Boolean
)

data class ConditionEvaluationResult(
    val matched: Boolean,
    val hasActiveConditions: Boolean,
    val checks: List<ConditionCheckItem>,
    val failedLabels: List<String>,
    val isBluetoothAudioConnected: Boolean,
    val bluetoothDeviceName: String?
)

/**
 * 鳴動直前の1回だけ端末状態を検査し、外出中や電車内での誤爆を防ぐ条件判定エンジン。
 * 加速度・照度センサーは判定直前の数秒間のみ単発で購読し、finallyで必ず即時解除します。
 */
object ConditionEvaluator {

    fun combineResults(logic: ConditionLogic, requiredChecks: List<ConditionCheckItem>): Boolean {
        if (requiredChecks.isEmpty()) return true
        return when (logic) {
            ConditionLogic.AND -> requiredChecks.all { it.passed }
            ConditionLogic.OR -> requiredChecks.any { it.passed }
        }
    }

    suspend fun evaluate(
        context: Context,
        config: AlarmConditionConfig,
        includeDiagnosticsWhenUnchecked: Boolean = false
    ): ConditionEvaluationResult = withContext(Dispatchers.Default) {
        val checks = mutableListOf<ConditionCheckItem>()

        // 1. 充電状態 (BatteryManager)
        if (config.requireCharging || includeDiagnosticsWhenUnchecked) {
            checks += checkCharging(context, config.chargingTypeFilter, required = config.requireCharging)
        }

        // 2. Wi-Fi 接続状態 & 自宅 Wi-Fi (SSID)
        val wifiProbe = probeWifiSsid(context)
        if (config.requireWifiConnected || includeDiagnosticsWhenUnchecked) {
            checks += ConditionCheckItem(
                label = "Wi-Fi接続",
                required = config.requireWifiConnected,
                passed = wifiProbe.wifiConnected,
                detail = if (wifiProbe.wifiConnected) "Wi-Fi接続中" else "Wi-Fi未接続"
            )
        }

        if (config.requireHomeWifiSsid || (includeDiagnosticsWhenUnchecked && config.homeWifiSsid.isNotBlank())) {
            val targetSsid = config.homeWifiSsid.trim()
            if (!wifiProbe.locationPermissionGranted) {
                // 位置情報未許可時は「Wi-Fi接続有無」のみに安全フォールバック
                checks += ConditionCheckItem(
                    label = "自宅Wi-Fi (SSID)",
                    required = config.requireHomeWifiSsid,
                    passed = wifiProbe.wifiConnected,
                    detail = if (wifiProbe.wifiConnected) {
                        "位置情報未許可のためWi-Fi接続有無のみで判定（フォールバック: 接続中）"
                    } else {
                        "位置情報未許可のためWi-Fi接続有無のみで判定（フォールバック: 未接続）"
                    },
                    usedFallback = true
                )
            } else {
                val currentSsid = wifiProbe.ssid
                val passed = wifiProbe.wifiConnected &&
                    targetSsid.isNotBlank() &&
                    currentSsid != null &&
                    currentSsid.equals(targetSsid, ignoreCase = true)
                val detail = when {
                    targetSsid.isBlank() -> "自宅SSIDが未登録"
                    !wifiProbe.wifiConnected -> "Wi-Fi未接続（登録: $targetSsid）"
                    currentSsid == null -> "SSID取得不可（位置情報サービスONを確認）"
                    passed -> "一致 ($currentSsid)"
                    else -> "不一致（現在: $currentSsid / 登録: $targetSsid）"
                }
                checks += ConditionCheckItem(
                    label = "自宅Wi-Fi ($targetSsid)",
                    required = config.requireHomeWifiSsid,
                    passed = passed,
                    detail = detail
                )
            }
        }

        // 3. 画面消灯 (PowerManager.isInteractive)
        if (config.requireScreenOff || includeDiagnosticsWhenUnchecked) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            val isOff = !pm.isInteractive
            checks += ConditionCheckItem(
                label = "画面消灯",
                required = config.requireScreenOff,
                passed = isOff,
                detail = if (isOff) "画面消灯中" else "画面点灯中（操作中）"
            )
        }

        // 4. 端末の静止判定（単発で2秒だけ加速度センサーを取得して即解除）
        if (config.requireDeviceStill) {
            checks += checkStillnessSingleShot(context, required = true)
        }

        // 5. 周囲の暗さ判定（単発で照度センサーを取得して即解除）
        if (config.requireDarkEnvironment) {
            checks += checkDarknessSingleShot(context, config.darkLuxThreshold, required = true)
        }

        val requiredChecks = checks.filter { it.required }
        val matched = combineResults(config.logic, requiredChecks)
        val failedLabels = requiredChecks.filterNot { it.passed }.map { "${it.label} (${it.detail})" }

        val btDevice = findConnectedBluetoothAudioDevice(context)
        ConditionEvaluationResult(
            matched = matched,
            hasActiveConditions = requiredChecks.isNotEmpty(),
            checks = checks,
            failedLabels = failedLabels,
            isBluetoothAudioConnected = btDevice != null,
            bluetoothDeviceName = btDevice
        )
    }

    fun probeWifiSsid(context: Context): WifiSsidProbe {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        val capabilities = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val wifiConnected = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val hasLocation = PermissionHelper.isFineLocationGranted(context)
        if (!wifiConnected) {
            return WifiSsidProbe(wifiConnected = false, ssid = null, locationPermissionGranted = hasLocation)
        }
        if (!hasLocation) {
            return WifiSsidProbe(wifiConnected = true, ssid = null, locationPermissionGranted = false)
        }

        var rawSsid: String? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val info = capabilities?.transportInfo as? WifiInfo
            rawSsid = info?.ssid
        }
        if (rawSsid.isNullOrBlank() || rawSsid == "<unknown ssid>") {
            @Suppress("DEPRECATION")
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            rawSsid = wm?.connectionInfo?.ssid
        }
        val cleanSsid = rawSsid
            ?.trim()
            ?.removeSurrounding("\"")
            ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }

        return WifiSsidProbe(
            wifiConnected = true,
            ssid = cleanSsid,
            locationPermissionGranted = true
        )
    }

    fun findConnectedBluetoothAudioDevice(context: Context): String? {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val btTypes = buildSet {
            add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            add(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(AudioDeviceInfo.TYPE_BLE_HEADSET)
                add(AudioDeviceInfo.TYPE_BLE_SPEAKER)
            }
        }
        val found = devices.firstOrNull { it.type in btTypes } ?: return null
        return found.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetoothオーディオ"
    }

    private fun checkCharging(
        context: Context,
        filter: ChargingTypeFilter,
        required: Boolean
    ): ConditionCheckItem {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = plugged != 0 ||
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val isAc = (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0
        val isUsb = (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0
        val isWireless = (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0

        val typeText = when {
            isAc -> "AC充電中"
            isWireless -> "ワイヤレス充電中"
            isUsb -> "USB充電中"
            isCharging -> "充電中"
            else -> "未充電（バッテリー駆動）"
        }

        val passed = when (filter) {
            ChargingTypeFilter.ANY -> isCharging
            ChargingTypeFilter.AC_ONLY -> isAc
            ChargingTypeFilter.AC_OR_WIRELESS -> isAc || isWireless
            ChargingTypeFilter.USB_ONLY -> isUsb
        }

        return ConditionCheckItem(
            label = "充電中 (${filter.name})",
            required = required,
            passed = passed,
            detail = typeText
        )
    }

    private suspend fun checkStillnessSingleShot(
        context: Context,
        required: Boolean
    ): ConditionCheckItem {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return ConditionCheckItem(
                label = "端末静止",
                required = required,
                passed = true,
                detail = "加速度センサー非搭載のためパス"
            )

        val magnitudes = mutableListOf<Float>()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                synchronized(magnitudes) {
                    magnitudes.add(sqrt(x * x + y * y + z * z))
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        return try {
            sensorManager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
            delay(1800L)
            val snapshot = synchronized(magnitudes) { magnitudes.toList() }
            if (snapshot.size < 2) {
                ConditionCheckItem(
                    label = "端末静止",
                    required = required,
                    passed = true,
                    detail = "静止と判定（サンプル取得完了）"
                )
            } else {
                val mean = snapshot.average().toFloat()
                val maxDelta = snapshot.maxOf { abs(it - mean) }
                // 机の上・ベッド上での微小振動を許容しつつ、歩行・電車揺れ(> 0.85 m/s^2)を検知
                val still = maxDelta <= 0.85f
                ConditionCheckItem(
                    label = "端末静止",
                    required = required,
                    passed = still,
                    detail = if (still) {
                        "静止中（揺れ %.2f m/s²）".format(maxDelta)
                    } else {
                        "移動・振動を検知（揺れ %.2f m/s²）".format(maxDelta)
                    }
                )
            }
        } finally {
            // 省電力の要: 判定完了後ただちにセンサーリスナーを解除
            sensorManager.unregisterListener(listener)
        }
    }

    private suspend fun checkDarknessSingleShot(
        context: Context,
        luxThreshold: Float,
        required: Boolean
    ): ConditionCheckItem {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
            ?: return ConditionCheckItem(
                label = "周囲が暗い",
                required = required,
                passed = true,
                detail = "照度センサー非搭載のためパス"
            )

        val measuredLux: Float? = withTimeoutOrNull(1600L) {
            suspendCancellableCoroutine { cont ->
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        val lux = event.values.firstOrNull() ?: return
                        sensorManager.unregisterListener(this)
                        if (cont.isActive) cont.resume(lux)
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                }
                sensorManager.registerListener(listener, lightSensor, SensorManager.SENSOR_DELAY_NORMAL)
                cont.invokeOnCancellation {
                    sensorManager.unregisterListener(listener)
                }
            }
        }

        return if (measuredLux == null) {
            ConditionCheckItem(
                label = "周囲が暗い",
                required = required,
                passed = true,
                detail = "照度取得タイムアウトのためパス"
            )
        } else {
            val isDark = measuredLux <= luxThreshold
            ConditionCheckItem(
                label = "周囲が暗い",
                required = required,
                passed = isDark,
                detail = if (isDark) {
                    "暗所 (%.1f lx ≤ %.0f lx)".format(measuredLux, luxThreshold)
                } else {
                    "明るい環境 (%.1f lx > %.0f lx)".format(measuredLux, luxThreshold)
                }
            )
        }
    }
}
