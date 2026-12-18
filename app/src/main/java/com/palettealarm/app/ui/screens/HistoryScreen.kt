package com.palettealarm.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palettealarm.app.alarm.AlarmScheduleCalculator
import com.palettealarm.app.data.model.AlarmHistoryEntry
import com.palettealarm.app.data.model.TriggerOutcome
import com.palettealarm.app.theme.LocalAppThemeTokens
import com.palettealarm.app.ui.MainViewModel
import com.palettealarm.app.ui.components.CroppedThemeImage

/**
 * スキップ・誤爆防止履歴画面。
 * 時刻・不一致だった条件・実行された動作に加え、テーマごとの一言メッセージをカード表示します。
 */
@Composable
fun HistoryScreen(viewModel: MainViewModel) {
    val snapshot by viewModel.snapshot.collectAsState()
    val tokens = LocalAppThemeTokens.current
    var skipOnly by remember { mutableStateOf(false) }

    val filtered = remember(snapshot.history, skipOnly) {
        if (!skipOnly) snapshot.history
        else snapshot.history.filter {
            it.outcome == TriggerOutcome.SKIPPED_SILENT ||
                it.outcome == TriggerOutcome.VIBRATE_ONLY_MISMATCH ||
                it.outcome == TriggerOutcome.SKIPPED_HOLIDAY
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "スキップ・鳴動履歴",
                        color = tokens.onBackground,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "誤爆防止でスキップされた理由とテーマメッセージを確認",
                        color = tokens.secondaryText,
                        fontSize = 12.sp
                    )
                }
                if (snapshot.history.isNotEmpty()) {
                    IconButton(onClick = { viewModel.clearHistory() }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "履歴をクリア",
                            tint = tokens.dangerAccent
                        )
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !skipOnly,
                    onClick = { skipOnly = false },
                    label = { Text("すべて (${snapshot.history.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                        selectedLabelColor = tokens.primaryAccent
                    )
                )
                FilterChip(
                    selected = skipOnly,
                    onClick = { skipOnly = true },
                    label = { Text("スキップ・誤爆防止のみ") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                        selectedLabelColor = tokens.primaryAccent
                    )
                )
            }
        }

        if (filtered.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = tokens.cardSurface.copy(alpha = 0.88f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsOff,
                            contentDescription = null,
                            tint = tokens.primaryAccent,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "履歴はまだありません",
                            color = tokens.onCard,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "アラームやタイマーが時刻に到達すると、鳴動または誤爆防止スキップの記録がここに表示されます。",
                            color = tokens.secondaryText,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { entry ->
                val themeForEntry = snapshot.resolveTheme(entry.themeId)
                HistoryItemCard(
                    entry = entry,
                    iconUri = themeForEntry.iconImage?.uri,
                    iconCrop = themeForEntry.iconImage?.cropRect
                )
            }
        }
    }
}

@Composable
private fun HistoryItemCard(
    entry: AlarmHistoryEntry,
    iconUri: String?,
    iconCrop: com.palettealarm.app.data.model.NormalizedCropRect?
) {
    val tokens = LocalAppThemeTokens.current
    val isSkipped = entry.outcome == TriggerOutcome.SKIPPED_SILENT ||
        entry.outcome == TriggerOutcome.SKIPPED_HOLIDAY
    val isVibrateOnly = entry.outcome == TriggerOutcome.VIBRATE_ONLY_MISMATCH ||
        entry.outcome == TriggerOutcome.PLAYED_BLUETOOTH_VIBRATE_ONLY

    val badgeColor = when {
        isSkipped -> tokens.dangerAccent
        isVibrateOnly -> tokens.primaryAccent
        else -> tokens.successAccent
    }
    val badgeIcon = when {
        isSkipped -> Icons.Rounded.NotificationsOff
        isVibrateOnly -> Icons.Rounded.Vibration
        else -> Icons.Rounded.NotificationsActive
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = tokens.cardSurface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = badgeIcon,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "${entry.scheduledTimeLabel}  ${entry.alarmName}",
                        color = tokens.onCard,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = AlarmScheduleCalculator.formatFullDateTime(entry.timestampMillis),
                    color = tokens.secondaryText,
                    fontSize = 11.sp
                )
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = badgeColor.copy(alpha = 0.16f)
            ) {
                Text(
                    text = entry.outcome.label,
                    color = badgeColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            if (entry.failedConditions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "不一致だった条件:",
                        color = tokens.secondaryText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    entry.failedConditions.forEach { reason ->
                        Text(
                            text = "• $reason",
                            color = tokens.onCard,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            if ((isSkipped || isVibrateOnly) && entry.themeMessage.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = tokens.elevatedSurface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!iconUri.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(tokens.cardSurface)
                            ) {
                                CroppedThemeImage(
                                    uriString = iconUri,
                                    cropRect = iconCrop,
                                    contentDescription = null,
                                    maxDimension = 160,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.ChatBubbleOutline,
                                contentDescription = null,
                                tint = tokens.primaryAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Text(
                            text = entry.themeMessage,
                            color = tokens.onCard,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
