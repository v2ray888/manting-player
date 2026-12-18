package com.manting.player.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

/** 本地音乐库：通过 MediaStore 扫描设备上的音频文件。 */
class LibraryRepository(private val context: Context) {

    fun hasAudioPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun scan(): List<Track> = withContext(Dispatchers.IO) {
        val result = ArrayList<Track>(256)
        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_ADDED
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 8000"
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        try {
            context.contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val displayIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val rawTitle = cursor.getString(titleIdx)?.trim().orEmpty()
                    val displayName = if (displayIdx >= 0) cursor.getString(displayIdx).orEmpty() else ""
                    val title = rawTitle.ifBlank { displayName.substringBeforeLast('.').ifBlank { "未知歌曲" } }
                    val rawArtist = cursor.getString(artistIdx).orEmpty().trim()
                    val artist = if (rawArtist == "<unknown>" || rawArtist.isBlank()) "" else rawArtist
                    val album = cursor.getString(albumIdx).orEmpty().trim().let { if (it == "<unknown>") "" else it }
                    val albumId = cursor.getLong(albumIdIdx)
                    val duration = cursor.getLong(durationIdx)
                    val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                    val uri = ContentUris.withAppendedId(collection, id).toString()
                    if (duration < 8000L) continue
                    result.add(
                        Track(
                            id = "local:$id",
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = duration,
                            uri = uri,
                            cover = "",
                            isOnline = false,
                            path = path,
                            albumId = albumId
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // 权限被回收或 MediaStore 异常时返回已扫描到的部分
        }
        // 按拼音/本地化标题排序
        val collator = Collator.getInstance(Locale.CHINA)
        result.sortWith(compareBy(collator) { it.title.lowercase() })
        result
    }
}