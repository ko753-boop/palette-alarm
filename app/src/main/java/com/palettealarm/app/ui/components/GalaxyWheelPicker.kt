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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
 * ドラムロール型ホイールピッカーの循環インデックス計算ロジック（純粋関数・テスト対象）。
 */
object WheelIndexMath {

    const val DEFAULT_CYCLES = 400

    fun itemCount(range: IntRange): Int = (range.last - range.first + 1).coerceAtLeast(1)

    fun virtualCount(range: IntRange, cycles: Int = DEFAULT_CYCLES): Int =
        itemCount(range) * cycles.coerceAtLeast(1)

    fun initialVirtualIndex(
        range: IntRange,
        selectedValue: Int,
        cycles: Int = DEFAULT_CYCLES
    ): Int {
        val count = itemCount(range)
        val total = virtualCount(range, cycles)
        val midBase = (total / 2) - Math.floorMod(total / 2, count)
        val offset = (selectedValue.coerceIn(range.first, range.last) - range.first)
        return midBase + offset
    }

    fun valueAtIndex(range: IntRange, virtualIndex: Int): Int {
        val count = itemCount(range)
        val offset = Math.floorMod(virtualIndex, count)
        return range.first + offset
    }

    /**
     * 現在表示中の virtualIndex に最も近い、targetValue を表すインデックスを返す。
     */
    fun nearestVirtualIndexForValue(
        range: IntRange,
        currentIndex: Int,
        targetValue: Int,
        cycles: Int = DEFAULT_CYCLES
    ): Int {
        val count = itemCount(range)
        val total = virtualCount(range, cycles)
        val targetOffset = targetValue.coerceIn(range.first, range.last) - range.first
        val currentOffset = Math.floorMod(currentIndex, count)
        var delta = targetOffset - currentOffset
        if (delta > count / 2) delta -= count
        if (delta < -count / 2) delta += count
        val candidate = currentIndex + delta
        return if (candidate in 0 until total) {
            candidate
        } else {
            initialVirtualIndex(range, targetValue, cycles)
        }
    }
}

/**
 * ホイールの現在の中央選択値を、保存ボタン押下時など任意のタイミングで同期的に読み取るための状態ホルダ。
 */
@Stable
class GalaxyWheelState(
    val range: IntRange,
    val listState: LazyListState,
    val virtualCount: Int
) {
    fun currentCenterIndex(): Int {
        val layoutInfo = listState.layoutInfo
        val visible = layoutInfo.visibleItemsInfo
        if (visible.isEmpty()) {
            return listState.firstVisibleItemIndex
        }
        val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
        return visible.minByOrNull { item ->
            abs((item.offset + item.size / 2) - viewportCenter)
        }?.index ?: listState.firstVisibleItemIndex
    }

    fun currentCenterValue(): Int = WheelIndexMath.valueAtIndex(range, currentCenterIndex())
}

@Composable
fun rememberGalaxyWheelState(
    range: IntRange,
    initialValue: Int,
    key: Any? = Unit
): GalaxyWheelState {
    val virtualCount = remember(range) { WheelIndexMath.virtualCount(range) }
    val initialIndex = remember(range, key) {
        WheelIndexMath.initialVirtualIndex(range, initialValue)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    return remember(range, key, listState) {
        GalaxyWheelState(
            range = range,
            listState = listState,
            virtualCount = virtualCount
        )
    }
}

/**
 * Galaxy標準時計アプリ(One UI)を忠実に模倣したドラムロール型ホイールピッカー。
 * - rememberUpdatedState により最新コールバック・最新値のみを参照（クロージャ陳腐化を防止）
 * - スクロール中だけでなくスナップ完了時 (isScrollInProgress: true -> false) にも中央値を確実に確定
 * - 外部からの値が現在の中央値と一致している場合は位置リセットを行わない
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalaxyNumberWheel(
    range: IntRange,
    selectedValue: Int,
    onValueSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    state: GalaxyWheelState = rememberGalaxyWheelState(range = range, initialValue = selectedValue),
    label: String? = null,
    itemHeight: Dp = 58.dp,
    visibleItemCount: Int = 3,
    centerFontSize: TextUnit = 46.sp
) {
    val tokens = LocalAppThemeTokens.current
    val haptic = LocalHapticFeedback.current
    val listState = state.listState

    val latestSelectedValue by rememberUpdatedState(selectedValue)
    val latestOnValueSelected by rememberUpdatedState(onValueSelected)

    val centerIndex by remember(state) {
        derivedStateOf { state.currentCenterIndex() }
    }

    // 1. スクロール中の中央インデックス変化を即座に反映
    LaunchedEffect(state) {
        snapshotFlow { centerIndex }
            .distinctUntilChanged()
            .filter { it >= 0 }
            .collect { idx ->
                val value = WheelIndexMath.valueAtIndex(range, idx)
                if (value != latestSelectedValue) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    latestOnValueSelected(value)
                }
            }
    }

    // 2. スナップ完了時 (isScrollInProgress == false) にも中央の実表示値を確実に確定
    LaunchedEffect(state) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .filter { isScrolling -> !isScrolling }
            .collect {
                val snappedValue = state.currentCenterValue()
                if (snappedValue != latestSelectedValue) {
                    latestOnValueSelected(snappedValue)
                }
            }
    }

    // 3. 外部から selectedValue が明示的に変更された場合のみ最短距離で同期（スクロール中や一致時は動かさない）
    LaunchedEffect(selectedValue, state) {
        if (!listState.isScrollInProgress) {
            val currentVal = state.currentCenterValue()
            if (currentVal != selectedValue) {
                val targetIndex = WheelIndexMath.nearestVirtualIndexForValue(
                    range = range,
                    currentIndex = state.currentCenterIndex(),
                    targetValue = selectedValue
                )
                listState.scrollToItem(targetIndex)
            }
        }
    }

    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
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
                items(state.virtualCount) { index ->
                    val value = WheelIndexMath.valueAtIndex(range, index)
                    val distanceFactor by remember(index, listState) {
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
    modifier: Modifier = Modifier,
    hourState: GalaxyWheelState = rememberGalaxyWheelState(range = 0..23, initialValue = hour),
    minuteState: GalaxyWheelState = rememberGalaxyWheelState(range = 0..59, initialValue = minute)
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
            state = hourState,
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
            state = minuteState,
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
