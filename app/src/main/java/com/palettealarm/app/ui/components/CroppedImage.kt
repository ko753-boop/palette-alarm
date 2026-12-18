package com.palettealarm.app.ui.components

import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.palettealarm.app.data.model.NormalizedCropRect
import com.palettealarm.app.util.UriMediaHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object LocalBitmapMemoryCache {
    private val cache = LruCache<String, ImageBitmap>(24)

    fun get(key: String): ImageBitmap? = cache.get(key)
    fun put(key: String, bitmap: ImageBitmap) {
        cache.put(key, bitmap)
    }
}

/**
 * SAF URI からローカル画像を非同期デコードし、指定された切り抜き範囲 (NormalizedCropRect) で表示します。
 */
@Composable
fun CroppedThemeImage(
    uriString: String?,
    cropRect: NormalizedCropRect? = null,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alpha: Float = 1f,
    maxDimension: Int = 720,
    placeholderColor: Color = Color.Transparent
) {
    val context = LocalContext.current
    val cacheKey = remember(uriString, cropRect, maxDimension) {
        "$uriString|${cropRect?.left}|${cropRect?.top}|${cropRect?.width}|${cropRect?.height}|$maxDimension"
    }
    var bitmap by remember(cacheKey) { mutableStateOf(LocalBitmapMemoryCache.get(cacheKey)) }

    LaunchedEffect(cacheKey) {
        if (uriString.isNullOrBlank()) {
            bitmap = null
            return@LaunchedEffect
        }
        val cached = LocalBitmapMemoryCache.get(cacheKey)
        if (cached != null) {
            bitmap = cached
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            UriMediaHelper.decodeSoftwareBitmap(
                context = context,
                uriString = uriString,
                maxDimension = maxDimension,
                cropRect = cropRect
            )?.asImageBitmap()
        }
        if (loaded != null) {
            LocalBitmapMemoryCache.put(cacheKey, loaded)
        }
        bitmap = loaded
    }

    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = contentDescription,
            contentScale = contentScale,
            alpha = alpha,
            modifier = modifier
        )
    } else if (placeholderColor != Color.Transparent) {
        Box(modifier = modifier.background(placeholderColor))
    }
}
