package com.palettealarm.app.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import com.palettealarm.app.data.model.NormalizedCropRect
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Storage Access Framework (SAF) の永続権限取得とローカル画像デコードを行うヘルパー。
 * Android 10 (API 29+) の ImageDecoder により完全オフラインでEXIF回転も自動補正します。
 */
object UriMediaHelper {

    fun takePersistableReadPermission(context: Context, uri: Uri): Boolean {
        return runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            true
        }.getOrDefault(false)
    }

    fun queryDisplayName(context: Context, uri: Uri, fallback: String = "選択ファイル"): String {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback
    }

    fun decodeSoftwareBitmap(
        context: Context,
        uriString: String,
        maxDimension: Int = 720,
        cropRect: NormalizedCropRect? = null
    ): Bitmap? {
        return runCatching {
            val uri = Uri.parse(uriString)
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val width = info.size.width.coerceAtLeast(1)
                val height = info.size.height.coerceAtLeast(1)
                val longest = max(width, height)
                if (longest > maxDimension) {
                    val scale = maxDimension.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (width * scale).roundToInt().coerceAtLeast(1),
                        (height * scale).roundToInt().coerceAtLeast(1)
                    )
                }
            }
            if (cropRect == null || isFullRect(cropRect)) {
                decoded
            } else {
                val safe = cropRect.clamped()
                val x = (decoded.width * safe.left).roundToInt().coerceIn(0, decoded.width - 1)
                val y = (decoded.height * safe.top).roundToInt().coerceIn(0, decoded.height - 1)
                val w = (decoded.width * safe.width).roundToInt().coerceIn(1, decoded.width - x)
                val h = (decoded.height * safe.height).roundToInt().coerceIn(1, decoded.height - y)
                val cropped = Bitmap.createBitmap(decoded, x, y, w, h)
                if (cropped !== decoded) decoded.recycle()
                cropped
            }
        }.getOrNull()
    }

    private fun isFullRect(rect: NormalizedCropRect): Boolean =
        rect.left <= 0.005f && rect.top <= 0.005f && rect.width >= 0.995f && rect.height >= 0.995f
}
