package com.manting.player.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 本地歌曲封面加载：优先 MediaStore 缩略图，失败则读取音频内嵌封面。
 * 在线 http(s) 封面由 Coil 负责（见 UI 层 Artwork 组件）。
 */
object ArtworkLoader {
    private val cache = object : LruCache<String, ImageBitmap>(20 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    fun cached(track: Track): ImageBitmap? = cache.get(track.id)

    suspend fun load(context: Context, track: Track): ImageBitmap? {
        cached(track)?.let { return it }
        if (track.isOnline) return null
        val bmp = withContext(Dispatchers.IO) { loadLocal(context, track) } ?: return null
        val image = bmp.asImageBitmap()
        cache.put(track.id, image)
        return image
    }

    private fun loadLocal(context: Context, track: Track): Bitmap? {
        // 1) Android 10+：MediaStore 缩略图
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && track.albumId > 0) {
            try {
                val albumUri = android.content.ContentUris.withAppendedId(
                    android.provider.MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, track.albumId
                )
                val bmp = context.contentResolver.loadThumbnail(albumUri, Size(512, 512), null)
                if (bmp != null) return scaleDown(bmp, 512)
            } catch (_: Exception) { /* 尝试下一种方式 */ }
        }
        // 2) 读取音频文件内嵌封面
        if (track.uri.isNotBlank()) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(track.uri))
                val pic = retriever.embeddedPicture
                if (pic != null && pic.isNotEmpty()) {
                    val bmp = BitmapFactory.decodeByteArray(pic, 0, pic.size)
                    if (bmp != null) return scaleDown(bmp, 512)
                }
            } catch (_: Exception) {
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        }
        // 3) 旧版 albumart 内容 URI
        if (track.albumId > 0) {
            try {
                val artUri = Uri.parse("content://media/external/audio/albumart/${track.albumId}")
                context.contentResolver.openInputStream(artUri)?.use { input ->
                    val bmp = BitmapFactory.decodeStream(input)
                    if (bmp != null) return scaleDown(bmp, 512)
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun scaleDown(src: Bitmap, maxSize: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxSize && h <= maxSize) return src
        val scale = maxSize.toFloat() / maxOf(w, h)
        val out = Bitmap.createScaledBitmap(src, (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), true)
        if (out !== src) src.recycle()
        return out
    }
}