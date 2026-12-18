package com.palettealarm.app.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import com.palettealarm.app.ui.components.CroppedThemeImage
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 抽出カラー連動の軽量 Canvas 視覚演出＋背景透かし画像コンテナ。
 * - enableGradientWave: 抽出カラーのグラデーション揺らぎ
 * - enableSparkles: 軽量な光粒パーティクル
 * - backgroundImage: ユーザー取り込み画像の切り抜き透かし
 */
@Composable
fun ThemeAmbientBackground(
    modifier: Modifier = Modifier,
    tokens: AppThemeTokens = LocalAppThemeTokens.current,
    overrideBackgroundUri: String? = null,
    watermarkAlphaOverride: Float? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val preset = tokens.preset
    val transition = rememberInfiniteTransition(label = "themeAmbient")
    val wavePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )
    val sparklePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sparklePhase"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // 1. ベース＋グラデーション揺らぎ
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = tokens.background)
            if (preset.enableGradientWave) {
                val cx1 = size.width * (0.25f + 0.16f * cos(wavePhase))
                val cy1 = size.height * (0.18f + 0.08f * sin(wavePhase))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tokens.primaryAccent.copy(alpha = if (tokens.isLightMode) 0.22f else 0.20f),
                            Color.Transparent
                        ),
                        center = Offset(cx1, cy1),
                        radius = size.maxDimension * 0.62f
                    ),
                    center = Offset(cx1, cy1),
                    radius = size.maxDimension * 0.62f
                )

                val cx2 = size.width * (0.78f + 0.14f * sin(wavePhase * 0.8f))
                val cy2 = size.height * (0.78f + 0.08f * cos(wavePhase * 0.8f))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tokens.secondaryAccent.copy(alpha = if (tokens.isLightMode) 0.16f else 0.14f),
                            Color.Transparent
                        ),
                        center = Offset(cx2, cy2),
                        radius = size.maxDimension * 0.55f
                    ),
                    center = Offset(cx2, cy2),
                    radius = size.maxDimension * 0.55f
                )
            }
        }

        // 2. ユーザー取り込み画像の背景透かし（スヌーズスロット画像差し替えにも対応）
        val bgUri = overrideBackgroundUri ?: preset.backgroundImage?.uri
        if (!bgUri.isNullOrBlank()) {
            val crop = if (overrideBackgroundUri != null) null else preset.backgroundImage?.cropRect
            CroppedThemeImage(
                uriString = bgUri,
                cropRect = crop,
                contentDescription = null,
                alpha = (watermarkAlphaOverride ?: preset.watermarkAlpha).coerceIn(0.05f, 0.88f),
                modifier = Modifier.fillMaxSize()
            )
            // 可読性保護のグラデーションベール
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            tokens.background.copy(alpha = 0.55f),
                            tokens.background.copy(alpha = 0.35f),
                            tokens.background.copy(alpha = 0.72f)
                        )
                    )
                )
            }
        }

        // 3. 軽量な光粒（Sparkles）
        if (preset.enableSparkles) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val particleCount = 16
                for (i in 0 until particleCount) {
                    val seed = i * 37.13f
                    val xNorm = ((sin(seed) * 0.5f + 0.5f) + 0.04f * sin(sparklePhase * 2f * PI.toFloat() + i))
                        .coerceIn(0.02f, 0.98f)
                    val yNorm = ((cos(seed * 1.3f) * 0.5f + 0.5f) - sparklePhase * 0.25f + 1f) % 1f
                    val twinkle = (0.35f + 0.65f * ((sin(sparklePhase * 2f * PI.toFloat() + i * 1.1f) + 1f) * 0.5f))
                    val radius = (2.5f + (i % 4) * 1.8f) * density
                    val color = if (i % 2 == 0) tokens.primaryAccent else tokens.secondaryAccent
                    drawCircle(
                        color = color.copy(alpha = 0.26f * twinkle),
                        radius = radius,
                        center = Offset(size.width * xNorm, size.height * yNorm)
                    )
                }
            }
        }

        content()
    }
}

/**
 * アラーム鳴動画面・プレビュー用の波紋 Canvas 演出。
 */
@Composable
fun RingingRippleOverlay(
    modifier: Modifier = Modifier,
    accentColor: Color,
    secondaryColor: Color,
    enabled: Boolean
) {
    if (!enabled) return
    val transition = rememberInfiniteTransition(label = "ringingRipple")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rippleProgress"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val center = Offset(size.width * 0.5f, size.height * 0.36f)
        val maxRadius = size.minDimension * 0.68f
        for (i in 0 until 3) {
            val phase = (progress + i / 3f) % 1f
            val radius = maxRadius * (0.18f + 0.82f * phase)
            val alpha = (1f - phase) * 0.45f
            drawCircle(
                color = if (i % 2 == 0) accentColor.copy(alpha = alpha) else secondaryColor.copy(alpha = alpha),
                radius = radius,
                center = center,
                style = Stroke(width = (3f - phase * 2f).coerceAtLeast(1f) * density)
            )
        }
    }
}
