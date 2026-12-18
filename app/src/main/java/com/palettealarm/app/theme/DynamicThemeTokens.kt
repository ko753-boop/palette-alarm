package com.palettealarm.app.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.palettealarm.app.data.model.ClockFrameDecoration
import com.palettealarm.app.data.model.ClockVisualStyle
import com.palettealarm.app.data.model.ThemePreset

/**
 * アプリ全画面（ホーム / 設定 / 鳴動 / 着せ替え編集 / 履歴）で共有する動的テーマトークン。
 * 抽出されたパレットと画像の平均輝度から、視認性（コントラスト比）を自動補正して生成します。
 */
@Immutable
data class AppThemeTokens(
    val preset: ThemePreset,
    val isLightMode: Boolean,
    val background: Color,
    val backgroundAccentGradientEnd: Color,
    val cardSurface: Color,
    val elevatedSurface: Color,
    val pillBarSurface: Color,
    val primaryAccent: Color,
    val secondaryAccent: Color,
    val onAccent: Color,
    val onBackground: Color,
    val onCard: Color,
    val secondaryText: Color,
    val mutedText: Color,
    val divider: Color,
    val switchCheckedTrack: Color,
    val switchCheckedThumb: Color,
    val switchUncheckedTrack: Color,
    val switchUncheckedThumb: Color,
    val sundayAccent: Color,
    val saturdayAccent: Color,
    val dangerAccent: Color,
    val successAccent: Color,
    val clockStyle: ClockVisualStyle,
    val frameDecoration: ClockFrameDecoration
) {
    companion object {
        fun fromPreset(preset: ThemePreset): AppThemeTokens {
            val p = preset.palette
            val dominantInt = p.dominant.toInt()
            val vibrantInt = p.vibrant.toInt()
            val mutedInt = p.muted.toInt()
            val darkMutedInt = p.darkMuted.toInt()
            val lightVibrantInt = p.lightVibrant.toInt()
            val darkVibrantInt = p.darkVibrant.toInt()

            // 画像が非常に明るい場合はソフトライト系、それ以外は Galaxy One UI 準拠のダーク系ベースに自動調整
            val useLightSurface = p.isLightImage && p.averageLuminance > 0.64f

            val bgInt: Int
            val bgGradEndInt: Int
            val cardInt: Int
            val elevatedInt: Int
            val pillInt: Int

            if (useLightSurface) {
                bgInt = ColorUtils.blendARGB(0xFFF3F5FA.toInt(), lightVibrantInt, 0.14f)
                bgGradEndInt = ColorUtils.blendARGB(0xFFE7ECF6.toInt(), mutedInt, 0.16f)
                cardInt = ColorUtils.blendARGB(0xFFFFFFFF.toInt(), lightVibrantInt, 0.06f)
                elevatedInt = ColorUtils.blendARGB(0xFFF0F3FA.toInt(), mutedInt, 0.12f)
                pillInt = ColorUtils.blendARGB(0xFFFFFFFF.toInt(), vibrantInt, 0.09f)
            } else {
                // One UI ダークベースに抽出色を自然に溶け込ませる
                bgInt = ColorUtils.blendARGB(0xFF0A0B0F.toInt(), darkMutedInt, 0.42f)
                bgGradEndInt = ColorUtils.blendARGB(0xFF10131C.toInt(), darkVibrantInt, 0.36f)
                cardInt = ColorUtils.blendARGB(0xFF1A1C24.toInt(), darkMutedInt, 0.45f)
                elevatedInt = ColorUtils.blendARGB(0xFF232631.toInt(), mutedInt, 0.35f)
                pillInt = ColorUtils.blendARGB(0xFF20232E.toInt(), darkVibrantInt, 0.38f)
            }

            val primaryTextInt = if (useLightSurface) 0xFF12151E.toInt() else 0xFFF5F7FC.toInt()
            val secondaryTextInt = if (useLightSurface) {
                ensureMinContrast(ColorUtils.blendARGB(0xFF3E4658.toInt(), darkMutedInt, 0.2f), cardInt, 4.5)
            } else {
                ensureMinContrast(ColorUtils.blendARGB(0xFFA7B0C4.toInt(), lightVibrantInt, 0.2f), cardInt, 4.5)
            }
            val mutedTextInt = if (useLightSurface) {
                ColorUtils.blendARGB(0xFF6B7385.toInt(), cardInt, 0.15f)
            } else {
                ColorUtils.blendARGB(0xFF727B90.toInt(), cardInt, 0.12f)
            }

            // アクセントカラーはカード上で見やすいコントラストを確保
            val rawAccent = if (useLightSurface) darkVibrantInt else vibrantInt
            val accentInt = ensureMinContrast(
                foreground = boostSaturationIfDull(rawAccent),
                background = cardInt,
                minRatio = 4.2,
                preferLighter = !useLightSurface
            )
            val secondaryAccentInt = ensureMinContrast(
                foreground = if (useLightSurface) mutedInt else lightVibrantInt,
                background = bgInt,
                minRatio = 3.8,
                preferLighter = !useLightSurface
            )

            val onAccentInt = if (ColorUtils.calculateContrast(0xFFFFFFFF.toInt(), accentInt) >=
                ColorUtils.calculateContrast(0xFF0D1017.toInt(), accentInt)
            ) {
                0xFFFFFFFF.toInt()
            } else {
                0xFF0D1017.toInt()
            }

            val dividerInt = if (useLightSurface) {
                ColorUtils.setAlphaComponent(0xFF1A2030.toInt(), 36)
            } else {
                ColorUtils.setAlphaComponent(0xFFFFFFFF.toInt(), 34)
            }

            val sundayInt = ensureMinContrast(0xFFFF6E7A.toInt(), cardInt, 4.0, preferLighter = !useLightSurface)
            val saturdayInt = ensureMinContrast(0xFF66A4FF.toInt(), cardInt, 4.0, preferLighter = !useLightSurface)

            return AppThemeTokens(
                preset = preset,
                isLightMode = useLightSurface,
                background = Color(bgInt),
                backgroundAccentGradientEnd = Color(bgGradEndInt),
                cardSurface = Color(cardInt),
                elevatedSurface = Color(elevatedInt),
                pillBarSurface = Color(pillInt),
                primaryAccent = Color(accentInt),
                secondaryAccent = Color(secondaryAccentInt),
                onAccent = Color(onAccentInt),
                onBackground = Color(primaryTextInt),
                onCard = Color(primaryTextInt),
                secondaryText = Color(secondaryTextInt),
                mutedText = Color(mutedTextInt),
                divider = Color(dividerInt),
                switchCheckedTrack = Color(accentInt),
                switchCheckedThumb = Color(onAccentInt),
                switchUncheckedTrack = Color(
                    if (useLightSurface) 0xFFD4DAE6.toInt() else 0xFF3A3F4F.toInt()
                ),
                switchUncheckedThumb = Color(
                    if (useLightSurface) 0xFFFFFFFF.toInt() else 0xFFD2D7E5.toInt()
                ),
                sundayAccent = Color(sundayInt),
                saturdayAccent = Color(saturdayInt),
                dangerAccent = Color(if (useLightSurface) 0xFFD63B4D.toInt() else 0xFFFF6B7B.toInt()),
                successAccent = Color(if (useLightSurface) 0xFF1F9D68.toInt() else 0xFF4CE0A2.toInt()),
                clockStyle = preset.clockStyle,
                frameDecoration = preset.frameDecoration
            )
        }

        private fun boostSaturationIfDull(colorInt: Int): Int {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(colorInt, hsl)
            if (hsl[1] < 0.35f) {
                hsl[1] = 0.55f
            }
            return ColorUtils.HSLToColor(hsl)
        }

        private fun ensureMinContrast(
            foreground: Int,
            background: Int,
            minRatio: Double,
            preferLighter: Boolean = ColorUtils.calculateLuminance(background) < 0.5
        ): Int {
            val opaqueBg = ColorUtils.setAlphaComponent(background, 255)
            var current = ColorUtils.setAlphaComponent(foreground, 255)
            if (ColorUtils.calculateContrast(current, opaqueBg) >= minRatio) return current
            val target = if (preferLighter) 0xFFFFFFFF.toInt() else 0xFF0E1016.toInt()
            for (step in 1..14) {
                val blended = ColorUtils.blendARGB(current, target, step / 14f)
                if (ColorUtils.calculateContrast(blended, opaqueBg) >= minRatio) {
                    return blended
                }
            }
            return target
        }
    }
}

val LocalAppThemeTokens = staticCompositionLocalOf {
    AppThemeTokens.fromPreset(ThemePreset.builtInPresets().first())
}

@Composable
fun PaletteAlarmTheme(
    themePreset: ThemePreset,
    content: @Composable () -> Unit
) {
    val tokens = AppThemeTokens.fromPreset(themePreset)
    val colorScheme = if (tokens.isLightMode) {
        lightColorScheme(
            primary = tokens.primaryAccent,
            onPrimary = tokens.onAccent,
            secondary = tokens.secondaryAccent,
            background = tokens.background,
            onBackground = tokens.onBackground,
            surface = tokens.cardSurface,
            onSurface = tokens.onCard,
            surfaceVariant = tokens.elevatedSurface,
            onSurfaceVariant = tokens.secondaryText,
            outline = tokens.divider,
            error = tokens.dangerAccent
        )
    } else {
        darkColorScheme(
            primary = tokens.primaryAccent,
            onPrimary = tokens.onAccent,
            secondary = tokens.secondaryAccent,
            background = tokens.background,
            onBackground = tokens.onBackground,
            surface = tokens.cardSurface,
            onSurface = tokens.onCard,
            surfaceVariant = tokens.elevatedSurface,
            onSurfaceVariant = tokens.secondaryText,
            outline = tokens.divider,
            error = tokens.dangerAccent
        )
    }

    CompositionLocalProvider(LocalAppThemeTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography(),
            content = content
        )
    }
}

fun Color.toHexLabel(): String = String.format("#%06X", 0xFFFFFF and this.toArgb())
