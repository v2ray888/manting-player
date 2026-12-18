package com.manting.player.data

import android.os.Bundle
import androidx.media3.common.MediaMetadata
import org.json.JSONObject

/**
 * 统一的曲目模型：本地 MediaStore 歌曲与在线音源歌曲共用。
 * 可序列化进 MediaItem 的 extras，供播放服务/控制器在进程内重建。
 */
data class Track(
    val id: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L,
    val uri: String = "",
    val cover: String = "",
    val isOnline: Boolean = false,
    val sourceId: String = "",
    val sourceName: String = "",
    val lyricUrl: String = "",
    val lyric: String = "",
    val path: String = "",
    val albumId: Long = 0L,
    /** 音源特定数据（洛雪 JS 音源的平台/歌曲 id/各音质 hash 等），JSON 字符串。 */
    val extras: String = ""
) {
    val displayArtist: String get() = artist.ifBlank { "未知歌手" }
    val displayAlbum: String get() = album.ifBlank { "未知专辑" }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("album", album)
        put("durationMs", durationMs)
        put("uri", uri)
        put("cover", cover)
        put("isOnline", isOnline)
        put("sourceId", sourceId)
        put("sourceName", sourceName)
        put("lyricUrl", lyricUrl)
        put("lyric", lyric)
        put("path", path)
        put("albumId", albumId)
        if (extras.isNotBlank()) put("extras", extras)
    }

    fun toMediaMetadata(): MediaMetadata {
        val extras = Bundle().apply { putString(EXTRA_TRACK_JSON, toJson().toString()) }
        val builder = MediaMetadata.Builder()
            .setTitle(title.ifBlank { "未知歌曲" })
            .setArtist(displayArtist)
            .setAlbumTitle(displayAlbum)
            .setExtras(extras)
        if (cover.isNotBlank()) {
            try { builder.setArtworkUri(android.net.Uri.parse(cover)) } catch (_: Exception) {}
        }
        return builder.build()
    }

    companion object {
        const val EXTRA_TRACK_JSON = "manting.track"

        fun fromJson(o: JSONObject): Track = Track(
            id = o.optString("id"),
            title = o.optString("title"),
            artist = o.optString("artist"),
            album = o.optString("album"),
            durationMs = o.optLong("durationMs", 0L),
            uri = o.optString("uri"),
            cover = o.optString("cover"),
            isOnline = o.optBoolean("isOnline", false),
            sourceId = o.optString("sourceId"),
            sourceName = o.optString("sourceName"),
            lyricUrl = o.optString("lyricUrl"),
            lyric = o.optString("lyric"),
            path = o.optString("path"),
            albumId = o.optLong("albumId", 0L),
            extras = o.optString("extras", "")
        )

        fun fromMediaMetadata(md: MediaMetadata): Track? {
            val json = md.extras?.getString(EXTRA_TRACK_JSON) ?: return null
            return try { fromJson(JSONObject(json)) } catch (_: Exception) { null }
        }
    }
}