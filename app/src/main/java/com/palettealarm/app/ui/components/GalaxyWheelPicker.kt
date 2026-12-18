package com.palettealarm.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palettealarm.app.theme.LocalAppThemeTokens
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlin.math.abs

/**
 * Galaxy標準時計アプリ(One UI)を忠実に模倣したドラムロール型ホイールピッカー。
 * 中央の数字を大きくくっきり表示し、前後の数字を縮小＋半透明＋3D傾きで立体感を表現します。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalaxyNumberWheel(
    range: IntRange,
    selectedValue: Int,
    onValueSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    itemHeight: Dp = 58.dp,
    visibleItemCount: Int = 3,
    centerFontSize: TextUnit = 46.sp
) {
    val tokens = LocalAppThemeTokens.current
    val haptic = LocalHapticFeedback.current
    val values = remember(range) { range.toList() }
    val count = values.size
    val virtualCount = remember(count) { count * 400 }
    val initialVirtualIndex = remember(count) {
        val base = (virtualCount / 2) - ((virtualCount / 2) % count)
        val offset = values.indexOf(selectedValue).coerceAtLeast(0)
        base + offset
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialVirtualIndex)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)

    val centerIndex by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            layoutInfo.visibleItemsInfo.minByOrNull { item ->
                abs((item.offset + item.size / 2) - viewportCenter)
            }?.index ?: listState.firstVisibleItemIndex
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { centerIndex }
            .distinctUntilChanged()
            .filter { it >= 0 }
            .collect { idx ->
                val value = values[idx % count]
                if (value != selectedValue) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onValueSelected(value)
                }
            }
    }

    // 外部から値がリセットされた場合は該当位置へ同期
    LaunchedEffect(selectedValue) {
        val currentVal = values[centerIndex % count]
        if (currentVal != selectedValue && !listState.isScrollInProgress) {
            val base = (virtualCount / 2) - ((virtualCount / 2) % count)
            val offset = values.indexOf(selectedValue).coerceAtLeast(0)
            listState.scrollToItem(base + offset)
        }
    }

    val totalHeight = itemHeight * visibleItemCount
    val verticalPadding = itemHeight * ((visibleItemCount - 1) / 2)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                color = tokens.secondaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        Box(
            modifier = Modifier.height(totalHeight),
            contentAlignment = Alignment.Center
        ) {
            // 中央の微妙なハイライト帯
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight + 4.dp)
                    .background(
                        color = tokens.primaryAccent.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(16.dp)
                    )
            )

            LazyColumn(
                state = listState,
                flingBehavior = flingBehavior,
                contentPadding = PaddingValues(vertical = verticalPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.height(totalHeight)
            ) {
                items(virtualCount) { index ->
                    val value = values[index % count]
                    val distanceFactor by remember {
                        derivedStateOf {
                            val layoutInfo = listState.layoutInfo
                            val info = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                            if (info == null) {
                                1f
                            } else {
                                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2f
                                val itemCenter = info.offset + info.size / 2f
                                val normalized = (itemCenter - viewportCenter) / info.size.toFloat().coerceAtLeast(1f)
                                normalized.coerceIn(-2f, 2f)
                            }
                        }
                    }

                    val absDist = abs(distanceFactor)
                    val isCenter = absDist < 0.35f
                    val scale = (1f - absDist * 0.24f).coerceIn(0.56f, 1.0f)
                    val alpha = (1f - absDist * 0.62f).coerceIn(0.16f, 1.0f)

                    Box(
                        modifier = Modifier
                            .height(itemHeight)
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                this.alpha = alpha
                                rotationX = -distanceFactor * 26f
                                cameraDistance = 12f * density
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "%02d".format(value),
                            fontSize = centerFontSize,
                            fontWeight = if (isCenter) FontWeight.Bold else FontWeight.Medium,
                            fontFamily = FontFamily.SansSerif,
                            color = if (isCenter) tokens.onBackground else tokens.secondaryText,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

/**
 * アラーム設定用「時 : 分」2列ホイールピッカー (Galaxy One UI 風)
 */
@Composable
fun AlarmTimeWheelPicker(
    hour: Int,
    minute: Int,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAppThemeTokens.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        GalaxyNumberWheel(
            range = 0..23,
            selectedValue = hour,
            onValueSelected = onHourChange,
            itemHeight = 64.dp,
            visibleItemCount = 3,
            centerFontSize = 52.sp,
            modifier = Modifier.width(108.dp)
        )
        Text(
            text = ":",
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            color = tokens.primaryAccent,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        GalaxyNumberWheel(
            range = 0..59,
            selectedValue = minute,
            onValueSelected = onMinuteChange,
            itemHeight = 64.dp,
            visibleItemCount = 3,
            centerFontSize = 52.sp,
            modifier = Modifier.width(108.dp)
        )
    }
}

/**
 * タイマー設定用「時 : 分 : 秒」3列ホイールピッカー (Galaxy One UI 風)
 */
@Composable
fun TimerDurationWheelPicker(
    hours: Int,
    minutes: Int,
    seconds: Int,
    onHoursChange: (Int) -> Unit,
    onMinutesChange: (Int) -> Unit,
    onSecondsChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAppThemeTokens.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        GalaxyNumberWheel(
            range = 0..99,
            selectedValue = hours,
            onValueSelected = onHoursChange,
            label = "時間",
            itemHeight = 56.dp,
            visibleItemCount = 3,
            centerFontSize = 40.sp,
            modifier = Modifier.width(86.dp)
        )
        Text(
            text = ":",
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            color = tokens.primaryAccent,
            modifier = Modifier.padding(top = 18.dp, start = 6.dp, end = 6.dp)
        )
        GalaxyNumberWheel(
            range = 0..59,
            selectedValue = minutes,
            onValueSelected = onMinutesChange,
            label = "分",
            itemHeight = 56.dp,
            visibleItemCount = 3,
            centerFontSize = 40.sp,
            modifier = Modifier.width(86.dp)
        )
        Text(
            text = ":",
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            color = tokens.primaryAccent,
            modifier = Modifier.padding(top = 18.dp, start = 6.dp, end = 6.dp)
        )
        GalaxyNumberWheel(
            range = 0..59,
            selectedValue = seconds,
            onValueSelected = onSecondsChange,
            label = "秒",
            itemHeight = 56.dp,
            visibleItemCount = 3,
            centerFontSize = 40.sp,
            modifier = Modifier.width(86.dp)
        )
    }
}
