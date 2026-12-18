package com.palettealarm.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palettealarm.app.data.model.AlarmConditionConfig
import com.palettealarm.app.data.model.BluetoothAudioBehavior
import com.palettealarm.app.data.model.MismatchAction
import com.palettealarm.app.data.model.TimerItem
import com.palettealarm.app.theme.LocalAppThemeTokens
import com.palettealarm.app.ui.MainViewModel
import com.palettealarm.app.ui.components.ThemeClockDisplay
import com.palettealarm.app.ui.components.TimerDurationWheelPicker
import kotlinx.coroutines.delay

/**
 * Galaxy標準時計アプリ風のタイマー画面。
 * - 上部: 「時 : 分 : 秒」の3列ホイールピッカー
 * - 非・常駐設計: 開始時に AlarmManager へ終了時刻を1回予約し、画面表示中のみ差分カウントダウンを描画
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimerScreen(viewModel: MainViewModel) {
    val snapshot by viewModel.snapshot.collectAsState()
    val tokens = LocalAppThemeTokens.current

    var draft by remember {
        mutableStateOf(
            TimerItem(
                label = "タイマー",
                hours = 0,
                minutes = 5,
                seconds = 0
            )
        )
    }

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(500L)
        }
    }

    val activeRunningTimer = snapshot.timers.firstOrNull { it.isRunning || it.isPaused }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .padding(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "タイマー",
                color = tokens.onBackground,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            // 稼働中タイマーのカウントダウンカード
            if (activeRunningTimer != null) {
                val remaining = activeRunningTimer.currentRemainingMillis(nowMillis)
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = tokens.cardSurface.copy(alpha = 0.95f),
                    border = BorderStroke(1.5.dp, tokens.primaryAccent.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = activeRunningTimer.label.ifBlank { "カウントダウン中" },
                            color = tokens.secondaryText,
                            fontSize = 14.sp
                        )
                        ThemeClockDisplay(
                            timeText = formatMillisToHms(remaining),
                            tokens = tokens,
                            large = true
                        )
                        Text(
                            text = if (activeRunningTimer.isRunning) {
                                "省電力モード: AlarmManagerで終了時刻のみ単発予約中"
                            } else {
                                "一時停止中"
                            },
                            color = tokens.primaryAccent,
                            fontSize = 11.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.resetTimer(activeRunningTimer) },
                                shape = RoundedCornerShape(50)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("リセット")
                            }
                            Button(
                                onClick = {
                                    if (activeRunningTimer.isRunning) {
                                        viewModel.pauseTimer(activeRunningTimer)
                                    } else {
                                        viewModel.startTimer(activeRunningTimer)
                                    }
                                },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = tokens.primaryAccent,
                                    contentColor = tokens.onAccent
                                )
                            ) {
                                Icon(
                                    imageVector = if (activeRunningTimer.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.size(6.dp))
                                Text(if (activeRunningTimer.isRunning) "一時停止" else "再開")
                            }
                        }
                    }
                }
            }

            // 上部エリア: 「時 : 分 : 秒」3列ホイールピッカー
            TimerDurationWheelPicker(
                hours = draft.hours,
                minutes = draft.minutes,
                seconds = draft.seconds,
                onHoursChange = { draft = draft.copy(hours = it) },
                onMinutesChange = { draft = draft.copy(minutes = it) },
                onSecondsChange = { draft = draft.copy(seconds = it) }
            )

            // 中央エリア: 角丸設定カード
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = tokens.cardSurface.copy(alpha = 0.94f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // タイマー名（下線のみ）
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (draft.label.isEmpty()) {
                            Text("タイマー名", color = tokens.mutedText, fontSize = 15.sp)
                        }
                        BasicTextField(
                            value = draft.label,
                            onValueChange = { draft = draft.copy(label = it) },
                            singleLine = true,
                            textStyle = TextStyle(color = tokens.onCard, fontSize = 16.sp),
                            cursorBrush = SolidColor(tokens.primaryAccent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    HorizontalDivider(color = tokens.divider)

                    Text("タイマー誤爆防止フィルタ", color = tokens.onCard, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    val cond = draft.conditions
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = cond.requireWifiConnected,
                            onClick = {
                                draft = draft.copy(conditions = cond.copy(requireWifiConnected = !cond.requireWifiConnected))
                            },
                            label = { Text("Wi-Fi時のみ", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                selectedLabelColor = tokens.primaryAccent
                            )
                        )
                        FilterChip(
                            selected = cond.requireCharging,
                            onClick = {
                                draft = draft.copy(conditions = cond.copy(requireCharging = !cond.requireCharging))
                            },
                            label = { Text("充電中のみ", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                selectedLabelColor = tokens.primaryAccent
                            )
                        )
                        FilterChip(
                            selected = cond.mismatchAction == MismatchAction.VIBRATE_ONLY,
                            onClick = {
                                val next = if (cond.mismatchAction == MismatchAction.VIBRATE_ONLY) {
                                    MismatchAction.SKIP_SILENTLY
                                } else {
                                    MismatchAction.VIBRATE_ONLY
                                }
                                draft = draft.copy(conditions = cond.copy(mismatchAction = next))
                            },
                            label = {
                                Text(
                                    text = if (cond.mismatchAction == MismatchAction.VIBRATE_ONLY) "不一致:バイブのみ" else "不一致:スキップ",
                                    fontSize = 12.sp
                                )
                            }
                        )
                        FilterChip(
                            selected = cond.bluetoothBehavior != BluetoothAudioBehavior.NORMAL,
                            onClick = {
                                val next = when (cond.bluetoothBehavior) {
                                    BluetoothAudioBehavior.NORMAL -> BluetoothAudioBehavior.LIMITED_VOLUME
                                    BluetoothAudioBehavior.LIMITED_VOLUME -> BluetoothAudioBehavior.VIBRATE_ONLY
                                    BluetoothAudioBehavior.VIBRATE_ONLY -> BluetoothAudioBehavior.NORMAL
                                }
                                draft = draft.copy(conditions = cond.copy(bluetoothBehavior = next))
                            },
                            label = { Text(cond.bluetoothBehavior.shortLabel, fontSize = 12.sp) }
                        )
                    }
                }
            }

            // 保存済みタイマープリセット一覧
            Text(
                text = "プリセットタイマー",
                color = tokens.secondaryText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            snapshot.timers.forEach { preset ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = tokens.cardSurface.copy(alpha = 0.90f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(preset.label, color = tokens.onCard, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                text = "%02d:%02d:%02d".format(preset.hours, preset.minutes, preset.seconds),
                                color = tokens.primaryAccent,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (preset.conditions.hasAnyActiveCondition()) {
                                Text(
                                    text = preset.conditions.summaryText(),
                                    color = tokens.secondaryText,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        IconButton(onClick = { viewModel.deleteTimer(preset.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "削除", tint = tokens.mutedText)
                        }
                        Button(
                            onClick = { viewModel.startTimer(preset) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.primaryAccent,
                                contentColor = tokens.onAccent
                            )
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("開始", fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // 下部固定フローティングピルバー（プリセット保存 | 開始）
        Surface(
            shape = RoundedCornerShape(50),
            color = tokens.pillBarSurface.copy(alpha = 0.96f),
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, tokens.divider),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp, vertical = 14.dp)
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clickable {
                            viewModel.saveTimerPreset(draft.copy(id = java.util.UUID.randomUUID().toString()))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("プリセット保存", color = tokens.onCard, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(22.dp)
                        .background(tokens.divider)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clickable {
                            val newTimer = draft.copy(id = java.util.UUID.randomUUID().toString())
                            viewModel.startTimer(newTimer)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("スタート", color = tokens.primaryAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}

private fun formatMillisToHms(millis: Long): String {
    val totalSec = (millis / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return "%02d:%02d:%02d".format(h, m, s)
}
