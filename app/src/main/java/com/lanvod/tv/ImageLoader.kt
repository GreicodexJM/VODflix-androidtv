package com.lanvod.tv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private object ImageCache {
    val bitmaps = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun load(url: String): Bitmap? {
        bitmaps.get(url)?.let { return it }
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
                useCaches = false
            }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { stream ->
                val bitmap = BitmapFactory.decodeStream(stream)
                if (bitmap != null) bitmaps.put(url, bitmap)
                bitmap
            }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}

@Composable
fun rememberServerImage(path: String?, api: ApiClient): ImageBitmap? {
    val url = api.absolute(path)
    val bitmap by produceState<Bitmap?>(initialValue = url?.let { ImageCache.bitmaps.get(it) }, url) {
        if (url == null) {
            value = null
            return@produceState
        }
        value = ImageCache.bitmaps.get(url) ?: withContext(Dispatchers.IO) { ImageCache.load(url) }
    }
    return bitmap?.asImageBitmap()
}
