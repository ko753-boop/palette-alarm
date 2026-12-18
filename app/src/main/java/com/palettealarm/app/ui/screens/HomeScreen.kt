package com.palettealarm.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palettealarm.app.alarm.AlarmScheduleCalculator
import com.palettealarm.app.data.model.AlarmItem
import com.palettealarm.app.theme.LocalAppThemeTokens
import com.palettealarm.app.ui.MainViewModel
import com.palettealarm.app.ui.components.CroppedThemeImage
import com.palettealarm.app.ui.components.ThemeClockDisplay
import com.palettealarm.app.util.ExternalAppLauncher
import java.time.Duration
import java.time.ZonedDateTime

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onCreateAlarm: () -> Unit,
    onEditAlarm: (String) -> Unit,
    onOpenThemeStudio: () -> Unit
) {
    val snapshot by viewModel.snapshot.collectAsState()
    val tokens = LocalAppThemeTokens.current
    val context = LocalContext.current
    var selectedGroup by remember { mutableStateOf("すべて") }

    val filteredAlarms = remember(snapshot.alarms, selectedGroup) {
        if (selectedGroup == "すべて") snapshot.alarms
        else snapshot.alarms.filter { it.groupName == selectedGroup }
    }

    val nextAlarmInfo = remember(snapshot.alarms) {
        val now = ZonedDateTime.now()
        snapshot.alarms
            .filter { it.enabled }
            .mapNotNull { alarm ->
                AlarmScheduleCalculator.computeNextTriggerDateTime(alarm, now)?.let { alarm to it }
            }
            .minByOrNull { it.second }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // --- One UI 風の大型ヘッダー（テーマのヘッダー画像を美しく反映） ---
            item {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = tokens.cardSurface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, tokens.divider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        tokens.preset.headerImage?.let { headerSlot ->
                            CroppedThemeImage(
                                uriString = headerSlot.uri,
                                cropRect = headerSlot.cropRect,
                                contentDescription = null,
                                alpha = 0.34f,
                                maxDimension = 720,
                                modifier = Modifier.matchParentSize()
                            )
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                tokens.cardSurface.copy(alpha = 0.86f),
                                                tokens.cardSurface.copy(alpha = 0.45f)
                                            )
                                        )
                                    )
                            )
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 22.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "アラーム",
                                    color = tokens.onCard,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = tokens.elevatedSurface.copy(alpha = 0.9f),
                                        modifier = Modifier.clickable {
                                            ExternalAppLauncher.openRadiko(context)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Radio,
                                                contentDescription = "radikoを開く",
                                                tint = tokens.secondaryAccent,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = "radiko",
                                                color = tokens.onCard,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = tokens.primaryAccent.copy(alpha = 0.18f),
                                        modifier = Modifier.clickable(onClick = onOpenThemeStudio)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Palette,
                                                contentDescription = null,
                                                tint = tokens.primaryAccent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = tokens.preset.name,
                                                color = tokens.onCard,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            if (nextAlarmInfo != null) {
                                val (alarm, nextDt) = nextAlarmInfo
                                val diff = Duration.between(ZonedDateTime.now(), nextDt).coerceAtLeast(Duration.ZERO)
                                val hours = diff.toHours()
                                val mins = diff.toMinutes() % 60
                                Text(
                                    text = "次回: ${hours}時間${mins}分後（${AlarmScheduleCalculator.formatNextOccurrenceHeader(alarm)}）",
                                    color = tokens.primaryAccent,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else {
                                Text(
                                    text = "有効なアラームはありません",
                                    color = tokens.secondaryText,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }

            // --- グループフィルターチップ ---
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val allGroups = listOf("すべて") + snapshot.alarmGroups
                    allGroups.forEach { group ->
                        FilterChip(
                            selected = selectedGroup == group,
                            onClick = { selectedGroup = group },
                            label = { Text(group, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.primaryAccent.copy(alpha = 0.22f),
                                selectedLabelColor = tokens.primaryAccent
                            )
                        )
                    }
                }
            }

            if (filteredAlarms.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = tokens.cardSurface.copy(alpha = 0.85f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "アラームがありません",
                                color = tokens.onCard,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "右下の＋ボタンから新しいアラームを作成できます。",
                                color = tokens.secondaryText,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            } else {
                items(filteredAlarms, key = { it.id }) { alarm ->
                    AlarmListCard(
                        alarm = alarm,
                        onClick = { onEditAlarm(alarm.id) },
                        onToggle = { enabled -> viewModel.toggleAlarm(alarm, enabled) },
                        onDelete = { viewModel.deleteAlarm(alarm.id) }
                    )
                }
            }
        }

        // --- 右下FAB（テーマの丸抜きアイコンがある場合は背景に透かし合成） ---
        FloatingActionButton(
            onClick = onCreateAlarm,
            shape = CircleShape,
            containerColor = tokens.primaryAccent,
            contentColor = tokens.onAccent,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 20.dp)
                .size(60.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                tokens.preset.iconImage?.let { iconSlot ->
                    CroppedThemeImage(
                        uriString = iconSlot.uri,
                        cropRect = iconSlot.cropRect,
                        contentDescription = null,
                        alpha = 0.28f,
                        maxDimension = 180,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "アラームを追加",
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    }
}

@Composable
private fun AlarmListCard(
    alarm: AlarmItem,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = tokens.cardSurface.copy(alpha = if (alarm.enabled) 0.94f else 0.70f),
        border = BorderStroke(
            width = 1.dp,
            color = if (alarm.enabled) tokens.primaryAccent.copy(alpha = 0.35f) else tokens.divider
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // テーマの丸抜きアイコンをリストアイコンとして組み込み
                tokens.preset.iconImage?.let { iconSlot ->
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(tokens.elevatedSurface)
                    ) {
                        CroppedThemeImage(
                            uriString = iconSlot.uri,
                            cropRect = iconSlot.cropRect,
                            contentDescription = null,
                            maxDimension = 180,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    if (alarm.name.isNotBlank()) {
                        Text(
                            text = alarm.name,
                            color = tokens.secondaryText,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    ThemeClockDisplay(
                        timeText = alarm.formattedTime(),
                        tokens = tokens,
                        large = false
                    )
                }

                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "削除",
                        tint = tokens.mutedText,
                        modifier = Modifier.size(20.dp)
                    )
                }
                OneUiSwitch(checked = alarm.enabled, onCheckedChange = onToggle)
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = buildString {
                        append(AlarmScheduleCalculator.formatRepeatDaysSummary(alarm))
                        if (alarm.excludeJapaneseHolidays) append("・祝日除外")
                    },
                    color = tokens.secondaryText,
                    fontSize = 12.sp
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = tokens.elevatedSurface
                ) {
                    Text(
                        text = alarm.groupName,
                        color = tokens.secondaryText,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            if (alarm.conditions.hasAnyActiveCondition()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = tokens.primaryAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = alarm.conditions.summaryText(),
                        color = tokens.primaryAccent,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
