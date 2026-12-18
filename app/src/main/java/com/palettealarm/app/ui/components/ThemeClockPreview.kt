package com.palettealarm.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palettealarm.app.data.model.ClockFrameDecoration
import com.palettealarm.app.data.model.ClockVisualStyle
import com.palettealarm.app.data.model.ThemePreset
import com.palettealarm.app.theme.AppThemeTokens

/**
 * テーマ設定に応じた時計・タイマー文字スタイルと装飾枠を描画します。
 */
@Composable
fun ThemeClockDisplay(
    timeText: String,
    tokens: AppThemeTokens,
    modifier: Modifier = Modifier,
    large: Boolean = false
) {
    val fontSize = when {
        large && timeText.length > 5 -> 52.sp
        large -> 68.sp
        timeText.length > 5 -> 24.sp
        else -> 32.sp
    }

    val textStyle = when (tokens.clockStyle) {
        ClockVisualStyle.SIMPLE -> TextStyle(
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif,
            color = tokens.onBackground
        )
        ClockVisualStyle.DIGITAL_FRAME -> TextStyle(
            fontSize = fontSize,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 2.sp,
            color = tokens.onBackground
        )
        ClockVisualStyle.NEON -> TextStyle(
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 2.sp,
            color = tokens.primaryAccent,
            shadow = Shadow(
                color = tokens.primaryAccent.copy(alpha = 0.85f),
                offset = Offset(0f, 0f),
                blurRadius = if (large) 26f else 12f
            )
        )
        ClockVisualStyle.CLASSIC -> TextStyle(
            fontSize = fontSize,
            fontWeight = FontWeight.Normal,
            fontFamily = FontFamily.Serif,
            letterSpacing = 3.sp,
            color = tokens.onBackground
        )
    }

    val padH = if (large) 24.dp else 12.dp
    val padV = if (large) 14.dp else 6.dp

    val frameModifier = when (tokens.frameDecoration) {
        ClockFrameDecoration.NONE -> modifier.padding(horizontal = padH, vertical = padV)
        ClockFrameDecoration.ROUNDED_GLOW -> modifier
            .background(
                brush = Brush.linearGradient(
                    listOf(
                        tokens.primaryAccent.copy(alpha = 0.20f),
                        tokens.secondaryAccent.copy(alpha = 0.14f)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .border(
                width = 1.5.dp,
                brush = Brush.linearGradient(listOf(tokens.primaryAccent, tokens.secondaryAccent)),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(horizontal = padH, vertical = padV)
        ClockFrameDecoration.DOUBLE_LINE -> modifier
            .border(1.dp, tokens.primaryAccent.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
            .padding(4.dp)
            .border(1.dp, tokens.secondaryAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(horizontal = padH, vertical = padV)
        ClockFrameDecoration.CORNER_BRACKETS -> modifier.padding(horizontal = padH, vertical = padV)
    }

    Box(modifier = frameModifier, contentAlignment = Alignment.Center) {
        if (tokens.frameDecoration == ClockFrameDecoration.CORNER_BRACKETS) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val len = if (large) 18.dp.toPx() else 10.dp.toPx()
                val stroke = if (large) 2.5.dp.toPx() else 1.5.dp.toPx()
                val c = tokens.primaryAccent
                // 左上
                drawLine(c, Offset(0f, 0f), Offset(len, 0f), stroke)
                drawLine(c, Offset(0f, 0f), Offset(0f, len), stroke)
                // 右上
                drawLine(c, Offset(size.width, 0f), Offset(size.width - len, 0f), stroke)
                drawLine(c, Offset(size.width, 0f), Offset(size.width, len), stroke)
                // 左下
                drawLine(c, Offset(0f, size.height), Offset(len, size.height), stroke)
                drawLine(c, Offset(0f, size.height), Offset(0f, size.height - len), stroke)
                // 右下
                drawLine(c, Offset(size.width, size.height), Offset(size.width - len, size.height), stroke)
                drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - len), stroke)
            }
        }
        Text(
            text = timeText,
            style = textStyle,
            maxLines = 1
        )
    }
}

/**
 * Galaxy設定画面の「アラームの背景」項目内に表示する縦長スマホ画面型プレビューサムネイル。
 * タップで着せ替えテーマ編集画面へ遷移します。
 */
@Composable
fun PhoneMockupBackgroundPreview(
    themePreset: ThemePreset,
    timeText: String,
    alarmName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewTokens = AppThemeTokens.fromPreset(themePreset)

    Surface(
        modifier = modifier
            .width(126.dp)
            .height(220.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = previewTokens.background,
        border = BorderStroke(2.dp, previewTokens.primaryAccent.copy(alpha = 0.65f)),
        shadowElevation = 6.dp
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 背景グラデーション
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                previewTokens.background,
                                previewTokens.backgroundAccentGradientEnd
                            )
                        )
                    )
            )

            // ユーザー画像（背景用）
            themePreset.backgroundImage?.let { bg ->
                CroppedThemeImage(
                    uriString = bg.uri,
                    cropRect = bg.cropRect,
                    contentDescription = null,
                    alpha = 0.62f,
                    maxDimension = 360,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(previewTokens.background.copy(alpha = 0.35f))
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // ノッチ風ステータスバー
                Box(
                    modifier = Modifier
                        .width(30.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(previewTokens.onBackground.copy(alpha = 0.25f))
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    themePreset.iconImage?.let { iconSlot ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(previewTokens.cardSurface)
                        ) {
                            CroppedThemeImage(
                                uriString = iconSlot.uri,
                                cropRect = iconSlot.cropRect,
                                contentDescription = null,
                                maxDimension = 180,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    ThemeClockDisplay(
                        timeText = timeText,
                        tokens = previewTokens,
                        large = false
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = alarmName.ifBlank { themePreset.name },
                        color = previewTokens.secondaryText,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // 模擬ストップボタン
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(20.dp)
                        .clip(RoundedCornerShape(50))
                        .background(previewTokens.primaryAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "ストップ",
                        color = previewTokens.onAccent,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
