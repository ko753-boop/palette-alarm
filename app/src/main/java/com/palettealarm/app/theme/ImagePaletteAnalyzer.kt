package com.palettealarm.app.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.palettealarm.app.data.model.ExtractedPaletteColors
import com.palettealarm.app.data.model.ThemeImageSlot
import com.palettealarm.app.util.UriMediaHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 1枚〜複数枚のローカル画像をオフライン解析し、
 * AndroidX Palette API と平均輝度計算からアプリ全体の着せ替えカラーパレットを自動生成します。
 */
object ImagePaletteAnalyzer {

    suspend fun analyzeImages(
        context: Context,
        images: List<ThemeImageSlot>
    ): ExtractedPaletteColors = withContext(Dispatchers.Default) {
        if (images.isEmpty()) return@withContext ExtractedPaletteColors()

        val bitmaps = images.take(4).mapNotNull { slot ->
            UriMediaHelper.decodeSoftwareBitmap(
                context = context,
                uriString = slot.uri,
                maxDimension = 280,
                cropRect = slot.cropRect
            )
        }
        if (bitmaps.isEmpty()) return@withContext ExtractedPaletteColors()

        val composite = buildCompositeBitmap(bitmaps)
        bitmaps.forEach { if (!it.isRecycled) it.recycle() }

        val palette = Palette.from(composite)
            .maximumColorCount(24)
            .generate()

        val avgLuminance = computeAverageLuminance(composite)
        if (!composite.isRecycled) composite.recycle()

        val dominant = palette.getDominantColor(0xFF141824.toInt())
        val darkMuted = palette.getDarkMutedColor(
            ColorUtils.blendARGB(dominant, 0xFF0E1016.toInt(), 0.65f)
        )
        val muted = palette.getMutedColor(
            ColorUtils.blendARGB(dominant, 0xFF283044.toInt(), 0.45f)
        )
        val vibrant = palette.getVibrantColor(
            palette.getLightVibrantColor(
                palette.getDarkVibrantColor(0xFF5D92FF.toInt())
            )
        )
        val lightVibrant = palette.getLightVibrantColor(
            ColorUtils.blendARGB(vibrant, 0xFFFFFFFF.toInt(), 0.35f)
        )
        val darkVibrant = palette.getDarkVibrantColor(
            ColorUtils.blendARGB(vibrant, 0xFF0E1016.toInt(), 0.55f)
        )

        ExtractedPaletteColors(
            dominant = dominant.toLong() and 0xFFFFFFFFL,
            vibrant = vibrant.toLong() and 0xFFFFFFFFL,
            muted = muted.toLong() and 0xFFFFFFFFL,
            darkMuted = darkMuted.toLong() and 0xFFFFFFFFL,
            lightVibrant = lightVibrant.toLong() and 0xFFFFFFFFL,
            darkVibrant = darkVibrant.toLong() and 0xFFFFFFFFL,
            averageLuminance = avgLuminance,
            isLightImage = avgLuminance > 0.58f
        )
    }

    private fun buildCompositeBitmap(bitmaps: List<Bitmap>): Bitmap {
        if (bitmaps.size == 1) {
            return bitmaps.first().copy(Bitmap.Config.ARGB_8888, false)
        }
        val tileSize = 140
        val cols = if (bitmaps.size <= 2) bitmaps.size else 2
        val rows = if (bitmaps.size <= 2) 1 else 2
        val result = Bitmap.createBitmap(tileSize * cols, tileSize * rows, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        bitmaps.forEachIndexed { idx, bmp ->
            val col = idx % cols
            val row = idx / cols
            val dst = Rect(
                col * tileSize,
                row * tileSize,
                (col + 1) * tileSize,
                (row + 1) * tileSize
            )
            canvas.drawBitmap(bmp, null, dst, null)
        }
        return result
    }

    private fun computeAverageLuminance(bitmap: Bitmap): Float {
        val width = bitmap.width
        val height = bitmap.height
        val stepX = (width / 24).coerceAtLeast(1)
        val stepY = (height / 24).coerceAtLeast(1)
        var total = 0.0
        var count = 0
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val pixel = bitmap.getPixel(x, y)
                total += ColorUtils.calculateLuminance(pixel)
                count++
                x += stepX
            }
            y += stepY
        }
        return if (count > 0) (total / count).toFloat().coerceIn(0f, 1f) else 0.15f
    }
}
