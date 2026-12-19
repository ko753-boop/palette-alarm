package com.palettealarm.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palettealarm.app.BuildConfig
import com.palettealarm.app.alarm.AlarmRingingActivity
import com.palettealarm.app.alarm.SpotifyAlarmPlayer
import com.palettealarm.app.alarm.SpotifyCredentialsResolver
import com.palettealarm.app.data.model.AlarmConditionConfig
import com.palettealarm.app.data.model.SpotifyAuthConfig
import com.palettealarm.app.theme.LocalAppThemeTokens
import com.palettealarm.app.ui.MainViewModel
import com.palettealarm.app.util.ExternalAppLauncher
import com.palettealarm.app.util.PermissionHelper

/**
 * 権限設定・Spotify 連携設定（Client ID / Redirect URI）・radiko 外部起動・
 * バッテリー最適化除外（Galaxy / One UI 対策）・動作確認テスト画面。
 */
@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val snapshot by viewModel.snapshot.collectAsState()
    val perm by viewModel.permissionStatus.collectAsState()
    val testResult by viewModel.conditionTestResult.collectAsState()
    val tokens = LocalAppThemeTokens.current
    val context = LocalContext.current

    var clientIdInput by remember(snapshot.spotifyConfig.clientId) {
        mutableStateOf(snapshot.spotifyConfig.clientId)
    }
    var redirectUriInput by remember(snapshot.spotifyConfig.redirectUri) {
        mutableStateOf(
            snapshot.spotifyConfig.redirectUri.ifBlank {
                BuildConfig.SPOTIFY_REDIRECT_URI.ifBlank { SpotifyCredentialsResolver.DEFAULT_REDIRECT_URI }
            }
        )
    }

    val spotifyInstalled = remember {
        ExternalAppLauncher.isAppInstalled(context, ExternalAppLauncher.SPOTIFY_PACKAGE)
    }
    val radikoInstalled = remember {
        ExternalAppLauncher.isAppInstalled(context, ExternalAppLauncher.RADIKO_PACKAGE)
    }
    val spotifySdkInstalled = remember { SpotifyAlarmPlayer.isAppRemoteSdkInstalled() }
    val effectiveSpotifyCreds = remember(snapshot.spotifyConfig) {
        SpotifyCredentialsResolver.resolve(snapshot.spotifyConfig)
    }

    LaunchedEffect(Unit) {
        viewModel.refreshPermissions()
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "権限・外部連携・動作チェック",
            color = tokens.onBackground,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        // --- 1. 非・常駐 & ローカル優先設計の説明カード ---
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = tokens.cardSurface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, tokens.primaryAccent.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = tokens.primaryAccent,
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "非・常駐 & オフラインコア設計",
                        color = tokens.onCard,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "誤爆防止の条件判定・画像着せ替え解析・祝日計算は完全オフラインのまま維持。INTERNET権限はSpotify連携時のみ使用し、再生不可時は5秒以内にローカル音声へ自動フォールバックします。",
                        color = tokens.secondaryText,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // --- 2. Spotify 連携設定 & 外部アプリ（Spotify / radiko） ---
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = tokens.cardSurface.copy(alpha = 0.94f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = tokens.primaryAccent)
                    Text(
                        text = "Spotify 連携 & radiko 外部起動",
                        color = tokens.onCard,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = buildString {
                        append("• Spotify (com.spotify.music): ${if (spotifyInstalled) "インストール済み" else "未インストール"}\n")
                        append("• Spotify App Remote SDK (AAR): ${if (spotifySdkInstalled) "検出済み（直接再生・失敗時のみローカル切替）" else "未配置（Spotify起動成功時は引き継ぎ／失敗時のみローカル音声）"}\n")
                        append("• radiko (jp.radiko.Player): ${if (radikoInstalled) "インストール済み" else "未インストール"}")
                    },
                    color = tokens.secondaryText,
                    fontSize = 12.sp
                )

                OutlinedTextField(
                    value = clientIdInput,
                    onValueChange = { clientIdInput = it },
                    label = { Text("Spotify Client ID") },
                    placeholder = {
                        Text(
                            text = if (BuildConfig.SPOTIFY_CLIENT_ID.isNotBlank()) {
                                "local.properties から読み込み済み（上書き可）"
                            } else {
                                "Spotify Developer Dashboard の Client ID"
                            },
                            fontSize = 12.sp
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = redirectUriInput,
                    onValueChange = { redirectUriInput = it },
                    label = { Text("Spotify Redirect URI") },
                    placeholder = { Text(SpotifyCredentialsResolver.DEFAULT_REDIRECT_URI) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "現在の適用値: Client ID = ${if (effectiveSpotifyCreds.clientId.isNotBlank()) "設定済み" else "未設定"} / Redirect URI = ${effectiveSpotifyCreds.redirectUri}",
                    color = tokens.secondaryText,
                    fontSize = 11.sp
                )

                Button(
                    onClick = {
                        viewModel.saveSpotifyConfig(
                            SpotifyAuthConfig(
                                clientId = clientIdInput.trim(),
                                redirectUri = redirectUriInput.trim()
                            )
                        )
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.primaryAccent,
                        contentColor = tokens.onAccent
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Spotify連携設定を保存", fontWeight = FontWeight.Bold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { ExternalAppLauncher.openSpotify(context) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Spotifyを開く", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { ExternalAppLauncher.openRadiko(context) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Radio, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("radikoを開く", fontSize = 12.sp)
                    }
                }
            }
        }

        // --- 3. Android 12+ 権限リクエスト導線 ---
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = tokens.cardSurface.copy(alpha = 0.94f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Android 12以降に必要な権限",
                    color = tokens.onCard,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )

                PermissionActionRow(
                    title = "正確なアラーム (SCHEDULE_EXACT_ALARM)",
                    description = "設定時刻にズレなく単発起動するために必要です",
                    granted = perm.exactAlarmGranted,
                    actionLabel = "設定を開く",
                    onAction = {
                        runCatching { context.startActivity(PermissionHelper.exactAlarmSettingsIntent(context)) }
                    }
                )
                HorizontalDivider(color = tokens.divider)

                PermissionActionRow(
                    title = "通知の許可 (POST_NOTIFICATIONS)",
                    description = "Android 13以降でアラーム鳴動・スキップ通知に必要です",
                    granted = perm.notificationGranted,
                    actionLabel = "許可する",
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                )
                HorizontalDivider(color = tokens.divider)

                PermissionActionRow(
                    title = "全画面インテント (USE_FULL_SCREEN_INTENT)",
                    description = "Android 14以降でロック画面上に着せ替えアラーム画面を表示します",
                    granted = perm.fullScreenIntentGranted,
                    actionLabel = "設定を開く",
                    onAction = {
                        runCatching { context.startActivity(PermissionHelper.fullScreenIntentSettingsIntent(context)) }
                    }
                )
                HorizontalDivider(color = tokens.divider)

                PermissionActionRow(
                    title = "位置情報 (任意: 自宅Wi-Fi SSID判定用)",
                    description = "未許可でも動作します（その場合は「Wi-Fi接続有無のみ」に自動フォールバック）",
                    granted = perm.fineLocationGranted,
                    actionLabel = "許可する",
                    onAction = {
                        locationLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                )
            }
        }

        // --- 4. バッテリー最適化の除外設定（Galaxy / One UI 対策） ---
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = tokens.cardSurface.copy(alpha = 0.94f),
            border = BorderStroke(
                width = 1.dp,
                color = if (perm.ignoringBatteryOptimizations) tokens.successAccent.copy(alpha = 0.5f)
                else tokens.dangerAccent.copy(alpha = 0.5f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (perm.ignoringBatteryOptimizations) Icons.Rounded.CheckCircle else Icons.Rounded.BatteryAlert,
                        contentDescription = null,
                        tint = if (perm.ignoringBatteryOptimizations) tokens.successAccent else tokens.dangerAccent
                    )
                    Text(
                        text = "バッテリー最適化の除外 (Galaxy / One UI対策)",
                        color = tokens.onCard,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = if (perm.ignoringBatteryOptimizations) {
                        "最適化から除外済みです。One UI のスリープ対象アプリにも入っていないか念のためご確認ください。"
                    } else {
                        "Galaxy (One UI) では省電力機能でアラーム起動が遅延・制限される場合があります。以下から「制限なし」に設定することを強く推奨します。"
                    },
                    color = tokens.secondaryText,
                    fontSize = 12.sp
                )

                Text(
                    text = "• アプリ情報 > バッテリー >「制限なし」を選択\n• 設定 > デバイスケア > バッテリー > バックグラウンドでの使用を制限 >「スリープ状態にしないアプリ」へ本アプリを追加",
                    color = tokens.onCard,
                    fontSize = 12.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(PermissionHelper.requestIgnoreBatteryOptimizationsIntent(context))
                            }.onFailure {
                                context.startActivity(PermissionHelper.batteryOptimizationListIntent())
                            }
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.primaryAccent,
                            contentColor = tokens.onAccent
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("最適化を除外", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching { context.startActivity(PermissionHelper.appDetailsIntent(context)) }
                        },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("アプリ情報を開く", fontSize = 13.sp)
                    }
                }
            }
        }

        // --- 5. 動作確認ツール ---
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = tokens.cardSurface.copy(alpha = 0.94f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "クイック動作確認",
                    color = tokens.onCard,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = {
                        viewModel.runConditionTest(
                            AlarmConditionConfig(
                                requireCharging = true,
                                requireWifiConnected = true,
                                requireScreenOff = true,
                                requireDeviceStill = true,
                                requireDarkEnvironment = true
                            )
                        )
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.elevatedSurface,
                        contentColor = tokens.primaryAccent
                    ),
                    border = BorderStroke(1.dp, tokens.primaryAccent.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("今の端末状態で全条件を判定テスト")
                }

                OutlinedButton(
                    onClick = {
                        val activeTheme = snapshot.resolveTheme(null)
                        context.startActivity(
                            AlarmRingingActivity.createPreviewIntent(
                                context = context,
                                themeId = activeTheme.id,
                                timeLabel = "07:00",
                                alarmName = "着せ替えプレビュー"
                            )
                        )
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("現在のテーマでアラーム画面プレビュー")
                }
            }
        }
    }

    testResult?.let { result ->
        ConditionTestResultDialog(
            result = result,
            onDismiss = { viewModel.clearConditionTestResult() }
        )
    }
}

@Composable
private fun PermissionActionRow(
    title: String,
    description: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (granted) tokens.successAccent else tokens.dangerAccent,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = tokens.onCard, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = tokens.secondaryText, fontSize = 11.sp)
        }
        if (granted) {
            Text("許可済", color = tokens.successAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        } else {
            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, tokens.primaryAccent)
            ) {
                Text(actionLabel, color = tokens.primaryAccent, fontSize = 11.sp)
            }
        }
    }
}
