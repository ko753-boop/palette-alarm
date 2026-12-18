package com.palettealarm.app.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val width: Float = 1f,
    val height: Float = 1f
) {
    fun clamped(): NormalizedCropRect {
        val safeW = width.coerceIn(0.15f, 1f)
        val safeH = height.coerceIn(0.15f, 1f)
        val safeL = left.coerceIn(0f, (1f - safeW).coerceAtLeast(0f))
        val safeT = top.coerceIn(0f, (1f - safeH).coerceAtLeast(0f))
        return NormalizedCropRect(safeL, safeT, safeW, safeH)
    }
}

@Serializable
enum class ClockVisualStyle(val label: String) {
    SIMPLE("シンプル"),
    DIGITAL_FRAME("デジタル枠"),
    NEON("ネオン風"),
    CLASSIC("クラシック")
}

@Serializable
enum class ClockFrameDecoration(val label: String) {
    NONE("枠なし"),
    ROUNDED_GLOW("発光角丸"),
    DOUBLE_LINE("二重フレーム"),
    CORNER_BRACKETS("コーナー装飾")
}

@Serializable
enum class ImageRole(val label: String) {
    BACKGROUND("背景用"),
    HEADER("ヘッダー用"),
    ICON("アイコン用")
}

@Serializable
data class ThemeImageSlot(
    val id: String = UUID.randomUUID().toString(),
    val uri: String,
    val displayName: String = "画像",
    val cropRect: NormalizedCropRect = NormalizedCropRect()
)

@Serializable
data class ExtractedPaletteColors(
    val dominant: Long = 0xFF141824,
    val vibrant: Long = 0xFF6B9BFF,
    val muted: Long = 0xFF283044,
    val darkMuted: Long = 0xFF12141B,
    val lightVibrant: Long = 0xFF9EC0FF,
    val darkVibrant: Long = 0xFF233B70,
    val averageLuminance: Float = 0.14f,
    val isLightImage: Boolean = false
)

@Serializable
data class ThemePreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val isBuiltIn: Boolean = false,
    val sourceImages: List<ThemeImageSlot> = emptyList(),
    val backgroundImage: ThemeImageSlot? = null,
    val headerImage: ThemeImageSlot? = null,
    val iconImage: ThemeImageSlot? = null,
    val palette: ExtractedPaletteColors = ExtractedPaletteColors(),
    val clockStyle: ClockVisualStyle = ClockVisualStyle.SIMPLE,
    val frameDecoration: ClockFrameDecoration = ClockFrameDecoration.NONE,
    val watermarkAlpha: Float = 0.22f,
    val enableSparkles: Boolean = true,
    val enableGradientWave: Boolean = true,
    val enableRingingRipple: Boolean = true,
    val skipMessage: String = "外出中だったためアラームを静かにスキップしました。"
) {
    companion object {
        const val DEFAULT_GALAXY_DARK_ID = "builtin_galaxy_dark"
        const val DEFAULT_AURORA_NEON_ID = "builtin_aurora_neon"
        const val DEFAULT_SAKURA_DUSK_ID = "builtin_sakura_dusk"

        fun builtInPresets(): List<ThemePreset> = listOf(
            ThemePreset(
                id = DEFAULT_GALAXY_DARK_ID,
                name = "One UI ダーク (標準)",
                isBuiltIn = true,
                palette = ExtractedPaletteColors(
                    dominant = 0xFF0E1016,
                    vibrant = 0xFF5D92FF,
                    muted = 0xFF252936,
                    darkMuted = 0xFF14161D,
                    lightVibrant = 0xFF99BAFF,
                    darkVibrant = 0xFF1E3261,
                    averageLuminance = 0.08f,
                    isLightImage = false
                ),
                clockStyle = ClockVisualStyle.SIMPLE,
                frameDecoration = ClockFrameDecoration.NONE,
                enableSparkles = false,
                enableGradientWave = true,
                enableRingingRipple = true,
                skipMessage = "条件を満たさなかったため、周囲への配慮で鳴動をスキップしました。"
            ),
            ThemePreset(
                id = DEFAULT_AURORA_NEON_ID,
                name = "オーロラネオン",
                isBuiltIn = true,
                palette = ExtractedPaletteColors(
                    dominant = 0xFF0B1924,
                    vibrant = 0xFF39E6C4,
                    muted = 0xFF1E3A47,
                    darkMuted = 0xFF0B141D,
                    lightVibrant = 0xFF8CFFE7,
                    darkVibrant = 0xFF105456,
                    averageLuminance = 0.16f,
                    isLightImage = false
                ),
                clockStyle = ClockVisualStyle.NEON,
                frameDecoration = ClockFrameDecoration.ROUNDED_GLOW,
                enableSparkles = true,
                enableGradientWave = true,
                enableRingingRipple = true,
                skipMessage = "移動中みたいだね。おつかれさま、アラームはそっと止めておいたよ。"
            ),
            ThemePreset(
                id = DEFAULT_SAKURA_DUSK_ID,
                name = "夕暮れサクラ",
                isBuiltIn = true,
                palette = ExtractedPaletteColors(
                    dominant = 0xFF261623,
                    vibrant = 0xFFFF86A8,
                    muted = 0xFF472C3F,
                    darkMuted = 0xFF1B1019,
                    lightVibrant = 0xFFFFC1D3,
                    darkVibrant = 0xFF6B2443,
                    averageLuminance = 0.22f,
                    isLightImage = false
                ),
                clockStyle = ClockVisualStyle.CLASSIC,
                frameDecoration = ClockFrameDecoration.DOUBLE_LINE,
                enableSparkles = true,
                enableGradientWave = true,
                enableRingingRipple = true,
                skipMessage = "おうちじゃないみたいなので、今回は静かにしておきました。"
            )
        )
    }
}
