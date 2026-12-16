package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object AssetBitmapMemoryCache {
    private val cache = object : LruCache<String, CachedBitmap>(40 * 1024 * 1024) {
        override fun sizeOf(key: String, value: CachedBitmap): Int = value.byteCount
    }

    data class CachedBitmap(val image: ImageBitmap, val byteCount: Int)

    fun get(key: String): ImageBitmap? = synchronized(cache) { cache.get(key)?.image }

    fun put(key: String, image: ImageBitmap, byteCount: Int) {
        synchronized(cache) {
            cache.put(key, CachedBitmap(image, byteCount.coerceAtLeast(1)))
        }
    }
}

private sealed interface AssetLoadState {
    data object Loading : AssetLoadState
    data class Loaded(val bitmap: ImageBitmap) : AssetLoadState
    data object Error : AssetLoadState
}

@Composable
fun AssetPhotoImage(
    assetPath: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    placeholderColor: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
) {
    val context = LocalContext.current
    val cached = AssetBitmapMemoryCache.get(assetPath)
    val state by produceState<AssetLoadState>(
        initialValue = if (cached != null) AssetLoadState.Loaded(cached) else AssetLoadState.Loading,
        key1 = assetPath
    ) {
        val hit = AssetBitmapMemoryCache.get(assetPath)
        if (hit != null) {
            value = AssetLoadState.Loaded(hit)
            return@produceState
        }
        value = AssetLoadState.Loading
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply {
                    if (assetPath.contains("/thumb/")) {
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                }
                context.assets.open(assetPath).use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            }.getOrNull()
        }
        if (loaded != null) {
            val img = loaded.asImageBitmap()
            AssetBitmapMemoryCache.put(assetPath, img, loaded.byteCount)
            value = AssetLoadState.Loaded(img)
        } else {
            value = AssetLoadState.Error
        }
    }

    val bgColor = if (state is AssetLoadState.Loaded && placeholderColor == Color.Transparent) {
        Color.Transparent
    } else if (state is AssetLoadState.Loaded) {
        Color.Transparent
    } else {
        placeholderColor
    }

    Box(
        modifier = modifier.background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        when (val s = state) {
            AssetLoadState.Loading -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
            }
            is AssetLoadState.Loaded -> {
                Image(
                    bitmap = s.bitmap,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize()
                )
            }
            AssetLoadState.Error -> {
                Icon(
                    imageVector = Icons.Default.BrokenImage,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
